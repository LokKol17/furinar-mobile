package furinar.som

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo
import androidx.media3.extractor.DefaultExtractorsFactory
import furinar.Escutas
import furinar.Preferencias
import furinar.biblioteca.Banco
import furinar.biblioteca.Biblioteca
import furinar.biblioteca.FORA_DO_ALEATORIO
import furinar.biblioteca.Faixa
import furinar.biblioteca.TOCAR_MAIS
import furinar.nucleo.Batida
import furinar.nucleo.EQ_PLANO
import furinar.nucleo.ErroServidor
import furinar.nucleo.Perfil
import furinar.nucleo.fatorDoSono
import furinar.nucleo.lerEq
import furinar.nucleo.normalizarBusca
import furinar.nucleo.ordemAleatoria
import furinar.nucleo.parecidas
import furinar.servidor.Armazem
import furinar.servidor.FabricaDeFontes
import furinar.servidor.Rede
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ERROS_SEGUIDOS = 5
private const val PASSO_MS = 5_000L
private const val SALVAR_A_CADA_MS = 15_000L
private const val ESCUTA_MAXIMA_MS = 4 * 60_000L
/** Quanto antes da transição o outro player começa a carregar. */
private const val PREPARO_MS = 12_000L

/** Quantas parecidas entram quando a fila chega na última. */
private const val PARECIDAS = 10
private const val RECENTE_MS = 24 * 3_600_000L
/** Uma música que tocou agora espera mais no aleatório; depois deste tempo, nada. */
private const val ESPERA_MS = 7 * 24 * 3_600_000L

/** Uma posição guardada a menos disto do fim é a de uma música que terminou. */
private const val NO_FIM_MS = 1_500L

private val MUSICA: AudioAttributes =
    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()

/**
 * Dono do som. Um por processo, sempre na thread principal. A tela fala
 * direto com ele; o sistema (tela de bloqueio, fone) fala pelo [ServicoMusica].
 *
 * A fila inteira fica aqui, já na ordem em que toca: o aleatório muda a ordem
 * das faixas. O player só recebe a anterior, a atual e a próxima; uma fila de
 * milhares custa o mesmo que uma de três.
 */
class Tocador(
    private val contexto: Context,
    private val biblioteca: Biblioteca,
    private val banco: Banco,
    private val preferencias: Preferencias,
    private val armazem: Armazem,
    private val escopo: CoroutineScope,
    private val escutas: Escutas,
    private val rede: Rede,
) {
    /** O que o equalizador aplica, lido na thread do som. */
    @Volatile
    private var ganhosEq = EQ_PLANO
    /** A mesma nos dois players: um equalizador de outro app continua valendo na transição. */
    private val sessaoDeSom = Util.generateAudioSessionId(contexto)

    /** O grave do que cada player toca; antes do primeiro player, que já entra aqui. */
    private val batidas = HashMap<ExoPlayer, Batida>()
    private var medindoBatida = false

    private val _principal = MutableStateFlow(novoPlayer(comFoco = true))
    /** O player da faixa atual. Só troca numa transição entre músicas. */
    val principal: StateFlow<ExoPlayer> = _principal.asStateFlow()
    private val player get() = _principal.value
    /** O outro, criado na primeira transição. */
    private var reserva: ExoPlayer? = null
    private var saindo: Job? = null
    /** De 0 a 1 enquanto a faixa entra na transição. */
    private var entrada = 1f

    private val _estado = MutableStateFlow(
        Estado(
            aleatorio = preferencias.aleatorio.valor,
            repetir = Repetir.entries.find { it.name == preferencias.repetir.valor } ?: Repetir.NAO,
        ),
    )
    val estado: StateFlow<Estado> = _estado.asStateFlow()
    /** A música atual e as duas que vêm depois. */
    val aSeguir: Flow<List<Faixa>> = _estado.map { e -> e.fila.subList(minOf(e.posicao, e.fila.size), minOf(e.posicao + 3, e.fila.size)).map { it.faixa } }

    private val _avisos = MutableSharedFlow<Aviso>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val avisos: SharedFlow<Aviso> = _avisos.asSharedFlow()

    private val _pronta = CompletableDeferred<Unit>()
    /** Termina quando a fila da última vez já voltou. */
    val pronta: Deferred<Unit> get() = _pronta

    private var fila: List<NaFila> = emptyList()
    /** As que ficaram fora deste aleatório; voltam ao lugar quando ele é desligado. */
    private var deLado: List<NaFila> = emptyList()
    private var pos = 0
    private var proximaChave = 0L
    private var ultima: String? = null
    private var etiquetas: Etiquetas? = null
    /** O da última faixa carregada, até as etiquetas da nova chegarem. */
    private var ganho = 1f
    private var sono: Sono? = null
    private var erros = 0
    private var ouvidoMs = 0L
    private var inicioMs = 0L
    private var contada = false
    private var relogio: Job? = null
    private var gravacao: Job? = null
    private var segurando: Pair<String?, String?>? = null
    private var comVideo = false
    /** Quantas vezes o decodificador de vídeo caiu nesta faixa. */
    private var falhasDeImagem = 0
    private var avisouSessao = false
    private var completando: Job? = null

    init {
        escopo.launch { preferencias.continuarTocando.fluxo.drop(1).collect { if (it) completar() else semSugestoes() } }
        escopo.launch {
            combine(preferencias.eqLigado.fluxo, preferencias.eqGanhos.fluxo) { ligado, ganhos -> if (ligado) lerEq(ganhos) else EQ_PLANO }
                .collect { ganhosEq = it }
        }
        escopo.launch { preferencias.nivelarVolume.fluxo.drop(1).collect { ajustarVolume() } }
        escopo.launch { preferencias.transicao.fluxo.drop(1).collect { ligarRelogio() } }
        escopo.launch {
            restaurar()
            _pronta.complete(Unit)
        }
    }

    private fun novoPlayer(comFoco: Boolean): ExoPlayer {
        val fontes = DefaultMediaSourceFactory(
            FabricaDeFontes(contexto, armazem),
            // MP3 sem índice: avança pela taxa, em vez de não avançar
            DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true),
        ).setLoadErrorHandlingPolicy(Insistencia)
        val batida = Batida().also { it.ligada = medindoBatida }
        return ExoPlayer.Builder(contexto, ComEqualizador(contexto, batida) { ganhosEq }, fontes)
            .setAudioAttributes(MUSICA, comFoco)
            // Fone desconectado pausa, e nunca passa sozinho para o alto-falante
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setMaxSeekToPreviousPositionMs(3_000)
            .build()
            .also {
                batidas[it] = batida
                it.audioSessionId = sessaoDeSom
                it.addListener(Ouvinte(it))
                it.semVideo(true)
            }
    }

    fun posicaoMs(): Long = player.currentPosition

    /** Só enquanto alguém olha a água balançar. */
    fun medirBatida(sim: Boolean) {
        medindoBatida = sim
        batidas.values.forEach { it.ligada = sim }
    }

    /** O maior salto do grave desde a última pergunta, de 0 a 1. */
    fun batida(): Float = batidas[player]?.forca(SystemClock.elapsedRealtime()) ?: 0f

    // ---- comandos ----

    fun tocar(lista: List<Faixa>, indice: Int) {
        if (lista.isEmpty()) return
        val inicio = indice.coerceIn(lista.indices)
        if (_estado.value.aleatorio) {
            carregarSorteada(lista, inicio)
        } else {
            carregar(lista.mapIndexed { i, f -> nova(f, i) }, inicio)
        }
        erros = 0
        tocarAgora()
    }

    /** Começa pela [primeira], ou por qualquer uma. Com [ja] falso, só deixa pronta: outro manda tocar. */
    fun tocarEmbaralhado(lista: List<Faixa>, primeira: Faixa? = null, ja: Boolean = true) {
        if (lista.isEmpty()) return
        definirAleatorio(true)
        // Pela chave: os dados da faixa podem ter sido completados depois que a tela a escolheu
        val inicio = if (primeira == null) -1 else lista.indexOfFirst { it.chave == primeira.chave }
        carregarSorteada(lista, inicio)
        erros = 0
        if (ja) tocarAgora()
    }

    private fun carregarSorteada(lista: List<Faixa>, primeira: Int) {
        val todas = lista.mapIndexed { i, f -> nova(f, i) }
        val ordem = sortear(lista, primeira)
        carregar(ordem.map(todas::get), 0)
        deLado = todas.semAs(ordem)
    }

    private fun List<NaFila>.semAs(ordem: List<Int>): List<NaFila> =
        if (ordem.size == size) emptyList() else ordem.toHashSet().let { foram -> filterIndexed { i, _ -> i !in foram } }

    /**
     * O aleatório que espalha os artistas, deixa para depois o que tocou nos últimos dias e segue o
     * gosto do usuário. Uma lista só de músicas que ele tirou do aleatório toca assim mesmo.
     */
    private fun sortear(lista: List<Faixa>, primeira: Int): List<Int> {
        val escutas = biblioteca.escutas.value
        val gostos = biblioteca.gostos.value
        val agora = System.currentTimeMillis()
        val servem = lista.indices.filter { it == primeira || gostos[lista[it].chave] != FORA_DO_ALEATORIO }
            .let { s -> if (s.any { it != primeira }) s else lista.indices.toList() }
        return ordemAleatoria(
            servem.size, servem.indexOf(primeira), Random,
            artista = { lista[servem[it]].artista?.let(::normalizarBusca) },
            preferida = { gostos[lista[servem[it]].chave] == TOCAR_MAIS },
            recencia = { 1 - (agora - (escutas[lista[servem[it]].chave]?.ultima ?: 0)).toDouble() / ESPERA_MS },
        ).map(servem::get)
    }

    /** O usuário tirou a [faixa] do aleatório: se ela ainda ia tocar nele, não toca mais. */
    fun tirarDoAleatorio(faixa: Faixa) {
        if (!_estado.value.aleatorio) return
        val saem = fila.filterIndexed { i, n -> i > pos && n.faixa.chave == faixa.chave }
        if (saem.isEmpty()) return
        fila = fila - saem.toSet()
        deLado = deLado + saem.filterNot { it.sugerida }
        filaMudou()
    }

    /** As que dá para tocar agora: sem rede, só as que estão no celular. */
    fun tocaveis(lista: List<Faixa>): List<Faixa> {
        if (rede.ligada.value) return lista
        val guardadas = armazem.guardadas.value
        return lista.filter { it.noCelular || guardadas[it.remota?.id]?.completa == true }.ifEmpty { lista }
    }

    fun foto(): Foto? = if (fila.isEmpty()) null else Foto(fila, pos, player.currentPosition, _estado.value.aleatorio, player.playWhenReady)

    /** Desfaz uma troca de fila: a mesma música, no mesmo ponto, tocando ou parada como estava. */
    fun voltarA(foto: Foto) {
        if (!foto.tocando) player.pause()
        definirAleatorio(foto.aleatorio)
        carregar(foto.fila, foto.posicao, foto.posicaoMs, preparar = foto.tocando || foto.fila[foto.posicao].faixa.noCelular)
        erros = 0
        if (foto.tocando) tocarAgora()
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

    fun tocarASeguir(faixas: List<Faixa>) {
        // O mesmo lugar da atual: ao desligar o aleatório, continua logo depois dela
        inserir(pos + 1, faixas, fila.getOrNull(pos)?.original ?: 0)
    }

    fun porNaFila(faixas: List<Faixa>) {
        // O que o usuário escolhe vem antes do que o app sugeriu
        val sugeridas = fila.withIndex().indexOfFirst { (i, n) -> i > pos && n.sugerida }
        if (sugeridas >= 0) semSugestoes()
        inserir(fila.size, faixas, (fila.maxOfOrNull { it.original } ?: -1) + 1)
    }

    fun tirarDaFila(chave: Long) {
        val i = fila.indexOfFirst { it.chave == chave }
        // A que está tocando não sai da fila
        if (i < 0 || i == pos) return
        fila = fila.filterIndexed { k, _ -> k != i }
        if (i < pos) pos--
        filaMudou()
    }

    /** Muda de lugar na fila sem mexer no que está tocando. */
    fun mover(chave: Long, para: Int) {
        val de = fila.indexOfFirst { it.chave == chave }
        if (de < 0) return
        val destino = para.coerceIn(0, fila.size - 1)
        if (de == destino) return
        val atual = fila[pos].chave
        val nova = fila.toMutableList().apply { add(destino, removeAt(de)) }
        // Sem o aleatório, a ordem que o usuário fez é a que vale quando ele voltar
        fila = if (_estado.value.aleatorio) nova else nova.mapIndexed { i, n -> n.copy(original = i) }
        pos = fila.indexOfFirst { it.chave == atual }
        filaMudou()
    }

    /** O servidor foi desconectado: o que só estava lá sai da fila, e o som para se era de lá. */
    fun semServidor() {
        deLado = deLado.filter { it.faixa.noCelular }
        val fica = fila.filter { it.faixa.noCelular }
        if (fica.size == fila.size) return
        val atual = fila[pos]
        if (atual.faixa.noCelular) {
            fila = fica
            pos = fica.indexOf(atual)
            return filaMudou()
        }
        player.pause()
        if (fica.isNotEmpty()) return carregar(fica, fila.take(pos).count { it.faixa.noCelular }.coerceAtMost(fica.lastIndex))
        encerrarSaida()
        fila = emptyList()
        pos = 0
        player.stop()
        player.clearMediaItems()
        preferencias.esquecerFila()
        filaMudou()
    }

    fun irParaFila(chave: Long) {
        val i = fila.indexOfFirst { it.chave == chave }
        if (i < 0) return
        abrir(i, 0)
        player.prepare()
        tocarAgora()
    }

    fun alternarAleatorio() {
        val ligado = !_estado.value.aleatorio
        definirAleatorio(ligado)
        if (fila.size + deLado.size > 1) {
            val atual = fila[pos]
            if (ligado) {
                val antes = fila
                val ordem = sortear(antes.map { it.faixa }, pos)
                fila = ordem.map(antes::get)
                deLado = antes.semAs(ordem)
            } else {
                fila = (fila + deLado).sortedBy { it.original }
                deLado = emptyList()
            }
            pos = fila.indexOf(atual)
            filaMudou()
        }
    }

    fun alternarRepetir() {
        val novo = when (_estado.value.repetir) {
            Repetir.NAO -> Repetir.TUDO
            Repetir.TUDO -> Repetir.UMA
            Repetir.UMA -> Repetir.NAO
        }
        preferencias.repetir.valor = novo.name
        _estado.value = _estado.value.copy(repetir = novo)
        arrumar()
        ligarRelogio()
        // Repetir é da fila que o usuário montou
        if (novo == Repetir.NAO) completar() else semSugestoes()
    }

    /** Velocidade da música, sem mudar o tom. Volta ao normal quando o app reinicia. */
    fun andar(velocidade: Float) {
        player.setPlaybackSpeed(velocidade.coerceIn(.5f, 2f))
        batidas.values.forEach { it.velocidade = this.velocidade }
    }

    val velocidade get() = player.playbackParameters.speed

    fun dormir(quando: Sono?) {
        sono = quando
        player.pauseAtEndOfMediaItems = quando == Sono.FimDaFaixa
        ajustarVolume()
        ligarRelogio()
        publicar()
    }

    /** Sem ninguém vendo, o vídeo nem é decodificado: fica só o som. */
    fun mostrarVideo(sim: Boolean) {
        if (comVideo == sim) return
        comVideo = sim
        player.semVideo(!comImagem)
    }

    private val comImagem get() = comVideo && falhasDeImagem < 2

    private fun ExoPlayer.semVideo(sem: Boolean) {
        trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, sem).build()
    }

    // ---- continuar tocando ----

    /** Na última da fila, põe músicas parecidas depois dela. */
    private fun completar() {
        val atual = fila.getOrNull(pos) ?: return
        if (!preferencias.continuarTocando.valor || pos != fila.lastIndex || !player.playWhenReady || completando?.isActive == true) return
        if (_estado.value.repetir != Repetir.NAO || atual.faixa.video) return
        completando = escopo.launch {
            val novas = parecidasCom(fila.subList(0, pos + 1).takeLast(5).map { it.faixa })
            // A fila pode ter mudado enquanto isso
            if (novas.isEmpty() || fila.lastOrNull()?.chave != atual.chave || !preferencias.continuarTocando.valor || _estado.value.repetir != Repetir.NAO) return@launch
            val lugar = fila.maxOf { it.original } + 1
            fila = fila + novas.mapIndexed { i, f -> nova(f, lugar + i).copy(sugerida = true) }
            filaMudou()
        }
    }

    /** Tira da fila as sugestões que ainda não tocaram. */
    private fun semSugestoes() {
        val fica = fila.filterIndexed { i, n -> i <= pos || !n.sugerida }
        if (fica.size == fila.size) return
        fila = fica
        filaMudou()
    }

    private suspend fun parecidasCom(ultimas: List<Faixa>): List<Faixa> {
        val todas = biblioteca.faixas.value.orEmpty()
        val favoritas = biblioteca.favoritas.value
        val escutas = biblioteca.escutas.value
        val gostos = biblioteca.gostos.value
        val guardadas = armazem.guardadas.value
        // Pela internet, só se o usuário já estava ouvindo assim, ou se ela não é cobrada
        val daRede = rede.ligada.value && (!rede.medida || ultimas.last().let { !it.noCelular && guardadas[it.remota?.id]?.completa != true })
        val naFila = fila.mapTo(HashSet()) { it.faixa.chave }
        val agora = System.currentTimeMillis()
        return withContext(Dispatchers.Default) {
            fun perfil(f: Faixa) = Perfil(f.artista, f.generos, f.ano, f.chave in favoritas || gostos[f.chave] == TOCAR_MAIS, agora - (escutas[f.chave]?.ultima ?: 0) < RECENTE_MS)
            val servem = todas.filter { gostos[it.chave] != FORA_DO_ALEATORIO && (it.noCelular || daRede || guardadas[it.remota?.id]?.completa == true) }
            val fora = servem.indices.filterTo(HashSet()) { servem[it].chave in naFila }
            parecidas(servem.map(::perfil), ultimas.map(::perfil), fora, PARECIDAS, Random).map(servem::get)
        }
    }

    // ---- fila ----

    private fun nova(f: Faixa, original: Int) = NaFila(proximaChave++, f, original)

    /** A posição da vizinha, dando a volta quando a fila se repete. */
    private fun vizinha(passo: Int): Int? {
        val i = pos + passo
        return when {
            i in fila.indices -> i
            _estado.value.repetir == Repetir.TUDO && fila.size > 1 -> i.mod(fila.size)
            else -> null
        }
    }

    private fun carregar(nova: List<NaFila>, indice: Int, posicaoMs: Long = 0, preparar: Boolean = true) {
        fila = nova
        deLado = emptyList()
        abrir(indice, posicaoMs)
        if (preparar) player.prepare()
        filaMudou()
    }

    /** Põe a faixa [indice] no player, com as vizinhas. */
    private fun abrir(indice: Int, posicaoMs: Long) {
        encerrarSaida()
        pos = indice
        val antes = vizinha(-1)
        val itens = listOfNotNull(antes, pos, vizinha(1)).map { fila[it].item() }
        player.setMediaItems(itens, if (antes == null) 0 else 1, posicaoMs)
        repetirNoPlayer()
    }

    /** Deixa no player a anterior e a próxima certas, sem tocar na atual. */
    private fun arrumar() {
        if (fila.isEmpty()) return
        val p = player
        fun esta(i: Int, qual: Int?) = i in 0 until p.mediaItemCount && qual != null && p.getMediaItemAt(i).mediaId == "${fila[qual].chave}"
        val depois = vizinha(1)
        val i = p.currentMediaItemIndex
        if (esta(i + 1, depois)) {
            if (p.mediaItemCount > i + 2) p.removeMediaItems(i + 2, p.mediaItemCount)
        } else {
            if (p.mediaItemCount > i + 1) p.removeMediaItems(i + 1, p.mediaItemCount)
            depois?.let { p.addMediaItem(fila[it].item()) }
        }
        val antes = vizinha(-1)
        if (esta(i - 1, antes)) {
            if (i > 1) p.removeMediaItems(0, i - 1)
        } else {
            if (i > 0) p.removeMediaItems(0, i)
            antes?.let { p.addMediaItem(0, fila[it].item()) }
        }
        repetirNoPlayer()
        segurar()
    }

    private fun repetirNoPlayer() {
        val r = _estado.value.repetir
        // Uma fila de uma só que se repete é a mesma coisa que repetir a faixa
        val uma = r == Repetir.UMA || (r == Repetir.TUDO && fila.size == 1)
        player.repeatMode = if (uma) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    /** O armazém baixa a atual até o fim e adianta a próxima. */
    private fun segurar() {
        if (!player.playWhenReady) return
        fun id(i: Int?) = fila.getOrNull(i ?: -1)?.faixa?.takeIf { !it.noCelular }?.remota?.id
        val agora = id(pos) to id(vizinha(1))
        if (agora == segurando) return
        segurando = agora
        armazem.adiantar(agora.first, agora.second)
    }

    private fun inserir(em: Int, faixas: List<Faixa>, original: Int) {
        if (faixas.isEmpty()) return
        if (fila.isEmpty()) return carregar(faixas.mapIndexed { i, f -> nova(f, i) }, 0)
        val novas = faixas.map { nova(it, original) }
        val i = em.coerceIn(0, fila.size)
        fila = fila.subList(0, i) + novas + fila.subList(i, fila.size)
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
                .setMediaType(if (faixa.video) MediaMetadata.MEDIA_TYPE_VIDEO else MediaMetadata.MEDIA_TYPE_MUSIC)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build(),
        )
        .build()

    // ---- guardar e retomar ----

    private fun filaMudou() {
        arrumar()
        publicar()
        completar()
        gravacao?.cancel()
        gravacao = escopo.launch {
            delay(500) // várias mudanças seguidas viram uma gravação
            val copia = fila.map { it.faixa.chave to it.original }
            withContext(Dispatchers.IO) { banco.guardarFila(copia) }
            guardarPosicao()
        }
    }

    private fun guardarPosicao() {
        if (fila.isEmpty()) return
        preferencias.filaIndice = pos
        preferencias.filaPosicaoMs = player.currentPosition
    }

    private suspend fun restaurar() {
        val porChave = biblioteca.prontas()
        val guardada = withContext(Dispatchers.IO) { banco.fila() }
        // Já começou a tocar outra coisa
        if (fila.isNotEmpty()) return
        val indice = preferencias.filaIndice
        val existe = guardada.map { porChave[it.first] }
        val nova = guardada.zip(existe).mapNotNull { (g, f) -> f?.let { nova(it, g.second) } }
        if (nova.isEmpty()) return preferencias.esquecerFila()
        val sumiu = existe.getOrNull(indice) == null
        val i = existe.take(indice).count { it != null }.coerceAtMost(nova.size - 1)
        // Uma do servidor só começa a baixar quando o usuário mandar tocar
        // Parou no fim da última: recomeça, em vez de acabar assim que o usuário mandar tocar
        val guardadaEm = preferencias.filaPosicaoMs
        val acabou = nova[i].faixa.duracaoMs.let { it > 0 && guardadaEm > it - NO_FIM_MS }
        carregar(nova, i, if (sumiu || acabou) 0 else guardadaEm, preparar = nova[i].faixa.noCelular)
    }

    // ---- som ----

    private fun tocarAgora() {
        // Vindo de um botão do app, que está na frente; se não estiver, o som sai do mesmo jeito
        runCatching { contexto.startService(Intent(contexto, ServicoMusica::class.java)) }
        if (!avisouSessao) {
            avisouSessao = true
            contexto.sendBroadcast(
                Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                    .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, contexto.packageName)
                    .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessaoDeSom)
                    .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
            )
        }
        Util.handlePlayButtonAction(player)
        segurar()
    }

    private fun ajustarVolume() {
        etiquetas?.let { ganho = it.ganho ?: fila.getOrNull(pos)?.faixa?.remota?.ganho ?: 1f }
        val ganho = if (preferencias.nivelarVolume.valor) ganho else 1f
        val doSono = (sono as? Sono.Ate)?.let { fatorDoSono(it.fimMs - SystemClock.elapsedRealtime()) } ?: 1f
        // O player não passa de 100%: faixas baixas ficam como são
        player.volume = ganho.coerceAtMost(1f) * doSono * entrada
    }

    /** Só anda enquanto toca: conta o que foi ouvido, guarda a posição, dorme e faz a transição. */
    private fun ligarRelogio() {
        relogio?.cancel()
        if (!player.isPlaying) return
        // A hora de dormir passou em pausa: quem manda tocar depois disso quer ouvir
        if ((sono as? Sono.Ate)?.let { it.fimMs <= SystemClock.elapsedRealtime() } == true) {
            sono = null
            ajustarVolume()
        }
        relogio = escopo.launch {
            var guardada = SystemClock.elapsedRealtime()
            var antes = guardada
            while (isActive) {
                val fim = (sono as? Sono.Ate)?.fimMs
                val paraDormir = fim?.minus(antes)?.let { if (it < 31_000) 200 else it - 30_000 }
                delay(minOf(PASSO_MS, paraDormir ?: PASSO_MS, ateTransicao() ?: PASSO_MS))
                val agora = SystemClock.elapsedRealtime()
                ouvir(((agora - antes) * velocidade).toLong())
                antes = agora
                if (fim != null) {
                    if (agora >= fim) {
                        player.pause()
                        dormir(null)
                        return@launch
                    }
                    ajustarVolume()
                }
                if (agora - guardada >= SALVAR_A_CADA_MS) {
                    guardada = agora
                    guardarPosicao()
                }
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
        escutas.ouviu(faixa, inicioMs)
    }

    // ---- transição ----

    /** Quanto dura a próxima transição, ou `null` se esta faixa termina sem uma. */
    private fun duracaoDaTransicao(): Long? {
        val t = preferencias.transicao.valor * 1000L
        val seguinte = fila.getOrNull(vizinha(1) ?: -1)?.faixa ?: return null
        val atual = fila[pos].faixa
        val serve = t > 0 && entrada == 1f && player.repeatMode == Player.REPEAT_MODE_OFF && sono != Sono.FimDaFaixa &&
            !atual.video && !seguinte.video && player.duration != C.TIME_UNSET && player.duration > 3 * t
        // Faixas seguidas do mesmo álbum já foram feitas para emendar
        val emenda = atual.album != null && atual.albumChave == seguinte.albumChave && seguinte.numero == atual.numero + 1
        return t.takeIf { serve && !emenda }
    }

    /** Prepara ou começa a transição, se for hora; devolve quanto falta para o próximo passo dela. */
    private fun ateTransicao(): Long? {
        val t = duracaoDaTransicao() ?: return null
        val seguinte = vizinha(1)!!
        val falta = ((player.duration - player.currentPosition) / velocidade).toLong()
        if (falta > t + PREPARO_MS) return falta - t - PREPARO_MS
        val outro = reserva ?: novoPlayer(comFoco = false).also { reserva = it }
        if (outro.currentMediaItem?.mediaId != "${fila[seguinte].chave}") {
            outro.playWhenReady = false
            outro.setMediaItem(fila[seguinte].item())
            outro.prepare()
        }
        if (falta > t) return falta - t
        // Se não carregou a tempo, a troca é a normal
        if (outro.playbackState == Player.STATE_READY) cruzar(outro, seguinte, falta)
        return 200
    }

    private fun cruzar(novo: ExoPlayer, indice: Int, duracao: Long) {
        val velho = player
        val volume = velho.volume
        if (velho.mediaItemCount > velho.currentMediaItemIndex + 1) velho.removeMediaItems(velho.currentMediaItemIndex + 1, velho.mediaItemCount)
        // O foco de áudio é de um só: sem isto, um pausaria o outro
        velho.setAudioAttributes(MUSICA, false)
        pos = indice
        entrada = 0f
        reserva = velho
        _principal.value = novo
        novo.setAudioAttributes(MUSICA, true)
        novo.pauseAtEndOfMediaItems = false
        novo.playbackParameters = velho.playbackParameters
        novo.semVideo(!comImagem)
        mudouDeFaixa()
        novo.play()
        arrumar()
        publicar()
        completar()
        saindo = escopo.launch {
            try {
                val inicio = SystemClock.elapsedRealtime()
                while (velho.isPlaying) {
                    val x = ((SystemClock.elapsedRealtime() - inicio).toFloat() / duracao).coerceIn(0f, 1f)
                    entrada = sin(x * PI / 2).toFloat()
                    ajustarVolume()
                    velho.volume = volume * cos(x * PI / 2).toFloat()
                    if (x == 1f) break
                    delay(40)
                }
            } finally {
                velho.stop()
                velho.clearMediaItems()
                entrada = 1f
                ajustarVolume()
            }
        }
        ligarRelogio()
    }

    private fun encerrarSaida() {
        saindo?.cancel()
        saindo = null
        reserva?.takeIf { it.mediaItemCount > 0 }?.run {
            stop()
            clearMediaItems()
        }
    }

    // ---- eventos ----

    private fun mudouDeFaixa() {
        ultima = fila.getOrNull(pos)?.let { "${it.chave}" }
        Insistencia.noMeio = player.isPlaying
        if (falhasDeImagem > 0) {
            falhasDeImagem = 0
            player.semVideo(!comImagem)
        }
        ouvidoMs = 0
        contada = false
        inicioMs = 0
        // Repetindo a mesma faixa, o player não avisa das etiquetas de novo
        etiquetas = etiquetasDe(player.currentTracks)
        ajustarVolume()
        guardarPosicao()
        if (player.isPlaying) comecou()
    }

    private fun comecou() {
        if (inicioMs != 0L) return
        inicioMs = System.currentTimeMillis()
        fila.getOrNull(pos)?.let { escutas.comecou(it.faixa) }
    }

    private fun publicar() {
        val faixa = fila.getOrNull(pos)?.faixa
        val duracao = player.duration
        _estado.value = _estado.value.copy(
            faixa = faixa,
            tocando = !Util.shouldShowPlayButton(player),
            carregando = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING,
            duracaoMs = if (duracao != C.TIME_UNSET) duracao else faixa?.duracaoMs ?: 0,
            fila = fila,
            posicao = pos,
            sono = sono,
            velocidade = velocidade,
            etiquetas = etiquetas,
            proporcao = if (faixa?.video == true) player.videoSize.proporcao else 0f,
            semImagem = falhasDeImagem > 1 || player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.let { v -> v.isNotEmpty() && v.none { it.isSupported } },
        )
    }

    private val VideoSize.proporcao get() = if (height == 0) 0f else width * pixelWidthHeightRatio / height

    /** Só vale o que vem do player principal: o outro está saindo ou esperando a vez. */
    private inner class Ouvinte(private val dono: ExoPlayer) : Player.Listener {
        private val fora get() = dono !== player

        override fun onEvents(p: Player, eventos: Player.Events) {
            if (!fora) publicar()
        }

        override fun onMediaItemTransition(item: MediaItem?, motivo: Int) {
            if (fora) return
            // Mexer na fila em volta não troca a faixa
            if (motivo == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && item?.mediaId == ultima) return
            val i = fila.indexOfFirst { "${it.chave}" == item?.mediaId }
            if (i >= 0) pos = i
            if (motivo == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) encerrarSaida()
            mudouDeFaixa()
            arrumar()
            ligarRelogio()
            completar()
        }

        override fun onTracksChanged(faixas: Tracks) {
            if (fora) return
            etiquetas = etiquetasDe(faixas) ?: return
            ajustarVolume()
        }

        override fun onIsPlayingChanged(tocando: Boolean) {
            batidas[dono]?.tocando(tocando, SystemClock.elapsedRealtime())
            if (fora) return
            ligarRelogio()
            if (tocando) Insistencia.noMeio = true
            if (tocando) comecou() else guardarPosicao()
        }

        override fun onPlayWhenReadyChanged(tocar: Boolean, motivo: Int) {
            if (fora) return
            if (motivo == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) dormir(null)
            // Pausa no meio da transição cala as duas
            if (!tocar) encerrarSaida() else {
                segurar()
                completar()
            }
        }

        override fun onPositionDiscontinuity(de: Player.PositionInfo, para: Player.PositionInfo, motivo: Int) {
            if (fora || motivo != Player.DISCONTINUITY_REASON_SEEK) return
            guardarPosicao()
            ligarRelogio()
        }

        override fun onPlayerError(erro: PlaybackException) {
            // Ao retomar em pausa, espera o usuário mandar tocar para reclamar
            if (fora || !player.playWhenReady) return
            if (erro is ExoPlaybackException && MimeTypes.isVideo(erro.rendererFormat?.sampleMimeType)) {
                // Só a imagem caiu: retoma dali e, se cair de novo, segue só com o som
                falhasDeImagem++
                if (falhasDeImagem == 2) player.semVideo(true)
                if (falhasDeImagem <= 2) return player.prepare()
            }
            segurando = null
            val doServidor = generateSequence<Throwable>(erro) { it.cause }.firstNotNullOfOrNull { it as? ErroServidor }
            if (doServidor != null && !doServidor.soDestaFaixa) {
                // Pular não adianta: a próxima falharia igual
                _avisos.tryEmit(if (doServidor.tipo == ErroServidor.Tipo.LOGIN) Aviso.SemLogin else Aviso.SemRede)
                player.pause()
                return
            }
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

/** A faixa sumiu, ou o servidor não a entrega; as outras podem tocar. */
private val ErroServidor.soDestaFaixa get() = tipo == ErroServidor.Tipo.NAO_ENCONTRADO || tipo == ErroServidor.Tipo.RECUSA

/**
 * Uma queda curta da rede não para a música: tenta por uns 30 s. Se ela nem
 * começou, desiste em uns 6 s, porque há alguém esperando. O que não tem jeito falha logo.
 */
private object Insistencia : DefaultLoadErrorHandlingPolicy() {
    @Volatile
    var noMeio = false

    override fun getMinimumLoadableRetryCount(tipo: Int) = 8

    override fun getRetryDelayMsFor(info: LoadErrorInfo): Long {
        val doServidor = generateSequence<Throwable>(info.exception) { it.cause }.firstNotNullOfOrNull { it as? ErroServidor }
        return when {
            doServidor == null -> if (info.errorCount > 3) C.TIME_UNSET else super.getRetryDelayMsFor(info)
            doServidor.passageiro -> if (!noMeio && info.errorCount > 3) C.TIME_UNSET else minOf(info.errorCount * 1_000L, 5_000L)
            else -> C.TIME_UNSET
        }
    }
}
