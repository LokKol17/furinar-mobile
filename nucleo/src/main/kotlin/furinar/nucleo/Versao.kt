package furinar.nucleo

private val VERSAO = Regex("""v?(\d{1,6})\.(\d{1,6})\.(\d{1,6})""")

private fun partes(versao: String): List<Int>? =
    VERSAO.matchEntire(versao.trim())?.groupValues?.drop(1)?.map(String::toInt)

/** O número de uma versão publicada (`v0.7.2` vira `0.7.2`), ou `null` se não é um. */
fun numeroDaVersao(etiqueta: String): String? = partes(etiqueta)?.joinToString(".")

/** Se [outra] é mais nova que [esta]. Uma que não dá para entender nunca é. */
fun maisNova(outra: String, esta: String): Boolean {
    val a = partes(outra) ?: return false
    val b = partes(esta) ?: return false
    return a.zip(b).firstOrNull { (x, y) -> x != y }?.let { (x, y) -> x > y } ?: false
}
