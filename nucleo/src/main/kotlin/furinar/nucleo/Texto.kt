package furinar.nucleo

import java.text.Normalizer
import kotlin.math.abs

private val acentos = Regex("\\p{Mn}+")

/** Texto para busca: sem acentos e em minúsculas, para "cancao" achar "canção". */
fun normalizarBusca(texto: String): String =
    Normalizer.normalize(texto, Normalizer.Form.NFD).replace(acentos, "").lowercase()

/** Quão parecidos são dois nomes (0 a 1), sem ligar para acento e caixa. */
fun semelhanca(a: String, b: String): Float {
    val x = normalizarBusca(a).trim()
    val y = normalizarBusca(b).trim()
    if (x.isEmpty() || y.isEmpty()) return 0f
    if (x == y) return 1f
    if (x in y || y in x) return 0.85f
    val px = x.split(Regex("\\s+"))
    val py = y.split(Regex("\\s+"))
    return px.count { it in py }.toFloat() / maxOf(px.size, py.size)
}

/** Quão perto as durações estão (0 a 1), em segundos. Sem uma delas, neutro. */
fun proximidadeDuracao(a: Int, b: Int): Float = when {
    a == 0 || b == 0 -> 0.6f
    abs(a - b) <= 2 -> 1f
    abs(a - b) <= 5 -> 0.8f
    abs(a - b) <= 10 -> 0.5f
    else -> 0.1f
}

/** "3:24", ou "1:02:03" a partir de uma hora. */
fun formatarTempo(segundos: Long): String {
    val s = segundos.coerceAtLeast(0)
    val resto = (s % 60).toString().padStart(2, '0')
    val minutos = s / 60
    return if (minutos < 60) "$minutos:$resto"
    else "${minutos / 60}:${(minutos % 60).toString().padStart(2, '0')}:$resto"
}

/** A letra de um texto num índice alfabético: sem acento, e `#` para o que não é letra. */
fun inicial(texto: String?): String? =
    texto?.let(::normalizarBusca)?.firstOrNull()?.let { if (it.isLetter()) it.uppercase() else "#" }
