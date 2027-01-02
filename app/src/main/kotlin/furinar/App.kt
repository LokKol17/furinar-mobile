package furinar

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Bundle
import coil3.PlatformContext
import coil3.SingletonImageLoader
import furinar.biblioteca.Banco
import furinar.biblioteca.Biblioteca
import furinar.biblioteca.Ordenadas
import furinar.biblioteca.faixaDoArquivo
import furinar.biblioteca.limparCapas
import furinar.letras.Letras
import furinar.servidor.Armazem
import furinar.servidor.BancoServidor
import furinar.servidor.Rede
import furinar.servidor.Servidor
import furinar.som.Acervo
import furinar.som.LeitorDeMare
import furinar.som.MedirCarregando
import furinar.som.Tocador
import furinar.telas.Artes
import furinar.telas.Navegador
import furinar.telas.Vitrine
import furinar.telas.carregadorDeCapas
import furinar.telas.podeLerMusicas
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Quem abriu um arquivo quer ouvi-lo já: uma biblioteca enorme não o segura. */
private const val ESPERA_DA_BIBLIOTECA_MS = 3_000L

/** O Android dá uns 10 s para um botão de fora do app começar a tocar. */
private const val ESPERA_DO_BOTAO_MS = 7_000L

/** Um de cada por processo; a tela e o serviço de música usam os mesmos. */
class App : Application(), SingletonImageLoader.Factory {
    val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val preferencias by lazy { Preferencias(this) }
    val rede by lazy { Rede(this) }
    val banco by lazy { Banco(this) }
    private val bancoServidor by lazy { BancoServidor(this) }
    val servidor: Servidor by lazy { Servidor(this, bancoServidor, rede, escopo) { de, para -> armazem.passar(de, para) } }
    val armazem: Armazem by lazy { Armazem(this, bancoServidor, preferencias, rede, escopo, servidor::cliente) }
    val biblioteca by lazy { Biblioteca(this, banco, servidor, preferencias, escopo) }
    val ordenadas by lazy { Ordenadas(biblioteca, armazem, preferencias, escopo) }
    val tocador by lazy { Tocador(this, biblioteca, banco, preferencias, armazem, escopo, Escutas(biblioteca, servidor, preferencias, contas), rede).also {
        Widget.acompanhar(this, it)
        escopo.launch { mares.acompanhar(it.aSeguir) }
        escopo.launch { MedirCarregando.acompanhar(this@App, biblioteca, mares) }
    } }
    val contas by lazy { Contas(this, banco, rede, escopo) }
    val acervo by lazy { Acervo(this, biblioteca) }
    val mares by lazy { LeitorDeMare(this, banco, armazem) }
    val letras by lazy { Letras(this, banco, preferencias, servidor) }
    /** Aqui, e não na tela, para continuar no mesmo lugar quando o Android a recria. */
    val navegador by lazy { Navegador() }
    val artes by lazy { Artes(this) }
    val vitrine by lazy { Vitrine(biblioteca, armazem, escopo) }
    val atualizacao by lazy { Atualizacao(preferencias, rede, escopo) }

    override fun newImageLoader(context: PlatformContext) = carregadorDeCapas(this)

    /** Sem a tela (fone, carro, widget), alguém precisa mandar ler as músicas para a fila voltar. */
    fun acordar(): Tocador {
        escopo.launch {
            if (biblioteca.faixas.value == null) if (podeLerMusicas()) biblioteca.atualizar() else biblioteca.semCelular()
        }
        return tocador
    }

    /** Um arquivo que outro app mandou abrir. */
    fun abrirArquivo(uri: Uri, tipo: String?) {
        val tocador = acordar()
        escopo.launch {
            val musicas = withTimeoutOrNull(ESPERA_DA_BIBLIOTECA_MS) { biblioteca.faixas.filterNotNull().first() }.orEmpty()
            val faixa = withContext(Dispatchers.IO) { faixaDoArquivo(this@App, uri, tipo, musicas) }
                ?: return@launch navegador.recado(getString(R.string.nao_tocou, uri.lastPathSegment.orEmpty().substringAfterLast('/')))
            tocador.tocar(listOf(faixa), 0)
            navegador.player = true
        }
    }

    /** "Toque tal música", dito ao assistente. */
    fun tocarPedido(frase: String, extras: Bundle?) {
        val tocador = acordar()
        escopo.launch {
            val lista = acervo.procurar(frase, extras)
            if (lista.isEmpty()) return@launch navegador.recado(getString(R.string.nada_achado))
            tocador.tocar(lista, 0)
            navegador.player = true
        }
    }

    /** Deixa a biblioteca inteira embaralhada, pronta para tocar. `false` se não há músicas. */
    suspend fun embaralharTudo(): Boolean {
        val tocador = acordar()
        val lista = withTimeoutOrNull(ESPERA_DO_BOTAO_MS) { biblioteca.faixas.filterNotNull().first() }.orEmpty()
        if (lista.isEmpty()) return false
        tocador.tocarEmbaralhado(tocador.tocaveis(lista), ja = false)
        return true
    }

    /** Sai da conta e apaga tudo o que veio dela. Nada muda no servidor. */
    suspend fun sairDoServidor() {
        tocador.semServidor()
        armazem.apagarTudo()
        servidor.sair()
        withContext(Dispatchers.IO) { limparCapas(this@App, tudo = true) }
    }

    override fun onCreate() {
        super.onCreate()
        escopo.launch(Dispatchers.IO) { limparCapas(this@App) }
        escopo.launch(Dispatchers.IO) { runCatching { criarAtalho(this@App) } }
    }
}

val Context.app: App get() = applicationContext as App
