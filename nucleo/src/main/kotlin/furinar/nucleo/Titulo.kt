package furinar.nucleo

private val numeroNoComeco = Regex("""^(?:\d{1,3}\s*[-._]|0\d{0,2}\s)[\s.\-_]*(?=\S)""")
private val colchetes = Regex("""\[[^\[\]]*]|【[^【】]*】""")
private val parenteses = Regex("""\(([^()]*)\)""")
private val espacos = Regex("""\s+""")
private val naoPalavra = Regex("""[^\p{L}\p{N}]+""")
private val enfeites = setOf("video", "audio", "mv", "hd", "hq", "4k", "clipe", "legendado", "visualizer")
private val comecosDeEnfeite = listOf("lyric", "official", "oficial", "remaster")

/**
 * Tira o número de faixa do começo e o que está entre colchetes ou parênteses
 * só de enfeite ("[Official Video]"). Parênteses que são do nome ficam.
 */
fun limparTitulo(titulo: String): String {
    val limpo = titulo.trim().replace(numeroNoComeco, "").replace(colchetes, " ")
        .replace(parenteses) { p ->
            val enfeite = normalizarBusca(p.groupValues[1]).split(naoPalavra)
                .any { w -> w in enfeites || comecosDeEnfeite.any(w::startsWith) }
            if (enfeite) " " else p.value
        }
        .replace(espacos, " ").trim()
    return limpo.ifEmpty { titulo.trim() }
}

/**
 * Artista e título de um vídeo, da etiqueta ou do nome do arquivo. Vídeos
 * costumam se chamar "Artista - Música (Official Video)", e o artista da
 * etiqueta costuma ser o canal que publicou.
 */
fun nomeDeVideo(texto: String, artista: String?): Pair<String?, String> {
    val titulo = limparTitulo(texto)
    val quem = artista?.trim()?.removeSuffix(" - Topic")?.ifEmpty { null }
    val antes = titulo.substringBefore(" - ", "").trim()
    val depois = titulo.substringAfter(" - ", "").trim()
    if (antes.isEmpty() || depois.isEmpty()) return quem to titulo
    return if (quem == null || semelhanca(quem, antes) >= .5f) antes to depois else quem to titulo
}
