package furinar.nucleo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Os casos de `lrc.rs`, do desktop, e as pontas que ele não cobre. */
class LrcTest {
    private fun linha(tempo: Double, texto: String) = Linha(tempo, texto)

    @Test fun `tempo aceita os formatos de lrc`() {
        assertEquals(90.0, parseTempo("01:30"))
        assertEquals(7.0, parseTempo("0:07"))
        assertEquals(90.5, parseTempo("01:30.5"))
        assertEquals(90.5, parseTempo("01:30.50"))
        assertEquals(90.5, parseTempo("01:30.500"))
        assertEquals(754.007, parseTempo("12:34.007"))
    }

    @Test fun `tempo rejeita lixo`() {
        for (ruim in listOf("", "1:2.1234", "1:2.", "1:2.1a", "abc", "aa:10", "1:bb", "-1:10")) {
            assertNull(parseTempo(ruim), ruim)
        }
    }

    @Test fun `lrc ignora metadados e ordena por tempo`() {
        val c = "[ar:Artista]\n[ti:Título]\n[00:50.00]Segunda\n[00:10.00]Primeira\n[xx]lixo\nsem colchete\n"
        assertEquals(listOf(linha(10.0, "Primeira"), linha(50.0, "Segunda")), parseLrc(c))
    }

    @Test fun `uma entrada por tempo`() {
        assertEquals(
            listOf(linha(10.0, "Refrão"), linha(50.0, "Refrão"), linha(60.0, "Fim")),
            parseLrc("[00:10.00][00:50.00]Refrão\r\n[01:00]Fim"),
        )
    }

    @Test fun `texto vira lrc, letra livre ou nada`() {
        assertEquals(
            Letra.Sincronizada(listOf(linha(1.0, "Oi"), linha(2.0, "Tchau"))),
            letraDoTexto("[00:01.00]Oi\n[00:02.00]Tchau"),
        )
        assertEquals(Letra.Livre(listOf("Primeira", "", "Segunda")), letraDoTexto("\n  Primeira  \n\nSegunda\n\n"))
        assertNull(letraDoTexto(""))
        assertNull(letraDoTexto("[00:01.00]\n[00:02.00] "), "tempos sem texto não são letra")
    }

    @Test fun `arquivo com BOM nao perde a primeira linha`() {
        assertEquals("Oi", parseLrc("﻿[00:01.00]Oi").single().texto)
    }

    @Test fun `lrc estendido separa as palavras`() {
        val l = parseLrc("[00:10.00] <00:10.00>Olá <00:10.50>mundo <00:11.20>bonito").single()
        assertEquals("Olá mundo bonito", l.texto)
        assertEquals(listOf(Palavra(10.0, 0), Palavra(10.5, 4), Palavra(11.2, 10)), l.palavras)
        assertEquals(linha(1.0, "a <3 b"), parseLrc("[00:01.00]a <3 b").single())
    }

    @Test fun `progresso segue as palavras`() {
        val l = listOf(Linha(10.0, "Olá mundo", listOf(Palavra(10.0, 0), Palavra(11.0, 4))), linha(20.0, "fim"))
        assertEquals(0f, progressoDaLinha(l, 0, 9.0))
        assertEquals(2f / 9, progressoDaLinha(l, 0, 10.5), 0.01f)
        assertTrue(progressoDaLinha(l, 0, 11.0) >= 4f / 9)
        assertEquals(1f, progressoDaLinha(l, 0, 19.0))
    }

    @Test fun `progresso estimado sem tempo de palavra`() {
        val l = listOf(linha(10.0, "abcdefghij"), linha(60.0, "x"))
        assertEquals(0f, progressoDaLinha(l, 0, 10.0))
        assertTrue(progressoDaLinha(l, 0, 10.75) in 0.3f..0.7f)
        assertEquals(1f, progressoDaLinha(l, 0, 13.0), "pausa longa não estica")
        assertEquals(0f, progressoDaLinha(l, -1, 13.0))
    }

    @Test fun `indice aponta para a ultima linha ja passada`() {
        val l = listOf(linha(10.0, "a"), linha(20.0, "b"), linha(30.0, "c"))
        assertEquals(listOf(-1, 0, 1, 2), listOf(0.0, 10.0, 25.0, 99.0).map { indiceDaLinha(l, it) })
        assertEquals(-1, indiceDaLinha(emptyList(), 10.0))
    }

    @Test fun `linhas no mesmo tempo destacam a ultima`() {
        assertEquals(1, indiceDaLinha(parseLrc("[00:10]a\n[00:10]b\n[00:20]c"), 10.0))
    }
}
