package furinar.telas

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.biblioteca.Album
import furinar.biblioteca.FORA_DO_ALEATORIO
import furinar.biblioteca.Faixa
import furinar.biblioteca.Playlist
import furinar.biblioteca.agruparDecadas
import furinar.biblioteca.agruparGeneros
import furinar.biblioteca.chaveDoServidor
import furinar.nucleo.formatarTempo
import furinar.servidor.ServicoDownloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    /** Mostra só as primeiras até pedirem todas: num artista, as mais ouvidas. */
    val resumida: Boolean = false,
    val ouvida: Boolean = false,
)

private class Recorte(val chave: String, val nome: String, val faixas: List<Faixa>)

private const val MAX_RECORTES = 12
private const val RESUMO = 5
/** Quantas capas dividem o palco. */
private const val NO_PALCO = 4
private val BARRA = 52.dp

/** Álbum, artista, playlist, favoritas ou mais tocadas: as capas no palco, os botões na água e as faixas. */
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

    if (grupo == null) {
        // Os arquivos podem ter sido apagados com a tela aberta
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.height(BARRA).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { Botao(Icones.volta, stringResource(R.string.voltar), aoTocar = nav::voltar) }
            Vazio(stringResource(R.string.nao_esta_mais), stringResource(R.string.nao_esta_mais_dica))
        }
        return
    }
    // Do grupo inteiro: escolher uma década não troca o palco
    val arte by produceState<Arte?>(null, destino, inteiro?.faixas) {
        val capas = withContext(Dispatchers.Default) { palcoDe(destino, inteiro?.faixas.orEmpty()) }
        app.artes.das(capas, inteiro?.faixas.orEmpty())?.let {
            value = it
            nav.paletas[destino] = it.paleta
        }
    }
    val lista = rememberLazyListState()
    // Uma playlist do servidor pode ter a mesma música duas vezes, e a lista não aceita chave repetida
    val unicas = remember(grupo.faixas) {
        val vezes = HashMap<String, Int>()
        grupo.faixas.map { f -> "${vezes.merge(f.chave, 1, Int::plus)} ${f.chave}" }
    }
    var todas by rememberSaveable(destino.toString()) { mutableStateOf(false) }
    val mostradas = if (todas || !grupo.resumida || grupo.faixas.size <= RESUMO) grupo.faixas else grupo.faixas.take(RESUMO)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Deitado a altura é pouca, e sem músicas não há capas
        val deitado = maxWidth > maxHeight && maxHeight < 480.dp
        val altura = if (deitado || grupo.faixas.isEmpty()) 0.dp else minOf(maxWidth * .74f, maxHeight * .42f).coerceAtLeast(150.dp)
        LazyColumn(Modifier.fillMaxSize(), lista, contentPadding = PaddingValues(bottom = 16.dp)) {
            item(key = "topo") { Cabecalho(nav, grupo, arte, altura, deitado) }
            if (grupo.recortes.size > 1) item(key = "recortes") {
                LazyRow(
                    Modifier.padding(bottom = 8.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) { items(grupo.recortes, key = { it.chave }) { r -> Etiqueta(r.nome, r.chave == recorte) { recorte = if (r.chave == recorte) null else r.chave } } }
            }
            if (destino == Destino.MaisTocadas) item(key = "retrospectiva") {
                LinhaDeMenu(Icones.relogio, stringResource(R.string.retrospectiva), detalhe = stringResource(R.string.retrospectiva_resumo)) { nav.abrir(Destino.Retrospectiva()) }
            }
            if (destino == Destino.Baixadas) item(key = "andamento") { Baixando() }
            if (grupo.faixas.isEmpty() && grupo.vazio != null) item(key = "vazio") {
                Vazio(stringResource(grupo.vazio.first), stringResource(grupo.vazio.second))
            }
            if (grupo.resumida) item(key = "resumo") {
                Cabeca(stringResource(if (todas || !grupo.ouvida) R.string.musicas else R.string.mais_ouvidas), aoVerTodas = if (mostradas.size < grupo.faixas.size) ({ todas = true }) else null)
            }
            itemsIndexed(mostradas, key = { i, _ -> unicas[i] }, contentType = { _, _ -> 1 }) { i, f ->
                LinhaDeFaixa(
                    f, atual = f.chave == estado.faixa?.chave, favorita = f.chave in favoritas, guardadas = guardadas,
                    aoTocar = { app.tocador.tocar(grupo.faixas, i) }, aoMenu = { nav.folha = Folha.DaFaixa(f, grupo.playlist) },
                    numero = if (grupo.numerada) (f.numero % 1000).takeIf { it > 0 }?.toString() ?: "" else null,
                )
            }
            if (grupo.albuns.isNotEmpty()) item(key = "albuns") {
                Cabeca(stringResource(R.string.albuns))
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(grupo.albuns, key = { it.chave }) { CartaoDeAlbum(it, Modifier.width(132.dp)) { nav.abrir(Destino.DoAlbum(it.chave)) } }
                }
            }
        }
        RolagemRapida(lista) { null }
        Barra(nav, grupo, lista, altura)
    }
}

/** Uma playlist mostra as primeiras; listas que mudam sozinhas, as mesmas do cartão no Início. */
private fun palcoDe(destino: Destino, faixas: List<Faixa>): List<Faixa> = when (destino) {
    is Destino.DoAlbum -> faixas.take(1)
    is Destino.DaPlaylist, is Destino.DoArtista -> capasDe(faixas, NO_PALCO)
    else -> capasDoDia(destino, faixas, NO_PALCO)
}

/** Voltar e o menu, sempre à mão; depois que o palco sobe, com o nome do grupo. */
@Composable
private fun Barra(nav: Navegador, grupo: Grupo, lista: LazyListState, altura: Dp) {
    val cores = LocalCores.current
    val curso = with(LocalDensity.current) { altura.toPx() }
    fun subiu() = if (lista.firstVisibleItemIndex > 0 || curso == 0f) 1f else (lista.firstVisibleItemScrollOffset / curso * 2 - 1).coerceIn(0f, 1f)
    val comNome by remember(lista, curso) { derivedStateOf { lista.firstVisibleItemIndex > 0 || (curso > 0f && lista.firstVisibleItemScrollOffset > curso) } }
    val sombra = Modifier.clip(CircleShape).drawBehind { drawRect(cores.fundo.copy(alpha = .5f * (1 - subiu()))) }
    Row(
        Modifier.fillMaxWidth().drawBehind { drawRect(cores.fundo.copy(alpha = subiu())) }.statusBarsPadding().padding(horizontal = 8.dp).height(BARRA),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(sombra) { Botao(Icones.volta, stringResource(R.string.voltar), aoTocar = nav::voltar) }
        Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            androidx.compose.animation.AnimatedVisibility(comNome, enter = fadeIn(), exit = fadeOut()) {
                Text(grupo.nome, style = TituloSecao.copy(fontSize = 19.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (grupo.faixas.isNotEmpty() || grupo.playlist != null) Box(sombra) {
            Botao(Icones.mais, stringResource(R.string.mais_opcoes_de, grupo.nome)) { nav.folha = Folha.DoGrupo(grupo.nome, grupo.faixas, grupo.playlist) }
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
            // Como estavam ao abrir: a lista não se mexe enquanto toca
            val escutas = remember(a) { b.escutas.value }
            val ordenadas = remember(a) { a.faixas.sortedByDescending { escutas[it.chave]?.vezes ?: 0 } }
            Grupo(a.nome, null, ordenadas, albuns = dele, resumida = true, ouvida = remember(a) { a.faixas.any { it.chave in escutas } })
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
        Destino.ForaDoAleatorio -> {
            val gostos by b.gostos.collectAsStateWithLifecycle()
            val porChave by b.porChave.collectAsStateWithLifecycle()
            Grupo(
                stringResource(R.string.fora_do_aleatorio), null,
                remember(gostos, porChave) { gostos.filterValues { it == FORA_DO_ALEATORIO }.keys.mapNotNull(porChave::get).sortedBy { it.busca } },
                Icones.semAleatorio, vazio = R.string.fora_vazio to R.string.fora_vazio_dica,
            )
        }
        Destino.Configuracoes, Destino.Servidor, Destino.Contas, Destino.Permissao, Destino.Videos, is Destino.Retrospectiva -> null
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

/** As capas refletidas numa água parada: a onda que anda é só a da música. */
@Composable
private fun Cabecalho(nav: Navegador, g: Grupo, arte: Arte?, altura: Dp, deitado: Boolean) {
    val cores = LocalCores.current
    val comPalco = altura > 0.dp
    Box(Modifier.fillMaxWidth()) {
        if (comPalco) {
            Crossfade(arte, Modifier.fillMaxWidth().height(altura), tween(450), label = "palco") { a ->
                Box(Modifier.fillMaxSize().drawBehind { drawRect(cores.alto) }) { a?.capa?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
            }
            Box(Modifier.fillMaxWidth().height(110.dp).drawBehind { drawRect(Brush.verticalGradient(listOf(cores.fundo.copy(alpha = .72f), Color.Transparent))) })
        }
        Column(
            (if (comPalco) Modifier.padding(top = altura - ALTURA_MARE).fillMaxWidth().aguaParada(arte ?: Arte.padrao, cores, g.nome.length) else Modifier.statusBarsPadding())
                .padding(start = 20.dp, end = 20.dp, top = if (comPalco) ALTURA_MARE + 14.dp else BARRA + 4.dp, bottom = 16.dp),
        ) {
            if (deitado) Row(verticalAlignment = Alignment.CenterVertically) {
                arte?.capa?.let { Image(it, null, Modifier.padding(end = 16.dp).size(72.dp).clip(CantoCartao), contentScale = ContentScale.Crop) }
                Nome(g, Modifier.weight(1f))
                if (g.faixas.isNotEmpty()) Botoes(nav, g, Modifier.padding(start = 16.dp).width(300.dp))
            } else {
                Nome(g)
                if (g.faixas.isNotEmpty()) Botoes(nav, g, Modifier.padding(top = 18.dp).widthIn(max = 560.dp).fillMaxWidth())
            }
        }
    }
}

private fun Modifier.aguaParada(arte: Arte, cores: Cores, fase: Int) = drawWithCache {
    val onda = ondaParada(size.width, 30.dp.toPx(), fase, topo = 12.dp.toPx())
    val corpo = onda.ateOFundo(size)
    val risco = Stroke(2.dp.toPx())
    onDrawBehind {
        clipPath(corpo) { agua(arte, cores, size.height, cores.fundo) }
        drawPath(onda, cores.acento.copy(alpha = .8f), style = risco)
    }
}

@Composable
private fun Nome(g: Grupo, modifier: Modifier = Modifier) {
    val suave = LocalCores.current.suave
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (g.icone != null) Icon(g.icone, null, Modifier.padding(end = 12.dp).size(28.dp), tint = g.cor ?: MaterialTheme.colorScheme.primary)
            Text(g.nome, Modifier.semantics { heading() }, style = TituloFaixa.copy(fontSize = 31.sp, lineHeight = 35.sp), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (g.detalhe != null) Text(g.detalhe, Modifier.padding(top = 3.dp), color = suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (g.faixas.isNotEmpty()) {
            val ano = if (g.numerada) g.faixas.maxOfOrNull { it.ano }?.takeIf { it > 0 } else null
            val quantas = pluralStringResource(R.plurals.n_musicas, g.faixas.size, g.faixas.size)
            val tempo = formatarTempo(g.faixas.sumOf { it.duracaoMs } / 1000)
            Text(listOfNotNull(ano?.toString(), quantas, tempo).joinToString(", "), Modifier.padding(top = 3.dp), color = suave, fontSize = 15.sp)
        }
    }
}

/** O principal é embaralhar; num álbum, que tem ordem, é tocar. */
@Composable
private fun Botoes(nav: Navegador, g: Grupo, modifier: Modifier) {
    val app = lembrarApp()
    val recursos = LocalResources.current
    val cores = LocalCores.current
    val tocar = { app.tocador.tocarEmOrdem(g.faixas) }
    val misturar = { embaralhar(app, nav, recursos, g.faixas, g.nome) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        BotaoGrande(
            if (g.numerada) Icones.tocar else Icones.aleatorio, stringResource(if (g.numerada) R.string.tocar else R.string.embaralhar),
            Modifier.weight(1f), aoTocar = if (g.numerada) tocar else misturar,
        )
        Box(
            Modifier.size(58.dp).clip(CircleShape).drawBehind { drawRect(cores.texto.copy(alpha = .14f)) }
                .clickable(role = Role.Button, onClick = if (g.numerada) misturar else tocar),
            Alignment.Center,
        ) {
            Icon(
                if (g.numerada) Icones.aleatorio else Icones.tocar, stringResource(if (g.numerada) R.string.embaralhar else R.string.tocar),
                Modifier.size(24.dp), tint = cores.texto,
            )
        }
    }
}
