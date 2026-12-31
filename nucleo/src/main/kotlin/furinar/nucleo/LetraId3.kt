package furinar.nucleo

import java.util.Locale

// As letras dentro de um MP3 (ID3v2). O leitor de etiquetas do Android entrega
// estes quadros crus: codificação, três letras de idioma, descrição e conteúdo.

/** `USLT`: a letra em texto (que às vezes é um LRC inteiro). */
fun letraDoUslt(dados: ByteArray): String? {
    if (dados.size < 5) return null
    val codigo = dados[0].toInt()
    val inicio = depoisDoZero(dados, 4, codigo) ?: return null
    return texto(dados, inicio, dados.size, codigo).trim('\u0000', ' ', '\n', '\r').ifEmpty { null }
}

/** `SYLT`: a letra com tempos, devolvida como LRC. Só com tempos em milissegundos. */
fun letraDoSylt(dados: ByteArray): String? {
    if (dados.size < 7 || dados[4].toInt() != 2) return null
    val codigo = dados[0].toInt()
    var i = depoisDoZero(dados, 6, codigo) ?: return null
    val largura = if (larga(codigo)) 2 else 1
    val partes = mutableListOf<Pair<Long, String>>()
    while (i < dados.size) {
        val fim = depoisDoZero(dados, i, codigo) ?: break
        if (fim + 4 > dados.size) break
        var tempo = 0L
        for (k in 0 until 4) tempo = (tempo shl 8) or (dados[fim + k].toLong() and 255)
        partes += tempo to texto(dados, i, fim - largura, codigo)
        i = fim + 4
    }
    if (partes.none { it.second.isNotBlank() }) return null
    // Por sílaba, a quebra de linha vem no começo da parte; sem nenhuma, cada parte é uma linha
    val porSilaba = partes.any { it.second.startsWith('\n') || it.second.startsWith("\r\n") }
    return buildString {
        partes.forEachIndexed { n, (ms, bruto) ->
            val limpo = bruto.replace("\r", "").replace("\n", "")
            if (n == 0 || !porSilaba || bruto.trimStart('\r').startsWith('\n')) {
                if (n > 0) append('\n')
                append('[').append(marca(ms)).append(']')
            }
            if (porSilaba) append('<').append(marca(ms)).append('>')
            append(limpo)
        }
    }
}

private fun marca(ms: Long) =
    String.format(Locale.ROOT, "%02d:%02d.%03d", ms / 60_000, ms / 1000 % 60, ms % 1000)

private fun larga(codigo: Int) = codigo == 1 || codigo == 2

private fun depoisDoZero(d: ByteArray, de: Int, codigo: Int): Int? {
    var i = de
    if (larga(codigo)) {
        while (i + 1 < d.size) {
            if (d[i].toInt() == 0 && d[i + 1].toInt() == 0) return i + 2
            i += 2
        }
    } else {
        while (i < d.size) if (d[i++].toInt() == 0) return i
    }
    return null
}

private fun texto(d: ByteArray, de: Int, ate: Int, codigo: Int): String {
    val conjunto = when (codigo) {
        // Com a marca de ordem no começo, que quase sempre é a do Windows
        1 -> if (ate - de >= 2 && d[de].toInt() == -2 && d[de + 1].toInt() == -1) Charsets.UTF_16BE else Charsets.UTF_16LE
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }
    return String(d, de, (ate - de).coerceAtLeast(0), conjunto).removePrefix("﻿")
}
