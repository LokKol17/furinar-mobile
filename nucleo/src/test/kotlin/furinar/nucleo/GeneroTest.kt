package furinar.nucleo

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GeneroTest {
    @Test
    fun `separa os generos de uma etiqueta e ignora os que nao dizem nada`() {
        assertEquals(listOf("Rock", "Indie", "Folk"), lerGeneros("Rock; Indie, Folk; rock"))
        assertEquals(listOf("Hip-Hop/Rap"), lerGeneros("Hip-Hop/Rap"))
        assertEquals(listOf("Folk", "World", "Country"), lerGeneros("Folk, World, & Country"))
        assertEquals(listOf("Drum & Bass", "R&B"), lerGeneros("Drum & Bass / R&B"))
        assertEquals(listOf("Rock"), lerGeneros("(17)Rock"))
        assertEquals(emptyList(), lerGeneros("Other; 17; <unknown>; "))
        assertEquals(emptyList(), lerGeneros(null))
        assertEquals(chaveDoGenero("Hip-Hop"), chaveDoGenero("HIP HOP"))
        assertEquals(chaveDoGenero("Eletrônica"), chaveDoGenero("eletronica"))
    }

    @Test
    fun `decada so de ano que existe`() {
        assertEquals(1990, decada(1999))
        assertEquals(2000, decada(2000))
        assertEquals(null, decada(0))
    }

    private val rock = List(20) { Perfil("Banda ${it / 2}", listOf("Rock"), 1995) }
    private val jazz = List(20) { Perfil("Trio ${it / 2}", listOf("Jazz"), 1960) }

    @Test
    fun `segue no genero e na epoca, sem repetir o artista em seguida`() {
        repeat(30) { semente ->
            val r = parecidas(rock + jazz, listOf(rock[0]), setOf(0), 10, Random(semente))
            assertEquals(10, r.toSet().size)
            assertTrue(r.all { it in 1..19 }, "$r")
            val artistas = listOf(rock[0].artista) + r.map { rock[it].artista }
            assertTrue(artistas.zipWithNext().none { (a, b) -> a == b }, "$artistas")
        }
    }

    @Test
    fun `muda de um dia para o outro e deixa descansar o que tocou agora`() {
        val lista = List(200) { Perfil("Banda $it", listOf("Rock"), 1995, recente = it < 100) }
        val a = parecidas(lista, listOf(rock[0]), emptySet(), 10, Random(1))
        assertTrue(a.all { it >= 100 })
        assertFalse(a == parecidas(lista, listOf(rock[0]), emptySet(), 10, Random(2)))
    }

    @Test
    fun `aguenta biblioteca pequena, de um artista so ou sem etiquetas`() {
        val um = List(6) { Perfil("Só", emptyList(), 0) }
        assertEquals(setOf(1, 2, 3, 4, 5), parecidas(um, listOf(um[0]), setOf(0), 10, Random(1)).toSet())
        val nada = List(5) { Perfil(null, emptyList(), 0) }
        assertEquals(3, parecidas(nada, listOf(nada[0]), setOf(0), 3, Random(1)).size)
        assertEquals(emptyList(), parecidas(um, listOf(um[0]), um.indices.toSet(), 10, Random(1)))
        assertEquals(emptyList(), parecidas(emptyList(), emptyList(), emptySet(), 10, Random(1)))
    }
}
