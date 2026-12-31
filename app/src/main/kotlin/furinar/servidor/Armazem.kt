package furinar.servidor

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.common.PlaybackException
import furinar.Preferencias
import furinar.nucleo.Chegando
import furinar.nucleo.Cliente
import furinar.nucleo.ErroServidor
import furinar.nucleo.md5
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

const val ESQUEMA = "furinar"
/** Avançar mais que isto além do que já chegou pede um trecho à parte. */
private const val SALTO = 768 * 1024L

private class SemEspaco : IOException("sem espaço")

/** O endereço de uma faixa do servidor dentro do app; a conta não entra nele. */
fun uriDoServidor(id: String, capa: String?): Uri = Uri.Builder().scheme(ESQUEMA).authority("musica").appendPath(id)
    .apply { if (capa != null) appendQueryParameter("capa", capa) }.build()

/**
 * As músicas do servidor guardadas no celular. Tocar baixa o arquivo inteiro e
 * lê do que já chegou; o que foi ouvido fica até o limite, e o que foi baixado
 * a pedido fica até o usuário tirar.
 */
class Armazem(
    contexto: Context,
    private val banco: BancoServidor,
    private val preferencias: Preferencias,
    private val rede: Rede,
    private val escopo: CoroutineScope,
    private val cliente: () -> Cliente?,
) {
    private val pasta = File(contexto.noBackupFilesDir, "musicas").apply { mkdirs() }
    private val _guardadas = MutableStateFlow<Map<String, Guardada>>(emptyMap())
    val guardadas: StateFlow<Map<String, Guardada>> = _guardadas.asStateFlow()

    private val baixas = HashMap<String, Baixa>()
    private val fios = Executors.newCachedThreadPool { Thread(it, "baixa") }
    private var adiantando: Job? = null
    /** A que toca e a próxima: nunca saem para dar lugar. */
    @Volatile
    private var emUso: Set<String> = emptySet()

    init {
        escopo.launch(Dispatchers.IO) { banco.arquivos().let { l -> _guardadas.update { l + it } } }
        escopo.launch { preferencias.limiteMb.fluxo.drop(1).collect { withContext(Dispatchers.IO) { limpar() } } }
    }

    private fun arquivo(id: String) = File(pasta, md5(id))

    /** O arquivo inteiro, ou `null`. Bloqueia. */
    fun completo(id: String): File? = arquivo(id).takeIf { banco.arquivo(id)?.completa == true && it.exists() }

    private fun anotar(id: String, mudar: (Guardada) -> Guardada) {
        synchronized(banco) {
            val nova = mudar(banco.arquivo(id) ?: Guardada(-1, completa = false, fixada = false, ultima = System.currentTimeMillis()))
            banco.guardarArquivos(mapOf(id to nova))
            _guardadas.update { it + (id to nova) }
        }
    }

    // ---- baixar ----

    /** Começa a baixar, ou entra na que já está andando. Quem pega, solta. */
    internal fun pegar(id: String): Baixa = synchronized(baixas) {
        val velha = baixas[id]
        val b = velha?.takeIf { it.erro == null } ?: Baixa(id, velha).also {
            baixas[id] = it
            fios.execute(it)
        }
        b.interessados++
        b
    }

    internal fun soltar(b: Baixa) = synchronized(baixas) {
        if (--b.interessados > 0) return@synchronized
        b.cancelar()
        if (baixas[b.id] === b) baixas -= b.id
    }

    /** Volta quando a faixa estiver inteira no celular. */
    suspend fun trazer(id: String, andamento: ((recebido: Long, total: Long) -> Unit)? = null) {
        if (withContext(Dispatchers.IO) { completo(id) } != null) return
        val b = pegar(id)
        try {
            runInterruptible(Dispatchers.IO) { b.esperarFim(andamento) }
        } finally {
            soltar(b)
        }
    }

    /**
     * Segura o download da faixa que toca e, com ela inteira, traz a próxima.
     * Chamar de novo troca as duas.
     */
    fun adiantar(atual: String?, seguinte: String?) {
        emUso = setOfNotNull(atual, seguinte)
        adiantando?.cancel()
        adiantando = escopo.launch {
            try {
                if (atual != null) {
                    withContext(Dispatchers.IO) { if (banco.arquivo(atual) != null) anotar(atual) { it.copy(ultima = System.currentTimeMillis()) } }
                    trazer(atual)
                }
                if (seguinte != null && (!rede.medida || preferencias.adiantarNosDados.valor)) trazer(seguinte)
            } catch (_: IOException) {
                // Quem avisa é o player, se fizer falta
            }
        }
    }

    fun abrirDireto(id: String, desde: Long): Chegando? =
        (cliente() ?: throw ErroServidor(ErroServidor.Tipo.LOGIN)).abrir(id, desde).let { c ->
            if (c.desde == desde) c else null.also { c.close() }
        }

    // ---- guardar e tirar ----

    /** Marca para ficar no celular; quem baixa é o [ServicoDownloads]. */
    suspend fun fixar(ids: List<String>) = withContext(Dispatchers.IO) {
        ids.forEach { id -> anotar(id) { it.copy(fixada = true) } }
    }

    suspend fun tirar(ids: Collection<String>) = withContext(Dispatchers.IO) {
        synchronized(baixas) { ids.forEach { id -> baixas.remove(id)?.cancelar() } }
        synchronized(banco) {
            banco.esquecerArquivos(ids)
            _guardadas.update { it - ids.toSet() }
        }
        ids.forEach { arquivo(it).delete() }
    }

    /** O arquivo de [de] vira o de [para]. Não mexe no que está em uso. Bloqueia. */
    fun passar(de: String, para: String): Boolean {
        if (de in emUso || para in emUso || synchronized(baixas) { de in baixas || para in baixas }) return false
        val dela = banco.arquivo(de) ?: return false
        if (completo(para) == null && !arquivo(de).renameTo(arquivo(para))) return false
        synchronized(banco) {
            banco.guardarArquivos(mapOf(para to dela))
            banco.esquecerArquivos(listOf(de))
            _guardadas.update { it - de + (para to dela) }
        }
        arquivo(de).delete()
        return true
    }

    /** Apaga o que só estava guardado por ter tocado. */
    suspend fun esvaziar() = tirar(_guardadas.value.filter { (id, g) -> !g.fixada && id !in emUso }.keys)

    suspend fun apagarTudo() {
        adiantando?.cancel()
        tirar(_guardadas.value.keys)
        withContext(Dispatchers.IO) { pasta.listFiles()?.forEach { it.delete() } }
    }

    /** Tira o que está há mais tempo sem tocar até caber no limite. */
    private fun limpar() {
        val limite = preferencias.limiteMb.valor * 1_000_000L
        val soltas = banco.arquivos().filterValues { !it.fixada }.map { (id, g) -> Triple(id, g.ultima, arquivo(id).length()) }
        var soma = soltas.sumOf { it.third }
        val saem = ArrayList<String>()
        for ((id, _, tamanho) in soltas.sortedBy { it.second }) {
            if (soma <= limite) break
            if (id in emUso || synchronized(baixas) { id in baixas }) continue
            saem += id
            soma -= tamanho
        }
        if (saem.isEmpty()) return
        synchronized(banco) {
            banco.esquecerArquivos(saem)
            _guardadas.update { it - saem.toSet() }
        }
        saem.forEach { arquivo(it).delete() }
    }

    /** Um arquivo chegando em ordem, do ponto em que parou até o fim, com gente lendo dele. */
    internal inner class Baixa(val id: String, private val anterior: Baixa?) : Runnable {
        val destino = arquivo(id)
        var interessados = 0
        @Volatile
        var erro: IOException? = null
            private set
        @Volatile
        var recebido = -1L
            private set
        private var total = -1L
        private var fim = false
        @Volatile
        private var cancelada = false
        private var conexao: Chegando? = null
        private val trava = ReentrantLock()
        private val mudou = trava.newCondition()
        private val terminou = CountDownLatch(1)

        fun cancelar() {
            cancelada = true
            // Fechar uma conexão cifrada escreve nela, e isto pode vir da thread da tela
            trava.withLock { conexao }?.let { c -> fios.execute { c.close() } }
        }

        override fun run() {
            // Duas nunca escrevem no mesmo arquivo
            anterior?.terminou?.await()
            val falha = try {
                baixar()
                null
            } catch (e: IOException) {
                e
            } catch (e: Exception) {
                IOException(e)
            }
            trava.withLock {
                erro = falha
                fim = true
                mudou.signalAll()
            }
            terminou.countDown()
            if (falha == null) runCatching { limpar() }
        }

        private fun baixar() {
            if (cancelada) throw IOException("cancelada")
            val antes = banco.arquivo(id)
            var tem = if (antes == null) 0 else destino.length()
            if (antes?.completa == true && tem > 0) return avancar(tem, tem)
            val c = cliente() ?: throw ErroServidor(ErroServidor.Tipo.LOGIN)
            var chegando = c.abrir(id, if (antes != null && antes.total > tem) tem else 0)
            // Outro tamanho: o arquivo mudou no servidor, e o começo guardado não serve
            if (chegando.desde > 0 && chegando.total != antes?.total) {
                chegando.close()
                chegando = c.abrir(id)
            }
            trava.withLock { conexao = chegando }
            chegando.use { a ->
                tem = a.desde
                anotar(id) { it.copy(total = a.total, completa = false) }
                gravando { RandomAccessFile(destino, "rw").also { it.setLength(tem); it.seek(tem) } }.use { saida ->
                    avancar(tem, a.total)
                    val pedaco = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelada) throw IOException("cancelada")
                        val n = lendo { a.entrada.read(pedaco) }
                        if (n < 0) break
                        gravando { saida.write(pedaco, 0, n) }
                        tem += n
                        avancar(tem, a.total)
                    }
                }
                if (tem == 0L || tem < a.total) throw ErroServidor(ErroServidor.Tipo.SEM_CONEXAO)
                if (cancelada) throw IOException("cancelada")
                anotar(id) { it.copy(total = tem, completa = true, ultima = System.currentTimeMillis()) }
                avancar(tem, tem)
            }
        }

        private fun avancar(ate: Long, de: Long) = trava.withLock {
            recebido = ate
            total = de
            mudou.signalAll()
        }

        /** Tamanho do arquivo inteiro (-1 = não se sabe), assim que o servidor responder. */
        fun esperarTotal(): Long = trava.withLock {
            while (recebido < 0 && !fim) mudou.await()
            if (recebido < 0) throw erro!!
            total
        }

        /** Quantos bytes já dá para ler a partir de [posicao]; 0 no fim do arquivo. */
        fun esperar(posicao: Long): Long = trava.withLock {
            while (recebido <= posicao && !fim) mudou.await()
            if (recebido <= posicao) erro?.let { throw it }
            (recebido - posicao).coerceAtLeast(0)
        }

        fun esperarFim(andamento: ((Long, Long) -> Unit)?) {
            while (true) {
                val acabou = trava.withLock {
                    if (!fim) mudou.await()
                    fim
                }
                andamento?.invoke(recebido, total)
                if (acabou) break
            }
            erro?.let { throw it }
        }
    }
}

private inline fun <T> gravando(bloco: () -> T): T = try {
    bloco()
} catch (_: IOException) {
    throw SemEspaco()
}

/** Queda no meio do arquivo: sem a mensagem do sistema, que traz o endereço. */
private inline fun <T> lendo(bloco: () -> T): T = try {
    bloco()
} catch (e: IOException) {
    if (e is java.io.InterruptedIOException && e !is java.net.SocketTimeoutException) throw e
    throw ErroServidor(ErroServidor.Tipo.SEM_CONEXAO)
}

/** O que o player lê: as músicas do servidor pelo [Armazem], o resto como sempre. */
class FabricaDeFontes(contexto: Context, private val armazem: Armazem) : DataSource.Factory {
    private val padrao = DefaultDataSource.Factory(contexto)
    override fun createDataSource(): DataSource = Fonte(padrao.createDataSource(), armazem)
}

private class Fonte(private val padrao: DataSource, armazem: Armazem) : DataSource {
    private val doServidor = FonteDoServidor(armazem)
    private var atual: DataSource = padrao

    override fun open(pedido: DataSpec): Long {
        atual = if (pedido.uri.scheme == ESQUEMA) doServidor else padrao
        return atual.open(pedido)
    }

    override fun read(destino: ByteArray, onde: Int, quanto: Int) = atual.read(destino, onde, quanto)
    override fun getUri() = atual.uri
    override fun close() = atual.close()
    override fun getResponseHeaders(): Map<String, List<String>> = atual.responseHeaders
    override fun addTransferListener(ouvinte: TransferListener) {
        padrao.addTransferListener(ouvinte)
        doServidor.addTransferListener(ouvinte)
    }
}

private class FonteDoServidor(private val armazem: Armazem) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var baixa: Armazem.Baixa? = null
    private var arquivo: RandomAccessFile? = null
    private var direta: Chegando? = null
    private var posicao = 0L
    private var restante = C.LENGTH_UNSET.toLong()
    private var comecou = false

    override fun open(pedido: DataSpec): Long {
        uri = pedido.uri
        transferInitializing(pedido)
        val id = pedido.uri.lastPathSegment ?: throw IOException("sem id")
        posicao = pedido.position
        val total = try {
            preparar(id)
        } catch (_: InterruptedException) {
            throw java.io.InterruptedIOException()
        }
        if (total in 0 until posicao) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        restante = when {
            pedido.length != C.LENGTH_UNSET.toLong() -> pedido.length
            total >= 0 -> total - posicao
            else -> C.LENGTH_UNSET.toLong()
        }
        comecou = true
        transferStarted(pedido)
        return restante
    }

    /** Devolve o tamanho do arquivo, ou -1. */
    private fun preparar(id: String): Long {
        armazem.completo(id)?.let {
            arquivo = RandomAccessFile(it, "r")
            return it.length()
        }
        val b = armazem.pegar(id)
        baixa = b
        val total = try {
            b.esperarTotal()
        } catch (_: SemEspaco) {
            return semGuardar(id)
        }
        if (posicao > b.recebido + SALTO) {
            direta = armazem.abrirDireto(id, posicao)
            if (direta != null) return total
        }
        arquivo = RandomAccessFile(b.destino, "r")
        return total
    }

    /** Celular cheio: toca direto da rede. */
    private fun semGuardar(id: String): Long {
        val d = armazem.abrirDireto(id, posicao) ?: throw SemEspaco()
        direta = d
        return d.total
    }

    override fun read(destino: ByteArray, onde: Int, quanto: Int): Int {
        if (quanto == 0) return 0
        if (restante == 0L) return C.RESULT_END_OF_INPUT
        val querem = if (restante > 0) minOf(quanto.toLong(), restante).toInt() else quanto
        val n = try {
            direta?.let { d -> lendo { d.entrada.read(destino, onde, querem) } } ?: doArquivo(destino, onde, querem)
        } catch (_: InterruptedException) {
            throw java.io.InterruptedIOException()
        } catch (_: SemEspaco) {
            semGuardar(uri!!.lastPathSegment!!)
            return read(destino, onde, quanto)
        }
        if (n < 0) return C.RESULT_END_OF_INPUT
        posicao += n
        if (restante > 0) restante -= n
        bytesTransferred(n)
        return n
    }

    private fun doArquivo(destino: ByteArray, onde: Int, querem: Int): Int {
        val pronto = baixa?.esperar(posicao)
        if (pronto == 0L) return -1
        val a = arquivo!!
        a.seek(posicao)
        return a.read(destino, onde, if (pronto == null) querem else minOf(querem.toLong(), pronto).toInt())
    }

    override fun getUri() = uri

    override fun close() {
        uri = null
        direta?.close()
        direta = null
        runCatching { arquivo?.close() }
        arquivo = null
        baixa?.let(armazem::soltar)
        baixa = null
        if (comecou) {
            comecou = false
            transferEnded()
        }
    }
}
