package furinar.nucleo

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RetrospectivaTest {
    private val fuso = ZoneId.of("America/Sao_Paulo")
    private fun em(quando: String, titulo: String = "Um", artista: String? = "Ana", chave: String = "/$titulo", ms: Long = 180_000) =
        Tocada(LocalDateTime.parse(quando).atZone(fuso).toInstant().toEpochMilli(), chave, titulo, artista, ms)

    private fun varias(n: Int, mes: String) = (0 until n).map { em("$mes-%02dT10:%02d:00".format(1 + it % 28, it / 28)) }

    @Test
    fun `o mes vale no fuso de quem ouve`() {
        val t = listOf(em("2027-01-31T23:59:59"), em("2027-02-01T00:00:00"))
        assertEquals(1, t.em(Periodo(2027, 1), fuso).size)
        assertEquals(2, t.em(Periodo(2027), fuso).size)
    }

    @Test
    fun `junta a mesma musica que mudou de pasta e poe a mais ouvida na frente`() {
        val r = resumir(
            listOf(
                em("2027-01-01T10:00", "Dois", "Bia"), em("2027-01-02T10:00", "Um", chave = "/a/um"),
                em("2027-01-03T10:00", "UM", "Aná", chave = "/b/um"), em("2027-01-04T10:00", "Três", null),
            ),
        )
        assertEquals(listOf("UM" to 2, "Três" to 1, "Dois" to 1), r.musicas.map { it.titulo to it.vezes })
        assertEquals("/b/um", r.musicas[0].chave)
        assertEquals(listOf("Aná" to 2, "Bia" to 1), r.artistas)
        assertEquals(4, r.escutas)
        assertEquals(3, r.distintas)
        assertEquals(12, r.minutos)
    }

    @Test
    fun `os periodos comecam pelos de hoje e nao mostram vazios`() {
        val t = listOf(em("2025-12-10T10:00"), em("2027-01-10T10:00"), em("2026-11-10T10:00"))
        assertEquals(listOf("2027-01", "2027", "2026-11", "2025-12", "2026", "2025"), periodosDe(t, LocalDate.of(2027, 1, 20), fuso).map { "$it" })
        assertEquals(listOf("2027", "2027-01", "2026-11", "2025-12", "2026", "2025"), periodosDe(t, LocalDate.of(2027, 2, 1), fuso).map { "$it" })
        assertEquals(emptyList(), periodosDe(emptyList(), LocalDate.of(2027, 1, 20), fuso))
    }

    @Test
    fun `avisa uma vez, no comeco do mes, e em janeiro fala do ano`() {
        val junho = varias(30, "2027-06")
        val dia = LocalDate.of(2027, 7, 2)
        assertEquals(Periodo(2027, 6), prontaParaVer(junho, dia, fuso, ""))
        assertNull(prontaParaVer(junho, dia, fuso, "2027-06"))
        assertNull(prontaParaVer(junho, LocalDate.of(2027, 7, 20), fuso, ""))
        assertNull(prontaParaVer(varias(5, "2027-06"), dia, fuso, ""))
        val dezembro = varias(40, "2027-12")
        assertEquals(Periodo(2027, 12), prontaParaVer(junho + dezembro, LocalDate.of(2028, 1, 3), fuso, ""))
        assertEquals(Periodo(2027), prontaParaVer(junho + dezembro + varias(50, "2027-08"), LocalDate.of(2028, 1, 3), fuso, ""))
    }
}
