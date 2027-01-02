package furinar.telas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.asImage
import coil3.compose.AsyncImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.crossfade
import coil3.size.pxOrElse
import furinar.biblioteca.Faixa
import furinar.biblioteca.lerCapa
import furinar.nucleo.Paleta
import furinar.nucleo.corDominante
import furinar.nucleo.paletaDa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

/** Pedido de capa pequena ao Coil. As faixas de um artista num álbum dividem a mesma imagem. */
@Immutable
data class CapaPequena(val faixa: Faixa) {
    val chave = if (faixa.album != null) "album-${faixa.albumChave}-${faixa.artista}-${faixa.noCelular}" else "faixa-${faixa.chave}-${faixa.modificada}"
}

fun carregadorDeCapas(contexto: Context): ImageLoader = ImageLoader.Builder(contexto)
    .components {
        add(Fetcher.Factory<CapaPequena> { pedido, opcoes, _ ->
            Fetcher {
                val lado = maxOf(opcoes.size.width.pxOrElse { 256 }, opcoes.size.height.pxOrElse { 256 })
                lerCapa(contexto, pedido.faixa.uri, lado, grande = false)
                    ?.let { ImageFetchResult(it.asImage(), isSampled = true, dataSource = DataSource.DISK) }
            }
        })
        add(coil3.key.Keyer<CapaPequena> { pedido, _ -> pedido.chave })
    }
    // O disco é o gargalo: mais que isso só faz a lista esperar
    .fetcherCoroutineContext(Dispatchers.IO.limitedParallelism(4))
    .crossfade(120)
    .build()

/** As que já se sabe não terem capa: o desenho delas aparece de uma vez, sem piscar. Só na thread da tela. */
private val semCapa = HashSet<String>()

/** A capa numa lista, ou o desenho da gota quando a música não tem uma. */
@Composable
fun Miniatura(faixa: Faixa?, modifier: Modifier = Modifier, canto: Dp = 7.dp) {
    var falta by remember(faixa?.chave) { mutableStateOf(faixa != null && faixa.chave in semCapa) }
    Box(
        modifier.clip(RoundedCornerShape(canto)).background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (falta && faixa != null) Modifier.comGota(faixa) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (faixa == null) return@Box Icon(Icones.nota, null, Modifier.fillMaxSize(.42f), tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .3f))
        AsyncImage(
            CapaPequena(faixa), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            onSuccess = { semCapa -= faixa.chave; falta = false },
            onError = { semCapa += faixa.chave; falta = true },
        )
    }
}

private fun Modifier.comGota(faixa: Faixa) = drawWithCache {
    // Pronta numa imagem: redesenhar os anéis a cada quadro pesaria ao rolar
    val imagem = faixa.gota.imagem(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)).asImageBitmap()
    onDrawBehind { drawImage(imagem) }
}

/** Tudo o que o player tira da capa de uma faixa, pronto para desenhar. */
@Immutable
class Arte(
    val paleta: Paleta,
    val capa: ImageBitmap? = null,
    /** A capa borrada, para o fundo do palco. */
    val nevoa: ImageBitmap? = null,
    /** A capa de ponta-cabeça e ondulada, já sumindo para baixo. */
    val reflexo: ImageBitmap? = null,
) {
    companion object {
        val padrao = Arte(paletaDa(null))
    }
}

/** A imagem reduzida a um quadrado de [lado] pontos. */
internal fun pixels(origem: Bitmap, lado: Int): IntArray {
    val menor = Bitmap.createScaledBitmap(origem, lado, lado, true)
    return IntArray(lado * lado).also { menor.getPixels(it, 0, lado, 0, 0, lado, lado) }
}

/** Quanto da altura do reflexo aparece antes de sumir. */
const val ALTURA_REFLEXO = .56f

private const val TENTATIVAS = 4

class Artes(private val contexto: Context) {
    // As capas grandes pesam: só a atual e as vizinhas
    private val prontas = LruCache<String, Arte>(3)
    private val dosGrupos = LruCache<String, Arte>(3)

    suspend fun de(faixa: Faixa?): Arte {
        if (faixa == null) return Arte.padrao
        prontas[faixa.chave]?.let { return it }
        return withContext(Dispatchers.Default) {
            val lado = contexto.resources.displayMetrics.run { minOf(widthPixels, heightPixels) }.coerceAtMost(1440)
            val capa = withContext(Dispatchers.IO) { lerCapa(contexto, faixa.uri, lado, grande = true) }
            runCatching { preparar(capa ?: faixa.gota.imagem(lado)) }.getOrNull()
                // O desenho não fica guardado: a capa do servidor pode chegar quando a rede voltar
                ?.also { if (capa != null) prontas.put(faixa.chave, it) }
        } ?: Arte.padrao
    }

    /** As capas lado a lado, em faixas, como uma só. Sem rede, a capa que falta pode estar noutra música do mesmo álbum, entre [todas]. */
    suspend fun das(faixas: List<Faixa>, todas: List<Faixa>): Arte? {
        if (faixas.isEmpty()) return null
        val chave = faixas.joinToString("|") { CapaPequena(it).chave }
        dosGrupos[chave]?.let { return it }
        return withContext(Dispatchers.Default) {
            val lado = contexto.resources.displayMetrics.run { minOf(widthPixels, heightPixels) }.coerceAtMost(1080)
            // Cada uma aparece cortada: não precisa do tamanho todo
            val cada = if (faixas.size == 1) lado else lado * 3 / 4
            val capas = coroutineScope { faixas.map { async(Dispatchers.IO) { lerCapa(contexto, it.uri, cada, grande = true) ?: deOutra(it, todas, cada) } }.awaitAll() }
            runCatching {
                val desenhadas = capas.mapIndexed { i, c -> c ?: faixas[i].gota.imagem(cada) }
                preparar(desenhadas.singleOrNull() ?: emFaixas(desenhadas, lado))
            }.getOrNull()?.also { if (null !in capas) dosGrupos.put(chave, it) }
        }
    }

    private fun deOutra(faixa: Faixa, todas: List<Faixa>, lado: Int): Bitmap? {
        val chave = CapaPequena(faixa).chave
        return todas.asSequence().filter { it.chave != faixa.chave && it.albumChave == faixa.albumChave && CapaPequena(it).chave == chave }
            .take(TENTATIVAS).firstNotNullOfOrNull { lerCapa(contexto, it.uri, lado, grande = true) }
    }

    private fun emFaixas(capas: List<Bitmap>, lado: Int): Bitmap {
        val saida = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
        val tela = Canvas(saida)
        val tinta = Paint(Paint.FILTER_BITMAP_FLAG)
        capas.forEachIndexed { i, c ->
            val onde = Rect(i * lado / capas.size, 0, (i + 1) * lado / capas.size, lado)
            // O meio da capa, na proporção da faixa
            val escala = minOf(c.width.toFloat() / onde.width(), c.height.toFloat() / onde.height())
            val w = (onde.width() * escala).toInt().coerceAtLeast(1)
            val h = (onde.height() * escala).toInt().coerceAtLeast(1)
            val x = (c.width - w) / 2
            val y = (c.height - h) / 2
            tela.drawBitmap(c, Rect(x, y, x + w, y + h), onde, tinta)
        }
        return saida
    }

    private fun preparar(capa: Bitmap): Arte {
        val media = pixels(capa, 160)
        val pequena = pixels(capa, 40)
        repeat(3) { borrar(pequena, 40, 40, 3) }
        return Arte(paletaDa(corDominante(media)), capa.asImageBitmap(), imagem(pequena, 40, 40), refletir(media, 160))
    }

    private fun imagem(p: IntArray, w: Int, h: Int) = Bitmap.createBitmap(p, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()

    private fun refletir(p: IntArray, n: Int): ImageBitmap {
        val h = (n * ALTURA_REFLEXO).toInt()
        val saida = IntArray(n * h)
        for (y in 0 until h) {
            val base = y * 2 * PI / n
            for (x in 0 until n) {
                // Faixas largas e baixas, como reflexo em água quase parada
                val d = 3.4 * sin(base * 11 + x * .035) + 2.2 * sin(base * 23 + 1.7 - x * .02) + 1.1 * sin(base * 41 + x * .05)
                saida[y * n + x] = p[(n - 1 - y) * n + (x + d.toInt()).coerceIn(0, n - 1)]
            }
        }
        repeat(2) { borrar(saida, n, h, 1) }
        for (y in 0 until h) {
            val alfa = (255 * .40f * (1f - y / (h - 1f))).toInt()
            for (x in 0 until n) saida[y * n + x] = (saida[y * n + x] and 0xFFFFFF) or (alfa shl 24)
        }
        return imagem(saida, n, h)
    }

    /** Média de caixa nos dois sentidos; as bordas se repetem. */
    private fun borrar(p: IntArray, w: Int, h: Int, raio: Int) {
        val copia = IntArray(p.size)
        fun passar(de: IntArray, para: IntArray, linhas: Int, n: Int, passo: Int, entre: Int) {
            for (l in 0 until linhas) for (i in 0 until n) {
                var r = 0; var g = 0; var b = 0
                for (k in -raio..raio) {
                    val c = de[l * entre + (i + k).coerceIn(0, n - 1) * passo]
                    r += c shr 16 and 255; g += c shr 8 and 255; b += c and 255
                }
                val m = 2 * raio + 1
                para[l * entre + i * passo] = (255 shl 24) or (r / m shl 16) or (g / m shl 8) or b / m
            }
        }
        passar(p, copia, h, w, 1, w)
        passar(copia, p, w, h, w, 1)
    }
}
