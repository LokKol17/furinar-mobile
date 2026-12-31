package furinar.biblioteca

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.Audio.AudioColumns
import android.provider.MediaStore.Audio.Genres
import android.provider.MediaStore.Audio.Media
import furinar.nucleo.chaveDoGenero
import furinar.nucleo.decada
import furinar.nucleo.lerGeneros

private const val DURACAO_MINIMA_MS = 30_000

/** Pastas de áudios que não são música, mesmo quando o Android diz que são. */
private val foraDaMusica = listOf("/WhatsApp/", "/com.whatsapp/", "/Ringtones/", "/Notifications/", "/Alarms/", "/Recordings/")

/** As músicas do índice do Android, por título. Bloqueia. */
fun lerMusicas(contexto: Context, excluidas: Set<String>): List<Faixa> {
    // A coluna do gênero só existe desde o Android 11
    val comGenero = Build.VERSION.SDK_INT >= 30
    val generos = if (comGenero) emptyMap() else runCatching { generosAntigos(contexto) }.getOrDefault(emptyMap())
    @Suppress("DEPRECATION") // DATA continua legível, e é a única chave que sobrevive a um índice refeito
    val colunas = arrayOf(
        Media._ID, Media.DATA, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.ALBUM_ID,
        Media.TRACK, Media.YEAR, Media.DURATION, Media.DATE_ADDED, Media.DATE_MODIFIED,
    ) + if (comGenero) arrayOf(AudioColumns.GENRE) else emptyArray()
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
                generos = lerGeneros(if (comGenero) texto(11) else generos[c.getLong(0)]),
            )
        }
    }
    return lista.sortedWith(compareBy({ furinar.nucleo.normalizarBusca(it.titulo) }, { it.chave }))
}

/** O gênero de cada música, pelo id: até o Android 10, eles ficam numa tabela à parte. */
private fun generosAntigos(contexto: Context): Map<Long, String> {
    val de = HashMap<Long, String>()
    contexto.contentResolver.query(Genres.EXTERNAL_CONTENT_URI, arrayOf(Genres._ID, Genres.NAME), null, null, null)?.use { g ->
        while (g.moveToNext()) {
            val nome = g.getString(1) ?: continue
            contexto.contentResolver.query(Genres.Members.getContentUri("external", g.getLong(0)), arrayOf(Genres.Members.AUDIO_ID), null, null, null)
                ?.use { while (it.moveToNext()) de[it.getLong(0)] = nome }
        }
    }
    return de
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

/** Do que tem mais músicas para o que tem menos. */
fun agruparGeneros(faixas: List<Faixa>): List<Genero> {
    val grupos = HashMap<String, Pair<HashMap<String, Int>, MutableList<Faixa>>>()
    faixas.forEach { f ->
        f.generos.forEach { g ->
            val (nomes, lista) = grupos.getOrPut(chaveDoGenero(g)) { HashMap<String, Int>() to ArrayList() }
            nomes.merge(g, 1, Int::plus)
            lista += f
        }
    }
    return grupos.map { (chave, g) -> Genero(chave, g.first.entries.maxWith(compareBy<Map.Entry<String, Int>> { it.value }.thenByDescending { it.key }).key, porArtista(g.second)) }
        .sortedWith(compareBy({ -it.faixas.size }, { it.chave }))
}

/** As músicas de cada década, da mais nova para a mais antiga. */
fun agruparDecadas(faixas: List<Faixa>): Map<Int, List<Faixa>> =
    faixas.filter { decada(it.ano) != null }.groupBy { decada(it.ano)!! }.toSortedMap(reverseOrder()).mapValues { porArtista(it.value) }

private fun porArtista(faixas: List<Faixa>) =
    faixas.sortedWith(compareBy({ it.artista == null }, { it.artista.orEmpty().lowercase() }, { it.ano }, { it.albumChave }, { it.numero }))
