package furinar.biblioteca

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.media3.common.C
import androidx.media3.common.util.Util
import java.io.File

/**
 * A faixa de um arquivo que outro app mandou abrir: a da biblioteca, se for uma
 * delas, para favorita e contagem valerem; senão, uma só para tocar agora.
 * `null` se não for um arquivo de som. Bloqueia.
 */
fun faixaDoArquivo(contexto: Context, uri: Uri, tipo: String?, musicas: List<Faixa>): Faixa? {
    // Endereços da internet não entram por aqui
    if (uri.scheme != "content" && uri.scheme != "file") return null
    val (nome, tamanho) = nomeETamanho(contexto, uri)
    // Listas chegam como "áudio", e o player procuraria nelas endereços da internet
    val lista = tipo?.contains("mpegurl", ignoreCase = true) == true || tipo?.contains("scpls", ignoreCase = true) == true
    if (lista || Util.inferContentType(uri) != C.CONTENT_TYPE_OTHER || nome.substringAfterLast('.', "").lowercase() in setOf("m3u", "m3u8", "pls")) return null
    return daBiblioteca(contexto, uri, nome, tamanho, musicas) ?: soParaTocar(contexto, uri, nome, tamanho)
}

private fun nomeETamanho(contexto: Context, uri: Uri): Pair<String, Long> {
    if (uri.scheme == "file") return File(uri.path.orEmpty()).let { it.name to it.length() }
    return runCatching {
        contexto.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0).orEmpty() to it.getLong(1) else null
        }
    }.getOrNull() ?: (uri.lastPathSegment.orEmpty().substringAfterLast('/') to 0L)
}

private fun daBiblioteca(contexto: Context, uri: Uri, nome: String, tamanho: Long, musicas: List<Faixa>): Faixa? {
    if (uri.scheme == "file") {
        val caminho = uri.path.orEmpty()
        val inteiro = runCatching { File(caminho).canonicalPath }.getOrDefault(caminho)
        return musicas.find { it.chave == caminho || it.chave == inteiro }
    }
    val noIndice = runCatching {
        if (uri.authority == MediaStore.AUTHORITY) uri
        else if (Build.VERSION.SDK_INT >= 29 && DocumentsContract.isDocumentUri(contexto, uri)) MediaStore.getMediaUri(contexto, uri)
        else null
    }.getOrNull()
    val id = noIndice?.let { runCatching { ContentUris.parseId(it) }.getOrNull() }
    if (id != null) musicas.find { it.uri.authority == MediaStore.AUTHORITY && ContentUris.parseId(it.uri) == id }?.let { return it }
    // Cada gerenciador de arquivos tem o seu jeito de dar o endereço; o nome e o tamanho não mudam
    if (nome.isEmpty() || tamanho <= 0) return null
    return musicas.find { it.noCelular && it.chave.endsWith("/$nome") && File(it.chave).length() == tamanho }
}

private fun soParaTocar(contexto: Context, uri: Uri, nome: String, tamanho: Long): Faixa {
    val chave = "$DE_FORA$uri"
    val semEtiquetas = Faixa(
        chave = chave, uri = uri, titulo = nome.substringBeforeLast('.').ifEmpty { "?" }, artista = null, album = null,
        albumChave = chave, numero = 0, ano = 0, duracaoMs = 0, adicionada = 0, modificada = tamanho,
    )
    return runCatching {
        val leitor = MediaMetadataRetriever()
        try {
            leitor.setDataSource(contexto, uri)
            fun dado(qual: Int) = leitor.extractMetadata(qual)?.trim()?.ifEmpty { null }
            semEtiquetas.copy(
                titulo = dado(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: semEtiquetas.titulo,
                artista = dado(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = dado(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                duracaoMs = dado(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0,
            )
        } finally {
            leitor.release()
        }
    }.getOrDefault(semEtiquetas)
}
