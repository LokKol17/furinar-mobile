package furinar.nucleo

import java.util.BitSet

private val espacos = Regex("\\s+")

/** As palavras de uma busca, sem acento nem caixa. */
fun palavrasDaBusca(texto: String): List<String> = normalizarBusca(texto).split(espacos).filter { it.isNotEmpty() }

/** Quão bem uma música serve à busca: quanto menor, melhor. */
fun notaDaBusca(titulo: String, artista: String?, partes: List<String>): Int {
    val busca = partes.joinToString(" ")
    val t = normalizarBusca(titulo).trim()
    val a = normalizarBusca(artista.orEmpty()).trim()
    fun comecosEm(texto: String) = partes.all { texto.startsWith(it) || " $it" in texto }
    return when {
        t == busca -> 0
        t.startsWith(busca) || a.startsWith(busca) -> 1
        comecosEm(t) -> 2
        comecosEm(a) -> 3
        partes.all { it in t } -> 4
        else -> 5
    }
}

/**
 * Conserta erros de digitação com as palavras que existem em [textos], já
 * normalizados. Montar custa; guarde enquanto os textos forem os mesmos.
 */
class Corretor(private val textos: List<String>) {
    /** Cada palavra e em quantos textos aparece. */
    private val vezes = HashMap<String, Int>().apply {
        for (t in textos) for (p in t.split(espacos)) {
            val limpa = p.trim { !it.isLetterOrDigit() }
            if (limpa.isNotEmpty()) merge(limpa, 1, Int::plus)
        }
    }

    private class Opcao(val palavra: String, val erros: Int, val onde: BitSet)

    /**
     * As palavras de [partes] com o menor número de erros consertados que acha
     * algum texto com todas elas; `null` se não há. Palavra curta não é mexida.
     */
    fun corrigir(partes: List<String>): List<String>? {
        if (partes.isEmpty() || partes.size > MAX_PALAVRAS) return null
        val opcoes = partes.map { p ->
            val propria = Opcao(p, 0, onde(p)).takeUnless { it.onde.isEmpty }
            (listOfNotNull(propria) + parecidas(p).map { (palavra, erros) -> Opcao(palavra, erros, onde(palavra)) }).ifEmpty { return null }
        }
        var melhor: List<String>? = null
        var menos = Int.MAX_VALUE
        fun tentar(i: Int, erros: Int, onde: BitSet, escolhidas: List<String>) {
            if (erros >= menos || onde.isEmpty) return
            if (i == opcoes.size) {
                melhor = escolhidas
                menos = erros
                return
            }
            for (o in opcoes[i]) tentar(i + 1, erros + o.erros, (onde.clone() as BitSet).apply { and(o.onde) }, escolhidas + o.palavra)
        }
        tentar(0, 0, BitSet(textos.size).apply { set(0, textos.size) }, emptyList())
        return melhor
    }

    private fun onde(palavra: String) = BitSet(textos.size).apply { textos.forEachIndexed { i, t -> if (palavra in t) set(i) } }

    private fun parecidas(parte: String): List<Pair<String, Int>> {
        val limite = when {
            parte.length < 4 -> return emptyList()
            parte.length < 7 -> 1
            else -> 2
        }
        class Parecida(val palavra: String, val erros: Int, val vezes: Int)
        return vezes.mapNotNull { (palavra, n) ->
            if (palavra == parte) return@mapNotNull null
            errosAteOComeco(parte, palavra, limite).takeIf { it <= limite }?.let { Parecida(palavra, it, n) }
        }.sortedWith(
            // Empatadas: a de tamanho mais próximo, a que começa igual, a mais comum
            compareBy({ it.erros }, { kotlin.math.abs(it.palavra.length - parte.length) }, { it.palavra[0] != parte[0] }, { -it.vezes }, { it.palavra }),
        ).take(MAX_OPCOES).map { it.palavra to it.erros }
    }

    private companion object {
        const val MAX_PALAVRAS = 6
        const val MAX_OPCOES = 6
    }
}

/**
 * Quantas letras trocar, pôr, tirar ou inverter para [parte] virar o começo de
 * [palavra]: quem ainda digita não chegou ao fim dela. Acima de [limite], `limite + 1`.
 */
internal fun errosAteOComeco(parte: String, palavra: String, limite: Int): Int {
    val m = parte.length
    val n = minOf(palavra.length, m + limite)
    if (n < m - limite) return limite + 1
    var antes2 = IntArray(n + 1)
    var antes = IntArray(n + 1) { it }
    var agora = IntArray(n + 1)
    for (i in 1..m) {
        agora[0] = i
        var menor = i
        for (j in 1..n) {
            var d = minOf(antes[j] + 1, agora[j - 1] + 1, antes[j - 1] + if (parte[i - 1] == palavra[j - 1]) 0 else 1)
            if (i > 1 && j > 1 && parte[i - 1] == palavra[j - 2] && parte[i - 2] == palavra[j - 1]) d = minOf(d, antes2[j - 2] + 1)
            agora[j] = d
            if (d < menor) menor = d
        }
        if (menor > limite) return limite + 1
        val sobra = antes2
        antes2 = antes
        antes = agora
        agora = sobra
    }
    return antes.min().coerceAtMost(limite + 1)
}
