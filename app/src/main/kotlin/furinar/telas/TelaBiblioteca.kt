package furinar.telas

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.Preferencia
import furinar.R
import furinar.biblioteca.Artista
import furinar.biblioteca.Faixa
import furinar.biblioteca.OrdemAlbuns
import furinar.biblioteca.OrdemArtistas
import furinar.biblioteca.OrdemMusicas
import furinar.biblioteca.Origem
import furinar.biblioteca.Playlist
import furinar.biblioteca.ordemDe
import furinar.nucleo.inicial
import furinar.servidor.Sincronia
import kotlinx.coroutines.launch

/** Na ordem em que aparecem: o que mais se usa primeiro. */
private enum class Guia(val nome: Int, val temOrigem: Boolean = true) {
    MUSICAS(R.string.musicas),
    PLAYLISTS(R.string.playlists, temOrigem = false),
    ARTISTAS(R.string.artistas),
    GENEROS(R.string.generos),
    ALBUNS(R.string.albuns),
    VIDEOS(R.string.videos, temOrigem = false),
}

@Composable
fun TelaBiblioteca(nav: Navegador) {
    val app = lembrarApp()
    val todas by app.biblioteca.faixas.collectAsStateWithLifecycle()
    val musicas by app.ordenadas.musicas.collectAsStateWithLifecycle()
    val videos by app.biblioteca.videos.collectAsStateWithLifecycle()
    val conta by app.servidor.conta.collectAsStateWithLifecycle()
    val paginas = rememberPagerState { Guia.entries.size }
    val escopo = rememberCoroutineScope()
    val recursos = LocalResources.current
    Column(Modifier.fillMaxSize()) {
        Topo(stringResource(R.string.biblioteca)) {
            Botao(Icones.aleatorio, stringResource(R.string.embaralhar_tudo)) {
                embaralhar(app, nav, recursos, musicas.orEmpty())
            }
            Botao(Icones.ajustes, stringResource(R.string.configuracoes)) { nav.abrir(Destino.Configuracoes) }
        }
        if (todas?.isEmpty() == true && videos.isNullOrEmpty()) return@Column SemMusicas(nav)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 10.dp)) {
                Guia.entries.forEachIndexed { i, guia ->
                    val ligada = paginas.currentPage == i
                    val aVista = remember { BringIntoViewRequester() }
                    LaunchedEffect(ligada) { if (ligada) aVista.bringIntoView() }
                    Column(
                        Modifier.bringIntoViewRequester(aVista).selectable(ligada, role = Role.Tab) { escopo.launch { paginas.animateScrollToPage(i) } }.padding(horizontal = 10.dp).height(48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            stringResource(guia.nome), maxLines = 1,
                            color = if (ligada) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (ligada) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        Box(
                            Modifier.padding(top = 5.dp).size(28.dp, 3.dp)
                                .background(if (ligada) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
                        )
                    }
                }
            }
            val aberta = Guia.entries[paginas.currentPage]
            if (conta != null && aberta.temOrigem) BotaoDeOrigem()
            BotaoDeOrdem(aberta)
        }
        Puxar {
            HorizontalPager(paginas, Modifier.fillMaxSize()) { pagina ->
                when (Guia.entries[pagina]) {
                    Guia.MUSICAS -> musicas?.let {
                        if (todas?.isEmpty() == true) Rolavel { SemMusicas(nav) }
                        else if (it.isEmpty()) Rolavel { Vazio(stringResource(R.string.nada_desta_origem), stringResource(R.string.nada_desta_origem_dica)) }
                        else ListaDeFaixas(nav, it, rotulo = rotuloDasMusicas())
                    }
                    Guia.PLAYLISTS -> ListaDePlaylists(nav)
                    Guia.ARTISTAS -> ListaDeArtistas(nav)
                    Guia.GENEROS -> ListaDeGeneros(nav)
                    Guia.ALBUNS -> GradeDeAlbuns(nav)
                    Guia.VIDEOS -> ListaDeVideos(nav)
                }
            }
        }
    }
}

/** Puxar para baixo lê de novo o celular e o servidor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Puxar(conteudo: @Composable () -> Unit) {
    val app = lembrarApp()
    val escopo = rememberCoroutineScope()
    var lendo by remember { mutableStateOf(false) }
    val sincronia by app.servidor.sincronia.collectAsStateWithLifecycle()
    PullToRefreshBox(
        isRefreshing = lendo || sincronia is Sincronia.Andando,
        onRefresh = {
            escopo.launch {
                lendo = true
                app.servidor.sincronizar(forcar = true)
                if (app.navegador.permitido) app.biblioteca.atualizar()
                app.biblioteca.atualizarVideos()
                lendo = false
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { conteudo() }
}

/** Para o puxar funcionar também numa tela sem lista. */
@Composable
private fun Rolavel(conteudo: @Composable () -> Unit) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { conteudo() }

@Composable
private fun BotaoDeOrigem() {
    val preferencia = lembrarApp().preferencias.origem
    val atual by preferencia.fluxo.collectAsStateWithLifecycle()
    MenuDeEscolha(
        Icones.filtro, stringResource(R.string.de_onde), preferencia, ligado = atual.isNotEmpty() && atual != Origem.TUDO.name,
        listOf(Origem.TUDO.name to R.string.origem_tudo, Origem.CELULAR.name to R.string.origem_celular, Origem.SERVIDOR.name to R.string.origem_servidor),
    )
}

@Composable
private fun BotaoDeOrdem(guia: Guia) {
    val p = lembrarApp().preferencias
    val (preferencia, opcoes) = when (guia) {
        Guia.MUSICAS -> p.ordemMusicas to listOf(
            OrdemMusicas.TITULO to R.string.ordem_titulo, OrdemMusicas.ARTISTA to R.string.ordem_artista,
            OrdemMusicas.ALBUM to R.string.ordem_album, OrdemMusicas.RECENTES to R.string.ordem_recentes,
        )
        Guia.ALBUNS -> p.ordemAlbuns to listOf(
            OrdemAlbuns.NOME to R.string.ordem_nome, OrdemAlbuns.ARTISTA to R.string.ordem_artista,
            OrdemAlbuns.ANO to R.string.ordem_ano, OrdemAlbuns.RECENTES to R.string.ordem_recentes,
        )
        Guia.ARTISTAS -> p.ordemArtistas to listOf(OrdemArtistas.NOME to R.string.ordem_nome, OrdemArtistas.MUSICAS to R.string.ordem_musicas)
        else -> return
    }
    MenuDeEscolha(Icones.ordem, stringResource(R.string.ordenar), preferencia, ligado = false, opcoes.map { it.first.name to it.second })
}

@Composable
private fun MenuDeEscolha(icone: ImageVector, nome: String, preferencia: Preferencia<String>, ligado: Boolean, opcoes: List<Pair<String, Int>>) {
    var aberto by remember { mutableStateOf(false) }
    val atual by preferencia.fluxo.collectAsStateWithLifecycle()
    Box {
        Botao(icone, nome, cor = if (ligado) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) { aberto = true }
        DropdownMenu(aberto, { aberto = false }) {
            opcoes.forEachIndexed { i, (valor, texto) ->
                val escolhida = atual == valor || (i == 0 && opcoes.none { it.first == atual })
                DropdownMenuItem(
                    { Text(stringResource(texto), color = if (escolhida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                    { preferencia.valor = valor; aberto = false },
                    trailingIcon = if (escolhida) ({ Icon(Icones.certo, stringResource(R.string.escolhido), Modifier.size(20.dp)) }) else null,
                )
            }
        }
    }
}

/** Tocar numa faixa toca a lista a partir dela. */
@Composable
fun ListaDeFaixas(nav: Navegador, faixas: List<Faixa>, modifier: Modifier = Modifier, rotulo: ((Faixa) -> String?)? = null) {
    val app = lembrarApp()
    val estado by app.tocador.estado.collectAsStateWithLifecycle()
    val favoritas by app.biblioteca.favoritas.collectAsStateWithLifecycle()
    val guardadas by app.armazem.guardadas.collectAsStateWithLifecycle()
    val lista = rememberLazyListState()
    Box(modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), lista, contentPadding = PaddingValues(bottom = 16.dp)) {
            itemsIndexed(faixas, key = { _, f -> f.chave }, contentType = { _, _ -> 0 }) { i, f ->
                LinhaDeFaixa(
                    f, atual = f.chave == estado.faixa?.chave, favorita = f.chave in favoritas, guardadas = guardadas,
                    aoTocar = { app.tocador.tocar(faixas, i) }, aoMenu = { nav.folha = Folha.DaFaixa(f) },
                )
            }
        }
        RolagemRapida(lista) { i -> faixas.getOrNull(i)?.let { rotulo?.invoke(it) } }
    }
}

/** A letra que a rolagem rápida mostra, conforme a ordem; `null` quando ela não é alfabética. */
@Composable
private fun rotuloDasMusicas(): (Faixa) -> String? {
    val ordem by lembrarApp().preferencias.ordemMusicas.fluxo.collectAsStateWithLifecycle()
    return when (ordemDe<OrdemMusicas>(ordem)) {
        OrdemMusicas.TITULO -> { f -> inicial(f.titulo) }
        OrdemMusicas.ARTISTA -> { f -> inicial(f.artista) }
        OrdemMusicas.ALBUM -> { f -> inicial(f.album) }
        OrdemMusicas.RECENTES -> { _ -> null }
    }
}

@Composable
private fun GradeDeAlbuns(nav: Navegador) {
    val albuns by lembrarApp().ordenadas.albuns.collectAsStateWithLifecycle()
    val lista = albuns ?: return
    if (lista.isEmpty()) return Rolavel { Vazio(stringResource(R.string.sem_albuns), stringResource(R.string.sem_albuns_dica)) }
    val grade = rememberLazyGridState()
    val ordem by lembrarApp().preferencias.ordemAlbuns.fluxo.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), grade,
            contentPadding = PaddingValues(20.dp, 8.dp, 20.dp, 20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        ) { items(lista, key = { it.chave }) { CartaoDeAlbum(it) { nav.abrir(Destino.DoAlbum(it.chave)) } } }
        RolagemRapida(grade) { i ->
            val album = lista.getOrNull(i)
            when (ordemDe<OrdemAlbuns>(ordem)) {
                OrdemAlbuns.NOME -> inicial(album?.nome)
                OrdemAlbuns.ARTISTA -> inicial(album?.artista)
                else -> null
            }
        }
    }
}

@Composable
private fun ListaDeArtistas(nav: Navegador) {
    val artistas by lembrarApp().ordenadas.artistas.collectAsStateWithLifecycle()
    val lista = artistas ?: return
    if (lista.isEmpty()) return Rolavel { Vazio(stringResource(R.string.sem_artistas), stringResource(R.string.sem_albuns_dica)) }
    val rolagem = rememberLazyListState()
    val ordem by lembrarApp().preferencias.ordemArtistas.fluxo.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), rolagem, contentPadding = PaddingValues(bottom = 16.dp)) {
            items(lista, key = { it.nome }) { LinhaDeArtista(it) { nav.abrir(Destino.DoArtista(it.nome)) } }
        }
        RolagemRapida(rolagem) { i -> if (ordemDe<OrdemArtistas>(ordem) == OrdemArtistas.NOME) inicial(lista.getOrNull(i)?.nome) else null }
    }
}

@Composable
private fun ListaDeGeneros(nav: Navegador) {
    val app = lembrarApp()
    val generos by app.ordenadas.generos.collectAsStateWithLifecycle()
    val decadas by app.biblioteca.decadas.collectAsStateWithLifecycle()
    val lista = generos ?: return
    if (lista.isEmpty() && decadas.isEmpty()) return Rolavel { Vazio(stringResource(R.string.sem_generos), stringResource(R.string.sem_generos_dica)) }
    val rolagem = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), rolagem, contentPadding = PaddingValues(bottom = 16.dp)) {
            if (decadas.isNotEmpty()) item(key = "decadas") {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(decadas.keys.toList()) { d -> Etiqueta(nomeDaDecada(d), false) { nav.abrir(Destino.DaDecada(d)) } }
                }
            }
            items(lista, key = { it.chave }) { g ->
                LinhaComCapa(g.faixas.first(), g.nome, pluralStringResource(R.plurals.n_musicas, g.faixas.size, g.faixas.size)) { nav.abrir(Destino.DoGenero(g.chave)) }
            }
        }
        RolagemRapida(rolagem) { null }
    }
}

/** "Anos 90", e "Anos 2000" para não confundir com 1900. */
@Composable
fun nomeDaDecada(d: Int): String = stringResource(R.string.anos, if (d in 1920..1999) "${d % 100}" else "$d")

@Composable
fun Etiqueta(texto: String, ligada: Boolean, aoTocar: () -> Unit) = FilterChip(
    ligada, aoTocar, { Text(texto) },
    colors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    ),
)

@Composable
fun LinhaDeArtista(artista: Artista, aoTocar: () -> Unit) =
    LinhaComCapa(artista.faixas.first(), artista.nome, pluralStringResource(R.plurals.n_musicas, artista.faixas.size, artista.faixas.size), true, aoTocar = aoTocar)

@Composable
fun LinhaComCapa(faixa: Faixa?, titulo: String, detalhe: String, redonda: Boolean = false, capas: List<Faixa> = emptyList(), aoMenu: (() -> Unit)? = null, aoTocar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = aoTocar).heightIn(min = 70.dp).padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (capas.size > 1) Row(Modifier.size(54.dp).clip(RoundedCornerShape(7.dp))) { capas.forEach { Miniatura(it, Modifier.weight(1f).fillMaxHeight(), 0.dp) } }
        else Miniatura(faixa, Modifier.size(54.dp), if (redonda) 27.dp else 7.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(titulo, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detalhe, fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (aoMenu != null) {
            Botao(Icones.mais, stringResource(R.string.mais_opcoes_de, titulo), cor = MaterialTheme.colorScheme.onSurfaceVariant, tamanho = 20.dp, aoTocar = aoMenu)
        }
    }
}

@Composable
private fun Nova(aoCriar: () -> Unit, aoImportar: () -> Unit) {
    var aberto by remember { mutableStateOf(false) }
    Box {
        BotaoCheio(stringResource(R.string.nova), Icones.adicionar, forte = false) { aberto = true }
        DropdownMenu(aberto, { aberto = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.nova_playlist)) }, { aberto = false; aoCriar() }, leadingIcon = { Icon(Icones.adicionar, null, Modifier.size(22.dp)) })
            DropdownMenuItem(
                {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text(stringResource(R.string.importar_playlist))
                        Text(stringResource(R.string.importar_playlist_texto), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                },
                { aberto = false; aoImportar() }, leadingIcon = { Icon(Icones.pasta, null, Modifier.size(22.dp)) },
            )
        }
    }
}

@Composable
private fun ListaDePlaylists(nav: Navegador) {
    val app = lembrarApp()
    val playlists by app.biblioteca.playlists.collectAsStateWithLifecycle()
    val porChave by app.biblioteca.porChave.collectAsStateWithLifecycle()
    val recursos = LocalResources.current
    val escolher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { arquivo ->
        // Do app, e não da tela: sair dela não interrompe a importação
        if (arquivo != null) app.escopo.launch {
            val r = app.biblioteca.importarPlaylist(arquivo, recursos.getString(R.string.playlist_importada))
            nav.recado(
                when {
                    r == null || r.second == 0 -> recursos.getString(R.string.importar_falhou)
                    r.first == 0 -> recursos.getString(R.string.importar_nenhuma)
                    else -> recursos.getString(R.string.importar_feito, r.first, r.second)
                },
            )
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "nova") {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (playlists.isEmpty()) "" else pluralStringResource(R.plurals.n_playlists, playlists.size, playlists.size),
                    Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp,
                )
                Nova(aoCriar = { nav.folha = Folha.NovaPlaylist(emptyList()) }, aoImportar = { runCatching { escolher.launch(arrayOf("*/*")) } })
            }
        }
        if (playlists.isEmpty()) item { Vazio(stringResource(R.string.sem_playlists), stringResource(R.string.sem_playlists_dica)) }
        items(playlists, key = { it.id }) { p: Playlist ->
            val faixas = remember(p, porChave) { p.chaves.mapNotNull(porChave::get) }
            LinhaComCapa(
                faixas.firstOrNull(), p.nome,
                pluralStringResource(R.plurals.n_musicas, faixas.size, faixas.size) + if (p.doServidor) ", " + stringResource(R.string.no_servidor) else "",
                capas = remember(faixas) { capasDe(faixas, 3) },
                aoMenu = { nav.folha = Folha.DoGrupo(p.nome, faixas, p) },
            ) { nav.abrir(Destino.DaPlaylist(p.id)) }
        }
    }
}
