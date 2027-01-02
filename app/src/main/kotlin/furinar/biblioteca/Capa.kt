package furinar.biblioteca

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import furinar.app
import furinar.nucleo.md5
import furinar.servidor.ESQUEMA
import java.io.File

/** Há servidor lento para redimensionar: dois tamanhos bastam, e ficam guardados. */
private const val CAPA_PEQUENA = 320
private const val CAPA_GRANDE = 1200
private const val LIMITE_DAS_CAPAS = 150L * 1024 * 1024

/**
 * A capa de uma música, com o lado maior perto de `lado` pixels, ou `null` se
 * não tem. Com `grande`, tenta primeiro a imagem do arquivo, que é maior que a
 * miniatura do Android. Bloqueia.
 */
fun lerCapa(contexto: Context, uri: Uri, lado: Int, grande: Boolean): Bitmap? = when {
    uri.scheme == ESQUEMA -> doServidor(contexto, uri, lado, grande)
    // Um vídeo: a imagem que ele traz ou, na falta dela, um quadro dele
    uri.authority != MediaStore.AUTHORITY -> embutida(lado) { setDataSource(contexto, uri) } ?: quadro(contexto, uri, lado)
    grande -> embutida(lado) { setDataSource(contexto, uri) } ?: miniatura(contexto, uri, lado)
    else -> miniatura(contexto, uri, lado) ?: embutida(lado) { setDataSource(contexto, uri) }
}

/** Uma imagem que mora na placa de vídeo não pode ser desenhada em outra. */
internal fun Bitmap.semHardware(): Bitmap = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this

private fun miniatura(contexto: Context, uri: Uri, lado: Int): Bitmap? {
    if (Build.VERSION.SDK_INT < 29) return null
    return runCatching { contexto.contentResolver.loadThumbnail(uri, Size(lado, lado), null) }.getOrNull()
}

private fun <T> lendoDe(abrir: MediaMetadataRetriever.() -> Unit, bloco: MediaMetadataRetriever.() -> T?): T? = runCatching {
    val leitor = MediaMetadataRetriever()
    try {
        leitor.abrir()
        leitor.bloco()
    } finally {
        leitor.release()
    }
}.getOrNull()

private fun embutida(lado: Int, abrir: MediaMetadataRetriever.() -> Unit): Bitmap? =
    lendoDe(abrir) { embeddedPicture }?.let { bytes -> runCatching { abrirImagem(bytes, lado) }.getOrNull() }

/** Longe do começo, que costuma ser uma tela preta. */
private fun quadro(contexto: Context, uri: Uri, lado: Int): Bitmap? = lendoDe({ setDataSource(contexto, uri) }) {
    val us = (extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) * 1000 / 5
    if (Build.VERSION.SDK_INT >= 27) getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, lado, lado)
    else getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
}

private fun abrirImagem(bytes: ByteArray, lado: Int): Bitmap? {
    val medida = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, medida)
    val opcoes = BitmapFactory.Options().apply {
        inSampleSize = Integer.highestOneBit((maxOf(medida.outWidth, medida.outHeight) / lado).coerceAtLeast(1))
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opcoes)
}

private fun pastaDasCapas(contexto: Context) = File(contexto.cacheDir, "capas")

private fun doServidor(contexto: Context, uri: Uri, lado: Int, grande: Boolean): Bitmap? = runCatching {
    val id = uri.getQueryParameter("capa") ?: return null
    val pasta = pastaDasCapas(contexto).apply { mkdirs() }
    fun arquivo(tamanho: Int) = File(pasta, "${md5(id)}-$tamanho")
    val tamanho = if (grande) CAPA_GRANDE else CAPA_PEQUENA
    val guardada = arquivo(tamanho)
    if (!guardada.exists()) {
        val chegou = runCatching {
            if (!contexto.app.rede.ligada.value) return@runCatching null
            contexto.app.servidor.cliente()?.capa(id, tamanho)
        }.getOrNull()
        // Sem rede: a que está dentro da música guardada, ou a pequena no lugar da grande
        if (chegou == null) {
            val musica = uri.lastPathSegment?.let(contexto.app.armazem::completo)
            return musica?.let { embutida(lado) { setDataSource(it.path) } }
                ?: arquivo(if (grande) CAPA_PEQUENA else CAPA_GRANDE).takeIf { it.exists() }?.let { abrirImagem(it.readBytes(), lado) }
        }
        // Pronta de uma vez: outra leitura ao mesmo tempo nunca vê metade
        val parte = File.createTempFile("capa", null, pasta)
        parte.writeBytes(chegou)
        parte.renameTo(guardada)
    }
    abrirImagem(guardada.readBytes(), lado)
}.getOrNull()

/** Tira as capas do servidor mais antigas acima do limite. Bloqueia. */
fun limparCapas(contexto: Context, tudo: Boolean = false) {
    val arquivos = pastaDasCapas(contexto).listFiles().orEmpty().sortedByDescending { it.lastModified() }
    var soma = 0L
    arquivos.forEach { f ->
        soma += f.length()
        if (tudo || soma > LIMITE_DAS_CAPAS) f.delete()
    }
}
