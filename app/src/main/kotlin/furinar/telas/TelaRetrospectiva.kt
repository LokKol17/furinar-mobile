package furinar.telas

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.nucleo.Periodo
import furinar.nucleo.Resumo
import furinar.nucleo.Tocada
import furinar.nucleo.em
import furinar.nucleo.epocaDeAviso
import furinar.nucleo.periodosDe
import furinar.nucleo.prontaParaVer
import furinar.nucleo.resumir
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val NA_LISTA = 30

private class Ouvidas(val tocadas: List<Tocada>, val periodos: List<Periodo>)
private class Cartao(val periodo: Periodo, val resumo: Resumo, val imagem: Bitmap) {
    val naTela: ImageBitmap = imagem.asImageBitmap()
}

/** O que se ouviu num mês ou num ano, num cartão para mandar aos amigos. Tudo sai do histórico guardado no celular. */
@Composable
fun TelaRetrospectiva(nav: Navegador, destino: Destino.Retrospectiva) {
    val app = lembrarApp()
    val contexto = LocalContext.current
    val porChave by app.biblioteca.porChave.collectAsStateWithLifecycle()
    val estado by app.tocador.estado.collectAsStateWithLifecycle()
    val favoritas by app.biblioteca.favoritas.collectAsStateWithLifecycle()
    val guardadas by app.armazem.guardadas.collectAsStateWithLifecycle()
    // Como estava ao abrir: o cartão não muda a cada música que toca
    val ouvidas by produceState<Ouvidas?>(null, nav.historicoMudou) {
        val todas = app.biblioteca.tocadas()
        value = withContext(Dispatchers.Default) { Ouvidas(todas, periodosDe(todas, LocalDate.now(), ZoneId.systemDefault())) }
        prontaParaVer(todas, LocalDate.now(), ZoneId.systemDefault(), "")?.let { app.preferencias.retroVista.valor = "$it" }
    }
    var escolhido by rememberSaveable { mutableStateOf(destino.periodo?.toString()) }
    val o = ouvidas
    val periodo = o?.periodos?.let { p -> p.find { "$it" == escolhido } ?: p.firstOrNull() }
    val cartao by produceState<Cartao?>(null, o, periodo, porChave.isEmpty()) {
        if (o == null || periodo == null) return@produceState
        value = withContext(Dispatchers.IO) {
            val resumo = resumir(o.tocadas.em(periodo, ZoneId.systemDefault()))
            val (imagem, paleta) = desenharCartao(contexto, periodo, resumo, app.biblioteca.porChave.value)
            nav.paletas[destino] = paleta
            Cartao(periodo, resumo, imagem)
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopoComVolta(nav, stringResource(R.string.retrospectiva))
        if (o == null) return@Column
        if (periodo == null) return@Column Vazio(stringResource(R.string.retro_vazia), stringResource(R.string.retro_vazia_texto))
        val c = cartao
        val achadas = remember(c, porChave) { c?.resumo?.musicas.orEmpty().take(NA_LISTA).mapNotNull { porChave[it.chave] }.distinctBy { it.chave } }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            item(key = "periodos") {
                LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(o.periodos, key = { "$it" }) { p -> Etiqueta(nomeDoPeriodo(contexto, p).replaceFirstChar(Char::uppercase), p == periodo) { escolhido = "$p" } }
                }
            }
            if (c == null) return@LazyColumn
            item(key = "cartao") {
                Column(Modifier.padding(horizontal = 40.dp, vertical = 14.dp).widthIn(max = 330.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val falado = stringResource(R.string.meu_periodo, nomeDoPeriodo(contexto, c.periodo)) + ". " +
                        c.resumo.musicas.take(5).joinToString { it.titulo }
                    Image(c.naTela, falado, Modifier.fillMaxWidth().aspectRatio(9 / 16f).clip(RoundedCornerShape(20.dp)))
                    BotaoCheio(stringResource(R.string.compartilhar), Icones.compartilhar, Modifier.padding(top = 16.dp).fillMaxWidth()) {
                        app.escopo.launch { partilhar(contexto, c.imagem, c.periodo) }
                    }
                }
            }
            if (achadas.isNotEmpty()) item(key = "cabeca") { Cabeca(stringResource(R.string.mais_ouvidas)) }
            itemsIndexed(achadas, key = { _, f -> f.chave }) { i, f ->
                LinhaDeFaixa(
                    f, atual = f.chave == estado.faixa?.chave, favorita = f.chave in favoritas, guardadas = guardadas,
                    aoTocar = { app.tocador.tocar(achadas, i) }, aoMenu = { nav.folha = Folha.DaFaixa(f) },
                )
            }
            item(key = "fim") {
                Text(
                    stringResource(R.string.retro_privada), Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp, lineHeight = 19.sp,
                )
                LinhaDeMenu(null, stringResource(R.string.apagar_historico), cor = MaterialTheme.colorScheme.primary) { nav.folha = Folha.ApagarHistorico }
            }
        }
    }
}

/** Abre a escolha do Android com a imagem. Só quem a pessoa escolher pode lê-la. */
private suspend fun partilhar(contexto: Context, imagem: Bitmap, periodo: Periodo) {
    val uri = withContext(Dispatchers.IO) {
        runCatching {
            val pasta = File(contexto.cacheDir, "partilha").apply { mkdirs() }
            val arquivo = File(pasta, "furinar-$periodo.jpg")
            arquivo.outputStream().use { imagem.compress(Bitmap.CompressFormat.JPEG, 93, it) }
            FileProvider.getUriForFile(contexto, "${contexto.packageName}.partilha", arquivo)
        }.getOrNull()
    } ?: return
    val mandar = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // É por aqui que a escolha mostra a miniatura
    mandar.clipData = ClipData.newRawUri(null, uri)
    runCatching { contexto.startActivity(Intent.createChooser(mandar, null)) }
}

/** Nos primeiros dias do mês, o convite no Início para ver a retrospectiva que ficou pronta. */
@Composable
fun RetrospectivaPronta(nav: Navegador) {
    val app = lembrarApp()
    val contexto = LocalContext.current
    val vista by app.preferencias.retroVista.fluxo.collectAsStateWithLifecycle()
    val hoje = LocalDate.now()
    if (!epocaDeAviso(hoje)) return Convite(nav)
    val pronta by produceState<Periodo?>(null, hoje, vista) {
        val todas = app.biblioteca.tocadas()
        value = withContext(Dispatchers.Default) { prontaParaVer(todas, hoje, ZoneId.systemDefault(), vista) }
    }
    val p = pronta ?: return Convite(nav)
    CartaoDeAviso(
        stringResource(R.string.retro_pronta, nomeDoPeriodo(contexto, p)), stringResource(R.string.retro_pronta_texto),
        aoAbrir = { nav.abrir(Destino.Retrospectiva(p)) }, aoDispensar = { app.preferencias.retroVista.valor = "$p" },
    )
}
