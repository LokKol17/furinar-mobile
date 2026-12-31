package furinar.telas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.biblioteca.Playlist
import furinar.som.NaFila
import kotlinx.coroutines.launch

/** Arrastar um item: a ordem muda só na tela, e vale quando o dedo solta. */
@Stable
private class Arrasto(val lista: LazyListState, inicial: List<NaFila>) {
    var ordem by mutableStateOf(inicial)
    var chave by mutableStateOf<Long?>(null)
    var desvio by mutableFloatStateOf(0f)

    fun mover(dy: Float) {
        desvio += dy
        val visiveis = lista.layoutInfo.visibleItemsInfo
        val este = visiveis.firstOrNull { it.key == chave } ?: return
        val meio = este.offset + desvio + este.size / 2f
        val outro = visiveis.firstOrNull { it.key != chave && meio >= it.offset && meio < it.offset + it.size } ?: return
        val de = ordem.indexOfFirst { it.chave == chave }
        val para = ordem.indexOfFirst { it.chave == outro.key }
        if (de < 0 || para < 0) return
        // A lista se guia pela chave do primeiro item: se ele troca de lugar, ela iria atrás
        if (minOf(este.index, outro.index) <= lista.firstVisibleItemIndex) lista.requestScrollToItem(lista.firstVisibleItemIndex, lista.firstVisibleItemScrollOffset)
        ordem = ordem.toMutableList().apply { add(para, removeAt(de)) }
        desvio += este.offset - (if (para > de) outro.offset + outro.size - este.size else outro.offset)
    }

    /** Quanto a lista precisa rolar para o item não sair pela borda. */
    fun sobra(margem: Float): Float {
        val este = lista.layoutInfo.visibleItemsInfo.firstOrNull { it.key == chave } ?: return 0f
        val cima = este.offset + desvio - lista.layoutInfo.viewportStartOffset
        val baixo = lista.layoutInfo.viewportEndOffset - (este.offset + desvio + este.size)
        return when {
            cima < margem -> cima - margem
            baixo < margem -> margem - baixo
            else -> 0f
        }.coerceIn(-margem, margem)
    }
}

@Composable
fun FolhaFila() {
    val app = lembrarApp()
    val tocador = app.tocador
    val estado by tocador.estado.collectAsStateWithLifecycle()
    val continuar by app.preferencias.continuarTocando.fluxo.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.fila), Modifier.weight(1f), style = TituloSecao)
        Etiqueta(stringResource(R.string.continuar_tocando), continuar) { app.preferencias.continuarTocando.valor = !continuar }
    }
    ListaDeArrastar(
        estado.fila, estado.posicao, aoMover = { chave, para -> tocador.mover(chave, para); tocador.estado.value.fila },
        aoTocar = tocador::irParaFila, aoTirar = tocador::tirarDaFila,
    )
}

/** As faixas de uma playlist, para mudar a ordem. Cada faixa solta já fica guardada. */
@Composable
fun FolhaDaOrdem(playlist: Playlist) {
    val app = lembrarApp()
    val porChave by app.biblioteca.porChave.collectAsStateWithLifecycle()
    var faixas by remember { mutableStateOf(playlist.chaves.mapIndexedNotNull { i, k -> porChave[k]?.let { NaFila(i.toLong(), it, i) } }) }
    Text(
        playlist.nome, Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp), style = TituloSecao,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    ListaDeArrastar(faixas, -1, aoMover = { chave, para ->
        val levada = faixas.first { it.chave == chave }
        val nova = (faixas - levada).toMutableList().apply { add(para, levada) }
        if (nova != faixas) {
            faixas = nova
            // O que não está na biblioteca não aparece aqui, e fica onde estava
            app.escopo.launch { app.biblioteca.ordenar(playlist.id, nova.map { playlist.chaves[it.original] }) }
        }
        nova
    })
}

/** [aoMover] recebe a chave e o lugar novo, e devolve como a lista ficou. */
@Composable
private fun ListaDeArrastar(
    itens: List<NaFila>, posicao: Int, aoMover: (Long, Int) -> List<NaFila>, aoTocar: ((Long) -> Unit)? = null, aoTirar: ((Long) -> Unit)? = null,
) {
    val lista = rememberLazyListState(initialFirstVisibleItemIndex = (posicao - 1).coerceAtLeast(0))
    val arrasto = remember { Arrasto(lista, itens) }
    val atual = itens.getOrNull(posicao)?.chave
    val suave = MaterialTheme.colorScheme.onSurfaceVariant
    val mover by rememberUpdatedState(aoMover)
    val itensAgora by rememberUpdatedState(itens)
    // A fila mudou por outro motivo (uma faixa entrou, o aleatório): vale a nova
    LaunchedEffect(itens) { if (arrasto.chave == null) arrasto.ordem = itens }

    val margem = with(LocalDensity.current) { 40.dp.toPx() }
    LaunchedEffect(arrasto.chave) {
        while (arrasto.chave != null) {
            withFrameNanos { }
            val sobra = arrasto.sobra(margem)
            if (sobra != 0f) arrasto.mover(lista.scrollBy(sobra / 5))
        }
    }

    LazyColumn(state = lista, contentPadding = PaddingValues(bottom = 12.dp)) {
        val onde = arrasto.ordem.indexOfFirst { it.chave == atual }
        itemsIndexed(arrasto.ordem, key = { _, n -> n.chave }) { i, n ->
            val esta = n.chave == atual
            val levada = n.chave == arrasto.chave
            val subir = stringResource(R.string.subir_na_fila)
            val descer = stringResource(R.string.descer_na_fila)
            Row(
                (if (levada) Modifier.zIndex(1f).graphicsLayer { translationY = arrasto.desvio } else Modifier.animateItem())
                    .fillMaxWidth()
                    .background(if (levada) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable(aoTocar != null) { aoTocar?.invoke(n.chave) }
                    .semantics {
                        customActions = listOfNotNull(
                            if (i > 0) CustomAccessibilityAction(subir) { mover(n.chave, i - 1); true } else null,
                            if (i < arrasto.ordem.lastIndex) CustomAccessibilityAction(descer) { mover(n.chave, i + 1); true } else null,
                        )
                    }
                    .heightIn(min = 60.dp).padding(start = 8.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(44.dp, 48.dp).pointerInput(n.chave) {
                        detectDragGestures(
                            onDragStart = { arrasto.desvio = 0f; arrasto.chave = n.chave },
                            onDragEnd = {
                                val para = arrasto.ordem.indexOfFirst { it.chave == n.chave }
                                arrasto.chave = null
                                arrasto.ordem = mover(n.chave, para)
                            },
                            onDragCancel = { arrasto.chave = null; arrasto.ordem = itensAgora },
                        ) { toque, d -> toque.consume(); arrasto.mover(d.y) }
                    },
                    Alignment.Center,
                ) { Icon(Icones.arrastar, null, Modifier.size(20.dp), tint = suave) }
                Miniatura(n.faixa, Modifier.size(44.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        n.faixa.titulo, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (esta) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (esta) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = if (i < onde) .6f else 1f),
                    )
                    Text((n.faixa.artista ?: stringResource(R.string.artista_desconhecido)).let { if (n.sugerida) stringResource(R.string.sugerida, it) else it }, color = suave, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!esta && aoTirar != null) Botao(Icones.fechar, stringResource(R.string.tirar_da_fila, n.faixa.titulo), cor = suave, tamanho = 19.dp) { aoTirar(n.chave) }
            }
        }
    }
}
