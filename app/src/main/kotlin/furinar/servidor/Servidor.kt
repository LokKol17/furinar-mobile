package furinar.servidor

import android.content.Context
import androidx.core.content.edit
import furinar.BuildConfig
import furinar.nucleo.Cliente
import furinar.nucleo.Credencial
import furinar.nucleo.ErroServidor
import furinar.nucleo.FaixaRemota
import furinar.nucleo.PlaylistRemota
import furinar.nucleo.naOrdem
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val PAGINA = 500
private val VALIDADE = TimeUnit.HOURS.toMillis(1)
/** Aumenta quando o app passa a guardar mais de cada música: a cópia antiga é refeita. */
private const val FORMATO = 2

data class Conta(val endereco: String, val usuario: String, /** "Navidrome 0.60.3" */ val servidor: String)

sealed interface Sincronia {
    data object Parada : Sincronia
    data class Andando(val musicas: Int) : Sincronia
    data class Falhou(val erro: ErroServidor) : Sincronia
}

/**
 * A conta num servidor Subsonic e a cópia da biblioteca dele no celular. O que
 * o usuário muda vale na hora aqui e segue para o servidor quando houver rede.
 */
class Servidor(
    contexto: Context,
    private val banco: BancoServidor,
    private val rede: Rede,
    private val escopo: CoroutineScope,
    /** Entrega o download de uma faixa a outra; `false` se agora não dá. */
    private val passarDownload: (de: String, para: String) -> Boolean,
) {
    // Fora do backup (veja res/xml): a chave que abre a credencial não sai do aparelho
    private val sp = contexto.getSharedPreferences("servidor", Context.MODE_PRIVATE)

    private val _conta = MutableStateFlow(
        if (sp.contains("credencial")) Conta(sp.getString("endereco", "")!!, sp.getString("usuario", "")!!, sp.getString("nome", "")!!) else null,
    )
    val conta: StateFlow<Conta?> = _conta.asStateFlow()

    private val _faixas = MutableStateFlow<List<FaixaRemota>?>(if (_conta.value == null) emptyList() else null)
    /** `null` até a cópia guardada ser lida. */
    val faixas: StateFlow<List<FaixaRemota>?> = _faixas.asStateFlow()

    private val _estrelas = MutableStateFlow<Map<String, Long>>(emptyMap())
    val estrelas: StateFlow<Map<String, Long>> = _estrelas.asStateFlow()

    private val _playlists = MutableStateFlow<List<PlaylistRemota>>(emptyList())
    val playlists: StateFlow<List<PlaylistRemota>> = _playlists.asStateFlow()

    private val _sincronia = MutableStateFlow<Sincronia>(Sincronia.Parada)
    val sincronia: StateFlow<Sincronia> = _sincronia.asStateFlow()

    private var pronto: Cliente? = null
    private val sincronizando = Mutex()
    private val enviando = Mutex()

    init {
        if (_conta.value != null) escopo.launch(Dispatchers.IO) {
            _estrelas.value = banco.estrelas()
            _playlists.value = banco.playlists()
            _faixas.value = banco.faixas()
        }
        escopo.launch { rede.ligada.filter { it }.collect { enviarPendentes() } }
    }

    /** `null` sem conta, ou se a credencial guardada não abre mais. Bloqueia na primeira vez. */
    @Synchronized
    fun cliente(): Cliente? {
        pronto?.let { return it }
        val c = _conta.value ?: return null
        val (sal, token) = sp.getString("credencial", null)?.let(Cofre::abrir)?.split(':')?.takeIf { it.size == 2 } ?: return null
        return novo(c.endereco, c.usuario, Credencial(sal, token)).also { pronto = it }
    }

    private fun novo(endereco: String, usuario: String, credencial: Credencial) =
        Cliente(endereco, usuario, credencial, "Furinar-Android/${BuildConfig.VERSION_NAME}")

    /** Confere a conta e só então a guarda. A senha não fica em lugar nenhum. Lança [ErroServidor]. */
    suspend fun entrar(endereco: String, usuario: String, senha: String) {
        withContext(Dispatchers.IO) {
            val credencial = Credencial.daSenha(senha)
            val cliente = novo(endereco, usuario, credencial)
            val nome = runInterruptible { cliente.ping() }
            sp.edit(commit = true) {
                putString("endereco", endereco)
                putString("usuario", usuario)
                putString("nome", nome)
                putString("credencial", Cofre.fechar("${credencial.sal}:${credencial.token}"))
                remove("sincronizado")
            }
            synchronized(this@Servidor) {
                pronto = cliente
                _conta.value = Conta(endereco, usuario, nome)
            }
        }
        _sincronia.value = Sincronia.Parada
        sincronizar(forcar = true)
    }

    /** Esquece a conta e a cópia da biblioteca. Nada muda no servidor. */
    suspend fun sair() {
        synchronized(this) {
            pronto = null
            _conta.value = null
        }
        sp.edit(commit = true) { clear() }
        // Espera uma sincronização que esteja no meio, para ela não gravar depois
        sincronizando.withLock { enviando.withLock { withContext(Dispatchers.IO) { banco.apagarTudo() } } }
        _faixas.value = emptyList()
        _estrelas.value = emptyMap()
        _playlists.value = emptyList()
        _sincronia.value = Sincronia.Parada
    }

    fun sincronizar(forcar: Boolean) {
        val agora = System.currentTimeMillis()
        if (_conta.value == null || sincronizando.isLocked) return
        if (!forcar && sp.getInt("formato", 1) == FORMATO && agora - sp.getLong("sincronizado", 0) in 0 until VALIDADE) return
        if (!forcar && !rede.ligada.value) return
        escopo.launch {
            // Sem a cópia lida, a comparação com o que havia não daria certo
            _faixas.first { it != null }
            sincronizando.withLock { buscarTudo() }
        }
    }

    private suspend fun buscarTudo() {
        _sincronia.value = Sincronia.Andando(0)
        _sincronia.value = try {
            withContext(Dispatchers.IO) {
                val c = cliente() ?: throw ErroServidor(ErroServidor.Tipo.LOGIN)
                enviarOuFalhar()
                val tudo = LinkedHashMap<String, FaixaRemota>()
                while (true) {
                    val pagina = runInterruptible { c.musicas(tudo.size, PAGINA) }
                    val antes = tudo.size
                    pagina.associateByTo(tudo) { it.id }
                    _sincronia.value = Sincronia.Andando(tudo.size)
                    // Um servidor que ignora a paginação repetiria a mesma página para sempre
                    if (pagina.size < PAGINA || tudo.size == antes) break
                }
                val estrelas = runInterruptible { c.favoritas() }
                val playlists = runInterruptible { c.playlists() }
                // O que foi baixado a pedido continua, mesmo que tenha saído do servidor
                val fixadas = banco.arquivos().filterValues { it.fixada && it.completa }.keys
                val sumidas = _faixas.value.orEmpty().filter { it.id in fixadas && it.id !in tudo }
                if (sumidas.isNotEmpty()) {
                    // Um servidor refeito dá outro id à mesma música: o download passa para ela
                    val aMesma = tudo.values.associateBy(::comoMusica)
                    sumidas.forEach { f ->
                        val mesma = aMesma[comoMusica(f)]
                        if (mesma == null || !passarDownload(f.id, mesma.id)) tudo[f.id] = f
                    }
                }
                if (_conta.value == null) return@withContext
                val faixas = tudo.values.toList()
                if (faixas != _faixas.value) {
                    banco.trocarFaixas(faixas)
                    _faixas.value = faixas
                }
                // Uma mudança feita durante a busca ainda não está na resposta: fica a do celular
                if (banco.primeiroEnvio() == null) {
                    banco.trocarEstrelas(estrelas)
                    banco.trocarPlaylists(playlists)
                    _estrelas.value = estrelas
                    _playlists.value = playlists
                }
                sp.edit {
                    putLong("sincronizado", System.currentTimeMillis())
                    putInt("formato", FORMATO)
                }
            }
            Sincronia.Parada
        } catch (e: ErroServidor) {
            Sincronia.Falhou(e)
        }
    }

    /** O tamanho fica de fora: mudar uma etiqueta já o muda. */
    private fun comoMusica(f: FaixaRemota) = listOf(f.titulo, f.artista, f.album, f.numero, f.duracaoS, f.sufixo)

    // ---- mudanças ----

    fun favoritar(id: String, sim: Boolean) {
        _estrelas.update { if (sim) it + (id to System.currentTimeMillis()) else it - id }
        enviar(if (sim) Envio.Tipo.FAVORITAR else Envio.Tipo.DESFAVORITAR, listOf(id)) { banco.estrela(id, sim) }
    }

    fun escutou(id: String, quandoMs: Long) = enviar(Envio.Tipo.ESCUTA, listOf(id, "$quandoMs")) {}

    /** O que está tocando agora: sem rede, não interessa depois. */
    fun tocando(id: String) {
        if (!rede.ligada.value) return
        escopo.launch(Dispatchers.IO) { runCatching { cliente()?.escutou(id, System.currentTimeMillis(), contar = false) } }
    }

    suspend fun criarPlaylist(nome: String, ids: List<String>) {
        val criada = withContext(Dispatchers.IO) {
            val c = cliente() ?: throw ErroServidor(ErroServidor.Tipo.LOGIN)
            runInterruptible { c.criarPlaylist(nome, ids) }?.also(banco::guardarPlaylist)
        }
        // Servidor antigo não devolve a playlist criada
        if (criada != null) _playlists.update { it + criada } else sincronizar(forcar = true)
    }

    fun porNaPlaylist(id: String, ids: List<String>) =
        mudarPlaylist(id, Envio.Tipo.PLAYLIST_POR, ids) { it.copy(faixas = it.faixas + ids) }

    fun tirarDaPlaylist(id: String, faixa: String) =
        mudarPlaylist(id, Envio.Tipo.PLAYLIST_TIRAR, listOf(faixa)) { it.copy(faixas = it.faixas - faixa) }

    fun ordenarPlaylist(id: String, ordem: List<String>) =
        mudarPlaylist(id, Envio.Tipo.PLAYLIST_ORDEM, ordem) { it.copy(faixas = naOrdem(it.faixas, ordem)) }

    fun renomearPlaylist(id: String, nome: String) =
        mudarPlaylist(id, Envio.Tipo.PLAYLIST_NOME, listOf(nome)) { it.copy(nome = nome) }

    fun apagarPlaylist(id: String) {
        _playlists.update { l -> l.filterNot { it.id == id } }
        enviar(Envio.Tipo.PLAYLIST_APAGAR, listOf(id)) { banco.apagarPlaylist(id) }
    }

    private fun mudarPlaylist(id: String, tipo: Envio.Tipo, dados: List<String>, mudar: (PlaylistRemota) -> PlaylistRemota) {
        val nova = mudar(_playlists.value.find { it.id == id } ?: return)
        _playlists.update { l -> l.map { if (it.id == id) nova else it } }
        enviar(tipo, listOf(id) + dados) { banco.guardarPlaylist(nova) }
    }

    private fun enviar(tipo: Envio.Tipo, dados: List<String>, gravar: () -> Unit) {
        if (_conta.value == null) return
        escopo.launch {
            withContext(gravacoes) {
                gravar()
                banco.enfileirar(tipo, dados)
            }
            enviarPendentes()
        }
    }

    /** Uma por vez: a ordem em que o usuário mexeu é a ordem em que segue. */
    private val gravacoes = Dispatchers.IO.limitedParallelism(1)

    private suspend fun enviarPendentes() {
        if (_conta.value == null || !rede.ligada.value) return
        try {
            enviarOuFalhar()
        } catch (_: ErroServidor) {
            // Continua na fila para a próxima vez
        }
    }

    private suspend fun enviarOuFalhar() = enviando.withLock {
        withContext(Dispatchers.IO) {
            while (true) {
                val envio = banco.primeiroEnvio() ?: break
                val c = cliente() ?: throw ErroServidor(ErroServidor.Tipo.LOGIN)
                try {
                    mandar(c, envio)
                } catch (e: ErroServidor) {
                    // O alvo sumiu ou o servidor não aceita: insistir travaria o resto da fila
                    if (e.tipo != ErroServidor.Tipo.NAO_ENCONTRADO && e.tipo != ErroServidor.Tipo.RECUSA) throw e
                }
                banco.esquecerEnvio(envio.numero)
            }
        }
    }

    private fun mandar(c: Cliente, e: Envio) {
        val d = e.dados
        when (e.tipo) {
            Envio.Tipo.FAVORITAR -> c.favoritar(d[0], true)
            Envio.Tipo.DESFAVORITAR -> c.favoritar(d[0], false)
            Envio.Tipo.ESCUTA -> c.escutou(d[0], d[1].toLong(), contar = true)
            Envio.Tipo.PLAYLIST_POR -> c.porNaPlaylist(d[0], d.drop(1))
            Envio.Tipo.PLAYLIST_TIRAR -> c.tirarDaPlaylist(d[0], d[1])
            Envio.Tipo.PLAYLIST_NOME -> c.renomearPlaylist(d[0], d[1])
            Envio.Tipo.PLAYLIST_APAGAR -> c.apagarPlaylist(d[0])
            Envio.Tipo.PLAYLIST_ORDEM -> c.ordenarPlaylist(d[0], d.drop(1))
        }
    }
}
