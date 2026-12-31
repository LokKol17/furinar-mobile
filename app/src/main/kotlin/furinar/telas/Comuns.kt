package furinar.telas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import furinar.App
import furinar.R
import furinar.app
import furinar.biblioteca.Faixa
import furinar.nucleo.formatarTempo
import furinar.servidor.Guardada
import furinar.som.Tocador
import kotlinx.coroutines.delay

/** Algarismos da mesma largura, para o tempo não tremer. */
val Tabular = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun lembrarApp(): App = LocalContext.current.app

/** Onde a música está, atualizada só com a tela visível. */
@Composable
fun lembrarPosicao(tocador: Tocador, faixa: Faixa?, tocando: Boolean): MutableLongState {
    val posicao = remember { mutableLongStateOf(tocador.posicaoMs()) }
    val dono = LocalLifecycleOwner.current
    LaunchedEffect(faixa, tocando) {
        dono.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                posicao.longValue = tocador.posicaoMs()
                delay(if (tocando) 200 else 500)
            }
        }
    }
    return posicao
}

@Composable
fun Botao(icone: ImageVector, texto: String, modifier: Modifier = Modifier, cor: Color = MaterialTheme.colorScheme.onSurface, tamanho: Dp = 24.dp, aoTocar: () -> Unit) {
    IconButton(aoTocar, modifier.size(48.dp)) { Icon(icone, texto, Modifier.size(tamanho), tint = cor) }
}

/** Um anel em volta do botão de tocar quando o som demora a chegar. */
@Composable
fun BoxScope.AnelDeEspera(carregando: Boolean, cor: Color) {
    var mostrar by remember { mutableStateOf(false) }
    LaunchedEffect(carregando) {
        if (carregando) delay(500)
        mostrar = carregando
    }
    if (mostrar) CircularProgressIndicator(Modifier.matchParentSize(), color = cor, strokeWidth = 3.dp)
}

@Composable
fun BotaoCheio(texto: String, icone: ImageVector? = null, modifier: Modifier = Modifier, forte: Boolean = true, aoTocar: () -> Unit) {
    val esquema = MaterialTheme.colorScheme
    val cor = if (forte) esquema.onPrimary else esquema.onSurface
    Row(
        modifier
            .clip(CircleShape)
            .background(if (forte) esquema.primary else esquema.surfaceVariant)
            .clickable(role = Role.Button, onClick = aoTocar)
            .heightIn(min = 48.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icone != null) {
            Icon(icone, null, Modifier.size(19.dp), tint = cor)
            Spacer(Modifier.width(9.dp))
        }
        Text(texto, color = cor, fontWeight = FontWeight.SemiBold, maxLines = 2, textAlign = TextAlign.Center)
    }
}

@Composable
fun LinhaDeFaixa(
    faixa: Faixa,
    atual: Boolean,
    favorita: Boolean,
    aoTocar: () -> Unit,
    aoMenu: () -> Unit,
    modifier: Modifier = Modifier,
    numero: String? = null,
    guardadas: Map<String, Guardada> = emptyMap(),
) {
    val esquema = MaterialTheme.colorScheme
    val suave = esquema.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .background(if (atual) esquema.primary.copy(alpha = .13f) else Color.Transparent)
            .combinedClickable(onLongClick = aoMenu, onClick = aoTocar)
            .heightIn(min = 66.dp)
            .padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (numero != null) {
            Text(numero, Modifier.widthIn(min = 30.dp), color = suave, fontSize = 15.sp, style = Tabular)
        } else {
            Miniatura(faixa, Modifier.size(if (faixa.video) 88.dp else 50.dp, 50.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                faixa.titulo, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp,
                color = if (atual) esquema.primary else esquema.onSurface,
                fontWeight = if (atual) FontWeight.SemiBold else FontWeight.Medium,
            )
            Text(
                faixa.artista ?: stringResource(R.string.artista_desconhecido),
                maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.5.sp, color = suave,
            )
        }
        if (!faixa.noCelular) {
            // Se toca sem internet ou não
            val aqui = guardadas[faixa.remota?.id]?.completa == true
            Icon(
                if (aqui) Icones.baixada else Icones.nuvem, stringResource(if (aqui) R.string.guardada_aqui else R.string.no_servidor),
                Modifier.padding(start = 10.dp).size(16.dp), tint = suave.copy(alpha = .8f),
            )
        }
        if (favorita) Icon(Icones.estrela, stringResource(R.string.favorita), Modifier.padding(start = 10.dp).size(17.dp), tint = Ouro)
        if (faixa.duracaoMs > 0) Text(formatarTempo(faixa.duracaoMs / 1000), Modifier.padding(start = 12.dp), color = suave, fontSize = 13.5.sp, style = Tabular)
        Botao(Icones.mais, stringResource(R.string.mais_opcoes_de, faixa.titulo), cor = suave, tamanho = 20.dp, aoTocar = aoMenu)
    }
}

/** Tela sem nada para mostrar: diz por quê e o que fazer. */
@Composable
fun Vazio(titulo: String, texto: String, modifier: Modifier = Modifier, acao: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(titulo, style = TituloSecao, textAlign = TextAlign.Center)
        Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, lineHeight = 22.sp)
        if (acao != null) Box(Modifier.padding(top = 10.dp)) { acao() }
    }
}

@Composable
fun LinhaDeMenu(icone: ImageVector?, texto: String, modifier: Modifier = Modifier, detalhe: String? = null, cor: Color = MaterialTheme.colorScheme.onSurface, marcado: Boolean = false, aoTocar: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = aoTocar).heightIn(min = 54.dp).padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icone != null) {
            Icon(icone, null, Modifier.size(23.dp), tint = cor)
            Spacer(Modifier.width(18.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(texto, color = cor)
            if (detalhe != null) Text(detalhe, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp)
        }
        if (marcado) Icon(Icones.certo, stringResource(R.string.escolhido), Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

val CantoCartao = RoundedCornerShape(10.dp)
