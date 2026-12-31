package furinar.nucleo

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiversosTest {
    @Test fun `busca tira acento e caixa`() {
        assertEquals("cancao album", normalizarBusca("Canção Àlbum"))
        assertEquals("我ら宝鐘海賊団", normalizarBusca("我ら宝鐘海賊団"))
    }

    @Test fun `semelhanca ignora acento e caixa`() {
        assertEquals(1f, semelhanca("Canção", "cancao"))
        assertEquals(0.85f, semelhanca("Bohemian Rhapsody", "Bohemian Rhapsody (Remastered)"))
        assertTrue(semelhanca("um dois tres", "um dois quatro") > 0.6f)
        assertEquals(0f, semelhanca("", "x"))
    }

    @Test fun `tempo por extenso`() {
        assertEquals(listOf("0:00", "0:07", "3:24", "1:02:03"), listOf(-5L, 7, 204, 3723).map(::formatarTempo))
    }

    @Test fun `replaygain le decibeis e respeita o pico`() {
        assertEquals(-6.02f, parseDecibeis("-6.02 dB"))
        assertEquals(1.5f, parseDecibeis("+1.5 dB"))
        assertEquals(0.98f, parseDecibeis(" 0.98 "))
        assertNull(parseDecibeis("lixo"))
        assertNull(parseDecibeis("NaN"))
        assertEquals(0.5f, fatorReplayGain(-6.0206f, null)!!, 0.001f)
        assertEquals(1.25f, fatorReplayGain(6f, 0.8f)!!, 0.001f)
        assertNull(fatorReplayGain(null, 0.5f))
    }

    @Test fun `r128 vira decibeis na referencia do replaygain`() {
        assertEquals(listOf<Float?>(0f, 5f, 6f, 4f, -123f), listOf("-1280", "0", "+256", "-00256", "-32768").map(::parseR128))
        for (ruim in listOf("", "1.5", "40000", "-7 dB")) assertNull(parseR128(ruim), ruim)
    }

    @Test fun `opus prefere r128 e os outros ignoram`() {
        val t = mapOf("R128_TRACK_GAIN" to "-1280", "REPLAYGAIN_TRACK_GAIN" to "-20 dB")
        assertEquals(1f, ganhoDasTags(t, opus = true)!!, 0.001f)
        assertEquals(0.1f, ganhoDasTags(t, opus = false)!!, 0.001f)
        assertEquals(0.1f, ganhoDasTags(mapOf("REPLAYGAIN_ALBUM_GAIN" to "-20 dB"), opus = true)!!, 0.001f)
        assertNull(ganhoDasTags(emptyMap(), opus = true))
    }

    @Test fun `ordem aleatoria tem todas uma vez e comeca na atual`() {
        val o = ordemAleatoria(50, 7, Random(1))
        assertEquals(7, o[0])
        assertEquals((0 until 50).toSet(), o.toSet())
        assertEquals(0, ordemAleatoria(0, 0, Random(1)).size)
        assertEquals(listOf(0), ordemAleatoria(1, 0, Random(1)).toList())
    }

    @Test fun `volume so desce no fim`() {
        assertEquals(1f, fatorDoSono(600_000))
        assertEquals(0.5f, fatorDoSono(15_000), 0.01f)
        assertEquals(0f, fatorDoSono(-1))
    }

    @Test fun `escolhe a letra certa`() {
        fun r(t: String, a: String, d: Double, lrc: String? = null) = Registro(t, a, d, false, "x", lrc)
        val certa = r("Moonlit Tide", "Marina Vale", 204.0, "[00:01]a")
        assertEquals(certa, melhorRegistro("Moonlit Tide", "Marina Vale", 204,
            listOf(r("Moonlit Tide", "Marina Vale", 204.0), certa, r("Moonlit Tide", "Outra", 90.0, "[00:01]b"))))
        assertNull(melhorRegistro("Moonlit Tide", "Marina Vale", 204, listOf(r("Nada a ver", "Ninguém", 100.0))))
        assertNull(melhorRegistro("x", null, 0, emptyList()))
    }

    @Test fun `inicial no indice`() {
        assertEquals(listOf("E", "E", "#", null, null), listOf("Éter", "eco", "99 luas", "", null).map(::inicial))
    }
}
