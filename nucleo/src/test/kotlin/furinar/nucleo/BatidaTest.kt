package furinar.nucleo

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BatidaTest {
    private val taxa = 44_100

    private fun som(segundos: Double, canais: Int = 2, onda: (Double) -> Double): ByteBuffer {
        val n = (segundos * taxa).toInt()
        val b = ByteBuffer.allocate(n * 2 * canais).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) repeat(canais) { b.putShort((onda(i / taxa.toDouble()) * 32767).toInt().toShort()) }
        return b.apply { flip() }
    }

    private fun medir(pcm: ByteBuffer, canais: Int = 2): List<Float> = buildList { Pulso(taxa, canais).medir(pcm) { add(it) } }

    @Test
    fun `o bumbo aparece na hora dele`() {
        // Um toque grave a cada meio segundo
        val v = medir(som(4.0) { t -> if (t % .5 < .08) .7 * sin(2 * PI * 60 * t) else 0.0 })
        assertEquals(200, v.size)
        for (k in 2..7) {
            assertTrue(v.subList(k * 25, k * 25 + 5).max() > .6f, "toque $k: ${v.subList(k * 25, k * 25 + 5)}")
            assertTrue(v.subList(k * 25 + 12, k * 25 + 24).max() < .1f, "pausa $k")
        }
    }

    @Test
    fun `som continuo, agudo ou silencio nao balancam`() {
        assertTrue(medir(som(4.0) { .5 * sin(2 * PI * 60 * it) }).drop(120).max() < .1f)
        assertTrue(medir(som(4.0) { t -> if (t % .5 < .08) .5 * sin(2 * PI * 4000 * t) else 0.0 }).drop(50).max() < .1f)
        assertEquals(0f, medir(som(1.0, 1) { 0.0 }, 1).max())
    }

    @Test
    fun `o valor so aparece quando o trecho e ouvido, e a pausa nao o adianta`() {
        val b = Batida()
        b.tocando(true, 1_000)
        // Meio segundo de som entra de uma vez; a batida está no fim dele
        repeat(24) { b.chegou(20.0, 0f, 1_000) }
        b.chegou(20.0, 1f, 1_000)
        assertEquals(0f, b.forca(1_400))
        b.tocando(false, 1_400)
        assertEquals(0f, b.forca(9_000))
        b.tocando(true, 9_000)
        assertEquals(0f, b.forca(9_050))
        assertEquals(1f, b.forca(9_090))
        assertEquals(0f, b.forca(9_200))
    }

    @Test
    fun `pular esquece o que esperava, e a velocidade encurta a espera`() {
        val b = Batida()
        b.tocando(true, 0)
        repeat(10) { b.chegou(20.0, 1f, 10) }
        b.esquecer()
        assertEquals(0f, b.forca(1_000))
        b.velocidade = 2f
        repeat(10) { b.chegou(20.0, null, 1_000) }
        b.chegou(20.0, 1f, 1_000)
        assertEquals(0f, b.forca(1_099))
        assertEquals(1f, b.forca(1_101))
    }
}
