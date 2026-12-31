package furinar.biblioteca

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Size

/**
 * A capa de uma música, com o lado maior perto de `lado` pixels, ou `null` se
 * não tem. Com `grande`, tenta primeiro a imagem do arquivo, que é maior que a
 * miniatura do Android. Bloqueia.
 */
fun lerCapa(contexto: Context, uri: Uri, lado: Int, grande: Boolean): Bitmap? =
    if (grande) embutida(contexto, uri, lado) ?: miniatura(contexto, uri, lado)
    else miniatura(contexto, uri, lado) ?: embutida(contexto, uri, lado)

private fun miniatura(contexto: Context, uri: Uri, lado: Int): Bitmap? {
    if (Build.VERSION.SDK_INT < 29) return null
    return runCatching { contexto.contentResolver.loadThumbnail(uri, Size(lado, lado), null) }.getOrNull()
}

private fun embutida(contexto: Context, uri: Uri, lado: Int): Bitmap? = runCatching {
    val leitor = MediaMetadataRetriever()
    val bytes = try {
        leitor.setDataSource(contexto, uri)
        leitor.embeddedPicture
    } finally {
        leitor.release()
    } ?: return null
    val medida = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, medida)
    val opcoes = BitmapFactory.Options().apply {
        inSampleSize = Integer.highestOneBit((maxOf(medida.outWidth, medida.outHeight) / lado).coerceAtLeast(1))
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opcoes)
}.getOrNull()
