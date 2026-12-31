package furinar.som

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import furinar.Preferencias
import furinar.biblioteca.Banco
import furinar.biblioteca.Biblioteca
import furinar.biblioteca.Faixa
import furinar.nucleo.fatorDoSono
import furinar.nucleo.ordemAleatoria
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

private const val ERROS_SEGUIDOS = 5
private const val PASSO_MS = 5_000L
private const val SALVAR_A_CADA = 3 // passos: 15 s
private const val ESCUTA_MAXIMA_MS = 4 * 60_000L

/**
 * Dono do som. Um por processo, sempre na thread principal. A tela fala
 * direto com ele; o sistema (tela de bloqueio, fone) fala pelo [ServicoMusica].
 *
 * A lista do player já fica na ordem em que toca: o aleatório muda a ordem das
 * faixas, em vez de usar o modo aleatório do player. Assim a fila que aparece
 * é sempre a que vai tocar, e "anterior" volta ao que tocou de verdade.
 */
class Tocador(
    private val contexto: Context,
    private val biblioteca: Biblioteca,
    private val banco: Banco,
    private val preferencias: Preferencias,
    private val escopo: CoroutineScope,
) {
    val player: ExoPlayer = ExoPlayer.Builder(contexto)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            true,
        )
        // Fone desconectado pausa, e nunca passa sozinho para o alto-falante
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .setMaxSeekToPreviousPositionMs(3_000)
        .build()

    private val _estado = MutableStateFlow(
        Estado(
            aleatorio = preferencias.aleatorio.valor,
            repetir = Repetir.entries.find { it.name == preferencias.repetir.valor } ?: Repetir.NAO,
        ),
    )
    val estado: StateFlow<Estado> = _estado.asStateFlow()

    private val _avisos = MutableSharedFlow<Aviso>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val avisos: SharedFlow<Aviso> = _avisos.asSharedFlow()

    private var fila: List<NaFila> = emptyList()
    private var proximaChave = 0L
    private var etiquetas: Etiquetas? = null
    /** O da última faixa carregada, até as etiquetas da nova chegarem. */
    private var ganho = 1f
    private var sono: Sono? = null
    private var erros = 0
    private var ouvidoMs = 0L
    private var contada = false
    private var relogio: Job? = null
    private var gravacao: Job? = null

    init {
        player.repeatMode = _estado.value.repetir.noPlayer()
        player.addListener(Ouvinte())
        escopo.launch { preferencias.nivelarVolume.fluxo.drop(1).collect { ajustarVolume() } }
        escopo.launch { restaurar() }
    }

    fun posicaoMs(): Long = player.currentPosition

    // ---- comandos ----

    fun tocar(lista: List<Faixa>, indice: Int) {
        if (lista.isEmpty()) return
        val inicio = indice.coerceIn(lista.indices)
        if (_estado.value.aleatorio) {
            carregar(ordemAleatoria(lista.size, inicio, Random).map { nova(lista[it], it) }, 0)
        } else {
            carregar(lista.mapIndexed { i, f -> nova(f, i) }, inicio)
        }
        erros = 0
        tocarAgora()
    }

    fun tocarEmbaralhado(lista: List<Faixa>) {
        if (lista.isEmpty()) return
        definirAleatorio(true)
        tocar(lista, Random.nextInt(lista.size))
    }

    /** O botão Tocar de um álbum ou playlist: do começo, sem embaralhar. */
    fun tocarEmOrdem(lista: List<Faixa>) {
        definirAleatorio(false)
        tocar(lista, 0)
    }

    fun alternar() {
        if (Util.shouldShowPlayButton(player)) tocarAgora() else player.pause()
    }

    fun proxima() {
        if (player.hasNextMediaItem()) player.seekToNextMediaItem()
    }

    fun anterior() = player.seekToPrevious()

    fun irPara(ms: Long) = player.seekTo(ms.coerceAtLeast(0))

    fun tocarASeguir(faixas: List<Faixa>) = inserir(player.currentMediaItemIndex + 1, faixas) {
        // O mesmo lugar da atual: ao desligar o aleatório, continua logo depois dela
        fila.getOrNull(player.currentMediaItemIndex)?.original ?: 0
    }

    fun porNaFila(faixas: List<Faixa>) = inserir(fila.size, faixas) { (fila.maxOfOrNull { it.original } ?: -1) + 1 }

    fun tirarDaFila(chave: Long) {
        val i = fila.indexOfFirst { it.chave == chave }
        if (i < 0) return
        fila = fila.filterIndexed { k, _ -> k != i }
        player.removeMediaItem(i)
        filaMudou()
    }

    fun irParaFila(chave: Long) {
        val i = fila.indexOfFirst { it.chave == chave }
        if (i < 0) return
        player.seekToDefaultPosition(i)
        tocarAgora()
    }

    fun alternarAleatorio() {
        val ligado = !_estado.value.aleatorio
        definirAleatorio(ligado)
        if (fila.size > 1) {
            val i = player.currentMediaItemIndex
            reordenar(if (ligado) ordemAleatoria(fila.size, i, Random).map { fila[it] } else fila.sortedBy { it.original })
        }
        publicar()
    }

    fun alternarRepetir() {
        player.repeatMode = when (_estado.value.repetir) {
            Repetir.NAO -> Repetir.TUDO
            Repetir.TUDO -> Repetir.UMA
            Repetir.UMA -> Repetir.NAO
        }.noPlayer()
    }

    fun dormir(quando: Sono?) {
        sono = quando
        player.pauseAtEndOfMediaItems = quando == Sono.FimDaFaixa
        ajustarVolume()
        ligarRelogio()
        publicar()
    }

    // ---- fila ----

    private fun nova(f: Faixa, original: Int) = NaFila(proximaChave++, f, original)

    private fun carregar(nova: List<NaFila>, indice: Int, posicaoMs: Long = 0) {
        fila = nova
        player.setMediaItems(nova.map { it.item() }, indice, posicaoMs)
        player.prepare()
        filaMudou()
    }

    private fun inserir(em: Int, faixas: List<Faixa>, original: () -> Int) {
        if (faixas.isEmpty()) return
        if (fila.isEmpty()) return carregar(faixas.mapIndexed { i, f -> nova(f, i) }, 0)
        val lugar = original()
        val novas = faixas.map { nova(it, lugar) }
        val i = em.coerceIn(0, fila.size)
        fila = fila.subList(0, i) + novas + fila.subList(i, fila.size)
        player.addMediaItems(i, novas.map { it.item() })
        filaMudou()
    }

    /** Troca tudo em volta da faixa atual, que continua tocando sem pulo. */
    private fun reordenar(nova: List<NaFila>) {
        val i = player.currentMediaItemIndex
        val k = nova.indexOf(fila[i])
        fila = nova
        player.removeMediaItems(i + 1, player.mediaItemCount)
        player.removeMediaItems(0, i)
        player.addMediaItems(nova.drop(k + 1).map { it.item() })
        player.addMediaItems(0, nova.take(k).map { it.item() })
        filaMudou()
    }

    private fun definirAleatorio(ligado: Boolean) {
        preferencias.aleatorio.valor = ligado
        _estado.value = _estado.value.copy(aleatorio = ligado)
    }

    private fun NaFila.item() = MediaItem.Builder()
        .setMediaId("$chave")
        .setUri(faixa.uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(faixa.titulo)
                .setArtist(faixa.artista)
                .setAlbumTitle(faixa.album)
                .setArtworkUri(faixa.uri) // o ServicoMusica sabe tirar a capa daqui
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build(),
        )
        .build()

    // ---- guardar e retomar ----

    private fun filaMudou() {
        publicar()
        gravacao?.cancel()
        gravacao = escopo.launch {
            delay(500) // várias mudanças seguidas viram uma gravação
            val copia = fila.map { it.faixa.caminho to it.original }
            withContext(Dispatchers.IO) { banco.guardarFila(copia) }
            guardarPosicao()
        }
    }

    private fun guardarPosicao() {
        if (fila.isEmpty()) return
        preferencias.filaIndice = player.currentMediaItemIndex
        preferencias.filaPosicaoMs = player.currentPosition
    }

    private suspend fun restaurar() {
        biblioteca.faixas.filterNotNull().first()
        val porCaminho = biblioteca.faixas.value.orEmpty().associateBy { it.caminho }
        val guardada = withContext(Dispatchers.IO) { banco.fila() }
        // Já começou a tocar outra coisa
        if (fila.isNotEmpty()) return
        val indice = preferencias.filaIndice
        val existe = guardada.map { porCaminho[it.first] }
        val nova = guardada.zip(existe).mapNotNull { (g, f) -> f?.let { nova(it, g.second) } }
        if (nova.isEmpty()) return
        val sumiu = existe.getOrNull(indice) == null
        val i = existe.take(indice).count { it != null }.coerceAtMost(nova.size - 1)
        carregar(nova, i, if (sumiu) 0 else preferencias.filaPosicaoMs)
    }

    // ---- som ----

    private fun tocarAgora() {
        // Vindo de um botão do app, que está na frente; se não estiver, o som sai do mesmo jeito
        runCatching { contexto.startService(Intent(contexto, ServicoMusica::class.java)) }
        Util.handlePlayButtonAction(player)
    }

    private fun ajustarVolume() {
        etiquetas?.let { ganho = it.ganho ?: 1f }
        val ganho = if (preferencias.nivelarVolume.valor) ganho else 1f
        val doSono = (sono as? Sono.Ate)?.let { fatorDoSono(it.fimMs - SystemClock.elapsedRealtime()) } ?: 1f
        // O player não passa de 100%: faixas baixas ficam como são
        player.volume = ganho.coerceAtMost(1f) * doSono
    }

    /** Só anda enquanto toca. */
    private fun ligarRelogio() {
        relogio?.cancel()
        if (!player.isPlaying) return
        // A hora de dormir passou em pausa: quem manda tocar depois disso quer ouvir
        if ((sono as? Sono.Ate)?.let { it.fimMs <= SystemClock.elapsedRealtime() } == true) {
            sono = null
            ajustarVolume()
        }
        relogio = escopo.launch {
            var passos = 0
            var antes = SystemClock.elapsedRealtime()
            while (isActive) {
                val fim = (sono as? Sono.Ate)?.fimMs
                val falta = fim?.minus(antes)
                delay(
                    when {
                        falta == null -> PASSO_MS
                        falta < 31_000 -> 200
                        else -> minOf(PASSO_MS, falta - 30_000)
                    },
                )
                val agora = SystemClock.elapsedRealtime()
                ouvir(agora - antes)
                antes = agora
                if (fim != null) {
                    if (agora >= fim) {
                        player.pause()
                        dormir(null)
                        return@launch
                    }
                    ajustarVolume()
                }
                if (++passos % SALVAR_A_CADA == 0 && (falta == null || falta > 31_000)) guardarPosicao()
            }
        }
    }

    /** Conta como ouvida com metade da faixa ou 4 minutos, como no desktop. */
    private fun ouvir(ms: Long) {
        erros = 0
        ouvidoMs += ms
        val atual = _estado.value
        val faixa = atual.faixa ?: return
        if (contada || atual.duracaoMs <= 0 || ouvidoMs < minOf(atual.duracaoMs / 2, ESCUTA_MAXIMA_MS)) return
        contada = true
        escopo.launch { biblioteca.contar(faixa) }
    }

    private fun publicar() {
        val i = player.currentMediaItemIndex.coerceIn(0, maxOf(0, fila.size - 1))
        val faixa = fila.getOrNull(i)?.faixa
        val duracao = player.duration
        _estado.value = _estado.value.copy(
            faixa = faixa,
            tocando = !Util.shouldShowPlayButton(player),
            duracaoMs = if (duracao != C.TIME_UNSET) duracao else faixa?.duracaoMs ?: 0,
            repetir = Repetir.entries.first { it.noPlayer() == player.repeatMode },
            fila = fila,
            posicao = i,
            sono = sono,
            etiquetas = etiquetas,
        )
    }

    private inner class Ouvinte : Player.Listener {
        override fun onEvents(p: Player, eventos: Player.Events) = publicar()

        override fun onMediaItemTransition(item: MediaItem?, motivo: Int) {
            // Mexer na fila em volta não troca a faixa
            if (motivo == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && item?.mediaId == ultima) return
            ultima = item?.mediaId
            ouvidoMs = 0
            contada = false
            // Repetindo a mesma faixa, o player não avisa das etiquetas de novo
            etiquetas = etiquetasDe(player.currentTracks)
            ajustarVolume()
            guardarPosicao()
        }

        private var ultima: String? = null

        override fun onTracksChanged(faixas: Tracks) {
            etiquetas = etiquetasDe(faixas) ?: return
            ajustarVolume()
        }

        override fun onIsPlayingChanged(tocando: Boolean) {
            ligarRelogio()
            if (!tocando) guardarPosicao()
        }

        override fun onPlayWhenReadyChanged(tocar: Boolean, motivo: Int) {
            if (motivo == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) dormir(null)
        }

        override fun onPositionDiscontinuity(de: Player.PositionInfo, para: Player.PositionInfo, motivo: Int) {
            if (motivo == Player.DISCONTINUITY_REASON_SEEK) guardarPosicao()
        }

        override fun onRepeatModeChanged(modo: Int) {
            preferencias.repetir.valor = Repetir.entries.first { it.noPlayer() == modo }.name
        }

        override fun onPlayerError(erro: PlaybackException) {
            // Ao retomar em pausa, espera o usuário mandar tocar para reclamar
            if (!player.playWhenReady) return
            _avisos.tryEmit(Aviso.NaoTocou(_estado.value.faixa?.titulo.orEmpty()))
            if (++erros < ERROS_SEGUIDOS && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
            } else {
                if (erros >= ERROS_SEGUIDOS) _avisos.tryEmit(Aviso.Desistiu)
                erros = 0
                player.pause()
            }
        }
    }
}

private fun Repetir.noPlayer() = when (this) {
    Repetir.NAO -> Player.REPEAT_MODE_OFF
    Repetir.TUDO -> Player.REPEAT_MODE_ALL
    Repetir.UMA -> Player.REPEAT_MODE_ONE
}
