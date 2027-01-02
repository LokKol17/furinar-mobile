package furinar.nucleo

import kotlin.random.Random

/** Quanto do lugar de cada música entre as do mesmo artista é sorte; o resto é distância. */
private const val FOLGA = .4
/** As preferidas caem neste pedaço do começo: três vezes mais perto, em média. */
private const val COMECO = 1 / 3.0

/**
 * Todas as posições uma vez, embaralhadas, com a [atual] em primeiro (ou sem
 * primeira certa, se for negativa). As músicas de um mesmo [artista] ficam
 * espalhadas pela fila. [recencia] vai de 0 a 1: quanto maior, mais para o fim
 * a música tende a ir. As [preferida]s vêm mais para o começo, que é o que se chega a ouvir.
 */
fun ordemAleatoria(
    total: Int,
    atual: Int,
    sorte: Random,
    artista: (Int) -> String? = { null },
    preferida: (Int) -> Boolean = { false },
    recencia: (Int) -> Double = { 0.0 },
): IntArray {
    val lugar = DoubleArray(total)
    val artistas = Array(total, artista)
    val grupos = (0 until total).groupBy { artistas[it] ?: it }
    for (grupo in grupos.values) {
        // As de um artista se repartem por igual, a partir de um ponto sorteado
        val inicio = sorte.nextDouble()
        grupo.shuffled(sorte).forEachIndexed { k, i ->
            val p = ((k + FOLGA * sorte.nextDouble()) / grupo.size + inicio) % 1.0
            val espera = recencia(i).coerceIn(0.0, 1.0) / 2
            lugar[i] = espera + p * (1 - espera) * (if (preferida(i)) COMECO else 1.0)
        }
    }
    val ordem = (0 until total).sortedBy { lugar[it] }.toIntArray()
    val i = ordem.indexOf(atual)
    if (i > 0) {
        ordem.copyInto(ordem, 1, 0, i)
        ordem[0] = atual
    }
    afastar(ordem, artistas)
    // O que sobrou junto no fim se resolve vindo de trás, sem mexer na primeira
    val resto = ordem.copyOfRange(minOf(1, total), total).apply { reverse() }
    afastar(resto, artistas)
    return ordem.copyOf(minOf(1, total)) + resto.apply { reverse() }
}

/** Duas seguidas do mesmo artista: traz para o meio delas a próxima de outro, se houver. */
private fun afastar(ordem: IntArray, artistas: Array<String?>) {
    for (i in 1 until ordem.size) {
        val antes = artistas[ordem[i - 1]] ?: continue
        if (artistas[ordem[i]] != antes) continue
        val j = (i + 1 until ordem.size).firstOrNull { artistas[ordem[it]] != antes } ?: return
        val outra = ordem[j]
        ordem.copyInto(ordem, i + 1, i, j)
        ordem[i] = outra
    }
}

/** Um número que parece sorteado, mas é o mesmo o [dia] todo: ordena uma lista sem que ela mude a cada escuta. */
fun sorteDoDia(chave: String, dia: Long): Int = espalhar(chave.hashCode() * 31 + dia.hashCode())

/** Números parecidos viram números distantes. */
internal fun espalhar(n: Int): Int {
    var x = n * -1640531527
    x = (x xor (x ushr 15)) * -2048144789
    return x xor (x ushr 13)
}
