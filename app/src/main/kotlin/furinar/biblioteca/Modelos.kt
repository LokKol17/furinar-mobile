package furinar.biblioteca

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import furinar.nucleo.normalizarBusca

/**
 * Uma música do celular. O `id` é do Android e muda se o índice dele for
 * refeito; o que o Furinar guarda (favorita, contagem, playlist) usa o caminho.
 */
@Immutable
data class Faixa(
    val id: Long,
    val caminho: String,
    val titulo: String,
    val artista: String?,
    val album: String?,
    val albumId: Long,
    /** Disco × 1000 + número. */
    val numero: Int,
    val ano: Int,
    val duracaoMs: Long,
    /** Em segundos, como o Android guarda. */
    val adicionada: Long,
    val modificada: Long,
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val pasta: String get() = caminho.substringBeforeLast('/', "")
    val busca: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        normalizarBusca("$titulo ${artista.orEmpty()} ${album.orEmpty()}")
    }
}

@Immutable
data class Album(val id: Long, val nome: String, val artista: String?, val ano: Int, val faixas: List<Faixa>) {
    val busca: String by lazy(LazyThreadSafetyMode.PUBLICATION) { normalizarBusca("$nome ${artista.orEmpty()}") }
}

@Immutable
data class Artista(val nome: String, val faixas: List<Faixa>, val albuns: Int) {
    val busca: String by lazy(LazyThreadSafetyMode.PUBLICATION) { normalizarBusca(nome) }
}

@Immutable
data class Playlist(val id: Long, val nome: String, val caminhos: List<String>)

/** Quantas vezes tocou e quando foi a última (em milissegundos). */
@Immutable
data class Escuta(val vezes: Int, val ultima: Long)
