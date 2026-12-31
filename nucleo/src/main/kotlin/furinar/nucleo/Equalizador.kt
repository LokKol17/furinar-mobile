package furinar.nucleo

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** O centro de cada faixa do equalizador, em Hz: uma por oitava. */
val FAIXAS_EQ = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)
/** Até onde cada faixa sobe ou desce, em dB. */
const val LIMITE_EQ = 12f
val EQ_PLANO = FAIXAS_EQ.map { 0f }

private const val Q = 1.41

/** Lê os ganhos guardados por [escreverEq]; o que não servir vira plano. */
fun lerEq(texto: String): List<Float> =
    texto.split(',').mapNotNull { it.toFloatOrNull()?.takeIf(Float::isFinite)?.coerceIn(-LIMITE_EQ, LIMITE_EQ) }
        .takeIf { it.size == FAIXAS_EQ.size } ?: EQ_PLANO

fun escreverEq(ganhos: List<Float>) = ganhos.joinToString(",")

/** O valor que o dedo escolheu, em passos de meio dB e com o zero fácil de achar. */
fun arredondarEq(db: Float): Float =
    if (abs(db) < .6f) 0f else ((db * 2).roundToInt() / 2f).coerceIn(-LIMITE_EQ, LIMITE_EQ)

/** Um filtro de sino (RBJ), já normalizado. */
private class Sino(frequencia: Double, db: Double, taxa: Int) {
    val b0: Double
    val b1: Double
    val b2: Double
    val a2: Double

    init {
        val a = 10.0.pow(db / 40)
        val w = 2 * PI * frequencia / taxa
        val alfa = sin(w) / (2 * Q)
        val a0 = 1 + alfa / a
        b0 = (1 + alfa * a) / a0
        b1 = -2 * cos(w) / a0 // também é o a1
        b2 = (1 - alfa * a) / a0
        a2 = (1 - alfa / a) / a0
    }

    fun ganhoDb(frequencia: Double, taxa: Int): Double {
        val w = 2 * PI * frequencia / taxa
        val c1 = cos(w); val s1 = sin(w); val c2 = cos(2 * w); val s2 = sin(2 * w)
        fun modulo2(x: Double, y: Double, z: Double): Double {
            val re = x + y * c1 + z * c2
            val im = y * s1 + z * s2
            return re * re + im * im
        }
        return 10 * log10(modulo2(b0, b1, b2) / modulo2(1.0, b1, a2))
    }
}

/** Os filtros de um ajuste, com o que cada um lembra de cada canal. */
private class Banco(ganhos: List<Float>, private val taxa: Int, private val canais: Int) {
    private val sinos = FAIXAS_EQ.zip(ganhos).filter { (f, g) -> g != 0f && f < taxa * .45 }
        .map { (f, g) -> Sino(f.toDouble(), g.toDouble(), taxa) }.toTypedArray()
    private val memoria = DoubleArray(sinos.size * canais * 2)
    private val volume = 10.0.pow(-maiorReforco() / 20)
    val vazio get() = sinos.isEmpty()

    private fun maiorReforco(): Double {
        if (vazio) return 0.0
        val teto = minOf(20_000.0, taxa * .49)
        return (0..120).maxOf { i ->
            val f = 20 * (teto / 20).pow(i / 120.0)
            sinos.sumOf { it.ganhoDb(f, taxa) }
        }.coerceAtLeast(0.0)
    }

    fun passar(amostra: Double, canal: Int): Double {
        var x = amostra * volume
        var i = canal * 2
        for (s in sinos) {
            val y = s.b0 * x + memoria[i]
            memoria[i] = s.b1 * (x - y) + memoria[i + 1]
            memoria[i + 1] = s.b2 * x - s.a2 * y
            x = y
            i += canais * 2
        }
        return x
    }

    fun esquecer() = memoria.fill(0.0)

    /** Em silêncio, os restos encolhem sem fim e só dariam trabalho ao processador. */
    fun aparar() {
        for (i in memoria.indices) if (abs(memoria[i]) < 1e-9) memoria[i] = 0.0
    }
}

/**
 * O equalizador, sobre som de 16 bits intercalado. Uma instância por player,
 * usada numa thread só. Reforçar uma faixa abaixa o conjunto na mesma medida,
 * para o som não estourar.
 */
class Equalizador(private val taxa: Int, private val canais: Int) {
    private var ganhos: List<Float> = EQ_PLANO
    private var atual = Banco(EQ_PLANO, taxa, canais)
    /** O ajuste de antes, que some aos poucos: trocar de uma vez estala. */
    private var antigo: Banco? = null
    private var mistura = 1.0
    private val passo = 1.0 / (taxa * TROCA_S)

    /** Com uma troca em andamento, esta espera a próxima chamada. */
    fun ajustar(novos: List<Float>) {
        if (novos == ganhos || antigo != null) return
        ganhos = novos
        antigo = atual
        atual = Banco(novos, taxa, canais)
        mistura = 0.0
    }

    /** O som pulou de lugar: o que os filtros lembravam não vale mais. */
    fun esquecer() {
        atual.esquecer()
        antigo = null
    }

    /** Lê tudo de [entrada] e escreve o mesmo tanto em [saida]. */
    fun processar(entrada: ByteBuffer, saida: ByteBuffer) {
        if (atual.vazio && antigo == null) {
            saida.put(entrada)
            return
        }
        while (entrada.remaining() >= 2 * canais) {
            val velho = antigo
            for (c in 0 until canais) {
                val x = entrada.getShort().toDouble()
                var y = atual.passar(x, c)
                if (velho != null) y = y * mistura + velho.passar(x, c) * (1 - mistura)
                saida.putShort(y.roundToInt().coerceIn(-32_768, 32_767).toShort())
            }
            if (velho != null) {
                mistura += passo
                if (mistura >= 1) antigo = null
            }
        }
        atual.aparar()
    }

    private companion object {
        const val TROCA_S = .03
    }
}
