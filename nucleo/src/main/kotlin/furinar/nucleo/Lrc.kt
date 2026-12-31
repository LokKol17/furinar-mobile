package furinar.nucleo

/** Onde uma palavra começa: tempo em segundos e posição em caracteres. */
data class Palavra(val tempo: Double, val posicao: Int)

data class Linha(val tempo: Double, val texto: String, val palavras: List<Palavra> = emptyList())

sealed interface Letra {
    /** Com tempo por linha, em ordem. */
    data class Sincronizada(val linhas: List<Linha>) : Letra

    /** Só o texto: mostrada inteira, sem destaque. */
    data class Livre(val linhas: List<String>) : Letra
}

/** "mm:ss", "mm:ss.xx" ou "mm:ss.xxx" em segundos. */
fun parseTempo(dentro: String): Double? {
    val doisPontos = dentro.indexOf(':')
    if (doisPontos < 0) return null
    val minutos = numero(dentro.substring(0, doisPontos)) ?: return null
    val resto = dentro.substring(doisPontos + 1)
    val ponto = resto.indexOf('.')
    val segundos = numero(if (ponto < 0) resto else resto.substring(0, ponto)) ?: return null
    // 1 a 3 dígitos: ".5", ".50" e ".500" valem 500 ms
    val fracao = if (ponto < 0) 0.0 else {
        val f = resto.substring(ponto + 1).trim()
        if (f.length !in 1..3) return null
        val valor = numero(f) ?: return null
        when (f.length) {
            1 -> valor / 10.0
            2 -> valor / 100.0
            else -> valor / 1000.0
        }
    }
    return minutos * 60.0 + segundos + fracao
}

private fun numero(texto: String): Long? =
    texto.trim().takeIf { t -> t.isNotEmpty() && t.all { it in '0'..'9' } }?.toLongOrNull()

/**
 * Lê um `.lrc`. Linhas fora do padrão `[tempo]texto` são ignoradas, e uma
 * linha com vários tempos gera uma entrada para cada um.
 */
fun parseLrc(conteudo: String): List<Linha> {
    val linhas = mutableListOf<Linha>()
    for (bruta in conteudo.removePrefix("﻿").lineSequence()) {
        var resto = bruta.trimStart()
        val tempos = mutableListOf<Double>()
        while (resto.startsWith('[')) {
            val fim = resto.indexOf(']')
            if (fim < 0) break
            // Metadado ([ar:...]) ou lixo
            val t = parseTempo(resto.substring(1, fim)) ?: break
            tempos += t
            resto = resto.substring(fim + 1)
        }
        if (tempos.isEmpty()) continue
        val (texto, palavras) = separarPalavras(resto)
        tempos.mapTo(linhas) { Linha(it, texto, palavras) }
    }
    return linhas.sortedBy { it.tempo }
}

/** Tira as marcas `<mm:ss.xx>` do texto, guardando tempo e posição de cada uma. */
private fun separarPalavras(bruto: String): Pair<String, List<Palavra>> {
    val texto = StringBuilder()
    val palavras = mutableListOf<Palavra>()
    var resto = bruto
    while (true) {
        val i = resto.indexOf('<')
        val f = if (i < 0) -1 else resto.indexOf('>', i)
        if (f < 0) break
        texto.append(resto, 0, i)
        val t = parseTempo(resto.substring(i + 1, f))
        // "<" de verdade no texto fica
        if (t == null) texto.append(resto, i, f + 1) else palavras += Palavra(t, texto.length)
        resto = resto.substring(f + 1)
    }
    texto.append(resto)
    val cortados = texto.length - texto.trimStart().length
    val limpo = texto.trim().toString()
    return limpo to palavras.map { it.copy(posicao = (it.posicao - cortados).coerceIn(0, limpo.length)) }
}

/** Texto de uma etiqueta ou arquivo: LRC quando tem tempos, livre quando não, `null` se vazio. */
fun letraDoTexto(texto: String): Letra? {
    val lrc = parseLrc(texto)
    if (lrc.any { it.texto.isNotEmpty() }) return Letra.Sincronizada(lrc)
    val linhas = texto.lines().map { it.trim() }
        .dropWhile { it.isEmpty() }
        .dropLastWhile { it.isEmpty() }
    // Só metadados e tempos sem texto não são letra
    return if (lrc.isNotEmpty() || linhas.isEmpty()) null else Letra.Livre(linhas)
}

/** A última linha que já começou (-1 antes da primeira). */
fun indiceDaLinha(linhas: List<Linha>, tempo: Double): Int {
    var de = 0
    var ate = linhas.size
    while (de < ate) {
        val meio = (de + ate) ushr 1
        if (linhas[meio].tempo <= tempo) de = meio + 1 else ate = meio
    }
    return de - 1
}

/**
 * Quanto da linha já foi cantado (0 a 1, em caracteres). Com tempo por
 * palavra, segue as palavras; sem, enche no ritmo de uma fala, para uma pausa
 * instrumental não esticar o preenchimento.
 */
fun progressoDaLinha(linhas: List<Linha>, indice: Int, tempo: Double): Float {
    val linha = linhas.getOrNull(indice) ?: return 0f
    val n = linha.texto.length
    if (n == 0) return 0f
    val proxima = linhas.getOrNull(indice + 1)?.tempo ?: Double.POSITIVE_INFINITY
    // ~90 ms por caractere, com um respiro
    fun fimEstimado(de: Double, letras: Int) = minOf(de + letras * 0.09 + 0.6, proxima)
    fun fracao(de: Double, ate: Double) =
        if (ate <= de) 1.0 else ((tempo - de) / (ate - de)).coerceIn(0.0, 1.0)

    if (linha.palavras.isEmpty()) return fracao(linha.tempo, fimEstimado(linha.tempo, n)).toFloat()
    val k = linha.palavras.indexOfLast { it.tempo <= tempo }
    if (k < 0) return 0f
    val palavra = linha.palavras[k]
    val seguinte = linha.palavras.getOrNull(k + 1)
    val ate = seguinte?.posicao ?: n
    val fim = seguinte?.tempo ?: fimEstimado(palavra.tempo, ate - palavra.posicao)
    return ((palavra.posicao + fracao(palavra.tempo, fim) * (ate - palavra.posicao)) / n)
        .coerceIn(0.0, 1.0).toFloat()
}
