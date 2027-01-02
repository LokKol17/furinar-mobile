package furinar.nucleo

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Uma música ouvida: o nome vai junto, para a retrospectiva não perder as que já foram apagadas. */
data class Tocada(val quando: Long, val chave: String, val titulo: String, val artista: String?, val duracaoMs: Long)

/** Um mês, ou o ano inteiro quando [mes] é `null`. */
data class Periodo(val ano: Int, val mes: Int? = null) {
    operator fun contains(dia: LocalDate) = dia.year == ano && (mes == null || dia.monthValue == mes)

    override fun toString() = if (mes == null) "$ano" else "%d-%02d".format(ano, mes)
}

/** Uma música no resumo, com a [chave] da última vez que tocou. */
data class Posto(val chave: String, val titulo: String, val artista: String?, val vezes: Int)

class Resumo(val escutas: Int, val minutos: Long, val distintas: Int, val musicas: List<Posto>, val artistas: List<Pair<String, Int>>)

private fun Tocada.dia(fuso: ZoneId): LocalDate = Instant.ofEpochMilli(quando).atZone(fuso).toLocalDate()

fun List<Tocada>.em(p: Periodo, fuso: ZoneId): List<Tocada> = filter { it.dia(fuso) in p }

/**
 * Os que têm o que mostrar: o mês e o ano de [hoje], os meses anteriores, do mais
 * novo para o mais velho, e os outros anos.
 */
fun periodosDe(tocadas: List<Tocada>, hoje: LocalDate, fuso: ZoneId): List<Periodo> {
    val dias = tocadas.map { it.dia(fuso) }
    val meses = dias.mapTo(HashSet()) { Periodo(it.year, it.monthValue) }.sortedWith(compareBy({ -it.ano }, { -it.mes!! }))
    val anos = dias.mapTo(HashSet()) { Periodo(it.year) }.sortedByDescending { it.ano }
    val agora = listOf(Periodo(hoje.year, hoje.monthValue), Periodo(hoje.year))
    return (agora.filter { it in meses || it in anos } + meses.take(MESES) + anos).distinct()
}

private const val MESES = 12

/** A mesma música conta junta mesmo que o arquivo tenha mudado de lugar. Empate: a ouvida por último vem antes. */
fun resumir(tocadas: List<Tocada>): Resumo {
    fun nome(t: Tocada) = normalizarBusca(t.titulo).trim() to normalizarBusca(t.artista.orEmpty()).trim()
    val musicas = tocadas.groupBy(::nome).values.map { it.maxBy(Tocada::quando) to it.size }
        .sortedWith(compareBy({ -it.second }, { -it.first.quando }))
    val artistas = tocadas.filter { !it.artista.isNullOrBlank() }.groupBy { normalizarBusca(it.artista!!).trim() }.values
        .map { it.maxBy(Tocada::quando) to it.size }.sortedWith(compareBy({ -it.second }, { -it.first.quando }))
    return Resumo(
        escutas = tocadas.size,
        minutos = tocadas.sumOf { it.duracaoMs } / 60_000,
        distintas = musicas.size,
        musicas = musicas.map { (t, vezes) -> Posto(t.chave, t.titulo, t.artista, vezes) },
        artistas = artistas.map { (t, vezes) -> t.artista!!.trim() to vezes },
    )
}

private const val DIAS_DE_AVISO = 7
private const val MINIMO_NO_MES = 20
private const val MINIMO_NO_ANO = 100

/** Só nos primeiros dias do mês vale perguntar por uma retrospectiva pronta. */
fun epocaDeAviso(hoje: LocalDate) = hoje.dayOfMonth <= DIAS_DE_AVISO

/** A retrospectiva que acabou de ficar pronta e ainda não foi vista: em janeiro, a do ano, se ele rendeu. */
fun prontaParaVer(tocadas: List<Tocada>, hoje: LocalDate, fuso: ZoneId, vista: String): Periodo? {
    if (!epocaDeAviso(hoje)) return null
    val antes = hoje.minusMonths(1)
    val ano = Periodo(antes.year).takeIf { hoje.monthValue == 1 && tocadas.em(it, fuso).size >= MINIMO_NO_ANO }
    val pronta = ano ?: Periodo(antes.year, antes.monthValue).takeIf { tocadas.em(it, fuso).size >= MINIMO_NO_MES }
    return pronta?.takeIf { "$it" != vista }
}
