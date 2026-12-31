package furinar.nucleo

import kotlin.math.abs

/**
 * A posição da música para desenhar a letra. A que o player informa anda em
 * degraus e às vezes volta um pouco; esta anda junto com os quadros da tela e
 * só vai se acertando com a do player, sem nunca recuar (a não ser num pulo).
 */
class RelogioLiso(inicio: Double) {
    var tempo = inicio
        private set
    private var lido = inicio
    private var falta = 0.0
    private var semNovidade = 0.0

    /** Um quadro, [dt] segundos depois do anterior, com o player dizendo [posicao]. */
    fun quadro(posicao: Double, dt: Double): Double {
        if (posicao != lido) {
            lido = posicao
            semNovidade = 0.0
            falta = posicao - (tempo + dt)
            if (abs(falta) > PULO_S) return ir(posicao)
        } else {
            semNovidade += dt
            if (semNovidade > PARADO_S) return tempo
        }
        val acerto = (falta * minOf(1.0, dt * ACERTO_POR_S)).coerceAtLeast(-dt / 2)
        falta -= acerto
        tempo += dt + acerto
        return tempo
    }

    fun ir(posicao: Double): Double {
        tempo = posicao
        lido = posicao
        falta = 0.0
        semNovidade = 0.0
        return tempo
    }

    private companion object {
        /** Diferença a partir da qual foi um pulo na música, e não imprecisão. */
        const val PULO_S = 0.4
        /** Sem posição nova por este tempo, o som parou. */
        const val PARADO_S = 1.0
        const val ACERTO_POR_S = 4.0
    }
}
