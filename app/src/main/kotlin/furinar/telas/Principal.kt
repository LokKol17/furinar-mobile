package furinar.telas

import android.Manifest
import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.app
import furinar.servidor.ServicoDownloads
import furinar.som.Aviso
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

val PERMISSAO_MUSICA =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

class Principal : ComponentActivity() {
    companion object {
        const val ABRIR_PLAYER = "abrir_player"
        const val EMBARALHAR = "furinar.EMBARALHAR"
    }

    private val nav get() = app.navegador

    override fun onCreate(savedInstanceState: Bundle?) {
        val barra = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(barra, barra)
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) atender(intent)
        setContent { Raiz(nav) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        atender(intent)
    }

    private fun atender(intent: Intent?) {
        // Reaberto pela lista de apps recentes, o Android repete o pedido antigo
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let { app.abrirArquivo(it, intent.type) }
            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> app.tocarPedido(intent.getStringExtra(SearchManager.QUERY).orEmpty(), intent.extras)
            EMBARALHAR -> {
                val tocador = app.acordar()
                app.escopo.launch {
                    val todas = app.biblioteca.faixas.filterNotNull().first()
                    // A fila da última vez volta antes, para dar para desfazer
                    tocador.pronta.await()
                    embaralhar(app, nav, resources, todas)
                }
            }
            else -> if (intent.getBooleanExtra(ABRIR_PLAYER, false)) nav.player = true
        }
    }
}

/** Com o celular deitado, os botões do Android e a câmera ficam dos lados. */
@Composable
fun Modifier.livreDosLados() = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

@Composable
private fun Raiz(nav: Navegador) {
    val app = lembrarApp()
    val contexto = LocalContext.current
    val recursos = LocalResources.current
    val estado by app.tocador.estado.collectAsStateWithLifecycle()
    val mostrada = estado.faixa ?: nav.sorteada
    val arte by produceState(Arte.padrao, mostrada) { value = app.artes.de(mostrada) }
    val conta by app.servidor.conta.collectAsStateWithLifecycle()

    // A permissão pode mudar nas configurações do Android
    LifecycleResumeEffect(Unit) {
        nav.permitido = contexto.podeLerMusicas()
        app.servidor.sincronizar(forcar = false)
        app.atualizacao.olhar()
        ServicoDownloads.comecar(app)
        app.escopo.launch { app.biblioteca.atualizarVideos(forcar = false) }
        onPauseOrDispose { }
    }
    LaunchedEffect(nav.permitido, conta != null) {
        if (nav.permitido) app.biblioteca.atualizar() else if (conta != null) app.biblioteca.semCelular()
    }
    LaunchedEffect(Unit) {
        app.tocador.pronta.await()
        if (nav.sorteada == null) nav.sorteada = app.biblioteca.faixas.first { !it.isNullOrEmpty() }!!.random()
    }
    LaunchedEffect(Unit) {
        app.tocador.avisos.collect {
            val texto =
                when (it) {
                    is Aviso.NaoTocou -> recursos.getString(R.string.nao_tocou, it.titulo)
                    Aviso.Desistiu -> recursos.getString(R.string.desistiu)
                    Aviso.SemRede -> recursos.getString(R.string.sem_rede)
                    Aviso.SemLogin -> recursos.getString(R.string.erro_login)
                }
            launch { nav.recado(texto) }
        }
    }

    // A página de uma playlist ou de um artista tem as cores dela; o player, sempre as da música
    val daPagina = nav.pilha.lastOrNull()?.let { nav.paletas[it] } ?: arte.paleta
    Tema(daPagina) {
        val cores = LocalCores.current
        Box(Modifier.fillMaxSize().drawBehind { drawRect(cores.fundo) }) {
            BackHandler(nav.podeVoltar) { nav.voltar() }
            // Um arquivo aberto de outro app toca mesmo sem acesso às músicas
            if (!nav.permitido && conta == null && !(nav.player && estado.faixa != null)) {
                Box(Modifier.fillMaxSize().livreDosLados()) {
                    if (nav.pilha.lastOrNull() == Destino.Servidor) TelaServidor(nav) else PrimeiraVez(nav)
                }
                return@Box
            }
            val comMini = estado.faixa != null && !(nav.aba == Aba.INICIO && nav.pilha.isEmpty() && nav.palcoNaTela)
            // Deitado, a altura é pouca: as duas barras ficam lado a lado
            val baixa = LocalConfiguration.current.run { screenWidthDp > screenHeightDp && screenHeightDp < 480 }
            Column(Modifier.fillMaxSize().livreDosLados()) {
                Box(Modifier.weight(1f).fillMaxWidth()) { Conteudo(nav, arte) }
                if (baixa && comMini) {
                    Row(Modifier.drawBehind { drawRect(cores.fundoAgua) }.navigationBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
                        MiniPlayer(nav, estado, Modifier.weight(1f))
                        BarraDeAbas(nav, Modifier.width(312.dp))
                    }
                } else {
                    AnimatedVisibility(comMini) { MiniPlayer(nav, estado) }
                    BarraDeAbas(nav)
                }
            }
            AnimatedVisibility(
                nav.player && estado.faixa != null,
                enter = slideInVertically(tween(320)) { it }, exit = slideOutVertically(tween(260)) { it },
            ) { Tema(arte.paleta) { TelaPlayer(nav, arte) } }
            Tema(if (nav.player) arte.paleta else daPagina) { Folhas(nav) }
            SnackbarHost(
                nav.recados,
                if (nav.player) Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 50.dp)
                else Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (comMini && !baixa) 150.dp else 82.dp),
            ) { Snackbar(it, containerColor = cores.texto, contentColor = cores.fundo, actionColor = cores.alto) }
        }
    }
}

@Composable
private fun Conteudo(nav: Navegador, arte: Arte) {
    val guardadas = rememberSaveableStateHolder()
    AnimatedContent(
        Triple(nav.aba, nav.pilha.size, nav.pilha.lastOrNull()),
        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) },
        label = "tela",
    ) { (aba, _, destino) ->
        guardadas.SaveableStateProvider("$aba/${destino ?: ""}") {
            when (destino) {
                null -> when (aba) {
                    Aba.INICIO -> TelaInicio(nav, arte)
                    Aba.BIBLIOTECA -> TelaBiblioteca(nav)
                    Aba.BUSCAR -> TelaBusca(nav)
                }
                Destino.Configuracoes -> TelaConfiguracoes(nav)
                Destino.Servidor -> TelaServidor(nav)
                Destino.Contas -> TelaContas(nav)
                Destino.Videos -> TelaVideos(nav)
                Destino.Permissao -> PrimeiraVez(nav)
                is Destino.Retrospectiva -> TelaRetrospectiva(nav, destino)
                else -> TelaGrupo(nav, destino)
            }
        }
    }
}

fun android.content.Context.podeLerMusicas() =
    ContextCompat.checkSelfPermission(this, PERMISSAO_MUSICA) == PackageManager.PERMISSION_GRANTED
