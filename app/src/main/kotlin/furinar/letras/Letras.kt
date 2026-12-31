package furinar.letras

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import furinar.BuildConfig
import furinar.Preferencias
import furinar.biblioteca.Banco
import furinar.biblioteca.Faixa
import furinar.nucleo.Letra
import furinar.nucleo.Registro
import furinar.nucleo.letraDoTexto
import furinar.nucleo.melhorRegistro
import furinar.servidor.Servidor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.concurrent.TimeUnit

sealed interface Resposta {
    data class Achou(val letra: Letra) : Resposta
    data object NaoTem : Resposta
    data object SemRede : Resposta
}

private const val LRCLIB = "https://lrclib.net/api"
// Identifica o Furinar no LRCLIB; é público, como no desktop
private const val LRCLIB_APP_ID = "OMAoepojsRInoduknAs23Vl9IK2s9kW46Zr2v3RpmCg"
private const val TAMANHO_MAXIMO = 1 shl 20
private val validadeDoNaoTem = TimeUnit.DAYS.toMillis(7)

/** Procura a letra: `.lrc` ao lado, dentro do arquivo, guardada, servidor, LRCLIB. */
class Letras(
    private val contexto: Context,
    private val banco: Banco,
    private val preferencias: Preferencias,
    private val servidor: Servidor,
) {

    suspend fun buscar(faixa: Faixa, embutida: String?): Resposta {
        val local = withContext(Dispatchers.IO) { arquivoAoLado(faixa) }?.let(::letraDoTexto)
            ?: embutida?.let(::letraDoTexto)
        if (local != null) return Resposta.Achou(local)

        val guardada = withContext(Dispatchers.IO) { banco.letra(faixa.chave) }
        guardada?.first?.let(::letraDoTexto)?.let { return Resposta.Achou(it) }
        if (faixa.remota != null) {
            val dele = try {
                runInterruptible(Dispatchers.IO) { servidor.cliente()?.letra(faixa.remota.id) }
            } catch (_: IOException) {
                null // o LRCLIB ainda pode ter
            }
            val letra = dele?.let(::letraDoTexto)
            if (letra != null) {
                withContext(Dispatchers.IO) { banco.guardarLetra(faixa.chave, dele) }
                return Resposta.Achou(letra)
            }
        }
        if (!preferencias.letrasDaInternet.valor) return Resposta.NaoTem
        // Só pelo título viria a letra de outra música
        if (faixa.artista == null && faixa.duracaoMs <= 0) return Resposta.NaoTem
        if (guardada != null && System.currentTimeMillis() - guardada.second < validadeDoNaoTem) return Resposta.NaoTem

        val texto = try {
            runInterruptible(Dispatchers.IO) { noLrclib(faixa) }
        } catch (_: IOException) {
            return Resposta.SemRede
        }
        withContext(Dispatchers.IO) { banco.guardarLetra(faixa.chave, texto) }
        return texto?.let(::letraDoTexto)?.let { Resposta.Achou(it) } ?: Resposta.NaoTem
    }

    /**
     * O `.lrc` com o mesmo nome da música. A permissão de música não alcança
     * esse arquivo; a pasta que o usuário escolheu, sim. O endereço dele nela
     * sai do caminho, sem precisar listar a pasta.
     */
    private fun arquivoAoLado(faixa: Faixa): String? {
        // Um vídeo já vem de uma pasta escolhida
        if (faixa.video) return runCatching {
            lerTexto(DocumentsContract.buildDocumentUriUsingTree(faixa.uri, "${DocumentsContract.getDocumentId(faixa.uri).substringBeforeLast('.')}.lrc"))
        }.getOrNull()
        val pasta = preferencias.pastaDeLetras.valor.ifEmpty { return null }
        if (!faixa.noCelular) return null
        return runCatching {
            val partes = faixa.chave.removePrefix("/storage/").split('/', limit = if ("/emulated/" in faixa.chave) 3 else 2)
            val volume = if (partes[0] == "emulated") "primary" else partes[0]
            val documento = "$volume:${partes.last().substringBeforeLast('.')}.lrc"
            lerTexto(DocumentsContract.buildDocumentUriUsingTree(Uri.parse(pasta), documento))
        }.getOrNull()
    }

    private fun lerTexto(uri: Uri): String? =
        contexto.contentResolver.openInputStream(uri)?.use { decodificar(it.readNBytesAte(TAMANHO_MAXIMO)) }

    private fun noLrclib(f: Faixa): String? {
        val segundos = Math.round(f.duracaoMs / 1000.0).toInt()
        if (f.artista != null && f.album != null) {
            val exata = pedir("get", "track_name" to f.titulo, "artist_name" to f.artista, "album_name" to f.album, "duration" to "$segundos")
            exata?.let { registro(JSONObject(it)) }?.let { r -> (r.lrc ?: r.texto)?.let { return it } }
        }
        val achadas = pedir("search", *listOfNotNull("track_name" to f.titulo, f.artista?.let { "artist_name" to it }).toTypedArray())
            ?: return null
        val lista = JSONArray(achadas).let { a -> List(a.length()) { registro(a.getJSONObject(it)) } }
            .filter { it.lrc != null || it.texto != null }
        return melhorRegistro(f.titulo, f.artista, segundos, lista)?.let { it.lrc ?: it.texto }
    }

    private fun registro(o: JSONObject): Registro {
        fun texto(chave: String) = if (o.isNull(chave)) null else o.optString(chave).ifBlank { null }
        return Registro(
            titulo = texto("trackName").orEmpty(),
            artista = texto("artistName").orEmpty(),
            duracao = o.optDouble("duration", 0.0).takeIf { it.isFinite() } ?: 0.0,
            instrumental = o.optBoolean("instrumental"),
            texto = texto("plainLyrics"),
            lrc = texto("syncedLyrics"),
        )
    }

    /** `null` para "não encontrado"; qualquer outra falha é [IOException], para não ser guardada como resposta. */
    private fun pedir(caminho: String, vararg campos: Pair<String, String>): String? {
        val busca = campos.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        val c = URL("$LRCLIB/$caminho?$busca").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 12_000
            c.setRequestProperty("User-Agent", "Furinar-Android/${BuildConfig.VERSION_NAME}")
            c.setRequestProperty("Lrclib-App-Id", LRCLIB_APP_ID)
            return when (val codigo = c.responseCode) {
                200 -> String(c.inputStream.use { it.readNBytesAte(4 * TAMANHO_MAXIMO) })
                404 -> null
                else -> throw IOException("LRCLIB: $codigo")
            }
        } finally {
            c.disconnect()
        }
    }
}

private fun java.io.InputStream.readNBytesAte(limite: Int): ByteArray {
    val saida = java.io.ByteArrayOutputStream()
    val pedaco = ByteArray(16 * 1024)
    while (saida.size() < limite) {
        val n = read(pedaco)
        if (n < 0) break
        saida.write(pedaco, 0, n)
    }
    return saida.toByteArray()
}

/** UTF-8, e na falta dele a codificação antiga do Windows, comum em `.lrc` velhos. */
private fun decodificar(bytes: ByteArray): String = try {
    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
} catch (_: CharacterCodingException) {
    String(bytes, charset("windows-1252"))
}
