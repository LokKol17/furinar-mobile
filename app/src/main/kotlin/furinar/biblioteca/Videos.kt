package furinar.biblioteca

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import furinar.nucleo.nomeDeVideo
import furinar.nucleo.normalizarBusca

private val EXTENSOES = setOf("mp4", "m4v", "mov", "mkv", "webm", "avi", "3gp")
/** Uma pasta com atalhos em círculo não prende a leitura para sempre. */
private const val PASTAS_NO_MAXIMO = 5_000
/** Duração de um vídeo que ainda não foi aberto. */
const val POR_LER = -1L

/**
 * Os vídeos das pastas que o usuário escolheu, e só delas: o Furinar não pede
 * acesso aos vídeos do celular. Só com o nome do arquivo; o resto é trabalho
 * de [lerVideo]. Bloqueia.
 */
fun listarVideos(contexto: Context, pastas: Set<String>): List<Faixa> {
    val achados = LinkedHashMap<String, Faixa>()
    var visitadas = 0
    for (arvore in pastas.map(Uri::parse)) {
        val porVer = ArrayList<String>()
        runCatching { porVer += DocumentsContract.getTreeDocumentId(arvore) }
        while (porVer.isNotEmpty() && visitadas++ < PASTAS_NO_MAXIMO) {
            val filhos = DocumentsContract.buildChildDocumentsUriUsingTree(arvore, porVer.removeAt(porVer.lastIndex))
            // Pasta apagada, cartão fora do lugar ou acesso retirado: segue com as outras
            runCatching {
                contexto.contentResolver.query(
                    filhos, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED),
                    null, null, null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        val nome = c.getString(1) ?: continue
                        if (nome.startsWith('.')) continue
                        if (c.getString(2) == Document.MIME_TYPE_DIR) {
                            porVer += id
                        } else if (nome.substringAfterLast('.', "").lowercase() in EXTENSOES) {
                            // A mesma chave, seja qual for a pasta por onde se chegou a ele
                            val chave = "vid:${arvore.authority}/$id"
                            achados.getOrPut(chave) { video(chave, DocumentsContract.buildDocumentUriUsingTree(arvore, id), nome.substringBeforeLast('.'), null, POR_LER, c.getLong(3)) }
                        }
                    }
                }
            }
        }
    }
    return achados.values.toList()
}

internal fun video(chave: String, uri: Uri, nome: String, artista: String?, duracaoMs: Long, modificada: Long): Faixa {
    val (quem, titulo) = nomeDeVideo(nome, artista)
    return Faixa(
        chave = chave, uri = uri, titulo = titulo, artista = quem, album = null, albumChave = chave, numero = 0, ano = 0,
        duracaoMs = duracaoMs, adicionada = modificada / 1000, modificada = modificada, video = true,
    )
}

/** Completa com o que está dentro do arquivo. Bloqueia. */
fun lerVideo(contexto: Context, v: Faixa): Faixa = runCatching {
    val leitor = MediaMetadataRetriever()
    try {
        leitor.setDataSource(contexto, v.uri)
        fun dado(qual: Int) = leitor.extractMetadata(qual)?.trim()?.ifEmpty { null }
        val duracao = dado(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        val titulo = dado(MediaMetadataRetriever.METADATA_KEY_TITLE)
        val artista = dado(MediaMetadataRetriever.METADATA_KEY_ARTIST)
        if (titulo != null) video(v.chave, v.uri, titulo, artista ?: v.artista, duracao, v.modificada)
        else v.copy(artista = v.artista ?: artista, duracaoMs = duracao)
    } finally {
        leitor.release()
    }
}.getOrDefault(v.copy(duracaoMs = 0))

fun List<Faixa>.porTitulo(): List<Faixa> =
    map { normalizarBusca(it.titulo) to it }.sortedWith(compareBy({ it.first }, { it.second.chave })).map { it.second }
