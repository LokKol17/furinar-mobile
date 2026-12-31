package furinar.nucleo

import kotlin.math.abs
import kotlin.random.Random

/** O que diz se duas músicas combinam. */
class Perfil(
    val artista: String?,
    val generos: List<String>,
    val ano: Int,
    val favorita: Boolean = false,
    /** Tocou há pouco tempo: pode esperar. */
    val recente: Boolean = false,
) {
    internal val artistaChave = artista?.let(::normalizarBusca)
    internal val generosChave = generos.mapTo(HashSet(), ::chaveDoGenero)
}

private const val POR_ARTISTA = 2
/** Quanto a sorte pesa: sem ela, a mesma música puxaria sempre as mesmas. */
private const val SORTE = 1.5

/**
 * Até [quantas] músicas de [todas] que combinam com as [ultimas] ouvidas (a mais
 * nova por último). [fora] são as que não podem entrar. Sem etiquetas que
 * ajudem, sobra a sorte, com as favoritas na frente.
 */
fun parecidas(todas: List<Perfil>, ultimas: List<Perfil>, fora: Set<Int>, quantas: Int, sorte: Random): List<Int> {
    val notas = todas.indices.filter { it !in fora }.map { i ->
        val p = todas[i]
        // A última conta mais que as anteriores
        val combina = ultimas.asReversed().foldIndexed(0.0) { k, soma, u -> soma + combinacao(p, u) / (k + 1) }
        i to combina + (if (p.favorita) 1.0 else 0.0) - (if (p.recente) 3.0 else 0.0) + sorte.nextDouble() * SORTE
    }.sortedByDescending { it.second }.map { it.first }

    val porArtista = HashMap<String?, Int>()
    val escolhidas = ArrayList<Int>(quantas)
    for (i in notas) {
        if (escolhidas.size == quantas) break
        val artista = todas[i].artistaChave
        if (artista != null && porArtista.merge(artista, 1, Int::plus)!! > POR_ARTISTA) continue
        escolhidas += i
    }
    // Biblioteca de poucos artistas: melhor repetir do que parar
    if (escolhidas.size < quantas) escolhidas += (notas - escolhidas.toSet()).take(quantas - escolhidas.size)
    return separar(escolhidas, ultimas.lastOrNull()?.artistaChave) { todas[it].artistaChave }
}

private fun combinacao(a: Perfil, b: Perfil): Double {
    val comuns = a.generosChave.count { it in b.generosChave }
    val genero = if (comuns == 0) 0.0 else 3.0 * comuns / minOf(a.generosChave.size, b.generosChave.size)
    val artista = if (a.artistaChave != null && a.artistaChave == b.artistaChave) 2.0 else 0.0
    val epoca = if (a.ano == 0 || b.ano == 0) 0.0 else (1 - abs(a.ano - b.ano) / 15.0).coerceAtLeast(0.0)
    return genero + artista + epoca
}

/** Evita o mesmo artista duas vezes seguidas, quando dá: quem tem mais músicas na lista sai antes. */
private fun separar(lista: List<Int>, antes: String?, artista: (Int) -> String?): List<Int> {
    val sobra = lista.toMutableList()
    var anterior = antes
    return List(lista.size) {
        val restam = sobra.groupingBy(artista).eachCount()
        val i = sobra.filter { artista(it) == null || artista(it) != anterior }.maxByOrNull { if (artista(it) == null) 1 else restam.getValue(artista(it)) } ?: sobra[0]
        sobra -= i
        i.also { anterior = artista(it) }
    }
}
