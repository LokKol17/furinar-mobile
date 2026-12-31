package furinar.nucleo

private val SEPARADORES = Regex("[;|\\u0000,]| / ")
private val NUMERO_ID3 = Regex("^\\(\\d+\\)")
private val SEM_SENTIDO = setOf("other", "unknown", "<unknown>", "genre", "outro", "outros", "desconhecido")

/** Os gêneros de uma etiqueta: "Rock; Indie, Folk" são três. "Hip-Hop/Rap" e "R&B" ficam inteiros. */
fun lerGeneros(texto: String?): List<String> =
    texto.orEmpty().split(SEPARADORES).map { it.trim().replace(NUMERO_ID3, "").trim(' ', '&') }
        .filter { g -> g.any(Char::isLetter) && g.lowercase() !in SEM_SENTIDO }
        .distinctBy(::chaveDoGenero)

/** "Hip-Hop", "hip hop" e "HIP HOP" são o mesmo gênero. */
fun chaveDoGenero(nome: String): String = normalizarBusca(nome).replace(Regex("[^\\p{L}\\p{N}&+]+"), " ").trim()

/** A década de um ano (1994 → 1990), ou `null` se o ano não serve. */
fun decada(ano: Int): Int? = if (ano in 1900..2199) ano / 10 * 10 else null
