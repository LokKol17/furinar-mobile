package furinar.telas

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

private const val MUITOS = 60
private const val SOME_EM_MS = 1_200L

@Composable
fun BoxScope.RolagemRapida(lista: LazyListState, rotulo: (Int) -> String?) =
    Alca(lista, { lista.layoutInfo.totalItemsCount }, { lista.layoutInfo.visibleItemsInfo.size }, { lista.firstVisibleItemIndex }, lista::scrollToItem, rotulo)

@Composable
fun BoxScope.RolagemRapida(grade: LazyGridState, rotulo: (Int) -> String?) =
    Alca(grade, { grade.layoutInfo.totalItemsCount }, { grade.layoutInfo.visibleItemsInfo.size }, { grade.firstVisibleItemIndex }, grade::scrollToItem, rotulo)

/** A alça que aparece ao rolar uma lista comprida e leva a qualquer ponto dela. */
@Composable
private fun BoxScope.Alca(
    rolagem: ScrollableState, total: () -> Int, visiveis: () -> Int, primeira: () -> Int, ir: suspend (Int, Int) -> Unit, rotulo: (Int) -> String?,
) {
    val comprida by remember(rolagem) { derivedStateOf { total() > MUITOS } }
    if (!comprida) return
    var arrastando by remember { mutableStateOf<Float?>(null) }
    var aVista by remember { mutableStateOf(false) }
    val nome by rememberUpdatedState(rotulo)
    val mexendo = rolagem.isScrollInProgress || arrastando != null
    LaunchedEffect(mexendo) {
        if (mexendo) aVista = true else { delay(SOME_EM_MS); aVista = false }
    }
    val alfa by animateFloatAsState(if (aVista) 1f else 0f, tween(200))
    fun ultimo() = (total() - visiveis()).coerceAtLeast(1)
    LaunchedEffect(rolagem) {
        snapshotFlow { arrastando?.let { (it * ultimo()).roundToInt() } }.filterNotNull().collectLatest { ir(it, 0) }
    }

    BoxWithConstraints(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(140.dp).padding(vertical = 8.dp).graphicsLayer { alpha = alfa }.clearAndSetSemantics {}) {
        val curso = with(LocalDensity.current) { (maxHeight - 52.dp).toPx() }.coerceAtLeast(1f)
        val fracao = { arrastando ?: (primeira().toFloat() / ultimo()).coerceIn(0f, 1f) }
        // Escondida, não rouba o toque dos botões da lista
        if (aVista || alfa > 0f) Box(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (fracao() * curso).roundToInt()) }.size(32.dp, 52.dp)
                .systemGestureExclusion()
                .pointerInput(rolagem, curso) {
                    detectVerticalDragGestures(
                        onDragStart = { arrastando = (primeira().toFloat() / ultimo()).coerceIn(0f, 1f) },
                        onDragEnd = { arrastando = null }, onDragCancel = { arrastando = null },
                    ) { toque, dy ->
                        toque.consume()
                        arrastando = ((arrastando ?: 0f) + dy / curso).coerceIn(0f, 1f)
                    }
                },
            Alignment.CenterEnd,
        ) { Box(Modifier.padding(end = 5.dp).size(if (arrastando != null) 8.dp else 5.dp, 44.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) }
        val letra = if (arrastando != null) nome(primeira()) else null
        if (letra != null) Box(
            Modifier.align(Alignment.TopEnd).padding(end = 46.dp).offset { IntOffset(0, (fracao() * curso).roundToInt()) }
                .size(52.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
            Alignment.Center,
        ) { Text(letra, color = MaterialTheme.colorScheme.onPrimary, style = TituloSecao.copy(fontSize = 24.sp)) }
    }
}
