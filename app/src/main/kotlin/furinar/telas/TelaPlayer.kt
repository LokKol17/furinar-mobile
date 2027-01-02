package furinar.telas

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.biblioteca.Faixa
import furinar.letras.Resposta
import furinar.nucleo.formatarTempo
import furinar.som.Estado
import furinar.som.Repetir
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Palco em cima (capa ou letra), água embaixo (controles), e a Maré entre os dois. */
@Composable
fun TelaPlayer(nav: Navegador, arte: Arte) {
    val app = lembrarApp()
    val estado by app.tocador.estado.collectAsStateWithLifecycle()
    val cores = LocalCores.current
    val desceu = lembrarPuxao(minimo = 0f)
    // Reaberto antes de acabar de fechar: volta ao lugar
    LaunchedEffect(nav.player) { if (nav.player) desceu.soltar() }
    val limite = with(LocalDensity.current) { 110.dp.toPx() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = desceu.valor }
            .drawBehind { drawRect(cores.fundo) }
            .draggable(
                rememberDraggableState(desceu::mover),
                Orientation.Vertical,
                onDragStopped = { v ->
                    val onde = desceu.valor
                    // Fechando, a tela desce de onde o dedo a deixou
                    if (onde > limite || (v > 1800 && onde > 0)) nav.player = false else desceu.soltar()
                },
            )
            // Nada atrás do player recebe toque
            .clickable(remember { MutableInteractionSource() }, null) {},
    ) {
        val video = estado.faixa?.video == true
        val deitado = maxWidth > maxHeight
        LaunchedEffect(video, deitado) {
            if (!video) nav.telaCheia = false
            if (!video || !deitado) nav.semCheia = false
        }
        if (video) VendoVideo(estado.tocando)
        // Num tablet, deitado é o normal: lá, só pelo botão
        val celular = LocalConfiguration.current.smallestScreenWidthDp < 600
        if (video && (nav.telaCheia || (deitado && celular && !nav.semCheia))) {
            VideoCheio(nav, estado, arte, lembrarMare(estado.faixa))
        } else if (deitado) {
            // Um fundo só, de ponta a ponta; o palco e os controles ficam soltos sobre ele
            Crossfade(arte, animationSpec = tween(600), label = "nevoa") { a ->
                Box(Modifier.fillMaxSize().drawBehind { nevoa(a, cores, VEU_DEITADO) })
            }
            Row(Modifier.fillMaxSize().livreDosLados().navigationBarsPadding()) {
                Palco(nav, arte, estado, Modifier.weight(1f).fillMaxHeight(), solto = true)
                Painel(nav, arte, estado, Modifier.weight(1f).fillMaxHeight().statusBarsPadding(), solto = true)
            }
        } else {
            val folga = 1f + (LocalDensity.current.fontScale - 1f).coerceIn(0f, 1f) * .3f
            // Com vídeo, o palco divide o espaço com a letra: a água cede um pouco
            val agua = (maxHeight * .44f).coerceIn(340.dp, if (video) 352.dp else 400.dp) * folga
            Palco(nav, arte, estado, Modifier.fillMaxWidth().height(maxHeight - agua + 2.dp))
            Painel(nav, arte, estado, Modifier.align(Alignment.BottomStart).fillMaxWidth().height(agua + ALTURA_MARE))
        }
    }
}

@Composable
private fun Palco(nav: Navegador, arte: Arte, estado: Estado, modifier: Modifier, solto: Boolean = false) {
    val app = lembrarApp()
    val cores = LocalCores.current
    val lado = lembrarPuxao()
    val video = estado.faixa?.video == true
    val letraNoVideo by app.preferencias.letraNoVideo.fluxo.collectAsStateWithLifecycle()
    var tentativa by remember { mutableIntStateOf(0) }
    var toqueNaCapa by remember { mutableIntStateOf(0) }
    val querLetra = !video && nav.verLetra
    val resposta = if (querLetra) lembrarLetra(estado, tentativa) else null
    // Uma música sem letra fica com a capa; a letra volta sozinha na próxima que tiver
    var temLetra by remember { mutableStateOf(false) }
    LaunchedEffect(resposta, querLetra) {
        if (querLetra && resposta == null) delay(ESPERA_DA_LETRA_MS)
        temLetra = querLetra && resposta is Resposta.Achou
    }
    val verLetra = if (video) letraNoVideo else querLetra && temLetra

    Box(
        modifier
            .clip(RoundedCornerShape(0.dp))
            .trocaDeMusica(lado),
    ) {
        if (!solto) Crossfade(arte, animationSpec = tween(600), label = "nevoa") { a ->
            Box(Modifier.fillMaxSize().drawBehind { nevoa(a, cores, if (verLetra) VEU_DA_LETRA else 0f) })
        }
        if (video) {
            VideoNoPalco(nav, estado, arte, verLetra)
        } else Crossfade(verLetra, Modifier.fillMaxSize(), tween(TROCA_MS), label = "letra") { letra ->
            if (letra) Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 50.dp)) { LetraNoPalco(resposta, estado.tocando) { nav.verLetra = false } }
            else Crossfade(arte, Modifier.fillMaxSize(), tween(450), label = "capa") { a ->
                Capa(
                    a, solto,
                    Modifier
                        .fillMaxSize()
                        .segueODedo(lado)
                        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = stringResource(R.string.mostrar_letra)) {
                            nav.verLetra = true
                            toqueNaCapa++
                        },
                )
            }
        }
        if (querLetra && !verLetra && resposta !is Resposta.Achou) key(estado.faixa?.chave) {
            RecadoDaLetra(resposta, toqueNaCapa, { tentativa++ }, Modifier.align(Alignment.BottomCenter).padding(start = 20.dp, end = 20.dp, bottom = if (solto) 32.dp else ALTURA_MARE + 14.dp))
        }
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp).height(50.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Botao(Icones.desce, stringResource(R.string.fechar_player)) { nav.player = false }
            Text(
                if (video) stringResource(R.string.videos) else estado.faixa?.album.orEmpty(), Modifier.weight(1f), color = cores.suave, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            )
            Botao(Icones.mais, stringResource(R.string.mais_opcoes)) { estado.faixa?.let { nav.folha = Folha.DaFaixa(it) } }
        }
    }
}

/** Arrastar de lado passa para a próxima ou volta para a anterior. */
@Composable
fun Modifier.trocaDeMusica(lado: Puxao): Modifier {
    val tocador = lembrarApp().tocador
    val limite = with(LocalDensity.current) { 80.dp.toPx() }
    return draggable(
        rememberDraggableState(lado::mover),
        Orientation.Horizontal,
        onDragStopped = { v ->
            val foi = lado.soltar()
            if (abs(foi) > limite || (abs(v) > 1500 && foi * v > 0)) {
                if (foi < 0) tocador.proxima() else tocador.anterior()
            }
        },
    )
}

fun Modifier.segueODedo(lado: Puxao) =
    graphicsLayer { translationX = lado.valor * .6f; alpha = 1f - (abs(lado.valor) / size.width).coerceIn(0f, .7f) }

/** Quanto o fundo escurece por cima da capa desfocada, para o texto se ler. */
private const val VEU_DA_LETRA = .78f
private const val VEU_DEITADO = .66f

fun DrawScope.nevoa(a: Arte, cores: Cores, veu: Float) {
    drawRect(cores.alto)
    a.nevoa?.let {
        drawImage(it, dstSize = IntSize(size.width.toInt() + 1, size.height.toInt() + 1), filterQuality = FilterQuality.Medium)
    }
    drawRect(Brush.verticalGradient(listOf(cores.alto.copy(alpha = .7f), Color.Transparent), endY = size.height * .34f))
    if (veu > 0) drawRect(cores.fundo.copy(alpha = veu))
}

/**
 * A água do painel, com a capa refletida a partir da crista das ondas. O painel
 * mostra da linha para baixo, e a Maré, o que sobe dela: o desenho é o mesmo.
 * No fundo, a água vira a cor [fim]. Com [balanco], o reflexo ondula com a batida.
 */
fun DrawScope.agua(arte: Arte, cores: Cores, altura: Float, fim: Color = cores.fundoAgua, balanco: Balanco? = null) {
    val linha = ALTURA_MARE.toPx()
    drawRect(Brush.verticalGradient(0f to cores.agua, .62f to fim, startY = linha, endY = altura), size = Size(size.width, altura))
    val reflexo = arte.reflexo ?: return
    val sobra = 24.dp.toPx()
    val crista = linha - CRISTA.toPx()
    val tamanho = IntSize((size.width + 2 * sobra).toInt(), ((size.width + sobra) * ALTURA_REFLEXO + CRISTA.toPx()).coerceAtMost(altura - crista).toInt())
    if (balanco == null || balanco.forca == 0f) {
        return drawImage(reflexo, dstOffset = IntOffset(-sobra.toInt(), crista.toInt()), dstSize = tamanho, filterQuality = FilterQuality.Medium)
    }
    balanco.desenhar(this, reflexo, -sobra, crista, tamanho)
    drawRect(
        Brush.verticalGradient(listOf(cores.acento.copy(alpha = BRILHO_DA_BATIDA * balanco.forca), Color.Transparent), startY = crista, endY = linha + (altura - linha) * .5f),
        topLeft = Offset(0f, crista), size = Size(size.width, altura - crista),
    )
}

@Composable
private fun Capa(arte: Arte, solta: Boolean, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.BottomCenter) {
        val capa = arte.capa ?: return@BoxWithConstraints
        if (solta) {
            Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 50.dp, start = 24.dp, end = 24.dp, bottom = 20.dp), Alignment.Center) {
                Image(capa, null, Modifier.aspectRatio(1f).clip(CantoCartao), contentScale = ContentScale.Crop)
            }
            return@BoxWithConstraints
        }
        // De ponta a ponta quando cabe quase inteira; senão, inteira no meio
        val livre = maxHeight - 74.dp
        val inteira = livre < maxWidth * .8f
        val altura = if (inteira) livre else minOf(maxWidth, livre + 24.dp)
        Image(
            capa, null,
            (if (inteira) Modifier.padding(bottom = ALTURA_MARE).size(altura - ALTURA_MARE) else Modifier.fillMaxWidth().height(altura))
                .then(
                    if (inteira) Modifier.clip(CantoCartao)
                    else Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(Brush.verticalGradient(0f to Color.Transparent, .1f to Color.Black), blendMode = BlendMode.DstIn)
                        },
                ),
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
private fun Painel(nav: Navegador, arte: Arte, estado: Estado, modifier: Modifier, solto: Boolean = false) {
    val app = lembrarApp()
    val tocador = app.tocador
    val cores = LocalCores.current
    val faixa = estado.faixa
    val posicao = lembrarPosicao(tocador, faixa, estado.tocando)
    var arrasto by remember { mutableStateOf<Float?>(null) }

    val mare = lembrarMare(faixa)
    // A próxima já fica medida para a troca, só com o player aberto
    lembrarMare(estado.fila.getOrNull(estado.posicao + 1)?.faixa)

    var altura by remember { mutableIntStateOf(0) }
    val balanco = if (solto) null else lembrarBalanco(estado.tocando && nav.player)
    Box(modifier) {
        if (!solto) Box(
            Modifier.fillMaxSize().onSizeChanged { altura = it.height }.drawBehind {
                clipRect(top = ALTURA_MARE.toPx()) { agua(arte, cores, size.height, balanco = balanco) }
            },
        )
        Column(Modifier.fillMaxSize().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            val duracao = estado.duracaoMs
            if (solto) {
                Spacer(Modifier.weight(1f))
                Titulo(nav, faixa)
            }
            BarraMare(
                mare = mare,
                fracao = { if (duracao > 0) (posicao.longValue.toFloat() / duracao).coerceIn(0f, 1f) else 0f },
                duracaoMs = duracao,
                aoArrastar = { arrasto = it },
                aoBuscar = {
                    val ms = (it * duracao).toLong()
                    posicao.longValue = ms
                    tocador.irPara(ms)
                },
                modifier = if (solto) Modifier.widthIn(max = 560.dp).padding(horizontal = 24.dp) else Modifier,
                agua = if (solto) null else { { agua(arte, cores, altura.toFloat(), balanco = balanco) } },
            )
            Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Tempo { arrasto?.let { it * duracao }?.toLong() ?: posicao.longValue }
                Tempo { duracao }
            }
            if (!solto) Titulo(nav, faixa)
            Spacer(Modifier.weight(1f))
            Controles(estado)
            Spacer(Modifier.weight(1f))
            Rodape(nav, estado)
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun Titulo(nav: Navegador, faixa: Faixa?) {
    val app = lembrarApp()
    val cores = LocalCores.current
    val favoritas by app.biblioteca.favoritas.collectAsStateWithLifecycle()
    Row(
        Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(faixa?.titulo.orEmpty(), Modifier.basicMarquee(iterations = 2), maxLines = 1, style = TituloFaixa)
            Text(
                faixa?.artista ?: stringResource(R.string.artista_desconhecido),
                Modifier.clickable(enabled = faixa?.artista != null && !faixa.video && !faixa.deFora) { faixa?.artista?.let { nav.abrir(Destino.DoArtista(it)) } }.padding(vertical = 3.dp),
                color = cores.suave, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        val favorita = faixa != null && faixa.chave in favoritas
        if (faixa?.deFora != true) Botao(
            if (favorita) Icones.estrela else Icones.estrelaVazia,
            stringResource(if (favorita) R.string.tirar_favorita else R.string.favoritar),
            cor = if (favorita) Ouro else cores.texto, tamanho = 28.dp,
        ) { faixa?.let { app.biblioteca.favoritar(it, !favorita) } }
    }
}

@Composable
private fun Tempo(ms: () -> Long) =
    Text(formatarTempo(ms() / 1000), color = LocalCores.current.suave, fontSize = 13.sp, style = Tabular)

@Composable
private fun Controles(estado: Estado) {
    val tocador = lembrarApp().tocador
    val cores = LocalCores.current
    Row(
        Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Botao(
            Icones.aleatorio, stringResource(if (estado.aleatorio) R.string.aleatorio_ligado else R.string.aleatorio_desligado),
            cor = if (estado.aleatorio) cores.acento else cores.texto, tamanho = 27.dp, aoTocar = tocador::alternarAleatorio,
        )
        Botao(Icones.anterior, stringResource(R.string.anterior), tamanho = 28.dp, aoTocar = tocador::anterior)
        Box(
            Modifier.size(76.dp).clip(CircleShape).background(cores.acento).clickable(role = Role.Button, onClick = tocador::alternar),
            contentAlignment = Alignment.Center,
        ) {
            AnelDeEspera(estado.carregando, cores.sobreAcento.copy(alpha = .55f))
            Icon(
                if (estado.tocando) Icones.pausar else Icones.tocar, stringResource(if (estado.tocando) R.string.pausar else R.string.tocar),
                Modifier.size(32.dp), tint = cores.sobreAcento,
            )
        }
        Botao(Icones.proxima, stringResource(R.string.proxima), tamanho = 28.dp, aoTocar = tocador::proxima)
        Botao(
            if (estado.repetir == Repetir.UMA) Icones.repetirUma else Icones.repetir,
            stringResource(
                when (estado.repetir) {
                    Repetir.NAO -> R.string.repetir_nao
                    Repetir.TUDO -> R.string.repetir_tudo
                    Repetir.UMA -> R.string.repetir_uma
                },
            ),
            cor = if (estado.repetir == Repetir.NAO) cores.texto else cores.acento, tamanho = 27.dp, aoTocar = tocador::alternarRepetir,
        )
    }
}

@Composable
private fun Rodape(nav: Navegador, estado: Estado) {
    val abrirSaida = lembrarSaidaDeAudio()
    val letraNoVideo = lembrarApp().preferencias.letraNoVideo
    val noVideo by letraNoVideo.fluxo.collectAsStateWithLifecycle()
    val video = estado.faixa?.video == true
    Row(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Pe(Icones.letra, stringResource(R.string.letra), if (video) noVideo else nav.verLetra) {
            if (video) letraNoVideo.valor = !noVideo else nav.verLetra = !nav.verLetra
        }
        Pe(Icones.fila, stringResource(R.string.fila), false) { nav.folha = Folha.Fila }
        Pe(Icones.lua, stringResource(R.string.dormir), estado.sono != null) { nav.folha = Folha.Dormir }
        Pe(Icones.saida, stringResource(R.string.saida), false, abrirSaida)
    }
}

@Composable
private fun Pe(icone: ImageVector, texto: String, ligado: Boolean, aoTocar: () -> Unit) {
    val cores = LocalCores.current
    val cor = if (ligado) cores.acento else cores.suave
    Column(
        Modifier.clip(CantoCartao).clickable(role = Role.Button, onClick = aoTocar).semantics { selected = ligado }
            .widthIn(min = 72.dp).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icone, null, Modifier.size(24.dp), tint = cor)
        Text(texto, color = cor, fontSize = 12.sp, maxLines = 1)
    }
}
