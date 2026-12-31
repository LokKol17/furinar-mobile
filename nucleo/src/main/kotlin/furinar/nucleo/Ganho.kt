package furinar.nucleo

import kotlin.math.pow

/** O R128 mira -23 LUFS e o ReplayGain 2.0, -18: somada, um Opus toca no volume de um MP3. */
private const val R128_PARA_REPLAYGAIN_DB = 5f

/** "-7.31 dB", "+1.2 dB" ou "0.988" em número. */
internal fun parseDecibeis(texto: String): Float? =
    texto.trim().let { if (it.endsWith("db", ignoreCase = true)) it.dropLast(2) else it }
        .trim().removePrefix("+")
        .takeIf { t -> t.isNotEmpty() && t.all { it.isDigit() || it in ".-eE+" } }
        ?.toFloatOrNull()?.takeIf { it.isFinite() }

/** `R128_*_GAIN` do Opus (RFC 7845): inteiro Q7.8 em dB, já na referência do ReplayGain. */
internal fun parseR128(texto: String): Float? =
    texto.toShortOrNull()?.let { it / 256f + R128_PARA_REPLAYGAIN_DB }

/** Ganho em dB para fator linear, sem passar do que o pico permite. */
internal fun fatorReplayGain(ganhoDb: Float?, pico: Float?): Float? {
    val fator = 10f.pow((ganhoDb ?: return null) / 20f)
    return if (pico != null && pico > 0f) minOf(fator, 1f / pico) else fator
}

/** Fator linear a partir das etiquetas (chaves em maiúsculas); `null` sem nenhuma. */
fun ganhoDasTags(tags: Map<String, String>, opus: Boolean): Float? {
    fun db(chave: String) = tags[chave]?.let(::parseDecibeis)
    // O Opus tem etiquetas próprias, que a RFC prefere ao ReplayGain
    val doOpus = if (!opus) null
    else tags["R128_TRACK_GAIN"]?.let(::parseR128) ?: tags["R128_ALBUM_GAIN"]?.let(::parseR128)
    return fatorReplayGain(
        doOpus ?: db("REPLAYGAIN_TRACK_GAIN") ?: db("REPLAYGAIN_ALBUM_GAIN"),
        db("REPLAYGAIN_TRACK_PEAK") ?: db("REPLAYGAIN_ALBUM_PEAK"),
    )
}
