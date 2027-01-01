package furinar.telas

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableDoubleState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.letras.Resposta
import furinar.nucleo.Letra
import furinar.nucleo.Linha
import furinar.nucleo.RelogioLiso
import furinar.nucleo.indiceDaLinha
import furinar.nucleo.progressoDaLinha
import furinar.som.Estado
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

val EstiloLetra = TextStyle(
    fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 35.sp, letterSpacing = (-.012).em,
)
private const val PAUSA_AO_ROLAR_MS = 4_000L
internal const val TROCA_MS = 320
/** Quanto a tela espera a letra antes de mudar: a que está guardada chega bem antes. */
const val ESPERA_DA_LETRA_MS = 700L
private const val RECADO_MS = 4_000L
/** Tamanho das linhas que não estão sendo cantadas, perto da que está. */
private const val MENOR = .93f
/** Da mola que leva a letra de uma linha à outra: perto de meio segundo. */
private const val RIGIDEZ = 90f

/** A letra da faixa atual; `null` enquanto procura. */
@Composable
fun lembrarLetra(estado: Estado, tentativa: Int = 0): Resposta? {
    val app = lembrarApp()
    val faixa = estado.faixa ?: return null
    val daInternet by app.preferencias.letrasDaInternet.fluxo.collectAsStateWithLifecycle()
    var resposta by remember(faixa.chave) { mutableStateOf<Resposta?>(null) }
    val pasta by app.preferencias.pastaDeLetras.fluxo.collectAsStateWithLifecycle()
    val etiquetas = estado.etiquetas
    LaunchedEffect(faixa.chave, etiquetas == null, etiquetas?.letra, daInternet, pasta, tentativa) {
        // As etiquetas chegam logo depois da faixa; sem esperar, iria à internet à toa
        if (etiquetas == null) delay(1_500)
        resposta = app.letras.buscar(faixa, etiquetas?.letra)
    }
    return resposta
}

/** Onde a música está, em segundos, a cada quadro enquanto toca. */
@Composable
fun lembrarTempo(linhas: List<Linha>, tocando: Boolean): MutableDoubleState {
    val tocador = lembrarApp().tocador
    val tempo = remember(linhas) { mutableDoubleStateOf(tocador.posicaoMs() / 1000.0) }
    LaunchedEffect(linhas, tocando) {
        val relogio = RelogioLiso(tocador.posicaoMs() / 1000.0)
        var antes = if (tocando) withFrameNanos { it } else 0L
        while (true) {
            if (tocando) {
                val agora = withFrameNanos { it }
                tempo.doubleValue = relogio.quadro(tocador.posicaoMs() / 1000.0, (agora - antes) / 1e9 * tocador.velocidade)
                antes = agora
            } else {
                delay(250)
                tempo.doubleValue = tocador.posicaoMs() / 1000.0
            }
        }
    }
    return tempo
}

/** Sem [aoVoltar], a letra divide o palco com o vídeo: menor, e tocar nela não a troca pela capa. */
@Composable
fun LetraNoPalco(resposta: Resposta?, tocando: Boolean, aoVoltar: (() -> Unit)? = null) {
    val emVideo = aoVoltar == null
    val voltar = if (aoVoltar == null) Modifier else Modifier.clickable(
        remember { MutableInteractionSource() }, null, onClickLabel = stringResource(R.string.mostrar_capa), onClick = aoVoltar,
    )
    when (resposta) {
        null -> Box(Modifier.fillMaxSize().then(voltar))
        is Resposta.Achou -> when (val letra = resposta.letra) {
            is Letra.Sincronizada -> Sincronizada(letra.linhas, tocando, emVideo, voltar)
            is Letra.Livre -> Column(
                Modifier.fillMaxSize().then(voltar).sumindoNasPontas().verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = if (emVideo) 18.dp else 40.dp, bottom = 90.dp),
            ) {
                letra.linhas.forEach { Text(it, style = EstiloLetra.copy(fontSize = 22.sp, lineHeight = 30.sp)) }
            }
        }
        // No player, a capa fica no lugar e o RecadoDaLetra explica
        Resposta.NaoTem, Resposta.SemRede -> if (emVideo) Box(Modifier.fillMaxSize().padding(horizontal = 28.dp), Alignment.Center) {
            Text(
                stringResource(if (resposta == Resposta.NaoTem) R.string.sem_letra else R.string.letra_sem_rede),
                color = LocalCores.current.suave, textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Por que a capa está ali com a letra ligada. Some sozinho quando não há o que
 * fazer; cada novo [toque] na capa o traz de volta.
 */
@Composable
fun RecadoDaLetra(resposta: Resposta?, toque: Int, aoTentar: () -> Unit, modifier: Modifier = Modifier) {
    val cores = LocalCores.current
    val preferencia = lembrarApp().preferencias.letrasDaInternet
    val daInternet by preferencia.fluxo.collectAsStateWithLifecycle()
    val acao: Pair<Int, () -> Unit>? = when {
        resposta == Resposta.SemRede -> R.string.tentar_de_novo to aoTentar
        resposta == Resposta.NaoTem && !daInternet -> R.string.buscar_na_internet to { preferencia.valor = true }
        else -> null
    }
    var aVista by remember { mutableStateOf(false) }
    LaunchedEffect(resposta, toque, acao == null) {
        // Com a resposta logo ali, "procurando" só piscaria
        if (resposta == null) delay(ESPERA_DA_LETRA_MS)
        aVista = true
        if (resposta != null && acao == null) {
            delay(RECADO_MS)
            aVista = false
        }
    }
    AnimatedVisibility(aVista, modifier, enter = fadeIn(tween(TROCA_MS)), exit = fadeOut(tween(TROCA_MS))) {
        Row(
            Modifier.clip(CircleShape).drawBehind { drawRect(cores.fundo.copy(alpha = .8f)) }
                .then(if (acao != null) Modifier.clickable(role = Role.Button, onClick = acao.second) else Modifier)
                .heightIn(min = if (acao != null) 48.dp else 40.dp).padding(horizontal = 18.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icones.letra, null, Modifier.size(17.dp), tint = cores.suave)
            Text(
                stringResource(
                    when (resposta) {
                        null -> R.string.procurando_letra
                        Resposta.SemRede -> R.string.letra_sem_rede
                        else -> R.string.sem_letra
                    },
                ),
                Modifier.weight(1f, fill = false).padding(start = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 14.sp,
            )
            if (acao != null) Text(stringResource(acao.first), Modifier.padding(start = 12.dp), color = cores.acento, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun Sincronizada(linhas: List<Linha>, tocando: Boolean, emVideo: Boolean, voltar: Modifier) {
    val tocador = lembrarApp().tocador
    val estilo = if (emVideo) EstiloLetra.copy(fontSize = 23.sp, lineHeight = 28.sp) else EstiloLetra
    val tempo = lembrarTempo(linhas, tocando)
    val manterAcesa by lembrarApp().preferencias.telaAcesa.fluxo.collectAsStateWithLifecycle()
    val vista = LocalView.current
    // Um vídeo já cuida disso sozinho
    if (!emVideo) DisposableEffect(tocando && manterAcesa) {
        vista.keepScreenOn = tocando && manterAcesa
        onDispose { vista.keepScreenOn = false }
    }
    val atual = remember(linhas) { derivedStateOf { indiceDaLinha(linhas, tempo.doubleValue) } }
    val rolagem = rememberScrollState()
    val velocidade = remember { floatArrayOf(0f) }
    var soltoAte by remember { mutableLongStateOf(0L) }
    val topos = remember(linhas) { IntArray(linhas.size) }
    // Muda quando as linhas são medidas de novo (girar a tela, outra letra): aí a posição vale sem deslizar
    var altura by remember(linhas) { mutableIntStateOf(0) }
    var alturaPosta by remember(linhas) { mutableIntStateOf(0) }

    LaunchedEffect(rolagem) {
        rolagem.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) {
                soltoAte = Long.MAX_VALUE
                velocidade[0] = 0f
            }
            if (it is DragInteraction.Stop || it is DragInteraction.Cancel) soltoAte = System.currentTimeMillis() + PAUSA_AO_ROLAR_MS
        }
    }
    LaunchedEffect(linhas, altura, soltoAte) {
        if (altura == 0 || soltoAte == Long.MAX_VALUE) return@LaunchedEffect
        if (alturaPosta != altura) {
            rolagem.scrollTo(topos[maxOf(0, atual.value)] - topos[0])
            alturaPosta = altura
        }
        delay((soltoAte - System.currentTimeMillis()).coerceAtLeast(0))
        snapshotFlow { maxOf(0, atual.value) }.collectLatest { rolagem.deslizarAte(topos[it] - topos[0], velocidade) }
    }

    BoxWithConstraints(Modifier.fillMaxSize().then(voltar)) {
        val acima = if (emVideo) .24f else .36f
        Column(
            Modifier.fillMaxSize().sumindoNasPontas().graphicsLayer { alpha = if (alturaPosta == 0) 0f else 1f }
                .verticalScroll(rolagem)
                .padding(start = 24.dp, end = 24.dp, top = maxHeight * acima, bottom = maxHeight * (1 - acima))
                .onSizeChanged { altura = it.height },
            verticalArrangement = Arrangement.spacedBy(17.dp),
        ) {
            linhas.forEachIndexed { i, linha ->
                val quando by remember(linhas, i) { derivedStateOf { i.compareTo(atual.value) } }
                // Cheia, a linha não muda mais: nada é redesenhado até a próxima
                val cantado = remember(linhas, i) { derivedStateOf { progressoDaLinha(linhas, i, tempo.doubleValue) } }
                LinhaCantada(
                    linha.texto, quando, { cantado.value },
                    Modifier.fillMaxWidth().onPlaced { topos[i] = it.positionInParent().y.roundToInt() }
                        .clickable(remember { MutableInteractionSource() }, null) {
                            soltoAte = 0
                            tocador.irPara((linha.tempo * 1000).toLong())
                        },
                    estilo,
                )
            }
        }
    }
}

/** Desliza até [alvo] sem parar no caminho: se a linha muda no meio, segue da velocidade em que estava. */
private suspend fun ScrollState.deslizarAte(alvo: Int, velocidade: FloatArray) {
    if (value == alvo) return
    scroll {
        var antes = value.toFloat()
        animate(antes, alvo.toFloat(), velocidade[0], spring(stiffness = RIGIDEZ, visibilityThreshold = .5f)) { v, vel ->
            scrollBy(v - antes)
            antes = v
            velocidade[0] = vel
        }
        velocidade[0] = 0f
    }
}

/** [quando]: antes (-1), agora (0) ou depois (1). A linha de agora cresce e enche conforme é cantada. */
@Composable
fun LinhaCantada(texto: String, quando: Int, progresso: () -> Float, modifier: Modifier, estilo: TextStyle) {
    val cores = LocalCores.current
    var medida by remember { mutableStateOf<TextLayoutResult?>(null) }
    val apagada by animateFloatAsState(if (quando < 0) .34f else .46f, tween(TROCA_MS))
    val acesa by animateFloatAsState(if (quando == 0) 1f else 0f, tween(TROCA_MS))
    Text(
        texto.ifEmpty { "♪" },
        // Cada linha na sua camada: rolar e encher uma não redesenha as outras
        modifier.graphicsLayer {
            val t = MENOR + (1 - MENOR) * acesa
            scaleX = t
            scaleY = t
            transformOrigin = TransformOrigin(0f, .5f)
        }.drawWithContent {
            val m = medida ?: return@drawWithContent
            drawText(m, cores.texto.copy(alpha = apagada))
            if (acesa > 0f) encher(m, if (texto.isEmpty()) 1f else progresso(), cores.texto.copy(alpha = acesa))
        },
        color = cores.texto, style = estilo, onTextLayout = { medida = it },
    )
}

private fun DrawScope.encher(m: TextLayoutResult, progresso: Float, cor: Color) {
    val cantado = progresso * m.layoutInput.text.length
    for (l in 0 until m.lineCount) {
        val de = m.getLineStart(l)
        val ate = m.getLineEnd(l, visibleEnd = true)
        if (cantado <= de) break
        val c = cantado.toInt()
        val direita = m.getLineRight(l)
        // Da direita para a esquerda não dá para encher por posição: acende a linha inteira
        val x = if (c >= ate || m.getParagraphDirection(de) == ResolvedTextDirection.Rtl) size.width else {
            val a = m.getHorizontalPosition(c, true)
            val b = if (c + 1 >= ate) direita else m.getHorizontalPosition(c + 1, true)
            a + (b - a) * (cantado - c)
        }
        clipRect(0f, m.getLineTop(l), x, m.getLineBottom(l)) { drawText(m, cor) }
    }
}

private fun Modifier.sumindoNasPontas() =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(0f to Color.Transparent, .12f to Color.Black, .72f to Color.Black, .92f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }
