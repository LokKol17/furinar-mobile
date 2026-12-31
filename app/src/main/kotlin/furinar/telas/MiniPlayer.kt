package furinar.telas

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import furinar.R
import furinar.som.Estado

@Composable
fun MiniPlayer(nav: Navegador, estado: Estado, modifier: Modifier = Modifier) {
    val tocador = lembrarApp().tocador
    val cores = LocalCores.current
    val faixa = estado.faixa ?: return
    val posicao = lembrarPosicao(tocador, faixa, estado.tocando)
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(cores.agua, cores.fundoAgua)))
                val x = if (estado.duracaoMs > 0) size.width * (posicao.longValue.toFloat() / estado.duracaoMs).coerceIn(0f, 1f) else 0f
                drawLine(cores.texto.copy(alpha = .3f), Offset(0f, 0f), Offset(size.width, 0f), 2.dp.toPx())
                drawLine(cores.acento, Offset(0f, 0f), Offset(x, 0f), 4.dp.toPx(), StrokeCap.Round)
            }
            .draggable(
                rememberDraggableState { if (it < -6) nav.player = true }, Orientation.Vertical,
            )
            .clickable(onClickLabel = stringResource(R.string.abrir_player)) { nav.player = true }
            .heightIn(min = 72.dp)
            .padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Miniatura(faixa, Modifier.size(if (faixa.video) 84.dp else 48.dp, 48.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(faixa.titulo, fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                faixa.artista ?: stringResource(R.string.artista_desconhecido),
                color = cores.suave, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(contentAlignment = Alignment.Center) {
            AnelDeEspera(estado.carregando, cores.acento)
            Botao(
                if (estado.tocando) Icones.pausar else Icones.tocar, stringResource(if (estado.tocando) R.string.pausar else R.string.tocar),
                tamanho = 26.dp, aoTocar = tocador::alternar,
            )
        }
        Botao(Icones.proxima, stringResource(R.string.proxima), aoTocar = tocador::proxima)
    }
}

@Composable
fun BarraDeAbas(nav: Navegador, modifier: Modifier = Modifier) {
    val cores = LocalCores.current
    Row(
        modifier.fillMaxWidth().drawBehind { drawRect(cores.fundoAgua) }.navigationBarsPadding().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        listOf(
            Triple(Aba.INICIO, Icones.casa, R.string.inicio),
            Triple(Aba.BIBLIOTECA, Icones.biblioteca, R.string.biblioteca),
            Triple(Aba.BUSCAR, Icones.busca, R.string.buscar),
        ).forEach { (aba, icone, texto) ->
            val ligada = nav.aba == aba
            val cor = if (ligada) cores.acento else cores.suave
            Column(
                Modifier.clip(CantoCartao).selectable(ligada, role = Role.Tab) { nav.irPara(aba) }
                    .widthIn(min = 96.dp).padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(icone, null, Modifier.size(24.dp), tint = cor)
                Text(stringResource(texto), color = cor, fontSize = 12.5.sp, maxLines = 1, fontWeight = if (ligada) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}
