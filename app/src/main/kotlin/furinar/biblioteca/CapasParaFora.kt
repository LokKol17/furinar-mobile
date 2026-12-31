package furinar.biblioteca

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * As capas que o Android Auto mostra nas listas. Ele só lê de um endereço aberto
 * a todos; por isso cada capa ganha um código sorteado, que só vale enquanto o
 * app está na memória e só quem recebeu a lista conhece.
 */
class CapasParaFora : ContentProvider() {
    companion object {
        private val porCodigo = ConcurrentHashMap<String, Uri>()
        private val codigos = ConcurrentHashMap<Uri, String>()

        fun endereco(contexto: Context, faixa: Faixa): Uri {
            val codigo = codigos.getOrPut(faixa.uri) { "${UUID.randomUUID()}" }
            porCodigo[codigo] = faixa.uri
            return Uri.Builder().scheme("content").authority("${contexto.packageName}.capas").appendPath(codigo).build()
        }
    }

    override fun onCreate() = true

    override fun getType(uri: Uri) = "image/jpeg"

    override fun openFile(uri: Uri, modo: String): ParcelFileDescriptor {
        val de = porCodigo[uri.lastPathSegment]?.takeIf { modo == "r" } ?: throw FileNotFoundException()
        val capa = lerCapa(context!!, de, 320, grande = false) ?: throw FileNotFoundException()
        return openPipeHelper(uri, "image/jpeg", null, capa) { saida, _, _, _, bitmap ->
            // Quem pediu pode desistir no meio
            runCatching { FileOutputStream(saida.fileDescriptor).use { bitmap!!.compress(Bitmap.CompressFormat.JPEG, 88, it) } }
        }
    }

    override fun query(uri: Uri, colunas: Array<out String>?, onde: String?, args: Array<out String>?, ordem: String?) = null
    override fun insert(uri: Uri, valores: ContentValues?) = null
    override fun delete(uri: Uri, onde: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, valores: ContentValues?, onde: String?, args: Array<out String>?) = 0
}
