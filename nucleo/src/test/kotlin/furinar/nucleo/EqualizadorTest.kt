package furinar.nucleo

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EqualizadorTest {
    private val taxa = 48_000

    private fun bloco(n: Int) = ByteBuffer.allocate(n * 2).order(ByteOrder.nativeOrder())

    private fun tom(hz: Double, volume: Double = .25, n: Int = taxa): ShortArray =
        ShortArray(n) { (sin(2 * PI * hz * it / taxa) * volume * 32_767).toInt().toShort() }

    /** Passa em pedaços, como o player faz. */
    private fun Equalizador.passar(som: ShortArray, pedaco: Int = 960): ShortArray {
        val saida = bloco(som.size)
        som.toList().chunked(pedaco).forEach { p ->
            val e = bloco(p.size)
            p.forEach(e::putShort)
            e.flip()
            processar(e, saida)
            assertEquals(0, e.remaining())
        }
        saida.flip()
        return ShortArray(som.size) { saida.getShort() }
    }

    /** Volume da segunda metade, já com os filtros assentados. */
    private fun db(som: ShortArray): Double {
        val fim = som.drop(som.size / 2)
        return 10 * log10(fim.sumOf { it.toDouble() * it } / fim.size)
    }

    private fun ganho(ganhos: List<Float>, hz: Double): Double {
        val som = tom(hz)
        return db(Equalizador(taxa, 1).apply { ajustar(ganhos) }.passar(som)) - db(som)
    }

    private fun so(faixa: Int, db: Float) = FAIXAS_EQ.map { if (it == faixa) db else 0f }

    @Test fun `plano nao muda uma amostra`() {
        val som = tom(440.0)
        assertTrue(som.contentEquals(Equalizador(taxa, 1).apply { ajustar(EQ_PLANO) }.passar(som)))
    }

    @Test fun `cortar uma faixa so abaixa em volta dela`() {
        assertEquals(-9.0, ganho(so(1_000, -9f), 1_000.0), .2)
        assertEquals(0.0, ganho(so(1_000, -9f), 60.0), .2)
        assertEquals(0.0, ganho(so(1_000, -9f), 14_000.0), .3)
    }

    @Test fun `reforcar uma faixa abaixa o resto em vez de estourar`() {
        val graves = so(62, 8f)
        assertEquals(0.0, ganho(graves, 62.0), .2)
        assertEquals(-8.0, ganho(graves, 4_000.0), .3)
        val alto = tom(62.0, volume = .99)
        val saida = Equalizador(taxa, 1).apply { ajustar(FAIXAS_EQ.map { LIMITE_EQ }); esquecer() }.passar(alto)
        assertTrue(saida.maxOf { abs(it.toInt()) } < 32_767)
    }

    @Test fun `cada canal tem a sua memoria`() {
        val esquerdo = tom(1_000.0)
        val juntos = ShortArray(esquerdo.size * 2) { if (it % 2 == 0) esquerdo[it / 2] else 0 }
        val saida = Equalizador(taxa, 2).apply { ajustar(so(1_000, -6f)) }.passar(juntos)
        assertTrue(saida.filterIndexed { i, _ -> i % 2 == 1 }.all { it.toInt() == 0 })
        assertEquals(-6.0, db(saida.filterIndexed { i, _ -> i % 2 == 0 }.toShortArray()) - db(esquerdo), .2)
    }

    @Test fun `mudar com a musica tocando nao estala`() {
        val eq = Equalizador(taxa, 1)
        val som = tom(200.0)
        val antes = eq.passar(som.copyOfRange(0, 24_000))
        eq.ajustar(so(8_000, 12f))
        val depois = eq.passar(som.copyOfRange(24_000, 48_000))
        val maior = (antes + depois).toList().zipWithNext { a, b -> abs(a - b) }.max()
        val normal = som.toList().zipWithNext { a, b -> abs(a - b) }.max()
        assertTrue(maior <= normal * 1.1, "salto de $maior; o tom sozinho dá $normal")
    }

    @Test fun `faixa acima do que a taxa alcanca fica de fora`() {
        val som = tom(440.0)
        assertTrue(som.contentEquals(Equalizador(22_050, 1).apply { ajustar(so(16_000, 9f)) }.passar(som)))
    }

    @Test fun `o que foi guardado volta igual e lixo vira plano`() {
        val g = List(10) { it - 4.5f }
        assertEquals(g, lerEq(escreverEq(g)))
        assertEquals(EQ_PLANO, lerEq(""))
        assertEquals(EQ_PLANO, lerEq("1,2,3"))
        assertEquals(EQ_PLANO, lerEq("NaN,0,0,0,0,0,0,0,0,0"))
        assertEquals(LIMITE_EQ, lerEq("99,0,0,0,0,0,0,0,0,0").first())
    }

    @Test fun `o dedo acha o zero`() {
        assertEquals(listOf(0f, 0f, 1f, -3.5f, 12f), listOf(.4f, -.5f, .9f, -3.6f, 40f).map(::arredondarEq))
    }
}
