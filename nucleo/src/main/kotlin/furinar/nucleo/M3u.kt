package furinar.nucleo

import java.net.URLDecoder
import kotlin.math.abs

private const val FOLGA_S = 3

/** Uma linha de uma playlist `.m3u8`, com o que o `#EXTINF` acima dela diz. */
data class EntradaM3u(val caminho: String, val nome: String?, val segundos: Int)

fun lerM3u(texto: String): List<EntradaM3u> {
    val lista = ArrayList<EntradaM3u>()
    var nome: String? = null
    var segundos = 0
    for (crua in texto.removePrefix("\uFEFF").lineSequence()) {
        val linha = crua.trim()
        when {
            linha.isEmpty() -> Unit
            linha.startsWith("#EXTINF:") -> {
                val dados = linha.removePrefix("#EXTINF:")
                // "123 chave="valor",Artista - Título": o tempo é só o começo
                segundos = dados.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
                nome = dados.substringAfter(',', "").trim().ifEmpty { null }
            }
            linha.startsWith("#") -> Unit
            else -> {
                lista += EntradaM3u(caminhoDe(linha), nome, segundos)
                nome = null
                segundos = 0
            }
        }
    }
    return lista
}

private fun caminhoDe(linha: String): String {
    val limpo = if (!linha.startsWith("file://", ignoreCase = true)) linha
    else runCatching { URLDecoder.decode(linha.substring(7).replace("+", "%2B"), "UTF-8") }.getOrDefault(linha)
    return limpo.replace('\\', '/')
}

/**
 * Para cada linha, o índice da música na biblioteca, ou -1. A playlist costuma
 * vir de outro aparelho, com outras pastas: vale o fim do caminho que mais
 * coincide e, sem isso, o artista e o título. [caminhos] é `null` para uma
 * música que não é um arquivo do celular.
 */
fun acharDoM3u(entradas: List<EntradaM3u>, caminhos: List<String?>, fichas: List<Ficha>): List<Int> {
    fun partes(caminho: String) = normalizarBusca(caminho).split('/').filter { it.isNotEmpty() && it != "." && it != ".." }.asReversed()
    val porArquivo = HashMap<String, MutableList<Pair<Int, List<String>>>>()
    caminhos.forEachIndexed { i, c -> c?.let(::partes)?.takeIf { it.isNotEmpty() }?.let { p -> porArquivo.getOrPut(p[0]) { ArrayList(1) } += i to p } }
    val porNome = HashMap<String, MutableList<Int>>()
    fichas.forEachIndexed { i, f -> porNome.getOrPut(nomeDe(listOfNotNull(f.artista, f.titulo).joinToString(" - "))) { ArrayList(1) } += i }

    return entradas.map { e ->
        fun serve(i: Int) = e.segundos == 0 || fichas[i].duracaoMs == 0L || abs(fichas[i].duracaoMs / 1000 - e.segundos) <= FOLGA_S
        val pelosNomes = e.nome?.let { porNome[nomeDe(it)] }.orEmpty().filter(::serve)
        val p = partes(e.caminho)
        val iguais = p.firstOrNull()?.let(porArquivo::get).orEmpty().map { (i, q) -> i to p.zip(q).takeWhile { (a, b) -> a == b }.size }
        val melhor = iguais.maxOfOrNull { it.second }
        val arquivos = iguais.filter { it.second == melhor }.map { it.first }
        // "01 Intro.mp3" existe em muitos álbuns: em dúvida, o nome desempata
        arquivos.singleOrNull()?.takeIf { melhor!! > 1 || serve(it) }
            ?: arquivos.firstOrNull { it in pelosNomes } ?: pelosNomes.firstOrNull() ?: -1
    }
}

private fun nomeDe(texto: String) = normalizarBusca(texto).trim()
