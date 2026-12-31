package furinar.nucleo

import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLDecoder
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScrobbleTest {
    private var status = 200
    private var resposta = "{}"
    private var corpo = ""
    private var autorizacao: String? = null
    private val servidor = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") { t ->
            corpo = String(t.requestBody.readBytes())
            autorizacao = t.requestHeaders.getFirst("Authorization")
            val b = resposta.toByteArray()
            t.sendResponseHeaders(status, b.size.toLong())
            t.responseBody.use { it.write(b) }
        }
        start()
    }
    private val base = "http://127.0.0.1:${servidor.address.port}"
    private val lb = ListenBrainz("tk", "Furinar/1", "1.0", base)
    private val fm = LastFm("abc", "segredo", "Furinar/1", "$base/2.0/")
    private val mare = Ouvida("Marina", "Maré & Lua", "Mar", 204, 1_700_000_000)

    @AfterTest fun fechar() = servidor.stop(0)

    private fun responder(codigo: Int, texto: String) {
        status = codigo
        resposta = texto
    }

    @Test fun `faixa curta nao conta`() {
        assertFalse(mare.copy(duracaoS = 30).conta)
        assertTrue(mare.copy(duracaoS = 31).conta)
        assertTrue(mare.copy(duracaoS = 0).conta)
    }

    @Test fun `listenbrainz manda a escuta com horario so quando terminou`() {
        lb.ouvida(mare)
        assertEquals("Token tk", autorizacao)
        val item = JSONObject(corpo).also { assertEquals("single", it.getString("listen_type")) }.getJSONArray("payload").getJSONObject(0)
        assertEquals(1_700_000_000, item.getLong("listened_at"))
        val faixa = item.getJSONObject("track_metadata")
        assertEquals(listOf("Marina", "Maré & Lua", "Mar"), listOf("artist_name", "track_name", "release_name").map(faixa::getString))
        lb.tocando(mare.copy(album = null))
        val agora = JSONObject(corpo).getJSONArray("payload").getJSONObject(0)
        assertFalse(agora.has("listened_at"))
        assertFalse(agora.getJSONObject("track_metadata").has("release_name"))
    }

    @Test fun `listenbrainz confere o token`() {
        responder(200, """{"code":200,"valid":true,"user_name":"ana"}""")
        assertEquals("ana", lb.validar())
        responder(200, """{"code":200,"valid":false}""")
        assertEquals(ErroServidor.Tipo.LOGIN, assertFailsWith<ErroServidor> { lb.validar() }.tipo)
    }

    @Test fun `lastfm assina os campos`() {
        assertEquals(md5("api_keyabcmethodauth.getTokensegredo"), LastFm.assinar(mapOf("method" to "auth.getToken", "api_key" to "abc"), "segredo"))
        fm.ouvida("ss", mare)
        val p = corpo.split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        assertEquals("Maré & Lua", p["track"])
        assertEquals("1700000000", p["timestamp"])
        assertEquals(LastFm.assinar(p - "api_sig" - "format", "segredo"), p["api_sig"])
    }

    @Test fun `lastfm autoriza em dois passos`() {
        responder(200, """{"token":"t1"}""")
        assertEquals("https://www.last.fm/api/auth/?api_key=abc&token=t1", fm.paginaDe(fm.token()))
        responder(200, """{"session":{"name":"ana","key":"k1","subscriber":0}}""")
        assertEquals("k1" to "ana", fm.sessao("t1"))
        responder(403, """{"message":"Unauthorized Token","error":14}""")
        assertEquals(ErroServidor.Tipo.RECUSA, assertFailsWith<ErroServidor> { fm.sessao("t1") }.tipo)
    }

    @Test fun `so o que e passageiro volta para a fila`() {
        fun erro() = assertFailsWith<ErroServidor> { fm.ouvida("ss", mare) }
        responder(403, """{"message":"Invalid session key","error":9}""")
        assertEquals(ErroServidor.Tipo.LOGIN, erro().tipo)
        responder(200, """{"message":"Service Offline","error":11}""")
        assertTrue(erro().passageiro)
        responder(502, "<html>")
        assertTrue(erro().passageiro)
        responder(429, "")
        assertTrue(erro().passageiro)
        responder(400, """{"code":400,"error":"JSON document is too large"}""")
        assertFalse(assertFailsWith<ErroServidor> { lb.ouvida(mare) }.passageiro)
    }
}
