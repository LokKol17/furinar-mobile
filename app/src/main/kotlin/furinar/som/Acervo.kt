package furinar.som

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import furinar.R
import furinar.biblioteca.Biblioteca
import furinar.biblioteca.CapasParaFora
import furinar.biblioteca.Faixa
import furinar.biblioteca.agruparAlbuns
import furinar.biblioteca.agruparArtistas
import furinar.nucleo.normalizarBusca
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val FAVORITAS = "favoritas"
private const val PLAYLISTS = "playlists"
private const val ALBUNS = "albuns"
private const val ARTISTAS = "artistas"
private const val PLAYLIST = "playlist:"
private const val ALBUM = "album:"
private const val ARTISTA = "artista:"
private const val BUSCA = "busca:"
/** Entre a lista e a faixa: não aparece em nome nem em caminho. */
private const val SEPARA = '\u001F'

/** A biblioteca como o Android Auto a vê: pastas com nome e capa, e faixas que sabem de que lista são. */
class Acervo(private val contexto: Context, private val biblioteca: Biblioteca) {
    companion object {
        const val RAIZ = "raiz"
    }

    val raiz = pasta(RAIZ, contexto.getString(R.string.app_nome), null, null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    /** `null` se não existe. */
    suspend fun filhos(id: String): List<MediaItem>? = withContext(Dispatchers.Default) {
        when (id) {
            RAIZ -> listOf(
                pasta(FAVORITAS, contexto.getString(R.string.favoritas), null, null, MediaMetadata.MEDIA_TYPE_PLAYLIST),
                pasta(PLAYLISTS, contexto.getString(R.string.playlists), null, null, MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                pasta(ALBUNS, contexto.getString(R.string.albuns), null, null, MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, grade = true),
                pasta(ARTISTAS, contexto.getString(R.string.artistas), null, null, MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
            )
            PLAYLISTS -> {
                val todas = biblioteca.prontas()
                biblioteca.playlistsProntas().map { p ->
                    val faixas = p.chaves.mapNotNull(todas::get)
                    pasta(PLAYLIST + p.id, p.nome, quantas(faixas.size), faixas.firstOrNull(), MediaMetadata.MEDIA_TYPE_PLAYLIST)
                }
            }
            ALBUNS -> agruparAlbuns(musicas()).map {
                pasta(ALBUM + it.chave, it.nome, it.artista ?: contexto.getString(R.string.varios_artistas), it.faixas.first(), MediaMetadata.MEDIA_TYPE_ALBUM)
            }
            ARTISTAS -> agruparArtistas(musicas()).map {
                pasta(ARTISTA + it.nome, it.nome, quantas(it.faixas.size), it.faixas.first(), MediaMetadata.MEDIA_TYPE_ARTIST)
            }
            else -> faixasDe(id)?.map { musica(id, it) }
        }
    }

    /** As faixas de uma lista, na ordem dela. */
    private suspend fun faixasDe(id: String): List<Faixa>? = when {
        id == FAVORITAS -> biblioteca.favoritasProntas()
        id.startsWith(PLAYLIST) -> biblioteca.playlistsProntas().find { it.id == id.removePrefix(PLAYLIST) }?.let { p ->
            val todas = biblioteca.prontas()
            p.chaves.mapNotNull(todas::get)
        }
        id.startsWith(ALBUM) -> agruparAlbuns(musicas()).find { it.chave == id.removePrefix(ALBUM) }?.faixas
        id.startsWith(ARTISTA) -> agruparArtistas(musicas()).find { it.nome == id.removePrefix(ARTISTA) }?.faixas
        id.startsWith(BUSCA) -> achar(id.removePrefix(BUSCA))
        else -> null
    }

    suspend fun buscar(consulta: String): List<MediaItem> =
        withContext(Dispatchers.Default) { achar(consulta).take(100).map { musica(BUSCA + consulta, it) } }

    suspend fun item(id: String): MediaItem? = withContext(Dispatchers.Default) {
        val partes = id.split(SEPARA)
        if (partes.size == 2) biblioteca.prontas()[partes[1]]?.let { musica(partes[0], it) }
        else if (id == RAIZ) raiz
        else (filhos(RAIZ).orEmpty() + filhos(PLAYLISTS).orEmpty() + filhos(ALBUNS).orEmpty() + filhos(ARTISTAS).orEmpty()).find { it.mediaId == id }
    }

    /** O que tocar quando pedem [item]: a lista e o lugar nela. `null` se nada serve. */
    suspend fun pedido(item: MediaItem): Pair<List<Faixa>, Int>? = withContext(Dispatchers.Default) {
        val busca = item.requestMetadata.searchQuery
        if (busca != null) return@withContext procurar(busca, item.requestMetadata.extras).takeIf { it.isNotEmpty() }?.let { it to 0 }
        val partes = item.mediaId.split(SEPARA)
        val lista = faixasDe(partes[0])?.takeIf { it.isNotEmpty() } ?: return@withContext null
        lista to lista.indexOfFirst { it.chave == partes.getOrNull(1) }.coerceAtLeast(0)
    }

    /** As músicas de um pedido por voz, na ordem em que devem tocar. */
    suspend fun procurar(frase: String, extras: Bundle?): List<Faixa> = withContext(Dispatchers.Default) { achar(consulta(frase, extras)) }

    /** Pedido por voz: quando o assistente separa o título do artista, a frase inteira atrapalha. */
    private fun consulta(frase: String, extras: Bundle?): String =
        listOf(MediaStore.EXTRA_MEDIA_TITLE, MediaStore.EXTRA_MEDIA_ALBUM, MediaStore.EXTRA_MEDIA_PLAYLIST, MediaStore.EXTRA_MEDIA_ARTIST)
            .mapNotNull { extras?.getString(it)?.trim()?.ifEmpty { null } }.distinct().joinToString(" ").ifEmpty { frase }

    /** Um artista, álbum ou playlist com esse nome; senão, as músicas com todas as palavras. */
    private suspend fun achar(consulta: String): List<Faixa> {
        val q = normalizarBusca(consulta).trim()
        val todas = musicas()
        if (q.isEmpty()) return biblioteca.favoritasProntas().ifEmpty { todas }.shuffled()
        fun igual(nome: String) = normalizarBusca(nome).trim() == q
        agruparArtistas(todas).find { igual(it.nome) }?.let { return it.faixas }
        agruparAlbuns(todas).find { igual(it.nome) }?.let { return it.faixas }
        biblioteca.playlistsProntas().find { igual(it.nome) }?.let { p ->
            val porChave = biblioteca.prontas()
            p.chaves.mapNotNull(porChave::get).ifEmpty { null }?.let { return it }
        }
        val palavras = q.split(' ').filter { it.isNotEmpty() }
        return todas.filter { f -> palavras.all { it in f.busca } }.sortedBy { !igual(it.titulo) }
    }

    private suspend fun musicas(): List<Faixa> {
        biblioteca.prontas()
        return biblioteca.faixas.value.orEmpty()
    }

    private fun quantas(n: Int) = contexto.resources.getQuantityString(R.plurals.n_musicas, n, n)

    private fun pasta(id: String, titulo: String, detalhe: String?, capa: Faixa?, tipo: Int, grade: Boolean = false) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(titulo).setSubtitle(detalhe).setMediaType(tipo)
                .setArtworkUri(capa?.let(::capaDe)).setIsBrowsable(true).setIsPlayable(false)
                .setExtras(
                    Bundle().apply {
                        val estilo = if (grade) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
                        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, estilo)
                    },
                )
                .build(),
        ).build()

    private fun musica(pai: String, f: Faixa) = MediaItem.Builder()
        .setMediaId("$pai$SEPARA${f.chave}")
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(f.titulo).setArtist(f.artista).setAlbumTitle(f.album)
                .setMediaType(if (f.video) MediaMetadata.MEDIA_TYPE_VIDEO else MediaMetadata.MEDIA_TYPE_MUSIC)
                .setArtworkUri(capaDe(f)).setIsBrowsable(false).setIsPlayable(true).build(),
        ).build()

    private fun capaDe(f: Faixa): Uri = CapasParaFora.endereco(contexto, f)
}
