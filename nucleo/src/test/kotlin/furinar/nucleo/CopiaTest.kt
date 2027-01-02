package furinar.nucleo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CopiaTest {
    private fun citada(chave: String, titulo: String, artista: String? = "Ana", album: String? = "Lá", ms: Long = 60_000) =
        Citada(chave, Ficha(titulo, artista, album, ms))

    private val copia = Copia(
        musicas = listOf(citada("/m/a \"1\".flac", "Um"), citada("srv:x", "Dois", null, null)),
        favoritas = mapOf(0 to 1767323045123L),
        escutas = mapOf(1 to (7 to 1767323045999L)),
        playlists = listOf(PlaylistCopiada("Viagem ☀", listOf(1, 0, 1)), PlaylistCopiada("Vazia", emptyList())),
        ajustes = mapOf("tela_acesa" to true, "transicao" to 6, "eq_ganhos" to "0,1.5"),
        gostos = mapOf(0 to false, 1 to true),
        historico = listOf(1 to 1767323045999L, 1 to 1767323999999L),
    )

    @Test
    fun `o que se escreve volta igual`() = assertEquals(copia, lerCopia(escreverCopia(copia)))

    @Test
    fun `recusa o que nao e uma copia`() {
        assertNull(lerCopia(""))
        assertNull(lerCopia("#EXTM3U"))
        assertNull(lerCopia("""{"tipo":"outra","versao":1}"""))
        assertNull(lerCopia("""{"tipo":"furinar-copia","versao":99}"""))
    }

    @Test
    fun `uma copia de antes dos gostos e do historico ainda serve`() {
        val c = assertNotNull(lerCopia("""{"tipo":"furinar-copia","versao":1,"musicas":[{"chave":"b","titulo":"B"}],"favoritas":[[0,1]]}"""))
        assertEquals(mapOf(0 to 1L), c.favoritas)
        assertEquals(emptyMap(), c.gostos)
        assertEquals(emptyList(), c.historico)
    }

    @Test
    fun `o que esta estragado fica de fora sem trocar as outras de lugar`() {
        val c = assertNotNull(
            lerCopia(
                """{"tipo":"furinar-copia","versao":1,"musicas":[5,{"chave":"b","titulo":"B"}],
                "favoritas":[[0,1],[1,2],[9,3],"x",[1]],"escutas":[[1,0,5],[1,-2,5]],
                "playlists":[{"nome":" "},{"nome":"P","musicas":[0,1,"z",7]},3],"ajustes":{"a":null,"b":{},"c":"d"}}""",
            ),
        )
        assertEquals(mapOf(1 to 2L), c.favoritas)
        assertEquals(emptyMap(), c.escutas)
        assertEquals(listOf(PlaylistCopiada("P", listOf(1))), c.playlists)
        assertEquals(mapOf<String, Any>("c" to "d"), c.ajustes)
    }

    @Test
    fun `acha a mesma musica em outra pasta ou no servidor`() {
        val aqui = listOf(
            citada("/novo/um.flac", "UM", "Aná", "Lá", 61_000), citada("srv:9", "Um", album = "Ao vivo", ms = 60_000),
            citada("srv:x", "Outra"), citada("/m/longa", "Dois", null, null, 90_000), citada("/m/igual", "Três"),
        )
        assertEquals(
            listOf("/novo/um.flac", "srv:9", null, "/m/igual", null),
            acharCitadas(
                listOf(citada("/m/a", "Um"), citada("/m/v", "Um", album = "Ao vivo"), citada("srv:x", "Dois", null, null), citada("/m/igual", "Três", ms = 1), citada("", "Um")),
                aqui,
            ),
        )
    }
}
