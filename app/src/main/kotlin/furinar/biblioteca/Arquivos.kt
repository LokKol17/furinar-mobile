package furinar.biblioteca

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

private const val MAIOR_PLAYLIST = 4 * 1024 * 1024
private const val MAIOR_COPIA = 64 * 1024 * 1024

/** O nome (sem a extensão) e o texto de um arquivo que o usuário escolheu, ou `null`. Bloqueia. */
fun lerArquivoDePlaylist(contexto: Context, arquivo: Uri): Pair<String?, String>? = runCatching {
    val nome = contexto.contentResolver.query(arquivo, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
    val bytes = lerAte(contexto, arquivo, MAIOR_PLAYLIST) ?: return null
    val texto = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        String(bytes, Charsets.ISO_8859_1) // .m3u antigo
    }
    nome?.substringBeforeLast('.')?.trim()?.ifEmpty { null } to texto
}.getOrNull()

/** O texto de uma cópia de segurança, ou `null`. Bloqueia. */
fun lerArquivoDeCopia(contexto: Context, arquivo: Uri): String? =
    runCatching { lerAte(contexto, arquivo, MAIOR_COPIA)?.toString(Charsets.UTF_8) }.getOrNull()

/** Bloqueia. Um arquivo que já existia é trocado inteiro. */
fun escreverArquivo(contexto: Context, arquivo: Uri, texto: String): Boolean =
    runCatching { contexto.contentResolver.openOutputStream(arquivo, "wt")!!.use { it.write(texto.toByteArray()) } }.isSuccess

/** `null` se passa de [limite] bytes: é outra coisa. */
private fun lerAte(contexto: Context, arquivo: Uri, limite: Int): ByteArray? = contexto.contentResolver.openInputStream(arquivo)!!.use { entrada ->
    val saida = ByteArrayOutputStream()
    val b = ByteArray(64 * 1024)
    var n = entrada.read(b)
    while (n >= 0) {
        saida.write(b, 0, n)
        if (saida.size() > limite) return null
        n = entrada.read(b)
    }
    saida.toByteArray()
}
