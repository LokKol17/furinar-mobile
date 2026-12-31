package furinar.biblioteca

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

private const val MAIOR_PLAYLIST = 4 * 1024 * 1024

/** O nome (sem a extensão) e o texto de um arquivo que o usuário escolheu, ou `null`. Bloqueia. */
fun lerArquivoDePlaylist(contexto: Context, arquivo: Uri): Pair<String?, String>? = runCatching {
    val nome = contexto.contentResolver.query(arquivo, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
    val bytes = contexto.contentResolver.openInputStream(arquivo)!!.use { entrada ->
        val b = ByteArray(MAIOR_PLAYLIST + 1)
        var n = 0
        while (n < b.size) n += entrada.read(b, n, b.size - n).takeIf { it > 0 } ?: break
        // Grande demais para ser uma playlist: é outra coisa
        if (n > MAIOR_PLAYLIST) return null
        b.copyOf(n)
    }
    val texto = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        String(bytes, Charsets.ISO_8859_1) // .m3u antigo
    }
    nome?.substringBeforeLast('.')?.trim()?.ifEmpty { null } to texto
}.getOrNull()
