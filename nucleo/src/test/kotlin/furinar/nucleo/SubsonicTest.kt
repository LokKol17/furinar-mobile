package furinar.nucleo

import com.sun.net.httpserver.HttpServer
import furinar.nucleo.ErroServidor.Tipo
import java.net.InetSocketAddress
import java.net.URLDecoder
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SENHA = "sésamo&abre=1"

private class Pedido(val url: String, val corpo: String, val cabecalhos: Map<String, List<String>>) {
    val campos = corpo.split('&').map { it.split('=', limit = 2).map { p -> URLDecoder.decode(p, "UTF-8") } }
    fun campo(nome: String) = campos.firstOrNull { it[0] == nome }?.get(1)
    fun todos(nome: String) = campos.filter { it[0] == nome }.map { it[1] }
}

private class Volta(val codigo: Int, val tipo: String, val corpo: ByteArray, val cabecalhos: Map<String, String> = emptyMap(), val anunciado: Long? = null)

private fun json(corpo: String, codigo: Int = 200) = Volta(codigo, "application/json", corpo.toByteArray())
private fun ok(resto: String = "") = json(
    """{"subsonic-response":{"status":"ok","version":"1.16.1","type":"navidrome","serverVersion":"0.60.3 (34c6f12a)"${if (resto.isEmpty()) "" else ",$resto"}}}""",
)
private fun falha(codigo: Int, texto: String = "x") =
    json("""{"subsonic-response":{"status":"failed","error":{"code":$codigo,"message":"$texto"}}}""")

class SubsonicTest {
    private val abertos = ArrayList<HttpServer>()
    private val pedidos = ArrayList<Pedido>()
    private var endereco = ""

    private fun servidor(responder: (Pedido) -> Volta): Cliente {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/") { t ->
            val p = Pedido("${t.requestMethod} ${t.requestURI}", String(t.requestBody.readBytes()), t.requestHeaders)
            synchronized(pedidos) { pedidos += p }
            val v = responder(p)
            t.responseHeaders.add("Content-Type", v.tipo)
            v.cabecalhos.forEach { (k, x) -> t.responseHeaders.add(k, x) }
            runCatching {
                t.sendResponseHeaders(v.codigo, v.anunciado ?: v.corpo.size.toLong().let { if (it == 0L) -1 else it })
                t.responseBody.write(v.corpo)
            }
            t.close()
        }
        s.start()
        abertos += s
        endereco = "http://127.0.0.1:${s.address.port}"
        return Cliente(endereco, "ana & cia", Credencial.daSenha(SENHA), "Teste", 700)
    }

    @AfterTest
    fun fechar() = abertos.forEach { it.stop(0) }

    private fun erro(responder: (Pedido) -> Volta) = assertFailsWith<ErroServidor> { servidor(responder).ping() }

    @Test
    fun `a credencial segue a API, muda a cada vez e nao aparece em texto`() {
        val a = Credencial.daSenha(SENHA)
        assertEquals(md5(SENHA + a.sal), a.token)
        assertEquals("5d41402abc4b2a76b9719d911017c592", md5("hello"))
        assertNotEquals(a.sal, Credencial.daSenha(SENHA).sal)
        assertTrue(a.sal.length >= 16)
        assertFalse(a.sal in "$a" || a.token in "$a")
    }

    @Test
    fun `enderecos digitados viram a base da API`() {
        fun n(t: String) = normalizarEndereco(t)
        assertEquals("https://musica.casa", n(" https://musica.casa/ "))
        assertEquals("https://musica.casa", n("musica.casa"))
        assertEquals("http://192.168.0.5:4533", n("http://192.168.0.5:4533/app/#/album/all"))
        assertEquals("https://casa.net/nd", n("HTTPS://Casa.net:443/nd/rest/ping.view?u=a"))
        for (ruim in listOf("", "   ", "ftp://casa", "https://", "https://ana:segredo@casa", "http://a b", "javascript:alert(1)")) {
            assertNull(n(ruim), ruim)
        }
    }

    @Test
    fun `a conta so vai no corpo do POST e a senha em lugar nenhum`() {
        assertEquals("Navidrome 0.60.3", servidor { ok() }.ping())
        val p = pedidos.single()
        assertEquals("POST /rest/ping.view", p.url)
        assertEquals("ana & cia", p.campo("u"))
        assertEquals(md5(SENHA + p.campo("s")), p.campo("t"))
        val tudo = p.url + p.corpo + p.cabecalhos
        assertFalse("samo" in tudo && "abre" in tudo)
    }

    @Test
    fun `cada falha tem seu tipo e nenhuma mostra o endereco`() {
        assertEquals(Tipo.LOGIN, erro { falha(40) }.tipo)
        assertEquals(Tipo.SEM_TOKEN, erro { falha(41) }.tipo)
        assertEquals(Tipo.NAO_ENCONTRADO, erro { falha(70) }.tipo)
        assertEquals("devagar", erro { falha(0, "devagar") }.detalhe)
        assertEquals(Tipo.NAO_SUBSONIC, erro { Volta(200, "text/html", "<html>oi</html>".toByteArray()) }.tipo)
        assertEquals(Tipo.NAO_SUBSONIC, erro { Volta(404, "text/plain", "nada".toByteArray()) }.tipo)
        val e500 = erro { Volta(502, "text/html", "ruim".toByteArray()) }
        assertEquals(Tipo.HTTP to "502", e500.tipo to e500.detalhe)
        assertTrue(e500.passageiro)
        assertEquals(Tipo.TEMPO_ESGOTADO, erro { Thread.sleep(1200); ok() }.tipo)
        val c = servidor { ok() }
        abertos.last().stop(0)
        val caiu = assertFailsWith<ErroServidor> { c.ping() }
        assertEquals(Tipo.SEM_CONEXAO, caiu.tipo)
        assertFalse("127.0.0.1" in "$caiu")
    }

    @Test
    fun `redirecionamento e recusado e o token nao segue`() {
        val e = erro { Volta(301, "text/html", ByteArray(0), mapOf("Location" to "https://outro.lugar/rest/ping.view")) }
        assertEquals(Tipo.REDIRECIONA to "https://outro.lugar", e.tipo to e.detalhe)
        assertEquals(1, pedidos.size)
    }

    @Test
    fun `musicas com campos faltando ou de tipo estranho nao derrubam a pagina`() {
        val c = servidor {
            ok(
                """"searchResult3":{"song":[
                {"id":"a","title":"Um","artist":"Ana","album":"Lá","albumId":"al","track":3,"discNumber":2,"year":2020,"duration":61,
                 "created":"2026-01-02T03:04:05Z","size":1234,"suffix":"flac","coverArt":"mf-a","genre":"Rock","genres":[{"name":"Rock"},{"name":"Indie"}],"replayGain":{"trackGain":-6.0,"trackPeak":0.5}},
                {"id":7,"title":"","track":"x","genre":"Jazz","genres":"x","replayGain":{},"created":"ontem"},
                {"title":"sem id"},{"id":"v","isVideo":true}]}""",
            )
        }
        val (a, b) = c.musicas(500, 500).also { assertEquals(2, it.size) }
        assertEquals(FaixaRemota("a", "Um", "Ana", "Lá", "al", 2003, 2020, 61, 1767323045, a.ganho, 1234, "flac", "mf-a", listOf("Rock", "Indie")), a)
        assertEquals(.501f, a.ganho!!, .001f)
        assertEquals(FaixaRemota("7", "7", null, null, null, 0, 0, 0, 0, null, 0, "", null, listOf("Jazz")), b)
        assertEquals("500", pedidos.single().campo("songOffset"))
        assertEquals("", pedidos.single().campo("query"))
        assertEquals(emptyList(), servidor { ok(""""searchResult3":{}""") }.musicas(0, 500))
    }

    @Test
    fun `playlist de outra pessoa ou inteligente e so leitura`() {
        val donos = mapOf("1" to """"owner":"Ana & Cia","readonly":false""", "2" to """"owner":"bia"""", "3" to """"owner":"ana & cia","readonly":true""")
        val c = servidor { p ->
            when {
                "getPlaylists" in p.url -> ok(""""playlists":{"playlist":[{"id":"1"},{"id":"2"},{"id":"3"},{"id":"4"}]}""")
                p.campo("id") == "4" -> falha(70)
                else -> ok(""""playlist":{"id":"${p.campo("id")}","name":"P",${donos[p.campo("id")]},"entry":[{"id":"x"},{"id":"y"}]}""")
            }
        }
        val l = c.playlists()
        assertEquals(listOf(false, true, true), l.map { it.soLeitura })
        assertEquals(listOf("x", "y"), l[0].faixas)
        assertEquals(emptyList(), servidor { ok(""""playlists":{}""") }.playlists())
    }

    @Test
    fun `tirar da playlist acha a posicao na hora e repete o campo de cada faixa`() {
        val c = servidor { p -> if ("getPlaylist" in p.url) ok(""""playlist":{"id":"1","entry":[{"id":"x"},{"id":"y"}]}""") else ok() }
        c.tirarDaPlaylist("1", "y")
        assertEquals("1", pedidos.last().campo("songIndexToRemove"))
        c.tirarDaPlaylist("1", "z")
        assertTrue("getPlaylist" in pedidos.last().url)
        c.porNaPlaylist("1", listOf("a", "b"))
        assertEquals(listOf("a", "b"), pedidos.last().todos("songIdToAdd"))
    }

    @Test
    fun `ordenar a playlist guarda o que outro aparelho mudou nela`() {
        val c = servidor { p -> if ("getPlaylist" in p.url) ok(""""playlist":{"id":"1","entry":[{"id":"x"},{"id":"nova"},{"id":"y"},{"id":"z"}]}""") else ok() }
        c.ordenarPlaylist("1", listOf("z", "tirada", "x", "y"))
        assertTrue("createPlaylist" in pedidos.last().url)
        assertEquals("1", pedidos.last().campo("playlistId"))
        assertEquals(listOf("z", "nova", "x", "y"), pedidos.last().todos("songId"))
        c.ordenarPlaylist("1", listOf("x", "y", "z"))
        assertTrue("getPlaylist" in pedidos.last().url)
    }

    @Test
    fun `na ordem aguenta repetidas e listas vazias`() {
        assertEquals(listOf("b", "a", "a"), naOrdem(listOf("a", "a", "b"), listOf("b", "a", "a")))
        assertEquals(listOf("b", "a", "a"), naOrdem(listOf("a", "a", "b"), listOf("b", "a")).sortedDescending())
        assertEquals(listOf("a", "b"), naOrdem(listOf("a", "b"), emptyList()))
        assertEquals(emptyList(), naOrdem(emptyList(), listOf("a")))
    }

    @Test
    fun `arquivo continua de onde parou, e servidor que nao sabe manda do comeco`() {
        val dados = ByteArray(1000) { it.toByte() }
        val sabe = servidor { p ->
            val desde = p.cabecalhos["Range"]?.single()?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            Volta(if (desde > 0) 206 else 200, "audio/flac", dados.copyOfRange(desde, 1000))
        }
        sabe.abrir("a").use { assertEquals(0L to 1000L, it.desde to it.total) }
        sabe.abrir("a", 900).use {
            assertEquals(900L to 1000L, it.desde to it.total)
            assertContentEquals(dados.copyOfRange(900, 1000), it.entrada.readBytes())
        }
        assertEquals("raw", pedidos.last().campo("format"))
        servidor { Volta(200, "audio/flac", dados) }.abrir("a", 900).use { assertEquals(0L to 1000L, it.desde to it.total) }
        // O erro da API vem com HTTP 200 no lugar do arquivo
        val e = assertFailsWith<ErroServidor> { servidor { falha(70) }.abrir("a") }
        assertEquals(Tipo.NAO_ENCONTRADO, e.tipo)
    }

    @Test
    fun `letra do servidor vira LRC, e sem o recurso fica sem letra`() {
        val c = servidor {
            ok(""""lyricsList":{"structuredLyrics":[{"synced":false,"line":[{"value":"solta"}]},{"synced":true,"line":[{"start":61500,"value":"oi"},{"start":62000}]}]}""")
        }
        assertEquals("[01:01.500]oi\n[01:02.000]", c.letra("a"))
        assertNull(servidor { ok(""""lyricsList":{}""") }.letra("a"))
        assertNull(servidor { Volta(404, "text/plain", "nada".toByteArray()) }.letra("a"))
    }

    @Test
    fun `casa a mesma musica do celular e do servidor uma vez so`() {
        val cel = listOf(Ficha("Canção", "Ana", "Lá", 60_000), Ficha("canção ", "ana", "lá", 60_500), Ficha("Canção", "Ana", "Ao vivo", 60_000), Ficha("Outra", null, null, 1_000))
        val srv = listOf(Ficha("Outra", null, null, 9_000), Ficha("cancao", "ANA", "La", 61_000))
        assertContentEquals(intArrayOf(1, -1, -1, -1), casar(cel, srv))
        assertContentEquals(intArrayOf(), casar(emptyList(), srv))
    }
}
