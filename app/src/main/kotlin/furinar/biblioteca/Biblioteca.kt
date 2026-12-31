package furinar.biblioteca

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import furinar.Preferencias
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** As músicas do celular e o que o usuário fez com elas. */
class Biblioteca(
    private val contexto: Context,
    private val banco: Banco,
    private val preferencias: Preferencias,
    private val escopo: CoroutineScope,
) {
    private val _faixas = MutableStateFlow<List<Faixa>?>(null)
    /** `null` enquanto a primeira leitura não terminou (ou falta a permissão). */
    val faixas: StateFlow<List<Faixa>?> = _faixas.asStateFlow()

    val porCaminho: StateFlow<Map<String, Faixa>> = derivar(emptyMap()) { l -> l.associateBy { it.caminho } }
    val albuns: StateFlow<List<Album>> = derivar(emptyList(), ::agruparAlbuns)
    val artistas: StateFlow<List<Artista>> = derivar(emptyList(), ::agruparArtistas)

    private val _favoritas = MutableStateFlow<Set<String>>(emptySet())
    /** Caminhos, da favorita mais nova para a mais antiga. */
    val favoritas: StateFlow<Set<String>> = _favoritas.asStateFlow()

    private val _escutas = MutableStateFlow<Map<String, Escuta>>(emptyMap())
    val escutas: StateFlow<Map<String, Escuta>> = _escutas.asStateFlow()

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    private val mudancas = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val umaPorVez = Mutex()
    private var observando = false

    init {
        escopo.launch(Dispatchers.IO) {
            _favoritas.value = banco.favoritas().toCollection(LinkedHashSet())
            _escutas.value = banco.escutas()
            _playlists.value = banco.playlists()
        }
        // Copiar um álbum avisa a cada arquivo: espera sossegar
        @OptIn(FlowPreview::class)
        escopo.launch { mudancas.debounce(2_000).collect { atualizar() } }
        escopo.launch { preferencias.pastasExcluidas.fluxo.drop(1).collect { atualizar() } }
    }

    private fun <T> derivar(vazio: T, conta: (List<Faixa>) -> T): StateFlow<T> =
        _faixas.map { conta(it.orEmpty()) }.flowOn(Dispatchers.Default).stateIn(escopo, SharingStarted.Lazily, vazio)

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
            _faixas.value = lidas
            completarAnos(lidas)
        }
    }

    /**
     * O índice do Android não traz o ano de FLAC, Ogg e Opus. Lê de uma faixa
     * por álbum, uma vez só, e guarda.
     */
    private suspend fun completarAnos(lidas: List<Faixa>) {
        val completas = withContext(Dispatchers.IO) {
            val semAno = lidas.filter { it.ano == 0 && it.album != null }.groupBy { it.albumId }
            if (semAno.isEmpty()) return@withContext null
            val guardados = banco.anos()
            val novos = HashMap<String, Int>()
            val porAlbum = semAno.mapValues { (_, faixas) ->
                val primeira = faixas.minBy { it.caminho }
                guardados[primeira.caminho] ?: lerAno(contexto, primeira).also { novos[primeira.caminho] = it }
            }
            if (novos.isNotEmpty()) banco.guardarAnos(novos)
            lidas.map { f -> porAlbum[f.albumId]?.takeIf { it > 0 && f.ano == 0 }?.let { f.copy(ano = it) } ?: f }
        }
        if (completas != null) _faixas.value = completas
    }

    suspend fun favoritar(faixa: Faixa, sim: Boolean) {
        _favoritas.value = if (sim) linkedSetOf(faixa.caminho).apply { addAll(_favoritas.value) }
        else _favoritas.value - faixa.caminho
        withContext(Dispatchers.IO) { banco.favoritar(faixa.caminho, sim) }
    }

    suspend fun contar(faixa: Faixa) {
        val agora = System.currentTimeMillis()
        val vezes = _escutas.value[faixa.caminho]?.vezes ?: 0
        _escutas.value += faixa.caminho to Escuta(vezes + 1, agora)
        withContext(Dispatchers.IO) { banco.contar(faixa.caminho, agora) }
    }

    suspend fun criarPlaylist(nome: String, faixas: List<Faixa> = emptyList()): Long {
        val id = withContext(Dispatchers.IO) {
            banco.criarPlaylist(nome).also { if (faixas.isNotEmpty()) banco.definirFaixas(it, faixas.map(Faixa::caminho)) }
        }
        relerPlaylists()
        return id
    }

    suspend fun renomearPlaylist(id: Long, nome: String) = mudarPlaylists { banco.renomearPlaylist(id, nome) }
    suspend fun apagarPlaylist(id: Long) = mudarPlaylists { banco.apagarPlaylist(id) }
    suspend fun definirFaixas(id: Long, caminhos: List<String>) = mudarPlaylists { banco.definirFaixas(id, caminhos) }

    /** Devolve `false` se todas já estavam lá. */
    suspend fun adicionar(id: Long, faixas: List<Faixa>): Boolean {
        val atuais = _playlists.value.find { it.id == id }?.caminhos ?: return false
        val novas = faixas.map { it.caminho }.filterNot { it in atuais }
        if (novas.isNotEmpty()) definirFaixas(id, atuais + novas)
        return novas.isNotEmpty()
    }

    private suspend fun mudarPlaylists(bloco: () -> Unit) {
        withContext(Dispatchers.IO) { bloco() }
        relerPlaylists()
    }

    private suspend fun relerPlaylists() {
        _playlists.value = withContext(Dispatchers.IO) { banco.playlists() }
    }
}
