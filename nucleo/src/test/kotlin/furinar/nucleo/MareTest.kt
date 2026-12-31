package furinar.nucleo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MareTest {
    @Test fun `volume constante nao inventa relevo`() {
        val r = relevo(FloatArray(200) { .3f })
        assertTrue(r.max() - r.min() < .05f)
        assertTrue(r[0] in .2f..0.7f, "no meio, não no chão: ${r[0]}")
    }

    @Test fun `silencio e quase liso e sem NaN`() {
        assertTrue(relevo(FloatArray(200)).all { it in 0f..0.1f })
    }

    @Test fun `separa verso de refrao em musica comprimida`() {
        val r = relevo(FloatArray(200) { if (it in 80..120) .5f else .35f })
        assertTrue(r[100] - r[30] > .4f, "${r[100]} ${r[30]}")
    }

    @Test fun `fica entre 0 e 1`() {
        assertTrue(relevo(FloatArray(200) { if (it % 7 == 0) 1f else 0.0001f }).all { it in 0f..1f })
    }

    @Test fun `faixa curta demais ou sem amostras nao tem mare`() {
        assertNull(Medidor(300).mare())
        assertNull(Medidor(0).mare())
        assertNull(Medidor(60_000).mare())
    }

    @Test fun `medidor poe cada bloco no trecho certo`() {
        val m = Medidor(200_000)
        val alto = ShortArray(400) { 16000 }
        val baixo = ShortArray(400) { 1600 }
        for (s in 0 until 200) m.somar(s * 1_000_000L, if (s < 100) baixo else alto, 400)
        // Além da duração declarada: não estoura
        m.somar(999_000_000L, alto, 400)
        val r = assertNotNull(m.mare())
        assertEquals(PONTOS_MARE, r.size)
        assertTrue(r[150] > .8f && r[50] < .2f)
    }
}
