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
import furinar.nucleo.Medidor
import furinar.servidor.Armazem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

private const val DURACAO_MAXIMA_MS = 20 * 60_000L
private const val ESPERA_US = 10_000L

/** Mede o volume da música inteira para a barra Maré. Uma por vez, sem pressa, e uma vez só por faixa. */
class LeitorDeMare(private val contexto: Context, private val banco: Banco, private val armazem: Armazem) {
    private val fio = Executors.newSingleThreadExecutor { trabalho ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            trabalho.run()
        }, "mare")
    }.asCoroutineDispatcher()

    private val falharam = HashSet<String>()

    /** O desenho (0 a 1), ou `null` se a faixa não tem um ou ainda não chegou inteira do servidor. */
    suspend fun ler(faixa: Faixa): FloatArray? = withContext(fio) {
        if (faixa.duracaoMs > DURACAO_MAXIMA_MS) return@withContext null
        val guardada = banco.mare(faixa)
        if (guardada != null) return@withContext guardada.takeIf { it.isNotEmpty() }
        if (faixa.chave in falharam) return@withContext null
        val arquivo = if (faixa.noCelular) null else armazem.completo(faixa.remota!!.id) ?: return@withContext null
        val nova = try {
            medir(faixa, arquivo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (BuildConfig.DEBUG) Log.w("Furinar", "maré", e)
            // Formato que o Android não decodifica, ou um tropeço do decodificador:
            // a linha fica lisa, e tenta de novo na próxima vez que o app abrir
            falharam += faixa.chave
            return@withContext null
        }
        banco.guardarMare(faixa, nova)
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
            val medidor = Medidor(
                if (formato.containsKey(MediaFormat.KEY_DURATION)) formato.getLong(MediaFormat.KEY_DURATION) / 1000
                else faixa.duracaoMs,
            )
            codec = MediaCodec.createDecoderByType(formato.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(formato, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var amostras = ShortArray(8192)
            var entrou = false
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
                if (o < 0) continue
                if (info.size > 0) {
                    val curtos = codec.getOutputBuffer(o)!!.apply {
                        position(info.offset)
                        limit(info.offset + info.size)
                    }.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                    val n = curtos.remaining()
                    if (amostras.size < n) amostras = ShortArray(n)
                    curtos.get(amostras, 0, n)
                    medidor.somar(info.presentationTimeUs, amostras, n)
                }
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return medidor.mare()
            }
        } finally {
            runCatching { codec?.stop() }
            codec?.release()
            extrator.release()
        }
    }
}
