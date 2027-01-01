package furinar.telas

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.Preferencia
import furinar.R
import furinar.biblioteca.Album
import furinar.biblioteca.Artista
import furinar.biblioteca.Faixa
import furinar.nucleo.Corretor
import furinar.nucleo.normalizarBusca
import furinar.nucleo.notaDaBusca
import furinar.nucleo.palavrasDaBusca
import furinar.nucleo.paletaDa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Quantas músicas aparecem antes de artistas e álbuns. */
private const val PRIMEIRAS = 5
private const val ULTIMAS_BUSCAS = 5

private class Achados(
    val artistas: List<Artista>, val albuns: List<Album>, val faixas: List<Faixa>, val videos: List<Faixa>,
    /** O que foi procurado de verdade, quando o que se digitou não existe. */
    val conserto: String?,
) {
    val nada get() = artistas.isEmpty() && albuns.isEmpty() && faixas.isEmpty() && videos.isEmpty()
}

@Composable
fun TelaBusca(nav: Navegador) {
    val app = lembrarApp()
    val b = app.biblioteca
    val faixas by b.faixas.collectAsStateWithLifecycle()
    val videos by b.videos.collectAsStateWithLifecycle()
    val albuns by b.albuns.collectAsStateWithLifecycle()
    val artistas by b.artistas.collectAsStateWithLifecycle()
    var texto by rememberSaveable { mutableStateOf("") }
    val foco = LocalFocusManager.current
    // Só montado quando uma busca não acha nada
    val corretor = remember(faixas, videos) { lazy { Corretor((faixas.orEmpty() + videos.orEmpty()).map { it.busca }) } }
    val achados by produceState<Achados?>(null, texto, faixas, videos, albuns, artistas) {
        val digitadas = palavrasDaBusca(texto)
        if (digitadas.isEmpty()) {
            value = null
            return@produceState
        }
        delay(80) // ainda digitando
        value = withContext(Dispatchers.Default) {
            val escutas = b.escutas.value
            fun procurar(partes: List<String>, conserto: String?): Achados {
                fun serve(busca: String) = partes.all { it in busca }
                // A nota é calculada uma vez por música, e não a cada comparação
                fun List<Faixa>?.melhores() = orEmpty().filter { serve(it.busca) }
                    .map { Triple(it, notaDaBusca(it.titulo, it.artista, partes), escutas[it.chave]?.vezes ?: 0) }
                    .sortedWith(compareBy({ it.second }, { -it.third })).map { it.first }
                return Achados(
                    artistas.filter { serve(it.busca) }.sortedByDescending { it.faixas.size }.take(5),
                    albuns.filter { serve(it.busca) }.take(8), faixas.melhores(), videos.melhores(), conserto,
                )
            }
            val certo = procurar(digitadas, null)
            if (!certo.nada) certo else corretor.value.corrigir(digitadas)?.let { procurar(it, it.joinToString(" ")) } ?: certo
        }
    }
    val guardar = { lembrarBusca(app.preferencias.buscas, achados?.conserto ?: texto) }

    // Voltar limpa a busca antes de sair dela
    BackHandler(texto.isNotEmpty() && !nav.player) { texto = "" }
    Column(Modifier.fillMaxSize().imePadding()) {
        Topo(stringResource(R.string.buscar)) {}
        TextField(
            texto, { texto = it },
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            placeholder = { Text(stringResource(R.string.busca_dica)) },
            leadingIcon = { Icon(Icones.busca, null, Modifier.size(22.dp)) },
            trailingIcon = if (texto.isEmpty()) null else ({ Botao(Icones.fechar, stringResource(R.string.limpar), tamanho = 20.dp) { texto = "" } }),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                foco.clearFocus()
                if (achados?.nada == false) guardar()
            }),
            colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
        )
        val a = achados
        when {
            texto.isBlank() -> AntesDeDigitar(nav) { foco.clearFocus(); texto = it }
            a == null -> {}
            a.nada -> Vazio(stringResource(R.string.nada_achado), stringResource(R.string.nada_achado_dica))
            else -> Resultados(nav, a, texto) { foco.clearFocus(); guardar() }
        }
    }
}

private fun lembrarBusca(buscas: Preferencia<String>, nova: String) {
    val limpa = nova.trim().replace('\n', ' ').take(80)
    if (limpa.isEmpty()) return
    val igual = normalizarBusca(limpa)
    buscas.valor = (listOf(limpa) + buscas.valor.lines().filter { it.isNotEmpty() && normalizarBusca(it) != igual }).take(ULTIMAS_BUSCAS).joinToString("\n")
}

/** [aoEscolher] vem antes de abrir ou tocar qualquer resultado. */
@Composable
private fun Resultados(nav: Navegador, a: Achados, texto: String, aoEscolher: () -> Unit) {
    val app = lembrarApp()
    val favoritas by app.biblioteca.favoritas.collectAsStateWithLifecycle()
    val guardadas by app.armazem.guardadas.collectAsStateWithLifecycle()
    val estado by app.tocador.estado.collectAsStateWithLifecycle()
    var todas by rememberSaveable(texto) { mutableStateOf(false) }
    val atual = estado.faixa?.chave

    @Composable
    fun linha(f: Faixa, i: Int, lista: List<Faixa>) = LinhaDeFaixa(
        f, atual = f.chave == atual, favorita = f.chave in favoritas, guardadas = guardadas,
        aoTocar = { aoEscolher(); app.tocador.tocar(lista, i) }, aoMenu = { nav.folha = Folha.DaFaixa(f) },
    )

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (a.conserto != null) item(key = "conserto") {
            Text(
                buildAnnotatedString {
                    append(stringResource(R.string.resultados_para) + " ")
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)) { append(a.conserto) }
                },
                Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
            )
        }
        a.faixas.firstOrNull()?.let { f ->
            item(key = "melhor") {
                val tocando = f.chave == atual && estado.tocando
                Melhor(f, tocando, { nav.folha = Folha.DaFaixa(f) }) {
                    aoEscolher()
                    if (f.chave == atual) app.tocador.alternar() else app.tocador.tocar(a.faixas, 0)
                }
            }
        }
        if (a.faixas.size > 1) {
            val mostradas = if (todas) a.faixas else a.faixas.take(PRIMEIRAS)
            item(key = "musicas") { Titulo(R.string.musicas) }
            itemsIndexed(mostradas.drop(1), key = { _, f -> f.chave }, contentType = { _, _ -> 1 }) { i, f -> linha(f, i + 1, a.faixas) }
            if (mostradas.size < a.faixas.size) item(key = "todas") { Acao(stringResource(R.string.ver_as_musicas, a.faixas.size), Modifier.padding(start = 8.dp)) { todas = true } }
        }
        if (a.artistas.isNotEmpty()) item(key = "artistas") { Titulo(R.string.artistas) }
        items(a.artistas, key = { "a" + it.nome }) { LinhaDeArtista(it) { aoEscolher(); nav.abrir(Destino.DoArtista(it.nome)) } }
        if (a.albuns.isNotEmpty()) item(key = "albuns") { Titulo(R.string.albuns) }
        items(a.albuns, key = { "b" + it.chave }) {
            LinhaComCapa(it.faixas.first(), it.nome, it.artista ?: stringResource(R.string.varios_artistas)) { aoEscolher(); nav.abrir(Destino.DoAlbum(it.chave)) }
        }
        if (a.videos.isNotEmpty()) item(key = "videos") { Titulo(R.string.videos) }
        itemsIndexed(a.videos, key = { _, f -> f.chave }, contentType = { _, _ -> 1 }) { i, f -> linha(f, i, a.videos) }
    }
}

/** A que mais combina com a busca, com a capa grande e o botão de tocar. */
@Composable
private fun Melhor(faixa: Faixa, tocando: Boolean, aoMenu: () -> Unit, aoTocar: () -> Unit) {
    val esquema = MaterialTheme.colorScheme
    val fundo = esquema.surfaceContainerLow
    Row(
        Modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(fundo)
            .combinedClickable(onLongClick = aoMenu, onClick = aoTocar).heightIn(min = 112.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Miniatura(
            faixa,
            Modifier.size(112.dp).drawWithContent {
                drawContent()
                drawRect(Brush.horizontalGradient(.6f to fundo.copy(alpha = 0f), 1f to fundo))
            },
            0.dp,
        )
        Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(faixa.titulo, style = TituloFaixa.copy(fontSize = 21.sp, lineHeight = 25.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                faixa.artista ?: stringResource(R.string.artista_desconhecido), Modifier.padding(top = 2.dp),
                color = esquema.onSurfaceVariant, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.padding(end = 16.dp).size(52.dp).clip(CircleShape).background(esquema.primary), Alignment.Center) {
            Icon(if (tocando) Icones.pausar else Icones.tocar, stringResource(if (tocando) R.string.pausar else R.string.tocar), Modifier.size(22.dp), tint = esquema.onPrimary)
        }
    }
}

/** As últimas buscas, e gêneros e décadas para quem não sabe o que procurar. */
@Composable
private fun AntesDeDigitar(nav: Navegador, aoBuscar: (String) -> Unit) {
    val app = lembrarApp()
    val buscas = app.preferencias.buscas
    val guardadas by buscas.fluxo.collectAsStateWithLifecycle()
    val hoje by app.vitrine.hoje.collectAsStateWithLifecycle()
    val ultimas = remember(guardadas) { guardadas.lines().filter { it.isNotEmpty() } }
    val colunas = if (LocalConfiguration.current.screenWidthDp >= 600) 4 else 2
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        if (ultimas.isNotEmpty()) {
            item(key = "ultimas") { Cabeca(stringResource(R.string.ultimas_buscas), stringResource(R.string.limpar)) { buscas.valor = "" } }
            items(ultimas, key = { "u$it" }) { u ->
                Row(Modifier.animateItem().fillMaxWidth().clickable { aoBuscar(u) }.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icones.relogio, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(u, Modifier.weight(1f).padding(horizontal = 15.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Botao(Icones.fechar, stringResource(R.string.tirar_busca, u), cor = MaterialTheme.colorScheme.onSurfaceVariant, tamanho = 17.dp) {
                        buscas.valor = ultimas.filter { it != u }.joinToString("\n")
                    }
                }
            }
        }
        if (hoje.explorar.isNotEmpty()) {
            item(key = "explorar") { Cabeca(stringResource(R.string.explorar)) }
            items(hoje.explorar.chunked(colunas), key = { "e${it.first().destino}" }, contentType = { 2 }) { fileira ->
                Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    fileira.forEach { m -> CartaoDeExplorar(m, Modifier.weight(1f)) { nav.abrir(m.destino) } }
                    repeat(colunas - fileira.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun CartaoDeExplorar(m: Mistura, modifier: Modifier, aoAbrir: () -> Unit) {
    val paleta = remember(m.cor) { paletaDa(m.cor) }
    val fundo = Color(paleta.alto)
    val texto = Color(paleta.texto)
    val altura = 96.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
    Box(modifier.height(altura).clip(RoundedCornerShape(14.dp)).background(fundo).clickable(role = Role.Button, onClick = aoAbrir)) {
        Miniatura(
            m.capas.firstOrNull(),
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(96.dp).drawWithContent {
                drawContent()
                drawRect(Brush.horizontalGradient(0f to fundo, .8f to fundo.copy(alpha = .12f)))
            },
            0.dp,
        )
        Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 44.dp, bottom = 11.dp)) {
            Text(nomeDa(m), color = texto, fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(pluralStringResource(R.plurals.n_musicas, m.faixas.size, m.faixas.size), Modifier.padding(top = 1.dp), color = texto.copy(alpha = .75f), fontSize = 12.sp, maxLines = 1)
        }
    }
}

@Composable
private fun Acao(texto: String, modifier: Modifier = Modifier, aoTocar: () -> Unit) =
    Box(modifier.clip(CantoCartao).clickable(role = Role.Button, onClick = aoTocar).heightIn(min = 48.dp).padding(horizontal = 12.dp), Alignment.CenterStart) {
        Text(texto, color = MaterialTheme.colorScheme.primary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
    }

@Composable
private fun Titulo(texto: Int) =
    Text(stringResource(texto), Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp).semantics { heading() }, style = TituloSecao, color = MaterialTheme.colorScheme.onSurface)
