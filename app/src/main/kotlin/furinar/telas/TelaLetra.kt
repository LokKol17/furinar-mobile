package furinar.telas

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableDoubleState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.letras.Resposta
import furinar.nucleo.Letra
import furinar.nucleo.Linha
import furinar.nucleo.indiceDaLinha
import furinar.nucleo.progressoDaLinha
import furinar.som.Estado
import kotlinx.coroutines.delay

val EstiloLetra = TextStyle(
    fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 35.sp, letterSpacing = (-.012).em,
)
private const val PAUSA_AO_ROLAR_MS = 4_000L

/** A letra da faixa atual; `null` enquanto procura. */
@Composable
fun lembrarLetra(estado: Estado, tentativa: Int = 0): Resposta? {
    val app = lembrarApp()
    val faixa = estado.faixa ?: return null
    val daInternet by app.preferencias.letrasDaInternet.fluxo.collectAsStateWithLifecycle()
    var resposta by remember(faixa.chave) { mutableStateOf<Resposta?>(null) }
    val etiquetas = estado.etiquetas
    LaunchedEffect(faixa.chave, etiquetas == null, etiquetas?.letra, daInternet, tentativa) {
        // As etiquetas chegam logo depois da faixa; sem esperar, iria à internet à toa
        if (etiquetas == null) delay(1_500)
        resposta = app.letras.buscar(faixa, etiquetas?.letra)
    }
    return resposta
}

/** Onde a música está, em segundos, a cada quadro enquanto toca. */
@Composable
fun lembrarTempo(linhas: List<Linha>, tocando: Boolean): MutableDoubleState {
    val tocador = lembrarApp().tocador
    val tempo = remember(linhas) { mutableDoubleStateOf(tocador.posicaoMs() / 1000.0) }
    LaunchedEffect(linhas, tocando) {
        while (true) {
            if (tocando) withFrameNanos { } else delay(250)
            tempo.doubleValue = tocador.posicaoMs() / 1000.0
        }
    }
    return tempo
}

/** Com [emVideo], a letra divide o palco com o vídeo: menor, e tocar nela não a troca pela capa. */
@Composable
fun LetraNoPalco(nav: Navegador, estado: Estado, emVideo: Boolean = false) {
    if (estado.faixa == null) return
    val daInternet by lembrarApp().preferencias.letrasDaInternet.fluxo.collectAsStateWithLifecycle()
    var tentativa by remember { mutableIntStateOf(0) }
    val resposta = lembrarLetra(estado, tentativa)
    val voltar = if (emVideo) Modifier else Modifier.clickable(
        remember { MutableInteractionSource() }, null, onClickLabel = stringResource(R.string.mostrar_capa),
    ) { nav.verLetra = false }

    if (emVideo && (resposta == Resposta.NaoTem || resposta == Resposta.SemRede)) {
        Box(Modifier.fillMaxSize().padding(horizontal = 28.dp), Alignment.Center) {
            Text(
                stringResource(if (resposta == Resposta.NaoTem) R.string.sem_letra else R.string.letra_sem_rede),
                color = LocalCores.current.suave, textAlign = TextAlign.Center,
            )
        }
        return
    }
    when (val r = resposta) {
        null -> Box(Modifier.fillMaxSize().then(voltar))
        is Resposta.Achou -> when (val letra = r.letra) {
            is Letra.Sincronizada -> Sincronizada(letra.linhas, estado.tocando, emVideo, voltar)
            is Letra.Livre -> Column(
                Modifier.fillMaxSize().then(voltar).sumindoNasPontas().verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = if (emVideo) 18.dp else 40.dp, bottom = 90.dp),
            ) {
                letra.linhas.forEach { Text(it, style = EstiloLetra.copy(fontSize = 22.sp, lineHeight = 30.sp)) }
            }
        }
        Resposta.NaoTem -> Box(Modifier.fillMaxSize().then(voltar), Alignment.Center) {
            Vazio(
                stringResource(R.string.sem_letra),
                stringResource(if (daInternet) R.string.sem_letra_dica else R.string.sem_letra_desligada),
            )
        }
        Resposta.SemRede -> Box(Modifier.fillMaxSize().then(voltar), Alignment.Center) {
            Vazio(stringResource(R.string.letra_sem_rede), stringResource(R.string.letra_sem_rede_dica)) {
                BotaoCheio(stringResource(R.string.tentar_de_novo), forte = false) { tentativa++ }
            }
        }
    }
}

@Composable
private fun Sincronizada(linhas: List<Linha>, tocando: Boolean, emVideo: Boolean, voltar: Modifier) {
    val tocador = lembrarApp().tocador
    val estilo = if (emVideo) EstiloLetra.copy(fontSize = 23.sp, lineHeight = 28.sp) else EstiloLetra
    val tempo = lembrarTempo(linhas, tocando)
    val atual by remember(linhas) { derivedStateOf { indiceDaLinha(linhas, tempo.doubleValue) } }
    val lista = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, atual))
    var soltoAte by remember { mutableLongStateOf(0L) }

    LaunchedEffect(lista) {
        lista.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) soltoAte = Long.MAX_VALUE
            if (it is DragInteraction.Stop || it is DragInteraction.Cancel) soltoAte = System.currentTimeMillis() + PAUSA_AO_ROLAR_MS
        }
    }
    LaunchedEffect(atual, soltoAte) {
        if (soltoAte == Long.MAX_VALUE) return@LaunchedEffect
        delay((soltoAte - System.currentTimeMillis()).coerceAtLeast(0))
        lista.animateScrollToItem(maxOf(0, atual))
    }

    BoxWithConstraints(Modifier.fillMaxSize().then(voltar)) {
        LazyColumn(
            Modifier.fillMaxSize().sumindoNasPontas(),
            state = lista,
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = maxHeight * if (emVideo) .24f else .36f, bottom = maxHeight * .6f),
            verticalArrangement = Arrangement.spacedBy(17.dp),
        ) {
            itemsIndexed(linhas) { i, linha ->
                LinhaCantada(
                    linha.texto, i.compareTo(atual), { progressoDaLinha(linhas, i, tempo.doubleValue) },
                    Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) {
                        soltoAte = 0
                        tocador.irPara((linha.tempo * 1000).toLong())
                    },
                    estilo,
                )
            }
        }
    }
}

/** [quando]: antes (-1), agora (0) ou depois (1). A linha de agora enche conforme é cantada. */
@Composable
fun LinhaCantada(texto: String, quando: Int, progresso: () -> Float, modifier: Modifier, estilo: TextStyle) {
    val cores = LocalCores.current
    var medida by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        texto.ifEmpty { "♪" },
        modifier.drawWithContent {
            val m = medida ?: return@drawWithContent
            when {
                quando < 0 -> drawText(m, cores.texto.copy(alpha = .34f))
                quando > 0 -> drawText(m, cores.texto.copy(alpha = .46f))
                texto.isEmpty() -> drawText(m, cores.texto)
                else -> encher(m, progresso(), cores)
            }
        },
        color = cores.texto, style = estilo, onTextLayout = { medida = it },
    )
}

private fun DrawScope.encher(m: TextLayoutResult, progresso: Float, cores: Cores) {
    drawText(m, cores.texto.copy(alpha = .46f))
    val cantado = progresso * m.layoutInput.text.length
    for (l in 0 until m.lineCount) {
        val de = m.getLineStart(l)
        val ate = m.getLineEnd(l, visibleEnd = true)
        if (cantado <= de) break
        val c = cantado.toInt()
        val direita = m.getLineRight(l)
        // Da direita para a esquerda não dá para encher por posição: acende a linha inteira
        val x = if (c >= ate || m.getParagraphDirection(de) == ResolvedTextDirection.Rtl) size.width else {
            val a = m.getHorizontalPosition(c, true)
            val b = if (c + 1 >= ate) direita else m.getHorizontalPosition(c + 1, true)
            a + (b - a) * (cantado - c)
        }
        clipRect(0f, m.getLineTop(l), x, m.getLineBottom(l)) { drawText(m, cores.texto) }
    }
}

private fun Modifier.sumindoNasPontas() =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(0f to Color.Transparent, .12f to Color.Black, .72f to Color.Black, .92f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }
