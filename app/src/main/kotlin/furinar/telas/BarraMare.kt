package furinar.telas

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import furinar.R
import furinar.nucleo.formatarTempo

/** Da linha d'água para cima, até onde a maré alcança. */
val ALTURA_MARE = 44.dp
/** A crista mais alta, contada da linha d'água. */
val CRISTA = 40.dp
/** Da linha para baixo, só para a gota e o dedo. */
private val ABAIXO = 24.dp

/**
 * A barra de progresso: o volume da música inteira desenhado na superfície da
 * água. Sem [mare], uma linha lisa que funciona do mesmo jeito. [fracao] é
 * lida ao desenhar, para o avanço não refazer a tela.
 *
 * Com [agua], que pinta a partir do canto de cima da barra, a onda é a mesma
 * água que continua embaixo dela; sem, é só translúcida. Com [soMostra], não
 * tem a gota nem responde ao toque.
 */
@Composable
fun BarraMare(
    mare: FloatArray?,
    fracao: () -> Float,
    duracaoMs: Long,
    aoArrastar: (Float?) -> Unit,
    aoBuscar: (Float) -> Unit,
    modifier: Modifier = Modifier,
    soMostra: Boolean = false,
    agua: (DrawScope.() -> Unit)? = null,
) {
    val cores = LocalCores.current
    val pintar by rememberUpdatedState(agua)
    val buscar by rememberUpdatedState(aoBuscar)
    val avisar by rememberUpdatedState(aoArrastar)
    var arrasto by remember { mutableStateOf<Float?>(null) }
    var largura by remember { mutableIntStateOf(0) }
    val posicao = { arrasto ?: fracao() }

    // Sobe quando fica pronta. Com as animações do Android desligadas, aparece direto
    val subida = remember(mare) { Animatable(0f) }
    LaunchedEffect(mare) { if (mare != null) subida.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }

    val nome = stringResource(R.string.posicao_na_musica)
    val segundos by remember(duracaoMs) { derivedStateOf { (posicao() * duracaoMs / 1000).toLong() } }
    val falado = stringResource(R.string.tempo_de, formatarTempo(segundos), formatarTempo(duracaoMs / 1000))

    Box(
        modifier
            .fillMaxWidth()
            .height(ALTURA_MARE + ABAIXO)
            .onSizeChanged { largura = it.width }
            .then(
                if (soMostra) Modifier
                else Modifier
                    .systemGestureExclusion()
                    .semantics {
                        contentDescription = nome
                        stateDescription = falado
                        progressBarRangeInfo = ProgressBarRangeInfo(if (duracaoMs > 0) segundos * 1000f / duracaoMs else 0f, 0f..1f)
                        setProgress { buscar(it.coerceIn(0f, 1f)); true }
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val dedo = awaitFirstDown()
                            fun em(x: Float) = (x / size.width).coerceIn(0f, 1f)
                            fun mudar(v: Float?) { arrasto = v; avisar(v) }
                            mudar(em(dedo.position.x))
                            val soltou = horizontalDrag(dedo.id) {
                                mudar(em(it.position.x))
                                it.consume()
                            }
                            if (soltou) arrasto?.let(buscar)
                            mudar(null)
                        }
                    },
            ),
    ) {
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val linha = ALTURA_MARE.toPx()
                val alto = CRISTA.toPx()
                val w = size.width
                val contorno = Path()
                val corpo = Path()
                var desenhada = -1f
                val gota = PathParser().parsePathString(FORMA_DA_GOTA).toPath()
                val borda = 11.dp.toPx() // a gota nunca sai pela metade
                val fino = Stroke(2.dp.toPx(), join = StrokeJoin.Round)
                val grosso = Stroke(3.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                // O que já tocou acende a água perto da superfície, e some no fundo
                val brilho = Brush.verticalGradient(
                    0f to cores.acento.copy(alpha = .55f), .6f to cores.acento.copy(alpha = .22f), 1f to cores.acento.copy(alpha = 0f),
                    startY = linha - alto, endY = size.height,
                )
                onDrawBehind {
                    val x = posicao() * w
                    val molhar = pintar
                    if (mare != null) {
                        if (subida.value != desenhada) {
                            desenhada = subida.value
                            contorno.rewind()
                            corpo.rewind()
                            corpo.moveTo(0f, linha + 1)
                            mare.forEachIndexed { i, v ->
                                val px = w * i / (mare.size - 1)
                                val py = linha - alto * v * desenhada
                                if (i == 0) contorno.moveTo(px, py) else contorno.lineTo(px, py)
                                corpo.lineTo(px, py)
                            }
                            corpo.lineTo(w, linha + 1)
                            corpo.close()
                        }
                        if (molhar != null) clipPath(corpo) { molhar() } else drawPath(corpo, cores.agua.copy(alpha = .5f))
                        drawPath(contorno, cores.texto.copy(alpha = .36f), style = fino)
                        clipRect(right = x) {
                            drawPath(corpo, brilho)
                            if (molhar != null) drawRect(brilho, Offset(0f, linha + 1), Size(w, size.height - linha - 1))
                            drawPath(contorno, cores.acento, style = grosso)
                        }
                        if (molhar == null) drawLine(cores.texto.copy(alpha = .22f), Offset(0f, linha), Offset(w, linha), 1.dp.toPx())
                    } else {
                        drawLine(cores.texto.copy(alpha = .36f), Offset(x, linha), Offset(w, linha), 2.dp.toPx())
                        drawLine(cores.acento, Offset(0f, linha), Offset(x, linha), 3.6.dp.toPx(), StrokeCap.Round)
                    }
                    if (!soMostra) translate(x.coerceIn(borda, maxOf(borda, w - borda)), linha + 1.dp.toPx()) {
                        scale(density * if (arrasto != null) 1.25f else 1f, pivot = Offset.Zero) { drawPath(gota, cores.texto) }
                    }
                }
            },
        )
        if (arrasto != null) {
            Text(
                formatarTempo(segundos),
                Modifier
                    .offset {
                        val meio = 28.dp.roundToPx()
                        IntOffset(((arrasto ?: 0f) * largura).toInt().coerceIn(meio, (largura - meio).coerceAtLeast(meio)) - meio, (-22).dp.roundToPx())
                    }
                    .background(cores.texto, RoundedCornerShape(8.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                color = cores.fundo,
                fontSize = 15.sp,
                style = Tabular,
            )
        }
    }
}
