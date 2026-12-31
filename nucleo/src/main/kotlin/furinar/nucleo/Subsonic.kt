package furinar.nucleo

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException

/** Versão da API que o Furinar fala (a do login por token é a 1.13). */
private const val VERSAO_API = "1.16.1"
private const val TEMPO_CONEXAO_MS = 10_000
private const val TEMPO_LEITURA_MS = 30_000
/** Uma página de 500 músicas dá perto de 1 MB; uma playlist enorme, uns 20. */
private const val MAIOR_RESPOSTA = 64 * 1024 * 1024
/** Há servidor que ignora o tamanho pedido e manda a capa original. */
private const val MAIOR_CAPA = 16 * 1024 * 1024

/** O que prova a conta ao servidor, no lugar da senha: `md5(senha + sal)`. */
class Credencial(val sal: String, val token: String) {
    /** Vale como a senha: não aparece nem num log esquecido. */
    override fun toString() = "Credencial(..)"

    companion object {
        /** Um sal novo a cada vez, como a API pede. */
        fun daSenha(senha: String): Credencial {
            val sal = ByteArray(16).also(SecureRandom()::nextBytes).hexa()
            return Credencial(sal, md5(senha + sal))
        }
    }
}

fun md5(texto: String): String = MessageDigest.getInstance("MD5").digest(texto.toByteArray()).hexa()

private fun ByteArray.hexa() = joinToString("") { "%02x".format(it) }

/** Por que o servidor não atendeu. Nunca traz o endereço: a mensagem pode ir parar num log. */
class ErroServidor(val tipo: Tipo, val detalhe: String = "") : IOException("$tipo $detalhe".trim()) {
    enum class Tipo {
        SEM_CONEXAO,
        TEMPO_ESGOTADO,
        /** HTTPS com certificado que não confere (autoassinado, vencido...). */
        CERTIFICADO,
        /** O servidor manda para outro endereço. Não segue: o POST levaria o token junto. */
        REDIRECIONA,
        LOGIN,
        /** A conta não aceita token (LDAP em alguns servidores). */
        SEM_TOKEN,
        /** Respondeu, mas não com a API Subsonic. */
        NAO_SUBSONIC,
        HTTP,
        NAO_ENCONTRADO,
        /** Outra recusa, com o motivo do servidor em `detalhe`. */
        RECUSA,
    }

    /** Pode dar certo mais tarde, sem mudar nada. */
    val passageiro
        get() = tipo == Tipo.SEM_CONEXAO || tipo == Tipo.TEMPO_ESGOTADO || (tipo == Tipo.HTTP && detalhe.startsWith("5"))
}

/**
 * O endereço digitado vira a base da API, sem barra no fim. Sem esquema, HTTPS.
 * `null` se não é um endereço http(s), ou se traz usuário e senha (iriam parar
 * na configuração).
 */
fun normalizarEndereco(texto: String): String? {
    val limpo = texto.trim()
    val url = runCatching { URI(if ("://" in limpo) limpo else "https://$limpo") }.getOrNull() ?: return null
    val esquema = url.scheme?.lowercase()
    if (esquema != "http" && esquema != "https") return null
    // Sem isto, "usuario:senha@casa" e nomes inválidos passariam
    val casa = url.host?.lowercase() ?: return null
    if (url.rawUserInfo != null) return null
    val padrao = if (esquema == "https") 443 else 80
    val porta = if (url.port == -1 || url.port == padrao) "" else ":${url.port}"
    return "$esquema://$casa$porta${subpasta(url.rawPath.orEmpty())}"
}

/** Sem a parte da API (`/rest/...`) nem a da página do Navidrome (`/app`). */
private fun subpasta(caminho: String): String {
    val c = "$caminho/"
    val fim = listOf("/rest/", "/app/").map { c.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: c.length
    return c.substring(0, fim).trimEnd('/')
}

/** O que o Furinar guarda de uma faixa do servidor. */
data class FaixaRemota(
    val id: String,
    val titulo: String,
    val artista: String?,
    val album: String?,
    val albumId: String?,
    /** Disco × 1000 + número. */
    val numero: Int,
    val ano: Int,
    val duracaoS: Int,
    /** Quando entrou no servidor, em segundos desde 1970. */
    val adicionada: Long,
    /** Fator linear do ReplayGain. */
    val ganho: Float?,
    /** Bytes do arquivo original (0 = o servidor não diz). */
    val tamanho: Long,
    val sufixo: String,
    val capa: String?,
    val generos: List<String> = emptyList(),
)

data class PlaylistRemota(
    val id: String,
    val nome: String,
    /** De outra pessoa, ou inteligente: só para ouvir. */
    val soLeitura: Boolean,
    val faixas: List<String>,
)

/** Um arquivo chegando do servidor, a partir do byte [desde]. */
class Chegando(
    val entrada: InputStream,
    val desde: Long,
    /** Tamanho do arquivo inteiro, ou -1 se o servidor não diz. */
    val total: Long,
    private val conexao: HttpURLConnection,
) : Closeable {
    override fun close() = conexao.disconnect()
}

/**
 * Cliente da API Subsonic (Navidrome, Gonic, Airsonic...). Bloqueia.
 *
 * A conta vai só no corpo do POST: na URL, acabaria no log do servidor, no de
 * um proxy ou numa mensagem de erro.
 */
class Cliente(
    /** Já normalizado: "https://servidor/subpasta". */
    val endereco: String,
    val usuario: String,
    private val credencial: Credencial,
    private val agente: String,
    private val tempoMs: Int = TEMPO_LEITURA_MS,
) {
    /** Confere endereço e conta; devolve o servidor ("Navidrome 0.60.3"). */
    fun ping(): String {
        val r = chamar("ping")
        val nome = r.texto("type") ?: "subsonic"
        // "0.60.3 (34c6f12a)": o commit não interessa
        val versao = r.texto("serverVersion")?.substringBefore(' ')
        return listOfNotNull(nome.replaceFirstChar { it.uppercase() }, versao).joinToString(" ").take(60)
    }

    /** Uma página de todas as músicas; menor que [quantas] quando acabou. */
    fun musicas(desde: Int, quantas: Int): List<FaixaRemota> {
        val r = chamar(
            "search3", "query" to "", "artistCount" to "0", "albumCount" to "0",
            "songCount" to "$quantas", "songOffset" to "$desde",
        )
        val achado = r.optJSONObject("searchResult3") ?: throw ErroServidor(ErroServidor.Tipo.NAO_SUBSONIC)
        return achado.objetos("song").mapNotNull(::faixa)
    }

    /** Ids das favoritas e quando foram marcadas (em milissegundos). */
    fun favoritas(): Map<String, Long> {
        val r = chamar("getStarred2").optJSONObject("starred2") ?: throw ErroServidor(ErroServidor.Tipo.NAO_SUBSONIC)
        return r.objetos("song").mapNotNull { f -> f.texto("id")?.let { it to instante(f.texto("starred")) } }.toMap()
    }

    fun favoritar(id: String, sim: Boolean) {
        chamar(if (sim) "star" else "unstar", "id" to id)
    }

    /** As playlists que a conta vê, com as faixas. */
    fun playlists(): List<PlaylistRemota> {
        val r = chamar("getPlaylists").optJSONObject("playlists") ?: throw ErroServidor(ErroServidor.Tipo.NAO_SUBSONIC)
        return r.objetos("playlist").mapNotNull { it.texto("id") }.mapNotNull { id ->
            try {
                playlist(id)
            } catch (e: ErroServidor) {
                // Apagada entre um pedido e o outro
                if (e.tipo == ErroServidor.Tipo.NAO_ENCONTRADO) null else throw e
            }
        }
    }

    fun playlist(id: String): PlaylistRemota =
        lerPlaylist(chamar("getPlaylist", "id" to id)) ?: throw ErroServidor(ErroServidor.Tipo.NAO_SUBSONIC)

    fun criarPlaylist(nome: String, faixas: List<String>): PlaylistRemota? =
        lerPlaylist(chamar("createPlaylist", "name" to nome, *faixas.map { "songId" to it }.toTypedArray()))

    fun renomearPlaylist(id: String, nome: String) {
        chamar("updatePlaylist", "playlistId" to id, "name" to nome)
    }

    fun apagarPlaylist(id: String) {
        chamar("deletePlaylist", "id" to id)
    }

    fun porNaPlaylist(id: String, faixas: List<String>) {
        chamar("updatePlaylist", "playlistId" to id, *faixas.map { "songIdToAdd" to it }.toTypedArray())
    }

    /** Sem "mover" na API: manda a lista inteira, montada sobre a que está lá agora para não apagar o que outro aparelho pôs. */
    fun ordenarPlaylist(id: String, ordem: List<String>) {
        val atual = playlist(id).faixas
        val nova = naOrdem(atual, ordem)
        if (nova != atual) chamar("createPlaylist", "playlistId" to id, *nova.map { "songId" to it }.toTypedArray())
    }

    /** A API tira por posição; quem mexeu na playlist enquanto isso não perde a faixa errada. */
    fun tirarDaPlaylist(id: String, faixa: String) {
        val posicao = playlist(id).faixas.indexOf(faixa)
        if (posicao >= 0) chamar("updatePlaylist", "playlistId" to id, "songIndexToRemove" to "$posicao")
    }

    /** Conta a escuta no servidor, ou só diz o que está tocando agora. */
    fun escutou(id: String, quandoMs: Long, contar: Boolean) {
        chamar("scrobble", "id" to id, "time" to "$quandoMs", "submission" to "$contar")
    }

    /** A letra que o servidor tem, como LRC ou texto. `null` se não tem ou não sabe responder. */
    fun letra(id: String): String? {
        val r = try {
            chamar("getLyricsBySongId", "id" to id)
        } catch (e: ErroServidor) {
            if (e.passageiro) throw e
            return null
        }
        val letras = r.optJSONObject("lyricsList")?.objetos("structuredLyrics").orEmpty()
        val escolhida = letras.firstOrNull { it.optBoolean("synced") } ?: letras.firstOrNull() ?: return null
        val sincronizada = escolhida.optBoolean("synced")
        val atraso = escolhida.optLong("offset")
        return escolhida.objetos("line").joinToString("\n") { l ->
            val texto = if (l.isNull("value")) "" else l.optString("value")
            if (!sincronizada) return@joinToString texto
            val ms = (l.optLong("start") - atraso).coerceAtLeast(0)
            "[%02d:%02d.%03d]%s".format(ms / 60_000, ms / 1000 % 60, ms % 1000, texto)
        }.ifBlank { null }
    }

    /** A imagem da capa [id], com até [lado] pixels. */
    fun capa(id: String, lado: Int): ByteArray = arquivo("getCoverArt", 0, "id" to id, "size" to "$lado").use { a ->
        lerTudo(a.entrada, MAIOR_CAPA)
    }

    /** O arquivo original da faixa, a partir do byte [desde]. Quem pede fecha. */
    fun abrir(id: String, desde: Long = 0): Chegando = arquivo("stream", desde, "id" to id, "format" to "raw")

    private fun arquivo(rota: String, desde: Long, vararg campos: Pair<String, String>): Chegando {
        val c = enviar(rota, campos, desde)
        try {
            val codigo = responder(c)
            val tipo = c.contentType.orEmpty().lowercase()
            // O erro da API vem com HTTP 200 no lugar do arquivo
            if (codigo !in 200..299 || tipo.startsWith("text/") || "json" in tipo || "xml" in tipo) {
                interpretar(c, codigo)
                throw ErroServidor(ErroServidor.Tipo.NAO_SUBSONIC)
            }
            val tamanho = c.contentLengthLong
            // Sem 206, o servidor não sabe continuar e mandou desde o começo
            val aPartirDe = if (codigo == 206) desde else 0
            return Chegando(c.inputStream, aPartirDe, if (tamanho >= 0) aPartirDe + tamanho else -1, c)
        } catch (e: IOException) {
            c.disconnect()
            throw traduzir(e)
        }
    }

    private fun chamar(rota: String, vararg campos: Pair<String, String>): JSONObject {
        val c = enviar(rota, campos, 0)
        try {
            return interpretar(c, responder(c))
        } catch (e: IOException) {
            throw traduzir(e)
        } finally {
            c.disconnect()
        }
    }

    private fun enviar(rota: String, campos: Array<out Pair<String, String>>, desde: Long): HttpURLConnection {
        val conta = arrayOf(
            "u" to usuario, "s" to credencial.sal, "t" to credencial.token,
            "v" to VERSAO_API, "c" to "Furinar", "f" to "json",
        )
        val corpo = (conta + campos).joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }.toByteArray()
        val c = URI("$endereco/rest/$rota.view").toURL().openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.instanceFollowRedirects = false
            c.connectTimeout = minOf(TEMPO_CONEXAO_MS, tempoMs)
            c.readTimeout = tempoMs
            c.useCaches = false
            c.doOutput = true
            // Com o tamanho fixo, a biblioteca não repete o POST por conta própria
            c.setFixedLengthStreamingMode(corpo.size)
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.setRequestProperty("User-Agent", agente)
            if (rota == "stream") c.setRequestProperty("Accept-Encoding", "identity")
            if (desde > 0) c.setRequestProperty("Range", "bytes=$desde-")
            c.outputStream.use { it.write(corpo) }
            return c
        } catch (e: IOException) {
            c.disconnect()
            throw traduzir(e)
        }
    }

    private fun responder(c: HttpURLConnection): Int {
        val codigo = c.responseCode
        if (codigo in 300..399) {
            val destino = runCatching { normalizarEndereco(c.url.toURI().resolve(c.getHeaderField("Location")).toString()) }
            throw ErroServidor(ErroServidor.Tipo.REDIRECIONA, destino.getOrNull().orEmpty())
        }
        return codigo
    }

    /** O conteúdo de `subsonic-response`, já conferido. */
    private fun interpretar(c: HttpURLConnection, codigo: Int): JSONObject {
        val corpo = (if (codigo < 400) c.inputStream else c.errorStream)?.use { String(lerTudo(it, MAIOR_RESPOSTA)) }.orEmpty()
        val r = try {
            JSONObject(corpo).optJSONObject("subsonic-response")
        } catch (_: JSONException) {
            null
        }
        val situacao = r?.texto("status")
        return when {
            // Há servidor que muda o status HTTP num erro da API
            situacao == "ok" -> r
            situacao != null -> throw recusa(r.optJSONObject("error"))
            codigo in 200..299 || codigo == 404 -> throw ErroServidor(ErroServidor.Tipo.NAO_SUBSONIC)
            else -> throw ErroServidor(ErroServidor.Tipo.HTTP, "$codigo")
        }
    }

    private fun lerPlaylist(r: JSONObject): PlaylistRemota? {
        val p = r.optJSONObject("playlist") ?: return null
        val dono = p.texto("owner")
        return PlaylistRemota(
            id = p.texto("id") ?: return null,
            nome = p.texto("name").orEmpty(),
            soLeitura = p.optBoolean("readonly") || (dono != null && !dono.equals(usuario, ignoreCase = true)),
            faixas = p.objetos("entry").mapNotNull { it.texto("id") },
        )
    }
}

private fun recusa(erro: JSONObject?): ErroServidor = when (val codigo = erro?.optInt("code", -1) ?: -1) {
    40 -> ErroServidor(ErroServidor.Tipo.LOGIN)
    41 -> ErroServidor(ErroServidor.Tipo.SEM_TOKEN)
    70 -> ErroServidor(ErroServidor.Tipo.NAO_ENCONTRADO)
    else -> ErroServidor(ErroServidor.Tipo.RECUSA, erro?.texto("message")?.take(160) ?: "$codigo")
}

/** As mensagens do sistema trazem o nome do servidor: só o tipo do erro passa. */
internal fun traduzir(e: IOException): IOException = when {
    e is ErroServidor -> e
    e is SocketTimeoutException -> ErroServidor(ErroServidor.Tipo.TEMPO_ESGOTADO)
    // A leitura foi interrompida por quem pediu
    e is java.io.InterruptedIOException -> e
    e is SSLPeerUnverifiedException -> ErroServidor(ErroServidor.Tipo.CERTIFICADO)
    e is SSLException && generateSequence<Throwable>(e) { it.cause }.any { it is java.security.GeneralSecurityException } ->
        ErroServidor(ErroServidor.Tipo.CERTIFICADO)
    else -> ErroServidor(ErroServidor.Tipo.SEM_CONEXAO)
}

internal fun lerTudo(entrada: InputStream, limite: Int): ByteArray {
    val saida = ByteArrayOutputStream()
    val pedaco = ByteArray(32 * 1024)
    while (saida.size() < limite) {
        val n = entrada.read(pedaco)
        if (n < 0) return saida.toByteArray()
        saida.write(pedaco, 0, n)
    }
    throw ErroServidor(ErroServidor.Tipo.NAO_SUBSONIC)
}

/** Texto que não é vazio; número também serve (há servidor com id numérico). */
private fun JSONObject.texto(chave: String): String? = when (val v = opt(chave)) {
    is String -> v.trim().ifEmpty { null }
    is Number -> v.toString()
    else -> null
}

private fun JSONObject.objetos(chave: String): List<JSONObject> = when (val v = opt(chave)) {
    is JSONArray -> List(v.length()) { v.optJSONObject(it) }.filterNotNull()
    // Servidor que converte de XML manda o objeto solto quando é um só
    is JSONObject -> listOf(v)
    else -> emptyList()
}

/** Uma faixa da resposta; sem id não há o que tocar. */
private fun faixa(f: JSONObject): FaixaRemota? {
    val id = f.texto("id") ?: return null
    if (f.optBoolean("isDir") || f.optBoolean("isVideo")) return null
    val rg = f.optJSONObject("replayGain")
    fun ganho(vararg nomes: String) =
        nomes.firstNotNullOfOrNull { n -> rg?.optDouble(n)?.takeIf { it.isFinite() } }?.toFloat()
    return FaixaRemota(
        id = id,
        titulo = f.texto("title") ?: id,
        // O Navidrome dá nome ao que não tem etiqueta
        artista = f.texto("artist")?.takeUnless { it == "[Unknown Artist]" },
        album = f.texto("album")?.takeUnless { it == "[Unknown Album]" },
        albumId = f.texto("albumId"),
        numero = f.optInt("discNumber").coerceIn(0, 999) * 1000 + f.optInt("track").coerceIn(0, 999),
        ano = f.optInt("year").coerceAtLeast(0),
        duracaoS = f.optInt("duration").coerceAtLeast(0),
        adicionada = instante(f.texto("created")) / 1000,
        // O Navidrome já converte o R128 do Opus para esta referência
        ganho = fatorReplayGain(ganho("trackGain", "albumGain"), ganho("trackPeak", "albumPeak")),
        tamanho = f.optLong("size").coerceAtLeast(0),
        sufixo = f.texto("suffix").orEmpty(),
        capa = f.texto("coverArt"),
        // O OpenSubsonic manda a lista; os outros, um texto só
        generos = lerGeneros(f.objetos("genres").mapNotNull { it.texto("name") }.ifEmpty { listOfNotNull(f.texto("genre")) }.joinToString(";")),
    )
}

/** "2026-01-02T03:04:05Z" em milissegundos, ou 0. Servidor antigo manda sem o fuso: vale como UTC. */
private fun instante(data: String?): Long = data?.let {
    runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }
        .recoverCatching { _ -> LocalDateTime.parse(data).toInstant(ZoneOffset.UTC).toEpochMilli() }
        .getOrNull()
} ?: 0

/** [atuais] na ordem de [ordem]. O que só está em [atuais] fica onde está; o que só está em [ordem] não entra. */
fun naOrdem(atuais: List<String>, ordem: List<String>): List<String> {
    val ha = atuais.groupingBy { it }.eachCount().toMutableMap()
    val conhecidas = ordem.filter { k -> (ha[k] ?: 0).also { if (it > 0) ha[k] = it - 1 } > 0 }
    val lugares = conhecidas.groupingBy { it }.eachCount().toMutableMap()
    val proxima = conhecidas.iterator()
    return atuais.map { k ->
        val n = lugares[k] ?: 0
        if (n > 0) { lugares[k] = n - 1; proxima.next() } else k
    }
}
