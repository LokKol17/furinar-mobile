package furinar.nucleo

import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val TIPO = "furinar-copia"
private const val VERSAO = 1
private const val FOLGA_MS = 2_000

/** Uma música citada na cópia: a chave que ela tinha e o que ajuda a achá-la em outro celular. */
data class Citada(val chave: String, val ficha: Ficha)

data class PlaylistCopiada(val nome: String, val musicas: List<Int>)

/**
 * O que é do usuário e não dá para refazer. Os números são posições em
 * [musicas]. Contas, senhas e permissões não entram.
 */
data class Copia(
    val musicas: List<Citada>,
    /** Música e quando foi marcada. */
    val favoritas: Map<Int, Long>,
    /** Música, quantas vezes tocou e quando foi a última. */
    val escutas: Map<Int, Pair<Int, Long>>,
    val playlists: List<PlaylistCopiada>,
    /** Textos, números inteiros e sim ou não. */
    val ajustes: Map<String, Any>,
    /** Música e se é para tocar mais (`true`) ou ficar fora do aleatório. */
    val gostos: Map<Int, Boolean> = emptyMap(),
    /** Música e quando foi ouvida. */
    val historico: List<Pair<Int, Long>> = emptyList(),
)

fun escreverCopia(c: Copia): String = JSONObject()
    .put("tipo", TIPO).put("versao", VERSAO)
    .put(
        "musicas",
        JSONArray(
            c.musicas.map { m ->
                JSONObject().put("chave", m.chave).put("titulo", m.ficha.titulo).put("duracao", m.ficha.duracaoMs)
                    .putOpt("artista", m.ficha.artista).putOpt("album", m.ficha.album)
            },
        ),
    )
    .put("favoritas", JSONArray(c.favoritas.map { (m, quando) -> JSONArray(listOf(m, quando)) }))
    .put("escutas", JSONArray(c.escutas.map { (m, e) -> JSONArray(listOf(m, e.first, e.second)) }))
    .put("playlists", JSONArray(c.playlists.map { JSONObject().put("nome", it.nome).put("musicas", JSONArray(it.musicas)) }))
    .put("ajustes", JSONObject(c.ajustes))
    .put("gostos", JSONArray(c.gostos.map { (m, mais) -> JSONArray(listOf(m, if (mais) 1 else 0)) }))
    .put("historico", JSONArray(c.historico.map { (m, quando) -> JSONArray(listOf(m, quando)) }))
    .toString()

/** `null` se não é uma cópia do Furinar, ou é de uma versão mais nova. O que estiver estragado nela fica de fora. */
fun lerCopia(texto: String): Copia? {
    val j = try {
        JSONObject(texto.removePrefix("﻿"))
    } catch (_: JSONException) {
        return null
    }
    if (j.optString("tipo") != TIPO || j.optInt("versao") !in 1..VERSAO) return null
    // Uma música ilegível ocupa o lugar dela: os números das outras não mudam
    val musicas = j.lista("musicas") { m ->
        (m as? JSONObject).let { o ->
            fun texto(nome: String) = o?.opt(nome) as? String
            Citada(texto("chave").orEmpty(), Ficha(texto("titulo").orEmpty(), texto("artista"), texto("album"), o?.optLong("duracao") ?: 0))
        }
    }
    fun serve(i: Int) = musicas.getOrNull(i)?.chave?.isNotEmpty() == true
    fun numeros(v: Any?, quantos: Int) = (v as? JSONArray)?.let { a -> List(a.length()) { a.optLong(it, -1) } }?.takeIf { l -> l.size == quantos && l.all { it >= 0 } && serve(l[0].toInt()) }
    return Copia(
        musicas = musicas,
        favoritas = j.lista("favoritas") { numeros(it, 2) }.filterNotNull().associate { (m, quando) -> m.toInt() to quando },
        escutas = j.lista("escutas") { numeros(it, 3) }.filterNotNull().filter { it[1] in 1..Int.MAX_VALUE }
            .associate { (m, vezes, ultima) -> m.toInt() to (vezes.toInt() to ultima) },
        playlists = j.lista("playlists") { it as? JSONObject }.filterNotNull().mapNotNull { p ->
            val nome = (p.opt("nome") as? String)?.trim()?.ifEmpty { null } ?: return@mapNotNull null
            PlaylistCopiada(nome, p.lista("musicas") { (it as? Number)?.toInt() ?: -1 }.filter(::serve))
        },
        ajustes = j.optJSONObject("ajustes")?.let { a ->
            a.keys().asSequence().mapNotNull { k -> a.opt(k)?.takeIf { it is String || it is Int || it is Boolean }?.let { k to it } }.toMap()
        }.orEmpty(),
        gostos = j.lista("gostos") { numeros(it, 2) }.filterNotNull().associate { (m, mais) -> m.toInt() to (mais == 1L) },
        historico = j.lista("historico") { numeros(it, 2) }.filterNotNull().map { (m, quando) -> m.toInt() to quando },
    )
}

private fun <T> JSONObject.lista(nome: String, ler: (Any?) -> T): List<T> = optJSONArray(nome)?.let { a -> List(a.length()) { ler(a.opt(it)) } }.orEmpty()

/**
 * Para cada citada, a chave da mesma música nesta biblioteca, ou `null`. Vale a
 * chave igual se o título confere; senão título, artista e álbum, e por fim só
 * título e artista. A duração sempre precisa bater.
 */
fun acharCitadas(citadas: List<Citada>, biblioteca: List<Citada>): List<String?> {
    fun Ficha.nome() = normalizarBusca(titulo).trim() + "\u0000" + normalizarBusca(artista.orEmpty()).trim()
    val porChave = biblioteca.associateBy { it.chave }
    val porNome = biblioteca.groupBy { it.ficha.nome() }
    return citadas.map { c ->
        if (c.chave.isEmpty()) return@map null
        val nome = c.ficha.nome()
        porChave[c.chave]?.takeIf { it.ficha.nome() == nome }?.let { return@map it.chave }
        val album = normalizarBusca(c.ficha.album.orEmpty()).trim()
        porNome[nome].orEmpty().filter { abs(it.ficha.duracaoMs - c.ficha.duracaoMs) <= FOLGA_MS }
            .minWithOrNull(compareBy({ normalizarBusca(it.ficha.album.orEmpty()).trim() != album }, { abs(it.ficha.duracaoMs - c.ficha.duracaoMs) }))?.chave
    }
}
