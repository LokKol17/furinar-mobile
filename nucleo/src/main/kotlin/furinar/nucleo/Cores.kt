package furinar.nucleo

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/** As cores do app para uma capa, em ARGB. A luminosidade é fixa: só o matiz vem da capa. */
data class Paleta(
    val alto: Int,
    val fundo: Int,
    val agua: Int,
    val fundoAgua: Int,
    val chapa: Int,
    val acento: Int,
    val sobreAcento: Int,
    val texto: Int,
)

/** O azul do Furinar, para capa cinza ou ausente. */
private const val OCEANO = 0xFF3DA9D6.toInt()

/** Constante do Furinar: a estrela de favorita não muda com a capa. */
const val OURO = 0xFFE2B85F.toInt()

/**
 * Cor dominante, com o cálculo do desktop: histograma de matiz em 24 baldes,
 * cada pixel pesando saturação × valor. `null` para imagem sem cor.
 */
fun corDominante(pixels: IntArray): Int? {
    val peso = FloatArray(24)
    val soma = Array(24) { FloatArray(3) }
    for (p in pixels) {
        if (p ushr 24 < 128) continue
        val r = p shr 16 and 255
        val g = p shr 8 and 255
        val b = p and 255
        val (h, s, v) = hsv(r / 255f, g / 255f, b / 255f)
        val w = s * v
        if (w < 0.04f) continue
        val i = (h / 360f * 24).toInt() % 24
        peso[i] += w
        soma[i][0] += r * w
        soma[i][1] += g * w
        soma[i][2] += b * w
    }
    val i = peso.indices.maxBy { peso[it] }
    if (peso[i] <= 0f) return null
    val (h, s, _) = soma[i].map { it / peso[i] / 255f }.let { (r, g, b) -> hsv(r, g, b) }
    return rgbDoHsv(h, maxOf(s, 0.45f), 0.92f)
}

private fun hsv(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
    val max = maxOf(r, g, b)
    val d = max - minOf(r, g, b)
    val h = when {
        d == 0f -> 0f
        max == r -> 60f * ((g - b) / d).mod(6f)
        max == g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }
    return Triple(h, if (max == 0f) 0f else d / max, max)
}

private fun rgbDoHsv(h: Float, s: Float, v: Float): Int {
    fun canal(n: Float): Double {
        val k = (n + h / 60f).mod(6f)
        return (v - v * s * minOf(k, 4f - k, 1f).coerceAtLeast(0f)).toDouble()
    }
    return argb(canal(5f), canal(3f), canal(1f))
}

/** `null` = a paleta do Furinar. */
fun paletaDa(cor: Int?): Paleta {
    val (croma, matiz) = cromaEMatiz(cor ?: OCEANO)
    val c = minOf(croma, 0.15)
    return Paleta(
        alto = oklch(0.33, c * 0.62, matiz),
        fundo = oklch(0.20, c * 0.36, matiz),
        agua = oklch(0.235, c * 0.46, matiz),
        fundoAgua = oklch(0.14, c * 0.26, matiz),
        chapa = oklch(0.29, c * 0.42, matiz),
        acento = oklch(0.75, minOf(croma, 0.155), matiz),
        sobreAcento = oklch(0.20, c * 0.40, matiz),
        texto = oklch(0.975, 0.008, matiz),
    )
}

/** Uma cor viva tirada de um nome: sempre a mesma para ele. */
fun corDoNome(nome: String): Int = corViva(matizDoNome(nome))

/** A cor de cada nome, mudada quando sairia parecida com a de um vizinho. O dourado das favoritas vem antes do primeiro. */
fun coresLadoALado(nomes: List<String>): List<Int> {
    val matizes = ArrayList<Int>().apply { add(MATIZ_DO_OURO) }
    fun perto(a: Int, b: Int) = minOf((a - b).mod(360), (b - a).mod(360)) < VIZINHAS
    for (nome in nomes) {
        var m = matizDoNome(nome)
        repeat(8) { if (matizes.takeLast(2).any { perto(it, m) }) m = (m + VIZINHAS) % 360 }
        matizes += m
    }
    return matizes.drop(1).map(::corViva)
}

private const val MATIZ_DO_OURO = 82
/** Dois matizes a menos disto, em graus, parecem a mesma cor. */
private const val VIZINHAS = 50

private fun corViva(graus: Int) = oklch(0.72, CROMA_DO_NOME, graus * PI / 180)

private const val CROMA_DO_NOME = 0.135

private fun matizDoNome(nome: String) = espalhar(nome.hashCode()).mod(360)

/** As cores do desenho de uma música sem capa: uma gota caindo na água. */
class TonsDaGota(
    /** O fundo, de cima para baixo. */
    val alto: Int,
    val baixo: Int,
    /** De fora para dentro, com transparência: o meio e a borda de cada anel. */
    val aneis: List<Pair<Int, Int>>,
    val gota: Int,
)

fun tonsDaGota(nome: String): TonsDaGota {
    val h = matizDoNome(nome) * PI / 180
    val c = CROMA_DO_NOME
    fun Int.comAlfa(a: Double) = (this and 0xFFFFFF) or ((a * 255).toInt() shl 24)
    return TonsDaGota(
        alto = oklch(0.30, c * 0.7, h), baixo = oklch(0.52, c, h),
        aneis = List(6) { oklch(0.5 + 0.045 * it, c, h).comAlfa(0.45) to oklch(0.86, c * 0.6, h).comAlfa(0.25 + 0.1 * it) },
        gota = oklch(0.95, 0.03, h),
    )
}

private fun linear(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
private fun gama(c: Double) = if (c <= 0.0031308) c * 12.92 else 1.055 * c.pow(1 / 2.4) - 0.055

private fun cromaEMatiz(argb: Int): Pair<Double, Double> {
    val r = linear((argb shr 16 and 255) / 255.0)
    val g = linear((argb shr 8 and 255) / 255.0)
    val b = linear((argb and 255) / 255.0)
    val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    val a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
    val q = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
    return hypot(a, q) to atan2(q, a)
}

/** OKLCH (matiz em radianos) para ARGB; fora do sRGB, baixa o croma até caber. */
internal fun oklch(luz: Double, croma: Double, matiz: Double): Int {
    var c = croma
    repeat(40) {
        val a = c * cos(matiz)
        val q = c * sin(matiz)
        val l = (luz + 0.3963377774 * a + 0.2158037573 * q).pow(3)
        val m = (luz - 0.1055613458 * a - 0.0638541728 * q).pow(3)
        val s = (luz - 0.0894841775 * a - 1.2914855480 * q).pow(3)
        val rgb = listOf(
            4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
        )
        if (rgb.all { it in -0.0005..1.0005 }) {
            val (r, g, b) = rgb.map { gama(it.coerceIn(0.0, 1.0)) }
            return argb(r, g, b)
        }
        c *= 0.93
    }
    return gama(luz.pow(3)).let { argb(it, it, it) }
}

private fun argb(r: Double, g: Double, b: Double): Int {
    fun x(v: Double) = Math.round(v * 255).toInt().coerceIn(0, 255)
    return (255 shl 24) or (x(r) shl 16) or (x(g) shl 8) or x(b)
}

/** Contraste WCAG entre duas cores (1 a 21). */
fun contraste(a: Int, b: Int): Double {
    fun luz(c: Int) = 0.2126 * linear((c shr 16 and 255) / 255.0) +
        0.7152 * linear((c shr 8 and 255) / 255.0) + 0.0722 * linear((c and 255) / 255.0)
    val x = luz(a)
    val y = luz(b)
    return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
}

internal fun corDoMatiz(graus: Int): Int = oklch(0.7, 0.2, graus * PI / 180)
