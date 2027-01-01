package furinar.nucleo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpiniaoTest {
    @Test fun `o fabricante aparece uma vez so`() {
        assertEquals("Google Pixel 8", nomeDoAparelho("Google", "Pixel 8"))
        assertEquals("motorola edge 40", nomeDoAparelho("Motorola", "motorola edge 40"))
        assertEquals("X1", nomeDoAparelho("", "X1"))
    }

    @Test fun `os enderecos levam acentos espacos e quebras de linha`() {
        val corpo = corpoDaOpiniao("O que é?", "0.7.5", "16", "Marca A&B #1")
        assertEquals("O que é?\n\n\n\n---\nFurinar 0.7.5, Android 16, Marca A&B #1\n", corpo)
        val codificado = "O%20que%20%C3%A9%3F%0A%0A%0A%0A---%0AFurinar%200.7.5%2C%20Android%2016%2C%20Marca%20A%26B%20%231%0A"
        assertEquals("https://github.com/a/b/issues/new?body=$codificado", enderecoDaQuestao("a/b", corpo))
        assertEquals("mailto:x@y.z?subject=Oi%20a%2Bb&body=$codificado", enderecoDoEmail("x@y.z", "Oi a+b", corpo))
    }

    @Test fun `convida so depois de alguns dias de uso`() {
        val dia = 86_400_000L
        assertTrue(horaDoConvite(0, 3 * dia, 20))
        assertFalse(horaDoConvite(0, 3 * dia - 1, 500))
        assertFalse(horaDoConvite(0, 30 * dia, 19))
        assertFalse(horaDoConvite(10 * dia, 0, 500), "relogio atrasado")
    }
}
