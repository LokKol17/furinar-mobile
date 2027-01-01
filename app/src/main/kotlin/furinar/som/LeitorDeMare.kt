package furinar.som

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Process
import android.util.Log
import furinar.BuildConfig
import furinar.biblioteca.Banco
import furinar.biblioteca.Faixa
import furinar.biblioteca.versao
import furinar.nucleo.Medidor
import furinar.servidor.Armazem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

private const val DURACAO_MAXIMA_MS = 20 * 60_000L
private const val ESPERA_US = 10_000L
/** Esperas seguidas sem o decodificador devolver nada (5 s): ele travou. */
private const val ESPERAS_MAXIMAS = 500
private const val TENTATIVAS = 2
private const val PARCIAIS = 24
/** O começo de uma música é da tela e do som; as próximas podem esperar. */
private const val FOLGA_MS = 1_500L
private const val PAUSA_MS = 20_000L
/**
 * Abaixo da tela e do som, mas não "de segundo plano": essa o Android prende
 * nos núcleos lentos, e a onda demorava mais que a paciência de quem olha.
 */
private const val PRIORIDADE = 5

/** Mede o volume da música inteira para a barra Maré. Uma por vez, e uma vez só por faixa. */
class LeitorDeMare(private val contexto: Context, private val banco: Banco, private val armazem: Armazem) {
    private val fio = Executors.newSingleThreadExecutor { trabalho ->
        Thread(trabalho, "mare")
    }.asCoroutineDispatcher()

    private val falhas = HashMap<String, Int>()

    /** O que já se mediu das interrompidas: quem pula e volta não começa do zero. Só no [fio]. */
    private class Parcial(val medidor: Medidor) { var ateUs = 0L }
    private val parciais = object : LinkedHashMap<String, Parcial>(16, .75f, true) {
        override fun removeEldestEntry(velha: Map.Entry<String, Parcial>) = size > PARCIAIS
    }

    /** Mede a música atual e adianta as próximas, para a onda já estar pronta quando elas entrarem. */
    suspend fun acompanhar(aSeguir: Flow<List<Faixa>>) =
        aSeguir.distinctUntilChangedBy { faixas -> faixas.map { it.chave } }.collectLatest { faixas ->
            faixas.forEachIndexed { i, faixa ->
                if (i == 1) delay(FOLGA_MS)
                ler(faixa)
            }
        }

    /** A que está sendo medida sem ninguém esperando por ela: cede a vez a quem está na tela. */
    @Volatile
    private var deFundo: Deferred<*>? = null

    /** As que ainda não passaram por uma medição e estão inteiras no celular. */
    suspend fun faltam(faixas: List<Faixa>): List<Faixa> = withContext(Dispatchers.IO) {
        val medidas = banco.maresMedidas()
        val guardadas = armazem.guardadas.value
        faixas.filter {
            it.duracaoMs in 1..DURACAO_MAXIMA_MS && medidas[it.chave] != it.versao &&
                (it.noCelular || guardadas[it.remota?.id]?.completa == true)
        }
    }

    /** Mede uma a uma, enquanto [pode]. */
    suspend fun medirAsQueFaltam(faixas: List<Faixa>, pode: () -> Boolean) {
        for (faixa in faltam(faixas)) {
            do {
                while (!pode()) delay(PAUSA_MS)
            } while (!medirDeFundo(faixa))
        }
    }

    /** `false` se precisou ceder a vez no meio. */
    private suspend fun medirDeFundo(faixa: Faixa): Boolean = coroutineScope {
        val medicao = async { obter(faixa, fundo = true) }
        deFundo = medicao
        try {
            medicao.await()
            true
        } catch (_: CancellationException) {
            ensureActive()
            false
        } finally {
            deFundo = null
        }
    }

    /** O desenho (0 a 1), ou `null` se a faixa não tem um ou ainda não chegou inteira do servidor. */
    suspend fun ler(faixa: Faixa): FloatArray? {
        deFundo?.cancel()
        return obter(faixa, fundo = false)
    }

    private suspend fun obter(faixa: Faixa, fundo: Boolean): FloatArray? = withContext(fio) {
        // Sem ninguém esperando, os núcleos lentos gastam e esquentam menos
        Process.setThreadPriority(if (fundo) Process.THREAD_PRIORITY_BACKGROUND else PRIORIDADE)
        if (faixa.duracaoMs > DURACAO_MAXIMA_MS) return@withContext null
        // Vazia é a que não deu para medir: de fundo não se insiste, mas quando ela toca vale tentar de novo
        banco.mare(faixa)?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
        if ((falhas[faixa.chave] ?: 0) >= TENTATIVAS) return@withContext null
        val arquivo = if (faixa.noCelular) null else armazem.completo(faixa.remota!!.id) ?: return@withContext null
        val nova = try {
            medir(faixa, arquivo) ?: throw IOException("sem volume para medir")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) Log.w("Furinar", "maré", e)
            // Formato que o Android não decodifica, ou um tropeço do decodificador: a linha
            // fica lisa, e tenta de novo na próxima vez que a música tocar ou que o app abrir
            falhas.merge(faixa.chave, 1, Int::plus)
            parciais -= faixa.chave
            if (fundo) banco.guardarMare(faixa, FloatArray(0))
            return@withContext null
        }
        banco.guardarMare(faixa, nova)
        parciais -= faixa.chave
        nova
    }

    private fun CoroutineScope.medir(faixa: Faixa, arquivo: File?): FloatArray? {
        val extrator = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            if (arquivo != null) extrator.setDataSource(arquivo.path) else extrator.setDataSource(contexto, faixa.uri, null)
            val trilha = (0 until extrator.trackCount).firstOrNull {
                extrator.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extrator.selectTrack(trilha)
            val formato = extrator.getTrackFormat(trilha)
            val parcial = parciais.getOrPut(faixa.chave) {
                Parcial(Medidor(if (formato.containsKey(MediaFormat.KEY_DURATION)) formato.getLong(MediaFormat.KEY_DURATION) / 1000 else faixa.duracaoMs))
            }
            if (parcial.ateUs > 0) extrator.seekTo(parcial.ateUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            formato.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            codec = MediaCodec.createDecoderByType(formato.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(formato, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var amostras = ShortArray(8192)
            var entrou = false
            var esperas = 0
            while (true) {
                ensureActive()
                // Enche todas as entradas livres antes de esperar uma saída: o decodificador não fica à toa
                while (!entrou) {
                    val i = codec.dequeueInputBuffer(0)
                    if (i < 0) break
                    val n = extrator.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (n < 0) {
                        codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        entrou = true
                    } else {
                        codec.queueInputBuffer(i, 0, n, extrator.sampleTime, 0)
                        extrator.advance()
                    }
                }
                val o = codec.dequeueOutputBuffer(info, ESPERA_US)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = codec.outputFormat
                    if (f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        f.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT
                    ) return null
                }
                if (o == MediaCodec.INFO_TRY_AGAIN_LATER && ++esperas > ESPERAS_MAXIMAS) {
                    // Alguns nunca avisam que acabou: vale o que já saiu
                    return if (entrou) parcial.medidor.mare() else throw IOException("o decodificador parou")
                }
                if (o < 0) continue
                esperas = 0
                if (info.size > 0 && info.presentationTimeUs >= parcial.ateUs) {
                    val curtos = codec.getOutputBuffer(o)!!.apply {
                        position(info.offset)
                        limit(info.offset + info.size)
                    }.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                    val n = curtos.remaining()
                    if (amostras.size < n) amostras = ShortArray(n)
                    curtos.get(amostras, 0, n)
                    parcial.medidor.somar(info.presentationTimeUs, amostras, n)
                    parcial.ateUs = info.presentationTimeUs + 1
                }
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return parcial.medidor.mare()
            }
        } finally {
            runCatching { codec?.stop() }
            codec?.release()
            extrator.release()
        }
    }
}
