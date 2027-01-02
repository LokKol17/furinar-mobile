package furinar.nucleo

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sqrt

/** Acima disto já não é o bumbo nem o baixo. */
private const val GRAVE_HZ = 140.0
private const val POR_SEGUNDO = 50
/** Quantos segundos leva para se acostumar ao volume da música. */
private const val COSTUME_S = 1.2
/** Abaixo disto é silêncio ou chiado. */
private const val PISO = .03

/** Mede quanto o grave de um trecho salta em relação ao que vinha tocando, 50 vezes por segundo. */
class Pulso(taxa: Int, private val canais: Int) {
    private val quadros = (taxa / POR_SEGUNDO).coerceAtLeast(1)
    val passoMs = quadros * 1000.0 / taxa
    private val corte = 1 - exp(-2 * PI * GRAVE_HZ / taxa)
    private val costume = 1.0 / (COSTUME_S * POR_SEGUNDO)
    private var baixo = 0.0
    private var maisBaixo = 0.0
    private var soma = 0.0
    private var conta = 0
    private var media = 0.0

    /** Lê o som em 16 bits, sem consumir o [pcm], e entrega um valor de 0 a 1 a cada passo. */
    fun medir(pcm: ByteBuffer, aoFechar: (Float) -> Unit) {
        var i = pcm.position()
        val fim = pcm.limit() - 2 * canais + 1
        while (i < fim) {
            var x = 0
            for (c in 0 until canais) x += pcm.getShort(i + 2 * c)
            i += 2 * canais
            // Dois filtros seguidos: um só deixaria passar voz demais
            baixo += corte * (x / (32768.0 * canais) - baixo)
            maisBaixo += corte * (baixo - maisBaixo)
            soma += maisBaixo * maisBaixo
            if (++conta == quadros) fechar(aoFechar)
        }
    }

    private fun fechar(aoFechar: (Float) -> Unit) {
        val forca = sqrt(soma / quadros)
        aoFechar(((forca - media * 1.15) / (media + PISO)).coerceIn(0.0, 1.0).toFloat())
        media += costume * (forca - media)
        soma = 0.0
        conta = 0
    }
}

private const val GUARDADOS = 128

/**
 * Casa o que foi medido com o que se ouve. O som passa pelo medidor bem antes de
 * sair: cada trecho é marcado para tocar logo depois do anterior, num relógio
 * que só anda enquanto a música toca. Escreve na thread do som, lê na da tela.
 */
class Batida {
    /** Só vale medir enquanto alguém olha; a hora de cada trecho é contada sempre. */
    @Volatile
    var ligada = false

    @Volatile
    var velocidade = 1f

    private val hora = DoubleArray(GUARDADOS)
    private val valor = FloatArray(GUARDADOS)
    private var proximo = 0
    private var fim = 0.0
    private var andado = 0.0
    private var desde = -1L
    private var lida = 0.0

    private fun relogio(agora: Long) = andado + if (desde >= 0) agora - desde else 0

    @Synchronized
    fun tocando(sim: Boolean, agora: Long) {
        if (sim == (desde >= 0)) return
        andado = relogio(agora)
        desde = if (sim) agora else -1
    }

    /** Pulou para outro ponto: o que estava na espera não vai mais tocar. */
    @Synchronized
    fun esquecer() {
        fim = 0.0
        hora.fill(-1.0)
    }

    /** Um trecho de [ms] entrou na espera. [forca] é `null` se não foi medido. */
    @Synchronized
    fun chegou(ms: Double, forca: Float?, agora: Long) {
        val quando = maxOf(fim, relogio(agora))
        fim = quando + ms / velocidade
        if (forca == null) return
        hora[proximo] = quando
        valor[proximo] = forca
        proximo = (proximo + 1) % GUARDADOS
    }

    /** O salto mais forte que se ouviu desde a última pergunta. */
    @Synchronized
    fun forca(agora: Long): Float {
        val t = relogio(agora)
        var maior = 0f
        for (i in 0 until GUARDADOS) if (hora[i] > lida && hora[i] <= t) maior = maxOf(maior, valor[i])
        lida = t
        return maior
    }
}
