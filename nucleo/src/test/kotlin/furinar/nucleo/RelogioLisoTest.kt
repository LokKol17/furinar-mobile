package furinar.nucleo

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RelogioLisoTest {
    private val dt = 1 / 60.0

    /** Toca 5 s com a posição que [player] informa e devolve o relógio a cada quadro. */
    private fun tocar(player: (Double) -> Double): List<Pair<Double, Double>> {
        val r = RelogioLiso(player(0.0))
        return (1..300).map { i -> i * dt to r.quadro(player(i * dt), dt) }
    }

    @Test fun `posicao em degraus vira movimento continuo`() {
        val q = tocar { (it / 0.2).toInt() * 0.2 }
        q.zipWithNext { a, b -> assertTrue(b.second - a.second in dt * 0.45..dt * 1.6, "passo ${b.second - a.second}") }
        assertTrue(q.all { (real, t) -> abs(real - t) < 0.1 })
    }

    @Test fun `posicao que treme nao faz a letra voltar`() {
        var i = 0
        val q = tocar { it + if (i++ % 2 == 0) 0.03 else -0.03 }
        q.zipWithNext { a, b -> assertTrue(b.second > a.second) }
        assertTrue(q.all { (real, t) -> abs(real - t) < 0.05 })
    }

    @Test fun `pulo na musica vale na hora`() {
        val r = RelogioLiso(10.0)
        assertEquals(60.0, r.quadro(60.0, dt))
        assertEquals(5.0, r.quadro(5.0, dt))
    }

    @Test fun `som parado para o relogio`() {
        val r = RelogioLiso(10.0)
        repeat(600) { r.quadro(10.0, dt) }
        assertTrue(r.tempo < 11.1)
    }
}
