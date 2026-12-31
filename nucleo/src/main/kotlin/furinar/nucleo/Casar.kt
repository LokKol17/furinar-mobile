package furinar.nucleo

import kotlin.math.abs

private const val FOLGA_MS = 2_000

/** O que diz se duas faixas são a mesma música. */
data class Ficha(val titulo: String, val artista: String?, val album: String?, val duracaoMs: Long) {
    internal val chave get() = listOf(titulo, artista.orEmpty(), album.orEmpty()).joinToString("\u0000") { normalizarBusca(it).trim() }
}

/**
 * Para cada faixa do celular, o índice da mesma no servidor, ou -1: título,
 * artista e álbum iguais e duração a menos de 2 s. Cada uma do servidor casa
 * só uma vez.
 */
fun casar(celular: List<Ficha>, servidor: List<Ficha>): IntArray {
    val livres = HashMap<String, MutableList<Int>>()
    servidor.forEachIndexed { i, f -> livres.getOrPut(f.chave) { ArrayList(1) } += i }
    return IntArray(celular.size) { i ->
        val f = celular[i]
        val iguais = livres[f.chave] ?: return@IntArray -1
        val achada = iguais.filter { abs(servidor[it].duracaoMs - f.duracaoMs) <= FOLGA_MS }
            .minByOrNull { abs(servidor[it].duracaoMs - f.duracaoMs) } ?: return@IntArray -1
        iguais -= achada
        achada
    }
}
