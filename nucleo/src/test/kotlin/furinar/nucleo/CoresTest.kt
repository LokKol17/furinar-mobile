package furinar.nucleo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoresTest {
    private fun rgb(r: Int, g: Int, b: Int) = (255 shl 24) or (r shl 16) or (g shl 8) or b
    private val Int.r get() = this shr 16 and 255
    private val Int.g get() = this shr 8 and 255
    private val Int.b get() = this and 255

    @Test fun `acha o vermelho entre cinzas`() {
        val c = assertNotNull(corDominante(IntArray(1024) { if (it < 256) rgb(220, 30, 40) else rgb(128, 128, 128) }))
        assertTrue(c.r > 180 && c.g < 100 && c.b < 110)
    }

    @Test fun `azul bem escuro ainda vira destaque`() {
        val c = assertNotNull(corDominante(IntArray(1024) { rgb(10, 20, 90) }))
        assertTrue(maxOf(c.r, c.g, c.b) > 200)
    }

    @Test fun `cinza, branco e transparente caem na paleta do Furinar`() {
        for (p in listOf(rgb(128, 128, 128), -1, 0x00FF0000)) assertNull(corDominante(IntArray(1024) { p }))
        val p = paletaDa(null)
        assertTrue(p.acento.b > p.acento.r, "azul")
    }

    @Test fun `texto e acento legiveis em qualquer matiz`() {
        for (h in 0 until 360 step 5) {
            val p = paletaDa(corDoMatiz(h))
            for (f in listOf(p.fundo, p.alto, p.agua, p.fundoAgua, p.chapa)) {
                assertTrue(contraste(p.texto, f) >= 4.5, "texto, matiz $h")
            }
            assertTrue(contraste(p.acento, p.sobreAcento) >= 4.5, "acento, matiz $h")
            assertTrue(contraste(p.acento, p.fundo) >= 4.5, "acento no fundo, matiz $h")
        }
    }

    @Test fun `contraste de preto e branco`() {
        assertEquals(21.0, contraste(rgb(0, 0, 0), rgb(255, 255, 255)), 0.01)
    }
}
