package furinar.nucleo

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.TreeMap

private const val TEMPO_MS = 15_000
private const val MAIOR_RESPOSTA = 256 * 1024

/** Uma música ouvida, ou que começou a tocar. */
data class Ouvida(
    val artista: String,
    val titulo: String,
    val album: String?,
    /** 0 = não se sabe. */
    val duracaoS: Int,
    /** Quando começou, em segundos desde 1970. */
    val quandoS: Long,
) {
    /** Curta demais não conta: regra do Last.fm, que vale para os dois. */
    val conta get() = duracaoS == 0 || duracaoS > 30
}

/** Conta no ListenBrainz: um token que o usuário copia do perfil dele. */
class ListenBrainz(
    private val token: String,
    private val agente: String,
    private val versao: String,
    private val base: String = "https://api.listenbrainz.org",
) {
    /** O nome do usuário, ou [ErroServidor] de LOGIN. */
    fun validar(): String {
        val r = pedir("$base/1/validate-token", autorizacao, null, null)
        return r.optString("user_name").takeIf { r.optBoolean("valid") && it.isNotEmpty() } ?: throw ErroServidor(ErroServidor.Tipo.LOGIN)
    }

    fun tocando(o: Ouvida) = enviar("playing_now", o)
    fun ouvida(o: Ouvida) = enviar("single", o)

    private val autorizacao get() = mapOf("Authorization" to "Token $token", "User-Agent" to agente)

    private fun enviar(tipo: String, o: Ouvida) {
        val sobre = JSONObject().put("submission_client", "Furinar Android").put("submission_client_version", versao)
        if (o.duracaoS > 0) sobre.put("duration_ms", o.duracaoS * 1000L)
        val faixa = JSONObject().put("artist_name", o.artista).put("track_name", o.titulo).put("additional_info", sobre)
        if (o.album != null) faixa.put("release_name", o.album)
        val item = JSONObject().put("track_metadata", faixa)
        // "playing_now" não leva horário
        if (tipo == "single") item.put("listened_at", o.quandoS)
        val corpo = JSONObject().put("listen_type", tipo).put("payload", JSONArray().put(item))
        pedir("$base/1/submit-listens", autorizacao, "application/json", corpo.toString())
    }
}

/**
 * Conta no Last.fm, com a chave de API do próprio usuário. A senha nunca passa
 * por aqui: ele autoriza na página do Last.fm, e fica só a sessão.
 */
class LastFm(
    private val chave: String,
    private val segredo: String,
    private val agente: String,
    private val base: String = "https://ws.audioscrobbler.com/2.0/",
) {
    /** Primeiro passo: um token para o usuário autorizar em [paginaDe]. */
    fun token(): String = chamar("auth.getToken").texto("token") ?: throw ErroServidor(ErroServidor.Tipo.NAO_SUBSONIC)

    fun paginaDe(token: String) = "https://www.last.fm/api/auth/?api_key=${URLEncoder.encode(chave, "UTF-8")}&token=${URLEncoder.encode(token, "UTF-8")}"

    /** Segundo passo, já autorizado: a sessão, que não vence, e o nome do usuário. */
    fun sessao(token: String): Pair<String, String> {
        val s = chamar("auth.getSession", "token" to token).optJSONObject("session")
        return (s?.texto("key") ?: throw ErroServidor(ErroServidor.Tipo.NAO_SUBSONIC)) to s.texto("name").orEmpty()
    }

    fun tocando(sessao: String, o: Ouvida) = enviar("track.updateNowPlaying", sessao, o)
    fun ouvida(sessao: String, o: Ouvida) = enviar("track.scrobble", sessao, o, "timestamp" to "${o.quandoS}")

    private fun enviar(metodo: String, sessao: String, o: Ouvida, vararg mais: Pair<String, String>) {
        val campos = arrayListOf("sk" to sessao, "artist" to o.artista, "track" to o.titulo, *mais)
        if (o.album != null) campos += "album" to o.album
        if (o.duracaoS > 0) campos += "duration" to "${o.duracaoS}"
        chamar(metodo, *campos.toTypedArray())
    }

    private fun chamar(metodo: String, vararg campos: Pair<String, String>): JSONObject {
        val p = TreeMap(campos.toMap() + mapOf("method" to metodo, "api_key" to chave))
        val assinados = p + mapOf("api_sig" to assinar(p, segredo), "format" to "json")
        val corpo = assinados.entries.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        return pedir(base, mapOf("User-Agent" to agente), "application/x-www-form-urlencoded", corpo)
    }

    companion object {
        /** Nome e valor colados, em ordem alfabética, mais o segredo, em MD5. */
        fun assinar(campos: Map<String, String>, segredo: String): String =
            md5(TreeMap(campos).entries.joinToString("") { it.key + it.value } + segredo)
    }
}

private fun JSONObject.texto(nome: String): String? = if (isNull(nome)) null else optString(nome).ifEmpty { null }

private fun pedir(url: String, cabecalhos: Map<String, String>, tipo: String?, corpo: String?): JSONObject {
    val c = URI(url).toURL().openConnection() as HttpURLConnection
    try {
        // Um redirecionamento levaria o token junto
        c.instanceFollowRedirects = false
        c.connectTimeout = TEMPO_MS
        c.readTimeout = TEMPO_MS
        c.useCaches = false
        cabecalhos.forEach(c::setRequestProperty)
        if (corpo != null) {
            val bytes = corpo.toByteArray()
            c.requestMethod = "POST"
            c.doOutput = true
            c.setFixedLengthStreamingMode(bytes.size)
            c.setRequestProperty("Content-Type", tipo)
            c.outputStream.use { it.write(bytes) }
        }
        val codigo = c.responseCode
        val texto = (if (codigo < 400) c.inputStream else c.errorStream)?.use { String(lerTudo(it, MAIOR_RESPOSTA)) }.orEmpty()
        val r = try {
            JSONObject(texto)
        } catch (_: JSONException) {
            JSONObject()
        }
        // O Last.fm explica o erro num número, seja qual for o status
        if (r.has("error") && r.has("message")) throw recusaDoLastFm(r.optInt("error"), r.optString("message"))
        if (codigo in 200..299) return r
        throw when (codigo) {
            401, 403 -> ErroServidor(ErroServidor.Tipo.LOGIN)
            429 -> ErroServidor(ErroServidor.Tipo.HTTP, "503")
            in 500..599 -> ErroServidor(ErroServidor.Tipo.HTTP, "$codigo")
            else -> ErroServidor(ErroServidor.Tipo.RECUSA, r.texto("error")?.take(160) ?: "$codigo")
        }
    } catch (e: IOException) {
        throw traduzir(e)
    } finally {
        c.disconnect()
    }
}

private fun recusaDoLastFm(codigo: Int, mensagem: String) = when (codigo) {
    // Sessão ou chave que não vale mais, ou assinatura com o segredo errado
    4, 9, 10, 13, 26 -> ErroServidor(ErroServidor.Tipo.LOGIN)
    // Fora do ar, ou pedidos demais
    8, 11, 16, 29 -> ErroServidor(ErroServidor.Tipo.HTTP, "503")
    else -> ErroServidor(ErroServidor.Tipo.RECUSA, mensagem.take(160))
}
