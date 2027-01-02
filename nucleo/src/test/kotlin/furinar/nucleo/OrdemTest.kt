package furinar.nucleo

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrdemTest {
    private fun seguidas(o: IntArray, artista: (Int) -> String?) =
        o.toList().zipWithNext().count { (a, b) -> artista(a) != null && artista(a) == artista(b) }

    @Test fun `tem todas uma vez e comeca na atual`() {
        val artista = { i: Int -> "a${i % 7}" }
        repeat(50) { s ->
            val o = ordemAleatoria(50, 7, Random(s), artista) { it / 50.0 }
            assertEquals(7, o[0])
            assertEquals((0 until 50).toList(), o.sorted())
        }
    }

    @Test fun `sem primeira certa, qualquer uma pode abrir`() {
        val primeiras = (0 until 300).map { ordemAleatoria(10, -1, Random(it))[0] }.toSet()
        assertEquals(10, primeiras.size)
    }

    @Test fun `nao repete artista enquanto houver outro`() {
        // Metade da biblioteca é de um artista só
        val artista = { i: Int -> if (i < 50) "muitas" else "a${i % 10}" }
        repeat(50) { assertTrue(seguidas(ordemAleatoria(100, 0, Random(it), artista), artista) <= 1) }
        // Com um artista só, não há o que fazer
        assertEquals(20, ordemAleatoria(20, 3, Random(1), { "um" }).toSet().size)
    }

    @Test fun `as de um artista se espalham pela fila toda`() {
        val artista = { i: Int -> if (i < 4) "raro" else "a$i" }
        repeat(50) { s ->
            val o = ordemAleatoria(400, -1, Random(s), artista)
            val lugares = (0 until 4).map { o.indexOf(it) }.sorted()
            assertTrue(lugares.zipWithNext().all { (a, b) -> b - a > 40 }, "$lugares")
        }
    }

    @Test fun `as de artista desconhecido nao contam como um so`() {
        assertEquals(30, ordemAleatoria(30, -1, Random(2), { null }).toSet().size)
    }

    @Test fun `as ouvidas ha pouco ficam mais para o fim`() {
        val media = (0 until 100).map { s ->
            val o = ordemAleatoria(100, -1, Random(s)) { if (it < 20) 1.0 else 0.0 }
            (0 until 20).map { o.indexOf(it) }.average()
        }.average()
        assertTrue(media > 65, "$media")
    }

    @Test fun `as preferidas vem antes, mas as recem ouvidas esperam`() {
        fun media(recencia: (Int) -> Double) = (0 until 200).map { s ->
            val o = ordemAleatoria(100, -1, Random(s), preferida = { it < 10 }, recencia = recencia)
            (0 until 10).map { o.indexOf(it) }.average()
        }.average()
        val livres = media { 0.0 }
        assertTrue(livres in 12.0..25.0, "$livres")
        val ouvidas = media { if (it < 10) 1.0 else 0.0 }
        assertTrue(ouvidas > 45, "$ouvidas")
    }

    @Test fun `o sorteio do dia e o mesmo o dia todo e outro no seguinte`() {
        val nomes = (1..50).map { "musica $it" }
        fun ordem(dia: Long) = nomes.sortedBy { sorteDoDia(it, dia) }
        assertEquals(ordem(20_000), ordem(20_000))
        assertFalse(ordem(20_000) == ordem(20_001))
    }

    @Test fun `compara versoes por numero`() {
        assertTrue(maisNova("v0.7.10", "0.7.9"))
        assertTrue(maisNova("1.0.0", "0.9.9"))
        assertFalse(maisNova("0.7.2", "0.7.2"))
        assertFalse(maisNova("0.7.1", "0.7.2"))
        for (ruim in listOf("", "v1", "1.0.0-beta", "1.0.0/../x", "99999999999.0.0")) assertFalse(maisNova(ruim, "0.0.1"), ruim)
        assertEquals("0.7.2", numeroDaVersao("v0.7.2"))
        assertNull(numeroDaVersao("novidades"))
    }
}
