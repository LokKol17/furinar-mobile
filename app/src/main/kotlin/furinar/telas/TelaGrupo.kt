package furinar.telas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.biblioteca.Album
import furinar.biblioteca.Faixa
import furinar.biblioteca.Playlist
import furinar.biblioteca.agruparDecadas
import furinar.biblioteca.agruparGeneros
import furinar.biblioteca.chaveDoServidor
import furinar.nucleo.formatarTempo
import furinar.servidor.ServicoDownloads

private const val MAIS_TOCADAS = 100

private class Grupo(
    val nome: String,
    val detalhe: String?,
    val faixas: List<Faixa>,
    val icone: ImageVector? = null,
    val cor: Color? = null,
    val numerada: Boolean = false,
    val albuns: List<Album> = emptyList(),
    val playlist: Playlist? = null,
    val vazio: Pair<Int, Int>? = null,
    /** Outros recortes que cabem neste: as décadas de um gênero, ou os gêneros de uma década. */
    val recortes: List<Recorte> = emptyList(),
)

private class Recorte(val chave: String, val nome: String, val faixas: List<Faixa>)

private const val MAX_RECORTES = 12

/** Álbum, artista, playlist, favoritas ou mais tocadas: um cabeçalho e as faixas. */
@Composable
fun TelaGrupo(nav: Navegador, destino: Destino) {
    val app = lembrarApp()
    val inteiro = montar(destino)
    var recorte by rememberSaveable(destino.toString()) { mutableStateOf<String?>(null) }
    val escolhido = inteiro?.recortes?.find { it.chave == recorte }
    val grupo = if (escolhido == null) inteiro else inteiro.so(escolhido)
    val estado by app.tocador.estado.collectAsStateWithLifecycle()
    val favoritas by app.biblioteca.favoritas.collectAsStateWithLifecycle()
    val guardadas by app.armazem.guardadas.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Botao(Icones.volta, stringResource(R.string.voltar), aoTocar = nav::voltar)
            Spacer(Modifier.weight(1f))
            if (grupo != null && (grupo.faixas.isNotEmpty() || grupo.playlist != null)) {
                Botao(Icones.mais, stringResource(R.string.mais_opcoes_de, grupo.nome)) { nav.folha = Folha.DoGrupo(grupo.nome, grupo.faixas, grupo.playlist) }
            }
        }
        if (grupo == null) {
            // Os arquivos podem ter sido apagados com a tela aberta
            Vazio(stringResource(R.string.nao_esta_mais), stringResource(R.string.nao_esta_mais_dica))
            return@Column
        }
        val lista = rememberLazyListState()
        // Uma playlist do servidor pode ter a mesma música duas vezes, e a lista não aceita chave repetida
        val unicas = remember(grupo.faixas) {
            val vezes = HashMap<String, Int>()
            grupo.faixas.map { f -> "${vezes.merge(f.chave, 1, Int::plus)} ${f.chave}" }
        }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), lista, contentPadding = PaddingValues(bottom = 16.dp)) {
                item(key = "topo") { Cabecalho(grupo) }
                if (grupo.recortes.size > 1) item(key = "recortes") {
                LazyRow(
                    Modifier.padding(bottom = 8.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) { items(grupo.recortes, key = { it.chave }) { r -> Etiqueta(r.nome, r.chave == recorte) { recorte = if (r.chave == recorte) null else r.chave } } }
            }
            if (destino == Destino.Baixadas) item(key = "andamento") { Baixando() }
                if (grupo.albuns.isNotEmpty()) item(key = "albuns") {
                    LazyRow(
                        Modifier.padding(top = 4.dp, bottom = 12.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) { items(grupo.albuns, key = { it.chave }) { CartaoDeAlbum(it, Modifier.width(132.dp)) { nav.abrir(Destino.DoAlbum(it.chave)) } } }
                }
                if (grupo.faixas.isEmpty() && grupo.vazio != null) item(key = "vazio") {
                    Vazio(stringResource(grupo.vazio.first), stringResource(grupo.vazio.second))
                }
                itemsIndexed(grupo.faixas, key = { i, _ -> unicas[i] }, contentType = { _, _ -> 1 }) { i, f ->
                    LinhaDeFaixa(
                        f, atual = f.chave == estado.faixa?.chave, favorita = f.chave in favoritas, guardadas = guardadas,
                        aoTocar = { app.tocador.tocar(grupo.faixas, i) }, aoMenu = { nav.folha = Folha.DaFaixa(f, grupo.playlist) },
                        numero = if (grupo.numerada) (f.numero % 1000).takeIf { it > 0 }?.toString() ?: "" else null,
                    )
                }
            }
            RolagemRapida(lista) { null }
        }
    }
}

@Composable
private fun montar(destino: Destino): Grupo? {
    val b = lembrarApp().biblioteca
    return when (destino) {
        is Destino.DoAlbum -> {
            val albuns by b.albuns.collectAsStateWithLifecycle()
            val a = remember(albuns, destino) { albuns.find { it.chave == destino.chave } } ?: return null
            Grupo(a.nome, a.artista ?: stringResource(R.string.varios_artistas), a.faixas, numerada = true)
        }
        is Destino.DoArtista -> {
            val artistas by b.artistas.collectAsStateWithLifecycle()
            val albuns by b.albuns.collectAsStateWithLifecycle()
            val a = remember(artistas, destino) { artistas.find { it.nome == destino.nome } } ?: return null
            val dele = remember(albuns, a) {
                val ids = a.faixas.mapTo(HashSet()) { it.albumChave }
                albuns.filter { it.chave in ids }.sortedByDescending { it.ano }
            }
            Grupo(a.nome, null, a.faixas, albuns = dele)
        }
        is Destino.DaPlaylist -> {
            val playlists by b.playlists.collectAsStateWithLifecycle()
            val porChave by b.porChave.collectAsStateWithLifecycle()
            val p = remember(playlists, destino) { playlists.find { it.id == destino.id } } ?: return null
            Grupo(
                p.nome, null, remember(p, porChave) { p.chaves.mapNotNull(porChave::get) }, playlist = p,
                vazio = R.string.playlist_vazia to R.string.playlist_vazia_dica,
            )
        }
        is Destino.DoGenero -> {
            val generos by b.generos.collectAsStateWithLifecycle()
            val g = remember(generos, destino) { generos.find { it.chave == destino.chave } } ?: return null
            val decadas = remember(g) { agruparDecadas(g.faixas) }
            Grupo(g.nome, null, g.faixas, recortes = decadas.map { (d, faixas) -> Recorte("$d", nomeDaDecada(d), faixas) })
        }
        is Destino.DaDecada -> {
            val decadas by b.decadas.collectAsStateWithLifecycle()
            val faixas = decadas[destino.ano] ?: return null
            val generos = remember(faixas) { agruparGeneros(faixas).take(MAX_RECORTES) }
            Grupo(nomeDaDecada(destino.ano), null, faixas, recortes = generos.map { Recorte(it.chave, it.nome, it.faixas) })
        }
        Destino.Favoritas -> {
            val favoritas by b.favoritas.collectAsStateWithLifecycle()
            val porChave by b.porChave.collectAsStateWithLifecycle()
            Grupo(
                stringResource(R.string.favoritas), null, remember(favoritas, porChave) { favoritas.mapNotNull(porChave::get) },
                Icones.estrela, Ouro, vazio = R.string.sem_favoritas to R.string.sem_favoritas_dica,
            )
        }
        Destino.MaisTocadas -> {
            val escutas by b.escutas.collectAsStateWithLifecycle()
            val porChave by b.porChave.collectAsStateWithLifecycle()
            Grupo(
                stringResource(R.string.mais_tocadas), null,
                remember(escutas, porChave) {
                    escutas.entries.sortedWith(compareBy({ -it.value.vezes }, { -it.value.ultima }))
                        .asSequence().mapNotNull { porChave[it.key] }.take(MAIS_TOCADAS).toList()
                },
                Icones.onda, vazio = R.string.sem_escutas to R.string.sem_escutas_dica,
            )
        }
        Destino.Baixadas -> {
            val guardadas by lembrarApp().armazem.guardadas.collectAsStateWithLifecycle()
            val porChave by b.porChave.collectAsStateWithLifecycle()
            val ids = remember(guardadas) { guardadas.filterValues { it.fixada }.keys }
            Grupo(
                stringResource(R.string.baixadas), null,
                remember(ids, porChave) { ids.mapNotNull { porChave[chaveDoServidor(it)] }.sortedWith(compareBy({ it.artista.orEmpty() }, { it.album.orEmpty() }, { it.numero })) },
                Icones.baixada, vazio = R.string.sem_baixadas to R.string.sem_baixadas_dica,
            )
        }
        Destino.Novas, Destino.Esquecidas -> {
            val hoje by lembrarApp().vitrine.hoje.collectAsStateWithLifecycle()
            if (destino == Destino.Novas) Grupo(stringResource(R.string.chegou_agora), null, hoje.novas, Icones.adicionar)
            else Grupo(stringResource(R.string.esquecidas), stringResource(R.string.esquecidas_texto), hoje.esquecidas, Icones.lua)
        }
        Destino.Configuracoes, Destino.Servidor, Destino.Contas, Destino.Permissao, Destino.Videos -> null
    }
}

/** "Rock" com "Anos 90" escolhido vira "Rock, Anos 90", também no nome que vai para o menu. */
private fun Grupo.so(r: Recorte) = Grupo("$nome, ${r.nome}", detalhe, r.faixas, recortes = recortes)

/** O download que está andando, com o quanto falta. */
@Composable
private fun Baixando() {
    val andamento by ServicoDownloads.andamento.collectAsStateWithLifecycle()
    val a = andamento ?: return
    Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp)) {
        Text(stringResource(R.string.baixando_n, a.feitas + 1, a.total) + ": " + a.titulo, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        LinearProgressIndicator({ a.fracao }, Modifier.fillMaxWidth().padding(top = 8.dp), drawStopIndicator = {})
    }
}

@Composable
private fun Cabecalho(g: Grupo) {
    val tocador = lembrarApp().tocador
    val suave = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (g.icone != null) Icon(g.icone, null, Modifier.size(44.dp), tint = g.cor ?: MaterialTheme.colorScheme.primary)
            else Miniatura(g.faixas.firstOrNull(), Modifier.size(124.dp), 10.dp)
            Column(Modifier.padding(start = 18.dp)) {
                Text(g.nome, Modifier.semantics { heading() }, style = TituloFaixa.copy(fontSize = 26.sp, lineHeight = 30.sp), maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (g.detalhe != null) Text(g.detalhe, Modifier.padding(top = 3.dp), color = suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val ano = if (g.numerada) g.faixas.maxOfOrNull { it.ano }?.takeIf { it > 0 } else null
                val quantas = pluralStringResource(R.plurals.n_musicas, g.faixas.size, g.faixas.size)
                val tempo = formatarTempo(g.faixas.sumOf { it.duracaoMs } / 1000)
                if (g.faixas.isNotEmpty()) {
                    Text(listOfNotNull(ano?.toString(), quantas, tempo).joinToString(", "), Modifier.padding(top = 3.dp), color = suave, fontSize = 14.sp)
                }
            }
        }
        if (g.faixas.isNotEmpty()) {
            Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotaoCheio(stringResource(R.string.tocar), Icones.tocar, Modifier.weight(1f)) { tocador.tocarEmOrdem(g.faixas) }
                BotaoCheio(stringResource(R.string.embaralhar), Icones.aleatorio, Modifier.weight(1f), forte = false) { tocador.tocarEmbaralhado(g.faixas) }
            }
        }
    }
}
