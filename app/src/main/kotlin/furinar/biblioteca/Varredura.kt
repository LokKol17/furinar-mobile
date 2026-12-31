package furinar.biblioteca

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media

private const val DURACAO_MINIMA_MS = 30_000

/** Pastas de áudios que não são música, mesmo quando o Android diz que são. */
private val foraDaMusica = listOf("/WhatsApp/", "/com.whatsapp/", "/Ringtones/", "/Notifications/", "/Alarms/", "/Recordings/")

/** As músicas do índice do Android, por título. Bloqueia. */
fun lerMusicas(contexto: Context, excluidas: Set<String>): List<Faixa> {
    @Suppress("DEPRECATION") // DATA continua legível, e é a única chave que sobrevive a um índice refeito
    val colunas = arrayOf(
        Media._ID, Media.DATA, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.ALBUM_ID,
        Media.TRACK, Media.YEAR, Media.DURATION, Media.DATE_ADDED, Media.DATE_MODIFIED,
    )
    val lista = ArrayList<Faixa>()
    contexto.contentResolver.query(
        Media.EXTERNAL_CONTENT_URI, colunas,
        "${Media.IS_MUSIC} != 0 AND ${Media.DURATION} >= $DURACAO_MINIMA_MS", null, null,
    )?.use { c ->
        fun texto(i: Int) = c.getString(i)?.trim()?.takeIf { it.isNotEmpty() && it != MediaStore.UNKNOWN_STRING }
        while (c.moveToNext()) {
            val caminho = c.getString(1) ?: continue
            if (foraDaMusica.any { caminho.contains(it, ignoreCase = true) }) continue
            if (excluidas.any { caminho.startsWith("$it/") }) continue
            val pasta = caminho.substringBeforeLast('/').substringAfterLast('/')
            lista += Faixa(
                chave = caminho,
                uri = ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, c.getLong(0)),
                titulo = texto(2) ?: caminho.substringAfterLast('/').substringBeforeLast('.'),
                artista = texto(3),
                // Sem etiqueta, o Android usa o nome da pasta como álbum
                album = texto(4)?.takeUnless { it == pasta && texto(3) == null },
                albumChave = "cel:${c.getLong(5)}",
                numero = c.getInt(6),
                ano = c.getInt(7),
                duracaoMs = c.getLong(8),
                adicionada = c.getLong(9),
                modificada = c.getLong(10),
            )
        }
    }
    return lista.sortedWith(compareBy({ furinar.nucleo.normalizarBusca(it.titulo) }, { it.chave }))
}

/** O ano que está no arquivo, ou 0. Bloqueia. */
fun lerAno(contexto: Context, faixa: Faixa): Int = runCatching {
    val leitor = MediaMetadataRetriever()
    try {
        leitor.setDataSource(contexto, faixa.uri)
        val texto = leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
            ?: leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
        texto?.take(4)?.toIntOrNull()?.takeIf { it in 1000..9999 && it != 1904 } ?: 0
    } finally {
        leitor.release()
    }
}.getOrDefault(0)

fun agruparAlbuns(faixas: List<Faixa>): List<Album> =
    faixas.filter { it.album != null }.groupBy { it.albumChave }.map { (chave, grupo) ->
        val artistas = grupo.mapNotNull { it.artista }.distinct()
        Album(
            chave = chave,
            nome = grupo[0].album!!,
            // Vários artistas: a tela mostra isso no idioma dela
            artista = artistas.singleOrNull(),
            ano = grupo.maxOf { it.ano },
            faixas = grupo.sortedWith(compareBy({ it.numero }, { it.chave })),
        )
    }.sortedBy { it.busca }

fun agruparArtistas(faixas: List<Faixa>): List<Artista> =
    faixas.filter { it.artista != null }.groupBy { it.artista!! }.map { (nome, grupo) ->
        Artista(
            nome = nome,
            faixas = grupo.sortedWith(compareBy({ -it.ano }, { it.album.orEmpty() }, { it.numero })),
        )
    }.sortedBy { it.busca }
