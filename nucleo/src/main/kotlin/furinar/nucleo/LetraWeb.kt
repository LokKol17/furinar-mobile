package furinar.nucleo

/** Uma letra do LRCLIB. */
data class Registro(
    val titulo: String,
    val artista: String,
    val duracao: Double,
    val instrumental: Boolean,
    val texto: String?,
    val lrc: String?,
)

/** O registro que mais parece a faixa, se algum parece o bastante. Sincronizada ganha um bônus. */
fun melhorRegistro(titulo: String, artista: String?, duracao: Int, lista: List<Registro>): Registro? =
    lista.map { r ->
        var nota = 0.5f * semelhanca(titulo, r.titulo) +
            0.5f * proximidadeDuracao(duracao, Math.round(r.duracao).toInt())
        if (artista != null) nota = 0.6f * nota + 0.4f * semelhanca(artista, r.artista)
        if (r.lrc != null) nota += 0.05f
        nota to r
    }.filter { it.first >= 0.7f }.maxByOrNull { it.first }?.second
