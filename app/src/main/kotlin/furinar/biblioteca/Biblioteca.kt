package furinar.biblioteca

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import furinar.Preferencias
import furinar.nucleo.Citada
import furinar.nucleo.Copia
import furinar.nucleo.FaixaRemota
import furinar.nucleo.Ficha
import furinar.nucleo.PlaylistCopiada
import furinar.nucleo.PlaylistRemota
import furinar.nucleo.Tocada
import furinar.nucleo.acharCitadas
import furinar.nucleo.acharDoM3u
import furinar.nucleo.casar
import furinar.nucleo.escreverCopia
import furinar.nucleo.lerCopia
import furinar.nucleo.lerM3u
import furinar.nucleo.naOrdem
import furinar.nucleo.normalizarBusca
import furinar.servidor.Servidor
import furinar.servidor.uriDoServidor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val INTERVALO_VIDEOS_MS = 60_000L

/** As músicas do celular e do servidor numa lista só, e o que o usuário fez com elas. */
class Biblioteca(
    private val contexto: Context,
    private val banco: Banco,
    private val servidor: Servidor,
    private val preferencias: Preferencias,
    private val escopo: CoroutineScope,
) {
    private val doCelular = MutableStateFlow<List<Faixa>?>(null)

    /** `null` enquanto a primeira leitura não terminou. */
    val faixas: StateFlow<List<Faixa>?> = combine(doCelular, servidor.faixas) { celular, remotas ->
        if (celular == null || remotas == null) null else juntar(celular, remotas)
    }.preparar(null)

    private val _videos = MutableStateFlow<List<Faixa>?>(null)
    /** Os vídeos das pastas escolhidas, por título; `null` até a primeira leitura. */
    val videos: StateFlow<List<Faixa>?> = _videos.asStateFlow()

    val porChave: StateFlow<Map<String, Faixa>> = combine(faixas, _videos) { f, v -> indexar(f.orEmpty(), v.orEmpty()) }.preparar(emptyMap())
    val albuns: StateFlow<List<Album>> = derivar(emptyList(), SharingStarted.Lazily, ::agruparAlbuns)
    val generos: StateFlow<List<Genero>> = derivar(emptyList(), SharingStarted.Lazily, ::agruparGeneros)
    val decadas: StateFlow<Map<Int, List<Faixa>>> = derivar(emptyMap(), SharingStarted.Lazily, ::agruparDecadas)
    val artistas: StateFlow<List<Artista>> = derivar(emptyList(), SharingStarted.Lazily, ::agruparArtistas)

    private val _favoritas = MutableStateFlow<Map<String, Long>>(emptyMap())
    /** Chaves, da favorita mais nova para a mais antiga. */
    val favoritas: StateFlow<Set<String>> = combine(_favoritas, servidor.estrelas, porChave) { minhas, dele, todas ->
        juntarFavoritas(minhas, dele, todas)
    }.preparar(emptySet())

    private fun juntarFavoritas(minhas: Map<String, Long>, dele: Map<String, Long>, todas: Map<String, Faixa>): Set<String> =
        (minhas.entries.map { it.key to it.value } + dele.entries.map { chaveDoServidor(it.key) to it.value })
            .sortedByDescending { it.second }.mapTo(LinkedHashSet()) { (c, _) -> todas[c]?.chave ?: c }

    private val _escutas = MutableStateFlow<Map<String, Escuta>>(emptyMap())
    val escutas: StateFlow<Map<String, Escuta>> = combine(_escutas, porChave) { l, todas ->
        HashMap<String, Escuta>().apply {
            l.forEach { (c, e) ->
                val chave = todas[c]?.chave ?: c
                val outra = get(chave)
                put(chave, if (outra == null) e else Escuta(outra.vezes + e.vezes, maxOf(outra.ultima, e.ultima)))
            }
        }
    }.preparar(emptyMap())

    private val _gostos = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** As que o usuário quer ouvir mais ([TOCAR_MAIS]) ou não quer no aleatório ([FORA_DO_ALEATORIO]). */
    val gostos: StateFlow<Map<String, Int>> = combine(_gostos, porChave) { g, todas -> g.mapKeys { (c, _) -> todas[c]?.chave ?: c } }.preparar(emptyMap())

    private val minhasPlaylists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = combine(minhasPlaylists, servidor.playlists, ::juntarPlaylists).preparar(emptyList())

    private fun juntarPlaylists(minhas: List<Playlist>, dele: List<PlaylistRemota>): List<Playlist> =
        (minhas + dele.map { p -> Playlist(chaveDoServidor(p.id), p.nome, p.faixas.map(::chaveDoServidor), p.soLeitura) })
            .sortedBy { normalizarBusca(it.nome) }

    /** O que está no banco já foi lido. */
    private val lido = CompletableDeferred<Unit>()
    private val mudancas = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val umaPorVez = Mutex()
    private var observando = false
    private val umaPorVezVideos = Mutex()
    private var videosLidos = 0L

    init {
        escopo.launch(Dispatchers.IO) {
            _favoritas.value = banco.favoritas()
            _escutas.value = banco.escutas()
            _gostos.value = banco.gostos()
            minhasPlaylists.value = banco.playlists()
            lido.complete(Unit)
        }
        escopo.launch(Dispatchers.IO) { _videos.compareAndSet(null, banco.videos().porTitulo()) }
        escopo.launch { preferencias.pastasDeVideo.fluxo.drop(1).collect { atualizarVideos() } }
        // Copiar um álbum avisa a cada arquivo: espera sossegar
        @OptIn(FlowPreview::class)
        escopo.launch { mudancas.debounce(2_000).collect { atualizar() } }
        escopo.launch { preferencias.pastasExcluidas.fluxo.drop(1).collect { atualizar() } }
    }

    private fun <T> Flow<T>.preparar(vazio: T, quando: SharingStarted = SharingStarted.Eagerly): StateFlow<T> =
        flowOn(Dispatchers.Default).stateIn(escopo, quando, vazio)

    private fun <T> derivar(vazio: T, quando: SharingStarted = SharingStarted.Eagerly, conta: (List<Faixa>) -> T): StateFlow<T> =
        faixas.map { conta(it.orEmpty()) }.preparar(vazio, quando)

    /** Uma faixa que está nos dois lugares responde pelas duas chaves. */
    private fun indexar(musicas: List<Faixa>, videos: List<Faixa>) = HashMap<String, Faixa>((musicas.size + videos.size) * 2).apply {
        musicas.forEach { f ->
            put(f.chave, f)
            if (f.noCelular && f.remota != null) put(chaveDoServidor(f.remota.id), f)
        }
        videos.forEach { put(it.chave, it) }
    }

    /** Sem a permissão das músicas do celular, ficam só as do servidor. */
    fun semCelular() {
        if (doCelular.value == null) doCelular.value = emptyList()
    }

    /** Lê o índice do Android. Só chamar com a permissão dada. */
    suspend fun atualizar() = umaPorVez.withLock {
        if (!observando) {
            observando = true
            contexto.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(proprio: Boolean) {
                        mudancas.tryEmit(Unit)
                    }
                },
            )
        }
        val lidas = withContext(Dispatchers.IO) {
            // Permissão retirada com o app aberto: fica como estava
            runCatching { lerMusicas(contexto, preferencias.pastasExcluidas.valor) }.getOrNull()
        }
        if (lidas != null) {
            doCelular.value = lidas
            completarAnos(lidas)
        } else {
            semCelular()
        }
    }

    /** Percorre as pastas de vídeo. Sem [forcar], só se já faz um tempo. */
    suspend fun atualizarVideos(forcar: Boolean = true) = umaPorVezVideos.withLock {
        val agora = SystemClock.elapsedRealtime()
        if (!forcar && videosLidos != 0L && agora - videosLidos < INTERVALO_VIDEOS_MS) return@withLock
        videosLidos = agora
        val pastas = preferencias.pastasDeVideo.valor
        withContext(Dispatchers.IO) {
            val guardados = banco.videos().associateBy { it.chave }
            val lista = listarVideos(contexto, pastas).associateByTo(LinkedHashMap()) { it.chave }
            lista.replaceAll { chave, v -> guardados[chave]?.takeIf { it.modificada == v.modificada }?.copy(uri = v.uri) ?: v }
            _videos.value = lista.values.toList().porTitulo()
            // Abrir um a um demora: a lista vai se completando
            lista.values.filter { it.duracaoMs == POR_LER }.chunked(12).forEach { leva ->
                leva.forEach { lista[it.chave] = lerVideo(contexto, it) }
                _videos.value = lista.values.toList().porTitulo()
            }
            if (lista != guardados) banco.guardarVideos(lista.values.toList())
        }
    }

    /**
     * O índice do Android não traz o ano de FLAC, Ogg e Opus. Lê de uma faixa
     * por álbum, uma vez só, e guarda.
     */
    private suspend fun completarAnos(lidas: List<Faixa>) {
        val completas = withContext(Dispatchers.IO) {
            val semAno = lidas.filter { it.ano == 0 && it.album != null }.groupBy { it.albumChave }
            if (semAno.isEmpty()) return@withContext null
            val guardados = banco.anos()
            val novos = HashMap<String, Int>()
            val porAlbum = semAno.mapValues { (_, faixas) ->
                val primeira = faixas.minBy { it.chave }
                guardados[primeira.chave] ?: lerAno(contexto, primeira).also { novos[primeira.chave] = it }
            }
            if (novos.isNotEmpty()) banco.guardarAnos(novos)
            lidas.map { f -> porAlbum[f.albumChave]?.takeIf { it > 0 && f.ano == 0 }?.let { f.copy(ano = it) } ?: f }
        }
        if (completas != null) doCelular.value = completas
    }

    /** A do celular ganha da mesma no servidor, e o álbum dela fica junto com o de lá. */
    private fun juntar(celular: List<Faixa>, remotas: List<FaixaRemota>): List<Faixa> {
        if (remotas.isEmpty()) return celular
        val pares = casar(
            celular.map { Ficha(it.titulo, it.artista, it.album, it.duracaoMs) },
            remotas.map { Ficha(it.titulo, it.artista, it.album, it.duracaoS * 1000L) },
        )
        val casadas = HashSet<Int>()
        val albumDeLa = HashMap<String, String>()
        pares.forEachIndexed { i, r ->
            if (r < 0) return@forEachIndexed
            casadas += r
            if (celular[i].album != null) albumDeLa.putIfAbsent(celular[i].albumChave, remotas[r].albumChave)
        }
        val minhas = celular.mapIndexed { i, f ->
            val dela = remotas.getOrNull(pares[i])
            f.copy(
                albumChave = albumDeLa[f.albumChave] ?: f.albumChave, remota = dela?.dados(),
                ano = if (f.ano > 0) f.ano else dela?.ano ?: 0, generos = f.generos.ifEmpty { dela?.generos.orEmpty() },
            )
        }
        val dele = remotas.filterIndexed { i, _ -> i !in casadas }.map { r ->
            Faixa(
                chave = chaveDoServidor(r.id), uri = uriDoServidor(r.id, r.capa), titulo = r.titulo, artista = r.artista,
                album = r.album, albumChave = r.albumChave, numero = r.numero, ano = r.ano, duracaoMs = r.duracaoS * 1000L,
                adicionada = r.adicionada, modificada = 0, remota = r.dados(), generos = r.generos,
            )
        }
        return (minhas + dele).map { normalizarBusca(it.titulo) to it }
            .sortedWith(compareBy({ it.first }, { it.second.chave })).map { it.second }
    }

    private val FaixaRemota.albumChave get() = "srv:${albumId ?: "$artista/$album"}"
    private fun FaixaRemota.dados() = Remota(id, tamanho, capa, ganho)

    fun favoritar(faixa: Faixa, sim: Boolean) {
        faixa.remota?.let { servidor.favoritar(it.id, sim) }
        // Tirar tira das duas; a que só está no servidor é guardada só lá
        if (!faixa.noCelular) return
        _favoritas.update { if (sim) it + (faixa.chave to System.currentTimeMillis()) else it - faixa.chave }
        escopo.launch(Dispatchers.IO) { banco.favoritar(faixa.chave, sim) }
    }

    fun contar(faixa: Faixa) {
        if (faixa.deFora) return
        val agora = System.currentTimeMillis()
        _escutas.update { it + (faixa.chave to Escuta((it[faixa.chave]?.vezes ?: 0) + 1, agora)) }
        escopo.launch(Dispatchers.IO) { banco.contar(Tocada(agora, faixa.chave, faixa.titulo, faixa.artista, faixa.duracaoMs)) }
    }

    /** [gosto]: [TOCAR_MAIS], [FORA_DO_ALEATORIO] ou 0. */
    fun definirGosto(faixa: Faixa, gosto: Int) {
        // Guardada antes pela chave do servidor: a de agora toma o lugar dela
        val velha = faixa.remota?.let { chaveDoServidor(it.id) }?.takeIf { it != faixa.chave }
        _gostos.update { g -> (if (velha == null) g else g - velha).let { if (gosto == 0) it - faixa.chave else it + (faixa.chave to gosto) } }
        escopo.launch(Dispatchers.IO) {
            if (velha != null) banco.definirGosto(velha, 0)
            banco.definirGosto(faixa.chave, gosto)
        }
    }

    /** Cada escuta guardada neste celular, da mais velha para a mais nova. */
    suspend fun tocadas(): List<Tocada> = withContext(Dispatchers.IO) { banco.historico() }

    suspend fun apagarHistorico() = withContext(Dispatchers.IO) { banco.apagarHistorico() }

    // ---- playlists ----

    /** Com [noServidor], pode lançar `ErroServidor`: criar precisa de rede. */
    suspend fun criarPlaylist(nome: String, faixas: List<Faixa> = emptyList(), noServidor: Boolean = false) {
        if (noServidor) return servidor.criarPlaylist(nome, faixas.mapNotNull { it.remota?.id })
        mudarMinhas {
            val id = banco.criarPlaylist(nome)
            if (faixas.isNotEmpty()) banco.definirFaixas(id, faixas.map(Faixa::chave))
        }
    }

    /**
     * Cria uma playlist com as músicas de um arquivo `.m3u8` que estão na biblioteca.
     * Devolve quantas achou e quantas havia; sem nenhuma, não cria. `null` se o arquivo não abre.
     */
    suspend fun importarPlaylist(arquivo: Uri, semNome: String): Pair<Int, Int>? {
        val todas = faixas.filterNotNull().first()
        val (nome, texto) = withContext(Dispatchers.IO) { lerArquivoDePlaylist(contexto, arquivo) } ?: return null
        val (achadas, total) = withContext(Dispatchers.Default) {
            val entradas = lerM3u(texto)
            val onde = acharDoM3u(
                entradas, todas.map { f -> f.chave.takeIf { f.noCelular } }, todas.map { Ficha(it.titulo, it.artista, it.album, it.duracaoMs) },
            )
            onde.filter { it >= 0 }.distinct().map(todas::get) to entradas.size
        }
        if (achadas.isNotEmpty()) criarPlaylist(nome ?: semNome, achadas)
        return achadas.size to total
    }

    suspend fun renomearPlaylist(p: Playlist, nome: String) =
        if (p.doServidor) servidor.renomearPlaylist(p.idLa, nome) else mudarMinhas { banco.renomearPlaylist(p.numero, nome) }

    suspend fun apagarPlaylist(p: Playlist) =
        if (p.doServidor) servidor.apagarPlaylist(p.idLa) else mudarMinhas { banco.apagarPlaylist(p.numero) }

    suspend fun adicionar(p: Playlist, faixas: List<Faixa>): Adicao {
        val servem = if (p.doServidor) faixas.filter { it.remota != null } else faixas
        if (servem.isEmpty()) return Adicao.SO_NO_CELULAR
        val novas = servem.filterNot { f -> f.chave in p.chaves || (f.remota != null && chaveDoServidor(f.remota.id) in p.chaves) }
        if (novas.isEmpty()) return Adicao.JA_ESTAVA
        if (p.doServidor) servidor.porNaPlaylist(p.idLa, novas.map { it.remota!!.id })
        else mudarMinhas { banco.definirFaixas(p.numero, p.chaves + novas.map(Faixa::chave)) }
        return Adicao.FEITA
    }

    suspend fun tirar(p: Playlist, faixa: Faixa) {
        val naLista = p.chaves.find { it == faixa.chave || (faixa.remota != null && it == chaveDoServidor(faixa.remota.id)) } ?: return
        if (p.doServidor) servidor.tirarDaPlaylist(p.idLa, naLista.substringAfter(':'))
        else mudarMinhas { banco.definirFaixas(p.numero, p.chaves - naLista) }
    }

    /** [ordem] são as chaves da playlist, na ordem nova. */
    suspend fun ordenar(id: String, ordem: List<String>) {
        val p = playlists.value.find { it.id == id } ?: return
        if (p.doServidor) servidor.ordenarPlaylist(p.idLa, ordem.map { it.substringAfter(':') })
        else mudarMinhas { banco.definirFaixas(p.numero, naOrdem(p.chaves, ordem)) }
    }

    private val Playlist.idLa get() = id.substringAfter(':')
    private val Playlist.numero get() = id.substringAfter(':').toLong()

    private suspend fun mudarMinhas(bloco: () -> Unit) {
        minhasPlaylists.value = withContext(Dispatchers.IO) {
            bloco()
            banco.playlists()
        }
    }

    // ---- cópia de segurança ----

    private fun Faixa.citada() = Citada(chave, Ficha(titulo, artista, album, duracaoMs))

    /** O texto da cópia. As favoritas do servidor ficam de fora: já estão guardadas lá. */
    suspend fun copiar(): String {
        val todas = prontas()
        lido.await()
        return withContext(Dispatchers.IO) {
            val favoritas = banco.favoritas()
            val escutas = banco.escutas()
            val playlists = banco.playlists()
            val gostos = banco.gostos()
            val historico = banco.historico()
            val ouvidas = historico.associateBy { it.chave }
            val lugar = LinkedHashMap<String, Int>()
            (favoritas.keys + escutas.keys + playlists.flatMap { it.chaves } + gostos.keys + ouvidas.keys).forEach { lugar.putIfAbsent(it, lugar.size) }
            escreverCopia(
                Copia(
                    // A chave é a que estava guardada, mesmo que a música hoje responda por outra
                    musicas = lugar.keys.map { k -> todas[k]?.citada()?.copy(chave = k) ?: Citada(k, ouvidas[k]?.run { Ficha(titulo, artista, null, duracaoMs) } ?: Ficha("", null, null, 0)) },
                    favoritas = favoritas.mapKeys { lugar.getValue(it.key) },
                    escutas = escutas.entries.associate { (k, e) -> lugar.getValue(k) to (e.vezes to e.ultima) },
                    playlists = playlists.map { PlaylistCopiada(it.nome, it.chaves.map(lugar::getValue)) },
                    ajustes = preferencias.copiar(),
                    gostos = gostos.entries.associate { (k, g) -> lugar.getValue(k) to (g == TOCAR_MAIS) },
                    historico = historico.map { lugar.getValue(it.chave) to it.quando },
                ),
            )
        }
    }

    /** Junta uma cópia ao que já existe. Devolve quantas músicas dela estão aqui e quantas ela tem, ou `null` se não é uma cópia. */
    suspend fun repor(texto: String): Pair<Int, Int>? {
        val copia = withContext(Dispatchers.Default) { lerCopia(texto) } ?: return null
        val todas = prontas()
        lido.await()
        val achadas = withContext(Dispatchers.Default) {
            // Uma música com duas chaves responde primeiro pela do celular
            acharCitadas(copia.musicas, todas.entries.sortedBy { (k, f) -> k != f.chave }.map { (k, f) -> f.citada().copy(chave = k) })
        }
        // A que não está aqui guarda a chave antiga: volta sozinha se o arquivo voltar
        val chaves = copia.musicas.mapIndexed { i, m -> achadas[i] ?: m.chave }
        withContext(Dispatchers.IO) {
            val escutas = HashMap<String, Escuta>()
            copia.escutas.forEach { (i, e) -> escutas.merge(chaves[i], Escuta(e.first, e.second)) { a, b -> Escuta(a.vezes + b.vezes, maxOf(a.ultima, b.ultima)) } }
            banco.juntarCopia(
                // Favorita que só está no servidor é assunto dele
                copia.favoritas.mapKeys { (i, _) -> todas[chaves[i]]?.chave ?: chaves[i] }.filterKeys { !it.startsWith(chaveDoServidor("")) },
                escutas,
                copia.playlists.map { p -> p.nome to p.musicas.map(chaves::get).distinct() },
                copia.gostos.entries.associate { (i, mais) -> chaves[i] to if (mais) TOCAR_MAIS else FORA_DO_ALEATORIO },
                copia.historico.mapNotNull { (i, quando) ->
                    val f = copia.musicas[i].ficha
                    if (f.titulo.isEmpty()) null else Tocada(quando, chaves[i], f.titulo, f.artista, f.duracaoMs)
                },
            )
            _favoritas.value = banco.favoritas()
            _escutas.value = banco.escutas()
            _gostos.value = banco.gostos()
            minhasPlaylists.value = banco.playlists()
        }
        preferencias.repor(copia.ajustes)
        return achadas.count { it != null } to copia.musicas.size
    }

    /** Todas as faixas, esperando a primeira leitura. */
    suspend fun prontas(): Map<String, Faixa> {
        val musicas = faixas.filterNotNull().first()
        val videos = _videos.filterNotNull().first()
        return withContext(Dispatchers.Default) { indexar(musicas, videos) }
    }

    /** Como [favoritas] e [playlists], mas esperando a primeira leitura: quem pede de fora do app pede uma vez só. */
    suspend fun favoritasProntas(): List<Faixa> {
        val todas = prontas()
        lido.await()
        return juntarFavoritas(_favoritas.value, servidor.estrelas.value, todas).mapNotNull(todas::get)
    }

    suspend fun playlistsProntas(): List<Playlist> {
        prontas()
        lido.await()
        return juntarPlaylists(minhasPlaylists.value, servidor.playlists.value)
    }
}
