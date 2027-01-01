package furinar.telas

import android.content.Intent
import android.content.res.Resources
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.App
import furinar.Atualizacao
import furinar.R
import furinar.biblioteca.Album
import furinar.biblioteca.Faixa
import furinar.nucleo.formatarTempo
import furinar.nucleo.paletaDa
import furinar.som.Estado
import kotlinx.coroutines.launch
import kotlin.math.sin

/** Quantas músicas de cada lista aparecem no Início. */
private const val AMOSTRA = 4

@Composable
fun Topo(titulo: String, botoes: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 64.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(titulo, Modifier.weight(1f).semantics { heading() }, style = TituloTela, maxLines = 1, overflow = TextOverflow.Ellipsis)
        botoes()
    }
}

/** Embaralha [lista] e, se havia outra fila, oferece a volta a ela. */
fun embaralhar(app: App, nav: Navegador, recursos: Resources, lista: List<Faixa>, nome: String? = null) {
    val tocaveis = app.tocador.tocaveis(lista)
    if (tocaveis.isEmpty()) return
    val antes = app.tocador.foto()
    app.tocador.tocarEmbaralhado(tocaveis)
    if (antes == null) return
    val oQue = nome ?: recursos.getQuantityString(R.plurals.n_musicas, tocaveis.size, tocaveis.size)
    app.escopo.launch {
        nav.recado(recursos.getString(R.string.embaralhando, oQue), recursos.getString(R.string.desfazer)) { app.tocador.voltarA(antes) }
    }
}

/** A música em que parou no alto, o botão de embaralhar logo abaixo, e as listas. */
@Composable
fun TelaInicio(nav: Navegador, arte: Arte) {
    val app = lembrarApp()
    val recursos = LocalResources.current
    val estado by app.tocador.estado.collectAsStateWithLifecycle()
    val faixas by app.biblioteca.faixas.collectAsStateWithLifecycle()
    val hoje by app.vitrine.hoje.collectAsStateWithLifecycle()
    val favoritas by app.biblioteca.favoritas.collectAsStateWithLifecycle()
    val guardadas by app.armazem.guardadas.collectAsStateWithLifecycle()
    val conta by app.servidor.conta.collectAsStateWithLifecycle()
    val cores = LocalCores.current
    val todas = faixas.orEmpty()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // De ponta a ponta, mas sempre com o botão de embaralhar à vista
        val deitado = maxWidth > maxHeight && maxHeight < 480.dp
        val altura = if (deitado) 96.dp else minOf(maxWidth * .82f, maxHeight * .44f).coerceAtLeast(150.dp)
        val lista = rememberLazyListState()
        val sumiu = with(LocalDensity.current) { altura.toPx() }
        val vazia = todas.isEmpty()
        LaunchedEffect(lista, sumiu, vazia) {
            snapshotFlow { !vazia && lista.firstVisibleItemIndex == 0 && lista.firstVisibleItemScrollOffset < sumiu }.collect { nav.palcoNaTela = it }
        }
        if (vazia) return@BoxWithConstraints Column(Modifier.fillMaxSize()) {
            Topo(if (faixas == null) "" else stringResource(R.string.inicio)) { Ajustes(nav) }
            if (faixas != null) SemMusicas(nav)
        }
        LazyColumn(Modifier.fillMaxSize(), lista, contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "palco") { PalcoDoInicio(nav, arte, estado, altura, deitado, todas) }
            item(key = "versao") { VersaoNova() }
            if (hoje.misturas.isNotEmpty()) item(key = "misturas") {
                Cabeca(stringResource(R.string.embaralhar_so))
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(hoje.misturas, key = { it.destino.toString() }) { m ->
                        val nome = nomeDa(m)
                        CartaoDeMistura(m, nome, aoAbrir = { nav.abrir(m.destino) }) { embaralhar(app, nav, recursos, m.faixas, nome) }
                    }
                }
            }
            fun LazyListScope.amostra(titulo: Int, destino: Destino, musicas: List<Faixa>) {
                if (musicas.isEmpty()) return
                item(key = "$destino") { Cabeca(stringResource(titulo), aoVerTodas = if (musicas.size > AMOSTRA) ({ nav.abrir(destino) }) else null) }
                itemsIndexed(musicas.take(AMOSTRA), key = { _, f -> "$destino ${f.chave}" }, contentType = { _, _ -> 1 }) { i, f ->
                    LinhaDeFaixa(
                        f, atual = f.chave == estado.faixa?.chave, favorita = f.chave in favoritas, guardadas = guardadas,
                        aoTocar = { app.tocador.tocar(musicas, i) }, aoMenu = { nav.folha = Folha.DaFaixa(f) },
                    )
                }
            }
            amostra(R.string.chegou_agora, Destino.Novas, hoje.novas)
            amostra(R.string.para_redescobrir, Destino.Esquecidas, hoje.esquecidas)
            item(key = "atalhos") {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 22.dp)) {
                    Atalho(Icones.estrela, stringResource(R.string.favoritas), Ouro) { nav.abrir(Destino.Favoritas) }
                    Atalho(Icones.onda, stringResource(R.string.mais_tocadas)) { nav.abrir(Destino.MaisTocadas) }
                    if (conta != null) Atalho(Icones.baixada, stringResource(R.string.baixadas)) { nav.abrir(Destino.Baixadas) }
                    Atalho(Icones.video, stringResource(R.string.videos)) { nav.abrir(Destino.Videos) }
                }
            }
        }
        // A hora e a bateria continuam legíveis quando a lista passa por baixo
        Box(
            Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).drawBehind {
                val quanto = if (lista.firstVisibleItemIndex > 0) 1f else (lista.firstVisibleItemScrollOffset / sumiu).coerceIn(0f, 1f)
                drawRect(cores.fundo.copy(alpha = .9f * quanto))
            },
        )
    }
}

@Composable
private fun Ajustes(nav: Navegador) = Botao(Icones.ajustes, stringResource(R.string.configuracoes)) { nav.abrir(Destino.Configuracoes) }

// ---- o palco ----

/**
 * A música atual, ou uma sorteada para quem ainda não ouviu nada. A onda mostra
 * onde parou. Com o celular [deitado], a capa vai para o lado do título e tudo cabe numa linha.
 */
@Composable
private fun PalcoDoInicio(nav: Navegador, arte: Arte, estado: Estado, alturaDaCapa: Dp, deitado: Boolean, todas: List<Faixa>) {
    val app = lembrarApp()
    val recursos = LocalResources.current
    val cores = LocalCores.current
    val temFila = estado.faixa != null
    val faixa = estado.faixa ?: nav.sorteada
    val posicao = lembrarPosicao(app.tocador, faixa, estado.tocando)
    val mare = lembrarMare(faixa)
    val lado = lembrarPuxao()
    val duracao = if (temFila) estado.duracaoMs else 0
    val tocar = { if (temFila) app.tocador.alternar() else if (faixa != null) app.tocador.tocarEmbaralhado(app.tocador.tocaveis(todas), faixa) }
    val abrir = { if (temFila) nav.player = true else tocar() }
    val oQueAbre = stringResource(if (temFila) R.string.abrir_player else R.string.tocar)
    val embaralharTudo = { embaralhar(app, nav, recursos, todas) }
    var alturaDaAgua by remember { mutableIntStateOf(0) }

    Box(Modifier.fillMaxWidth().then(if (temFila) Modifier.trocaDeMusica(lado) else Modifier)) {
        Crossfade(
            arte,
            Modifier.fillMaxWidth().height(alturaDaCapa).clickable(remember { MutableInteractionSource() }, null, onClickLabel = oQueAbre, onClick = abrir),
            tween(450), label = "capa",
        ) { a ->
            Box(Modifier.fillMaxSize().drawBehind { if (deitado || a.capa == null || lado.valor != 0f) nevoa(a, cores, 0f) }) {
                if (!deitado) a.capa?.let { Image(it, null, Modifier.fillMaxSize().segueODedo(lado), contentScale = ContentScale.Crop) }
            }
        }
        Box(Modifier.fillMaxWidth().height(110.dp).drawBehind { drawRect(Brush.verticalGradient(listOf(cores.fundo.copy(alpha = .72f), Color.Transparent))) })
        Column(
            Modifier.padding(top = alturaDaCapa - ALTURA_MARE).fillMaxWidth().onSizeChanged { alturaDaAgua = it.height }
                .drawBehind { clipRect(top = ALTURA_MARE.toPx()) { agua(arte, cores, size.height, cores.fundo) } },
        ) {
            BarraMare(
                mare, { if (duracao > 0) (posicao.longValue.toFloat() / duracao).coerceIn(0f, 1f) else 0f }, duracao, {}, {},
                soMostra = true, agua = { agua(arte, cores, alturaDaAgua.toFloat(), cores.fundo) },
            )
            Row(Modifier.padding(start = 20.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (deitado) arte.capa?.let { Image(it, null, Modifier.padding(end = 16.dp).size(64.dp).segueODedo(lado).clip(CantoCartao), contentScale = ContentScale.Crop) }
                Column(Modifier.weight(1f).clickable(remember { MutableInteractionSource() }, null, onClickLabel = oQueAbre, onClick = abrir).padding(end = 16.dp)) {
                    Text(faixa?.titulo.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TituloFaixa)
                    if (faixa != null) QuemEOnde(faixa, posicao, parada = temFila && !estado.tocando && !estado.carregando)
                }
                Box(
                    Modifier.size(54.dp).clip(CircleShape).drawBehind { drawRect(cores.texto.copy(alpha = .14f)) }.clickable(role = Role.Button, onClick = tocar),
                    contentAlignment = Alignment.Center,
                ) {
                    AnelDeEspera(estado.carregando, cores.acento)
                    Icon(
                        if (estado.tocando) Icones.pausar else Icones.tocar, stringResource(if (estado.tocando) R.string.pausar else R.string.tocar),
                        Modifier.size(24.dp), tint = cores.texto,
                    )
                }
                if (deitado) EmbaralharTudo(todas.size, Modifier.padding(start = 16.dp).width(320.dp), embaralharTudo)
            }
            if (!deitado) EmbaralharTudo(todas.size, Modifier.padding(start = 20.dp, end = 20.dp, top = 30.dp).widthIn(max = 560.dp).fillMaxWidth(), embaralharTudo)
        }
        Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 8.dp, end = 12.dp).clip(CircleShape).drawBehind { drawRect(cores.fundo.copy(alpha = .45f)) }) { Ajustes(nav) }
    }
}

@Composable
private fun EmbaralharTudo(quantas: Int, modifier: Modifier, aoTocar: () -> Unit) =
    BotaoGrande(Icones.aleatorio, stringResource(R.string.embaralhar_a_biblioteca), modifier, pluralStringResource(R.plurals.n_musicas, quantas, quantas), aoTocar)

/** O que mais se faz na tela. */
@Composable
fun BotaoGrande(icone: ImageVector, texto: String, modifier: Modifier = Modifier, detalhe: String? = null, aoTocar: () -> Unit) {
    val cores = LocalCores.current
    Row(
        modifier.clip(CircleShape).drawBehind { drawRect(cores.acento) }.clickable(role = Role.Button, onClick = aoTocar)
            .heightIn(min = 58.dp).padding(horizontal = 22.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icone, null, Modifier.size(24.dp), tint = cores.sobreAcento)
        Text(
            texto, Modifier.weight(1f).padding(horizontal = 13.dp),
            color = cores.sobreAcento, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
        )
        if (detalhe != null) Text(detalhe, color = cores.sobreAcento.copy(alpha = .75f), fontSize = 13.5.sp)
    }
}

/** O artista e, com a música parada no meio, em que ponto ela ficou. */
@Composable
private fun QuemEOnde(faixa: Faixa, posicao: MutableLongState, parada: Boolean) {
    val segundos by remember(posicao) { derivedStateOf { posicao.longValue / 1000 } }
    val quem = faixa.artista ?: stringResource(R.string.artista_desconhecido)
    Text(
        if (parada && segundos > 0) stringResource(R.string.parou_em, quem, formatarTempo(segundos)) else quem,
        Modifier.padding(top = 3.dp), color = LocalCores.current.suave, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

// ---- as prateleiras ----

@Composable
fun Cabeca(titulo: String, acao: String = stringResource(R.string.ver_todas), aoVerTodas: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 20.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(titulo, Modifier.weight(1f).semantics { heading() }, style = TituloSecao)
        if (aoVerTodas != null) {
            Box(Modifier.clip(CantoCartao).clickable(role = Role.Button, onClick = aoVerTodas).heightIn(min = 48.dp).padding(horizontal = 12.dp), Alignment.Center) {
                Text(acao, color = MaterialTheme.colorScheme.primary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
fun nomeDa(m: Mistura): String = when (val d = m.destino) {
    Destino.Favoritas -> stringResource(R.string.favoritas)
    Destino.MaisTocadas -> stringResource(R.string.mais_tocadas)
    Destino.Esquecidas -> stringResource(R.string.esquecidas)
    Destino.Novas -> stringResource(R.string.novas)
    Destino.Baixadas -> stringResource(R.string.baixadas)
    is Destino.DaDecada -> nomeDaDecada(d.ano)
    else -> m.nome.orEmpty()
}

/** Uma onda de enfeite, que não anda: [fase] muda o desenho dela. */
fun ondaParada(largura: Float, crista: Float, fase: Int, topo: Float = 0f) = Path().apply {
    for (x in 0..60) {
        val u = x / 60f
        val y = topo + crista * (1 - (.5f + .4f * sin(u * 7 + fase) + .1f * sin(u * 19)))
        if (x == 0) moveTo(0f, y) else lineTo(largura * u, y)
    }
}

/** Da onda para baixo. */
fun Path.ateOFundo(area: Size) = Path().also {
    it.addPath(this)
    it.lineTo(area.width, area.height)
    it.lineTo(0f, area.height)
    it.close()
}

/** Três capas e a água na cor do nome. Tocar embaralha; segurar abre a lista. */
@Composable
private fun CartaoDeMistura(m: Mistura, nome: String, aoAbrir: () -> Unit, aoEmbaralhar: () -> Unit) {
    val paleta = remember(m.cor) { paletaDa(m.cor) }
    val texto = Color(paleta.texto)
    Box(
        Modifier.width(158.dp).clip(RoundedCornerShape(14.dp)).background(Color(paleta.alto))
            .combinedClickable(
                role = Role.Button, onClickLabel = stringResource(R.string.embaralhar),
                onLongClickLabel = stringResource(R.string.abrir_lista), onLongClick = aoAbrir, onClick = aoEmbaralhar,
            ),
    ) {
        Row(Modifier.fillMaxWidth().height(126.dp)) { m.capas.forEach { Miniatura(it, Modifier.weight(1f).fillMaxHeight(), 0.dp) } }
        Row(
            Modifier.padding(top = 104.dp).fillMaxWidth()
                .drawWithCache {
                    val onda = ondaParada(size.width, 16.dp.toPx(), nome.length)
                    val corpo = onda.ateOFundo(size)
                    val risco = Stroke(2.dp.toPx())
                    onDrawBehind {
                        drawPath(corpo, Color(paleta.alto))
                        drawPath(onda, Color(paleta.acento), style = risco)
                    }
                }
                .heightIn(min = 72.dp).padding(start = 13.dp, end = 12.dp, top = 20.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                Text(nome, color = texto, fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(pluralStringResource(R.plurals.n_musicas, m.faixas.size, m.faixas.size), color = texto.copy(alpha = .7f), fontSize = 12.sp, maxLines = 1)
            }
            Icon(Icones.aleatorio, null, Modifier.padding(start = 6.dp, bottom = 2.dp).size(19.dp), tint = texto.copy(alpha = .85f))
        }
    }
}

@Composable
private fun RowScope.Atalho(icone: ImageVector, texto: String, cor: Color = MaterialTheme.colorScheme.primary, aoTocar: () -> Unit) {
    Column(
        Modifier.weight(1f).clip(CantoCartao).clickable(role = Role.Button, onClick = aoTocar).heightIn(min = 64.dp).padding(horizontal = 2.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(icone, null, Modifier.size(25.dp), tint = cor)
        Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 2, textAlign = TextAlign.Center)
    }
}

/** Abre a página da versão no navegador. */
@Composable
fun lembrarPaginaDaVersao(): (String) -> Unit {
    val contexto = LocalContext.current
    return { versao -> runCatching { contexto.startActivity(Intent(Intent.ACTION_VIEW, Atualizacao.pagina(versao).toUri())) } }
}

@Composable
private fun VersaoNova() {
    val app = lembrarApp()
    val nova by app.atualizacao.nova.collectAsStateWithLifecycle()
    val dispensada by app.preferencias.versaoDispensada.fluxo.collectAsStateWithLifecycle()
    val abrir = lembrarPaginaDaVersao()
    val versao = nova?.takeIf { it != dispensada } ?: return
    Row(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp).widthIn(max = 560.dp).fillMaxWidth().clip(CantoCartao)
            .background(MaterialTheme.colorScheme.surfaceVariant).clickable(role = Role.Button) { abrir(versao) }.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.versao_nova, versao), fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.versao_nova_ver), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp)
        }
        Botao(Icones.fechar, stringResource(R.string.dispensar), tamanho = 20.dp) { app.preferencias.versaoDispensada.valor = versao }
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
