package furinar.nucleo

import kotlin.random.Random

/** Todas as posições uma vez, embaralhadas, com a atual em primeiro. */
fun ordemAleatoria(total: Int, atual: Int, sorte: Random): IntArray {
    val ordem = IntArray(total) { it }
    ordem.shuffle(sorte)
    val i = ordem.indexOf(atual)
    if (i > 0) {
        ordem[i] = ordem[0]
        ordem[0] = atual
    }
    return ordem
}
