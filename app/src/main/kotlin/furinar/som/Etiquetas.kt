package furinar.som

import androidx.compose.runtime.Immutable
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks
import androidx.media3.extractor.metadata.id3.BinaryFrame
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import furinar.nucleo.ganhoDasTags
import furinar.nucleo.letraDoSylt
import furinar.nucleo.letraDoUslt

/** O que só está dentro do arquivo: o índice do Android não traz nem ganho nem letra. */
@Immutable
data class Etiquetas(val ganho: Float?, val letra: String?)

/** Lê do que o player já abriu, sem abrir o arquivo de novo. `null` antes de carregar. */
fun etiquetasDe(faixas: Tracks): Etiquetas? {
    val audio = faixas.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO } ?: return null
    val formato = audio.getTrackFormat(0)
    val tags = HashMap<String, String>()
    var comTempos: String? = null
    val dados = formato.metadata
    for (i in 0 until (dados?.length() ?: 0)) {
        when (val e = dados!![i]) {
            is VorbisComment -> tags.putIfAbsent(e.key.uppercase(), e.value)
            // TXXX traz o nome na descrição; no MP4, a letra chega como "USLT"
            is TextInformationFrame -> e.values.firstOrNull()?.let {
                tags.putIfAbsent((if (e.id == "TXXX") e.description.orEmpty() else e.id).uppercase(), it)
            }
            is InternalFrame -> tags.putIfAbsent(e.description.uppercase(), e.text)
            is BinaryFrame -> when (e.id) {
                "USLT" -> letraDoUslt(e.data)?.let { tags.putIfAbsent("USLT", it) }
                "SYLT" -> comTempos = comTempos ?: letraDoSylt(e.data)
            }
        }
    }
    val letra = comTempos ?: listOf("SYNCEDLYRICS", "LYRICS", "USLT", "UNSYNCEDLYRICS", "UNSYNCED LYRICS")
        .firstNotNullOfOrNull { chave -> tags[chave]?.takeIf { it.isNotBlank() } }
    return Etiquetas(ganhoDasTags(tags, formato.sampleMimeType == MimeTypes.AUDIO_OPUS), letra)
}
