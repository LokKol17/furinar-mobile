package furinar.telas

import android.content.pm.ActivityInfo
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.biblioteca.Faixa
import furinar.letras.Resposta
import furinar.nucleo.Letra
import furinar.nucleo.Linha
import furinar.nucleo.formatarTempo
import furinar.nucleo.indiceDaLinha
import furinar.nucleo.progressoDaLinha
import furinar.som.Estado
import kotlinx.coroutines.delay

private const val CONTROLES_MS = 3_000L
/** Quanto antes a próxima linha aparece quando não há nenhuma sendo cantada. */
private const val VEM_AI_S = 4.0

/** Decodifica a imagem só enquanto há quem veja, e deixa a tela acesa enquanto toca. */
@Composable
fun VendoVideo(tocando: Boolean) {
    val tocador = lembrarApp().tocador
    val vista = LocalView.current
    LifecycleStartEffect(Unit) {
        tocador.mostrarVideo(true)
        onStopOrDispose { tocador.mostrarVideo(false) }
    }
    DisposableEffect(tocando) {
        vista.keepScreenOn = tocando
        onDispose { vista.keepScreenOn = false }
    }
}

/** A imagem do vídeo que está tocando, inteira, no meio do espaço que houver. */
@Composable
private fun Imagem(estado: Estado, arte: Arte, modifier: Modifier) {
    val player by lembrarApp().tocador.principal.collectAsStateWithLifecycle()
    BoxWithConstraints(modifier, Alignment.Center) {
        if (estado.semImagem) {
            Text(
                stringResource(R.string.video_sem_imagem), Modifier.widthIn(max = 420.dp).padding(28.dp),
                color = Color.White.copy(alpha = .75f), textAlign = TextAlign.Center,
            )
            return@BoxWithConstraints
        }
        val formato = estado.formato(arte)
        val largura = minOf(maxWidth, maxHeight * formato)
        AndroidView(
            { TextureView(it) }, Modifier.size(largura, largura / formato),
            update = { player.setVideoTextureView(it) }, onRelease = { player.clearVideoTextureView(it) },
        )
        // Até o vídeo abrir: um quadro dele, por cima do último quadro do anterior
        if (estado.proporcao == 0f) Box(Modifier.size(largura, largura / formato).background(Color.Black)) {
            arte.capa?.let { Image(it, null, Modifier.fillMaxSize()) }
        }
    }
}

/** Largura ÷ altura; antes de o vídeo abrir, a da miniatura dele. */
private fun Estado.formato(arte: Arte) = proporcao.takeIf { it > 0f } ?: arte.capa?.let { it.width.toFloat() / it.height } ?: (16f / 9)

/** Em pé: o vídeo de ponta a ponta e, se ligada, a letra logo abaixo. */
@Composable
fun VideoNoPalco(nav: Navegador, estado: Estado, arte: Arte, comLetra: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().padding(top = 50.dp)) {
        val altura = minOf(maxWidth / estado.formato(arte), if (comLetra) maxHeight * .6f else maxHeight - ALTURA_MARE)
        Column(Modifier.fillMaxSize(), if (comLetra) Arrangement.Top else Arrangement.Center) {
            Box(
                Modifier.fillMaxWidth().height(altura)
                    .clickable(remember { MutableInteractionSource() }, null, onClickLabel = stringResource(R.string.tela_cheia)) { nav.telaCheia = true },
            ) {
                Imagem(estado, arte, Modifier.fillMaxSize().background(Color.Black.copy(alpha = .35f)))
                Botao(Icones.telaCheia, stringResource(R.string.tela_cheia), Modifier.align(Alignment.BottomEnd).padding(6.dp), cor = Color.White) { nav.telaCheia = true }
            }
            if (comLetra) Box(Modifier.weight(1f).fillMaxWidth()) { LetraNoPalco(lembrarLetra(estado), estado.tocando) }
            else Spacer(Modifier.height(ALTURA_MARE))
        }
    }
}

/** Só o vídeo e a letra; um toque traz os controles, que somem sozinhos. */
@Composable
fun VideoCheio(nav: Navegador, estado: Estado, arte: Arte, mare: FloatArray?) {
    val app = lembrarApp()
    val tocador = app.tocador
    val cores = LocalCores.current
    val comLetra by app.preferencias.letraNoVideo.fluxo.collectAsStateWithLifecycle()
    val posicao = lembrarPosicao(tocador, estado.faixa, estado.tocando)
    var controles by remember { mutableStateOf(true) }
    var arrasto by remember { mutableStateOf<Float?>(null) }
    var toques by remember { mutableIntStateOf(0) }
    // Quem usa leitor de tela pode pedir mais tempo ao Android
    val tempo = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(CONTROLES_MS, true, true, true) ?: CONTROLES_MS
    LaunchedEffect(controles, estado.tocando, arrasto != null, toques) {
        if (controles && estado.tocando && arrasto == null) {
            delay(tempo)
            controles = false
        }
    }
    BackHandler { nav.sairDaTelaCheia() }
    SemBarras(deitar = nav.telaCheia && estado.formato(arte) > 1f)

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, null, onClickLabel = stringResource(R.string.mostrar_controles)) { controles = !controles },
    ) {
        Imagem(estado, arte, Modifier.fillMaxSize())
        AnimatedVisibility(controles, Modifier.fillMaxSize(), enter = fadeIn(tween(180)), exit = fadeOut(tween(350))) {
            Box(
                Modifier.fillMaxSize().drawBehind {
                    drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = .62f), .34f to Color.Transparent, .5f to Color.Transparent, 1f to cores.fundoAgua))
                },
            )
        }
        if (comLetra) LetraSobreVideo(estado, Modifier.align(Alignment.BottomCenter).padding(bottom = 104.dp).widthIn(max = 760.dp).padding(horizontal = 24.dp))
        AnimatedVisibility(controles, Modifier.fillMaxSize(), enter = fadeIn(tween(180)), exit = fadeOut(tween(350))) {
            Box(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Botao(Icones.desce, stringResource(R.string.fechar_player), cor = Color.White) { nav.sairDaTelaCheia(); nav.player = false }
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(estado.faixa?.titulo.orEmpty(), color = Color.White, style = TituloSecao.copy(fontSize = 19.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        estado.faixa?.artista?.let { Text(it, color = Color.White.copy(alpha = .7f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    Botao(Icones.letra, stringResource(if (comLetra) R.string.esconder_letra else R.string.mostrar_letra), cor = if (comLetra) cores.acento else Color.White) {
                        app.preferencias.letraNoVideo.valor = !comLetra
                        toques++
                    }
                    Botao(Icones.telaNormal, stringResource(R.string.sair_tela_cheia), cor = Color.White, aoTocar = nav::sairDaTelaCheia)
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 8.dp)) {
                    val duracao = estado.duracaoMs
                    BarraMare(
                        mare = mare,
                        fracao = { if (duracao > 0) (posicao.longValue.toFloat() / duracao).coerceIn(0f, 1f) else 0f },
                        duracaoMs = duracao,
                        aoArrastar = { arrasto = it },
                        aoBuscar = {
                            val ms = (it * duracao).toLong()
                            posicao.longValue = ms
                            tocador.irPara(ms)
                        },
                    )
                    Row(
                        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 28.dp),
                        Arrangement.SpaceBetween, Alignment.CenterVertically,
                    ) {
                        TempoNoVideo { arrasto?.let { it * duracao }?.toLong() ?: posicao.longValue }
                        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                            Botao(Icones.anterior, stringResource(R.string.anterior), cor = Color.White) { toques++; tocador.anterior() }
                            Box(contentAlignment = Alignment.Center) {
                                AnelDeEspera(estado.carregando, Color.White)
                                Botao(
                                    if (estado.tocando) Icones.pausar else Icones.tocar, stringResource(if (estado.tocando) R.string.pausar else R.string.tocar),
                                    cor = Color.White, tamanho = 32.dp,
                                ) { toques++; tocador.alternar() }
                            }
                            Botao(Icones.proxima, stringResource(R.string.proxima), cor = Color.White) { toques++; tocador.proxima() }
                        }
                        TempoNoVideo { duracao }
                    }
                }
            }
        }
    }
}

@Composable
private fun TempoNoVideo(ms: () -> Long) =
    Text(formatarTempo(ms() / 1000), Modifier.widthIn(min = 52.dp), color = Color.White.copy(alpha = .75f), fontSize = 13.sp, style = Tabular)

/** Esconde as barras do Android. Com [deitar], vira a tela mesmo com o celular em pé. */
@Composable
private fun SemBarras(deitar: Boolean) {
    val tela = LocalActivity.current ?: return
    val vista = LocalView.current
    DisposableEffect(tela) {
        val barras = WindowCompat.getInsetsController(tela.window, vista)
        barras.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        barras.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { barras.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(tela, deitar) {
        if (deitar) tela.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { tela.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
}

private val SOMBRA = Shadow(Color.Black.copy(alpha = .75f), blurRadius = 14f)

/** A linha de agora, enchendo conforme é cantada, e a próxima. */
@Composable
private fun LetraSobreVideo(estado: Estado, modifier: Modifier) {
    val linhas = ((lembrarLetra(estado) as? Resposta.Achou)?.letra as? Letra.Sincronizada)?.linhas ?: return
    val tempo = lembrarTempo(linhas, estado.tocando)
    val atual by remember(linhas) { derivedStateOf { indiceDaLinha(linhas, tempo.doubleValue) } }
    AnimatedContent(
        atual, modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter,
        transitionSpec = {
            (slideInVertically(tween(TROCA_MS)) { it / 3 } + fadeIn(tween(TROCA_MS)))
                .togetherWith(slideOutVertically(tween(TROCA_MS)) { -it / 3 } + fadeOut(tween(TROCA_MS / 2)))
                .using(SizeTransform(clip = false))
        },
    ) { i ->
        val agora = linhas.getOrNull(i)?.texto.orEmpty()
        val seguinte: Linha? = linhas.getOrNull(i + 1)?.takeIf { it.texto.isNotEmpty() }
        val vem by remember(seguinte) { derivedStateOf { seguinte != null && seguinte.tempo - tempo.doubleValue < VEM_AI_S } }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (agora.isNotEmpty()) {
                LinhaCantada(
                    agora, 0, { progressoDaLinha(linhas, i, tempo.doubleValue) }, Modifier.fillMaxWidth(),
                    EstiloLetra.copy(fontSize = 28.sp, lineHeight = 33.sp, textAlign = TextAlign.Center, shadow = SOMBRA),
                )
            }
            if (seguinte != null && (agora.isNotEmpty() || vem)) {
                Text(
                    seguinte.texto, Modifier.fillMaxWidth(), Color.White.copy(alpha = .72f),
                    style = EstiloLetra.copy(fontSize = 19.sp, lineHeight = 24.sp, textAlign = TextAlign.Center, shadow = SOMBRA),
                )
            }
        }
    }
}

/** O desenho da barra, para quando só o vídeo está na tela. */
@Composable
fun lembrarMare(faixa: Faixa?): FloatArray? {
    val app = lembrarApp()
    // A do servidor só dá para medir depois de chegar inteira
    val guardadas by app.armazem.guardadas.collectAsStateWithLifecycle()
    val inteira = faixa != null && (faixa.noCelular || guardadas[faixa.remota?.id]?.completa == true)
    val mare by produceState<FloatArray?>(null, faixa, inteira) {
        value = null
        value = faixa?.let { app.mares.ler(it) }
    }
    return mare
}

// ---- as listas ----

/** Abre o seletor de pastas do Android e guarda a escolhida. */
@Composable
fun lembrarEscolhaDeVideos(): () -> Unit {
    val app = lembrarApp()
    val contexto = LocalContext.current
    val escolher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            guardarAcesso(contexto, uri)
            app.preferencias.pastasDeVideo.valor += uri.toString()
        }
    }
    return { runCatching { escolher.launch(PASTA_MUSICA) } }
}

/** A guia e a tela Vídeos. */
@Composable
fun ListaDeVideos(nav: Navegador) {
    val app = lembrarApp()
    val pastas by app.preferencias.pastasDeVideo.fluxo.collectAsStateWithLifecycle()
    val videos by app.biblioteca.videos.collectAsStateWithLifecycle()
    val escolher = lembrarEscolhaDeVideos()
    val lista = videos
    when {
        pastas.isEmpty() -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Vazio(stringResource(R.string.videos_onde), stringResource(R.string.videos_onde_texto)) { BotaoCheio(stringResource(R.string.escolher_pasta), aoTocar = escolher) }
        }
        lista == null -> Unit
        lista.isEmpty() -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Vazio(stringResource(R.string.sem_videos), stringResource(R.string.sem_videos_dica)) {
                BotaoCheio(stringResource(R.string.outra_pasta), forte = false, aoTocar = escolher)
            }
        }
        else -> ListaDeFaixas(nav, lista)
    }
}

@Composable
fun TelaVideos(nav: Navegador) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopoComVolta(nav, stringResource(R.string.videos))
        ListaDeVideos(nav)
    }
}
