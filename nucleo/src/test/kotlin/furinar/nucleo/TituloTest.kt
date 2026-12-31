package furinar.nucleo

import kotlin.test.Test
import kotlin.test.assertEquals

class TituloTest {
    @Test fun `tira numero e enfeite, e so eles`() {
        val casos = mapOf(
            "01 - Vento" to "Vento", "01 Vento" to "Vento", "1. Vento" to "Vento", "07. Mar [Official Video]" to "Mar",
            "Sol (Official Audio)" to "Sol", "Sol (Vídeo Oficial)" to "Sol", "【MV】 Lua" to "Lua",
            "[MV] Banda - Mar [HD]" to "Banda - Mar", "(Not) A Devil (Lyric Video)" to "(Not) A Devil",
            "99 Luftballons" to "99 Luftballons", "1979" to "1979", "1979 - Ao vivo" to "1979 - Ao vivo",
            "Shade (Audioslave cover)" to "Shade (Audioslave cover)", "[HD]" to "[HD]", "01" to "01",
        )
        casos.forEach { (de, para) -> assertEquals(para, limparTitulo(de), de) }
    }

    @Test fun `video separa artista e titulo`() {
        assertEquals("Banda" to "Mar", nomeDeVideo("Banda - Mar (Official Video) [aB3_x-9]", null))
        assertEquals("Banda" to "Mar", nomeDeVideo("Banda - Mar", "Banda Oficial"))
        assertEquals("Banda" to "Mar", nomeDeVideo("Mar", "Banda - Topic"))
        // O artista da etiqueta não se parece com o começo: o traço é do título
        assertEquals("Banda" to "Mar - Ao vivo", nomeDeVideo("Mar - Ao vivo", "Banda"))
        assertEquals(null to "Mar", nomeDeVideo("Mar", ""))
        assertEquals(null to "- Mar", nomeDeVideo("- Mar", null))
    }
}
