package furinar.nucleo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BuscaTest {
    private val corretor = Corretor(
        listOf(
            "Moonlit Tide Marina Vale", "Salt Choir Marina Vale", "Low Tide Polar Static", "Porch Light Oak & Ember",
            "Saudade in Stereo Luísa Prado", "Marnie Night Ferry", "Lo-Fi Morning Linden Grove", "Don't Wait Night Ferry",
        ).map(::normalizarBusca),
    )

    private fun corrige(texto: String) = corretor.corrigir(palavrasDaBusca(texto))?.joinToString(" ")

    @Test fun `conserta letra faltando, sobrando, trocada e invertida`() {
        assertEquals("marina val", corrige("marna val"))
        assertEquals("moonlit", corrige("moonnlit"))
        assertEquals("saudade", corrige("saudide"))
        assertEquals("porch", corrige("proch"))
        assertEquals("lo-fi", corrige("lofi"))
        assertEquals("don't", corrige("dont"))
    }

    @Test fun `conserta antes de a palavra acabar`() {
        assertEquals("saudade", corrige("suada"))
        assertEquals("moonlit", corrige("monli"))
    }

    @Test fun `o que esta certo nao muda, e o conserto precisa achar algo`() {
        assertEquals("night ferry", corrige("night ferry"))
        // "marnie" também está a uma letra, mas não com "tide"
        assertEquals("marina tide", corrige("marna tide"))
        assertEquals("marnie ferry", corrige("marna ferry"))
        assertNull(corrige("zzzzzz"))
        assertNull(corrige("marina ferry"))
        assertNull(corrige(""))
    }

    @Test fun `palavra curta nao e adivinhada`() = assertNull(corrige("oaj"))

    @Test fun `erros ate o comeco`() {
        assertEquals(0, errosAteOComeco("mar", "marina", 1))
        assertEquals(1, errosAteOComeco("amrina", "marina", 2))
        assertEquals(2, errosAteOComeco("bethoben", "beethoven", 2))
        assertEquals(2, errosAteOComeco("casa", "porto", 1))
        assertEquals(2, errosAteOComeco("marina", "mar", 1))
    }

    @Test fun `titulo e artista iguais vem antes de quem so cita`() {
        val p = palavrasDaBusca("Marina Vale")
        val notas = listOf("Marina Vale" to null, "Salt Choir" to "Marina Vale", "Low Tide (com Marina Vale)" to "Polar Static", "Outra" to "Ninguém")
            .map { (t, a) -> notaDaBusca(t, a, p) }
        assertEquals(notas.sorted(), notas)
        assertEquals(4, notas.distinct().size)
        assertTrue(notaDaBusca("Tide", "X", listOf("tide")) < notaDaBusca("Moonlit Tide", "X", listOf("tide")))
        assertTrue(notaDaBusca("Moonlit Tide", "X", listOf("tide")) < notaDaBusca("Bastide", "X", listOf("tide")))
    }

    @Test fun `aguenta uma biblioteca grande`() {
        val textos = List(20_000) { "faixa$it nome${it % 977} banda${it % 313} disco${it % 1999}" } + "marina vale"
        val c = Corretor(textos)
        val de = System.nanoTime()
        assertEquals("marina vale", c.corrigir(listOf("marna", "valr"))?.joinToString(" "))
        assertTrue((System.nanoTime() - de) / 1_000_000 < 2_000)
    }
}
