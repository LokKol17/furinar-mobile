package furinar.telas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.biblioteca.Album
import furinar.biblioteca.Escuta
import kotlin.random.Random

@Composable
fun Topo(titulo: String, botoes: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 64.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(titulo, Modifier.weight(1f).semantics { heading() }, style = TituloTela, maxLines = 1, overflow = TextOverflow.Ellipsis)
        botoes()
    }
}

@Composable
fun TelaInicio(nav: Navegador) {
    val app = lembrarApp()
    val faixas by app.biblioteca.faixas.collectAsStateWithLifecycle()
    val albuns by app.biblioteca.albuns.collectAsStateWithLifecycle()
    val conta by app.servidor.conta.collectAsStateWithLifecycle()
    val escutas by app.biblioteca.escutas.collectAsStateWithLifecycle()
    val ouvidos = remember(albuns, escutas) {
        albuns.map { a -> a to a.faixas.maxOf { escutas[it.chave]?.ultima ?: 0 } }.filter { it.second > 0 }
            .sortedByDescending { it.second }.take(12).map { it.first }
    }
    val novos = remember(albuns) { albuns.sortedByDescending { a -> a.faixas.maxOf { it.adicionada } }.take(12) }
    val esquecidos = remember(albuns, escutas) { esquecidos(albuns, escutas, ouvidos + novos, System.currentTimeMillis()) }

    Column(Modifier.fillMaxSize()) {
        Topo(stringResource(R.string.inicio)) {
            Botao(Icones.ajustes, stringResource(R.string.configuracoes)) { nav.abrir(Destino.Configuracoes) }
        }
        if (faixas?.isEmpty() == true) return@Column SemMusicas(nav)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Atalho(Icones.estrela, stringResource(R.string.favoritas), Ouro) { nav.abrir(Destino.Favoritas) }
                Atalho(Icones.onda, stringResource(R.string.mais_tocadas), MaterialTheme.colorScheme.primary) { nav.abrir(Destino.MaisTocadas) }
            }
            Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (conta != null) Atalho(Icones.baixada, stringResource(R.string.baixadas), MaterialTheme.colorScheme.primary) { nav.abrir(Destino.Baixadas) }
                Atalho(Icones.video, stringResource(R.string.videos), MaterialTheme.colorScheme.primary) { nav.abrir(Destino.Videos) }
            }
            Prateleira(stringResource(R.string.continue_ouvindo), ouvidos, nav)
            Prateleira(stringResource(R.string.chegou_agora), novos, nav)
            Prateleira(stringResource(R.string.para_redescobrir), esquecidos, nav)
            if (ouvidos.isEmpty() && novos.isEmpty() && faixas != null) {
                // Músicas sem álbum nenhum: aponta para a lista em vez de uma tela vazia
                Vazio(stringResource(R.string.sem_albuns), stringResource(R.string.sem_albuns_dica)) {
                    BotaoCheio(stringResource(R.string.ver_musicas)) { nav.irPara(Aba.BIBLIOTECA) }
                }
            }
        }
    }
}

private const val DIA_MS = 86_400_000L

/** Álbuns sem tocar há um mês, ou nunca tocados. A escolha é outra a cada dia, e a mesma o dia todo. */
private fun esquecidos(albuns: List<Album>, escutas: Map<String, Escuta>, jaMostrados: List<Album>, agora: Long): List<Album> {
    val fora = jaMostrados.mapTo(HashSet()) { it.chave }
    return albuns.filter { a -> a.chave !in fora && a.faixas.all { agora - (escutas[it.chave]?.ultima ?: 0) > 30 * DIA_MS } }
        .shuffled(Random(agora / DIA_MS)).take(12).takeIf { it.size >= 3 }.orEmpty()
}

@Composable
private fun RowScope.Atalho(icone: ImageVector, texto: String, cor: Color, aoTocar: () -> Unit) {
    Row(
        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = aoTocar).heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icone, null, Modifier.size(22.dp), tint = cor)
        Spacer(Modifier.width(12.dp))
        Text(texto, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2)
    }
}

@Composable
private fun Prateleira(titulo: String, albuns: List<Album>, nav: Navegador) {
    if (albuns.isEmpty()) return
    Text(titulo, Modifier.padding(start = 20.dp, top = 26.dp, bottom = 10.dp).semantics { heading() }, style = TituloSecao)
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(albuns, key = { it.chave }) { CartaoDeAlbum(it, Modifier.width(132.dp)) { nav.abrir(Destino.DoAlbum(it.chave)) } }
    }
}

@Composable
fun CartaoDeAlbum(album: Album, modifier: Modifier = Modifier, aoTocar: () -> Unit) {
    Column(modifier.clip(CantoCartao).clickable(onClick = aoTocar)) {
        Miniatura(album.faixas.first(), Modifier.fillMaxWidth().aspectRatio(1f), 10.dp)
        Text(album.nome, Modifier.padding(top = 7.dp), fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            album.artista ?: stringResource(R.string.varios_artistas), Modifier.padding(bottom = 4.dp),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
