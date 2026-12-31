package furinar.nucleo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class LetraId3Test {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private fun ms(v: Int) = b(v shr 24, v shr 16, v shr 8, v)

    @Test fun `uslt em utf-8`() =
        assertEquals("canção\nazul", letraDoUslt(b(3) + "por".toByteArray() + b(0) + "canção\nazul".toByteArray()))

    @Test fun `uslt em utf-16 com marca de ordem`() = assertEquals(
        "olá",
        letraDoUslt(b(1) + "por".toByteArray() + b(0xFF, 0xFE, 0, 0, 0xFF, 0xFE) + "olá".toByteArray(Charsets.UTF_16LE)),
    )

    @Test fun `uslt cortado ou vazio nao quebra`() {
        assertNull(letraDoUslt(b(3, 1)))
        assertNull(letraDoUslt(b(3) + "por".toByteArray() + "sem fim".toByteArray()))
        assertNull(letraDoUslt(b(3) + "por".toByteArray() + b(0)))
    }

    @Test fun `sylt vira lrc`() {
        val d = b(3) + "eng".toByteArray() + b(2, 1, 0) + "one".toByteArray() + b(0) + ms(1500) + "two".toByteArray() + b(0) + ms(62_000)
        val letra = assertIs<Letra.Sincronizada>(letraDoTexto(letraDoSylt(d)!!))
        assertEquals(listOf(Linha(1.5, "one"), Linha(62.0, "two")), letra.linhas)
    }

    @Test fun `sylt por silaba junta a linha`() {
        val d = b(3) + "eng".toByteArray() + b(2, 1, 0) + "\nhel".toByteArray() + b(0) + ms(1000) +
            "lo".toByteArray() + b(0) + ms(1200) + "\nbye".toByteArray() + b(0) + ms(3000)
        val linhas = parseLrc(letraDoSylt(d)!!)
        assertEquals(listOf("hello", "bye"), linhas.map { it.texto })
        assertEquals(listOf(Palavra(1.0, 0), Palavra(1.2, 3)), linhas[0].palavras)
    }
}
