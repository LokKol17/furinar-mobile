package furinar.nucleo

import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/** Em quantos trechos a música é dividida. */
const val PONTOS_MARE = 200

private const val DURACAO_MINIMA_MS = 2_000L
private const val FAIXA_DB = 18f
private const val RELEVO_MINIMO_DB = 4f

/** Junta o volume de cada trecho conforme as amostras chegam do decodificador. */
class Medidor(private val duracaoMs: Long) {
    private val somas = DoubleArray(PONTOS_MARE)
    private val contas = LongArray(PONTOS_MARE)

    /** `tempoUs` é o começo do bloco; um bloco é curto perto de um trecho, então vai inteiro num só. */
    fun somar(tempoUs: Long, amostras: ShortArray, n: Int) {
        if (duracaoMs <= 0 || n <= 0) return
        val i = (tempoUs * PONTOS_MARE / (duracaoMs * 1000)).toInt().coerceIn(0, PONTOS_MARE - 1)
        // Uma amostra a cada quatro basta para o volume, e poupa bateria
        var k = 0
        var soma = 0.0
        var c = 0L
        while (k < n) {
            val v = amostras[k] / 32768.0
            soma += v * v
            c++
            k += 4
        }
        somas[i] += soma
        contas[i] += c
    }

    /** O desenho pronto, ou `null` se a faixa é curta demais ou nada foi decodificado. */
    fun mare(): FloatArray? {
        if (duracaoMs < DURACAO_MINIMA_MS || contas.all { it == 0L }) return null
        var anterior = 0f
        return relevo(FloatArray(PONTOS_MARE) { i ->
            // Trecho sem amostras (duração errada no cabeçalho): repete o anterior
            if (contas[i] > 0) anterior = sqrt(somas[i] / contas[i]).toFloat()
            anterior
        })
    }
}

/**
 * Volume (RMS) em alturas de 0 a 1, com contraste por música: quase tudo hoje
 * é gravado no mesmo volume do começo ao fim, e o volume direto vira um muro.
 */
fun relevo(rms: FloatArray): FloatArray {
    if (rms.isEmpty()) return rms
    val db = FloatArray(rms.size) { 20f * log10(rms[it].coerceAtLeast(1e-5f)) }
    val ordenado = db.sortedArray()
    val teto = percentil(ordenado, 0.97f)
    // Silêncio de ponta a ponta
    if (teto < -80f) return FloatArray(rms.size) { 0.06f }
    val piso = maxOf(percentil(ordenado, 0.08f), teto - FAIXA_DB)
    val altura = maxOf(teto - piso, RELEVO_MINIMO_DB)
    // Sem relevo de verdade, a linha fica no meio, em vez de no chão
    val folga = (altura - (teto - piso)) / 2
    val bruto = FloatArray(rms.size) {
        ((db[it] - piso + folga) / altura).coerceIn(0f, 1f).pow(1.3f) * 0.92f + 0.06f
    }
    return suavizar(bruto)
}

private fun percentil(ordenado: FloatArray, p: Float): Float {
    val x = p * (ordenado.size - 1)
    val i = x.toInt()
    val j = minOf(i + 1, ordenado.size - 1)
    return ordenado[i] + (ordenado[j] - ordenado[i]) * (x - i)
}

private val pesos = FloatArray(9) { exp(-((it - 4) / 2f).pow(2)) }.let { p -> p.map { it / p.sum() } }

private fun suavizar(v: FloatArray) = FloatArray(v.size) { i ->
    var soma = 0f
    for (k in pesos.indices) soma += pesos[k] * v[(i + k - 4).coerceIn(0, v.size - 1)]
    soma.coerceIn(0f, 1f)
}
