package furinar.nucleo

import java.net.URLEncoder

private const val DIA_MS = 86_400_000L

/** Em endereços, o espaço é `%20`: com `+`, os apps de e-mail mostram o sinal. */
private fun codificar(texto: String) = URLEncoder.encode(texto, "UTF-8").replace("+", "%20")

/** O modelo com o fabricante na frente, sem repeti-lo. */
fun nomeDoAparelho(fabricante: String, modelo: String): String {
    val f = fabricante.trim()
    val m = modelo.trim()
    return if (m.startsWith(f, ignoreCase = true)) m else "$f $m".trim()
}

/** O começo de uma mensagem: a [pergunta], espaço para escrever, e o que ajuda a entender um problema. */
fun corpoDaOpiniao(pergunta: String, versao: String, android: String, aparelho: String) =
    "$pergunta\n\n\n\n---\nFurinar $versao, Android $android, $aparelho\n"

/** A página do GitHub para abrir uma questão, já com o [corpo]. Nada é enviado até a pessoa confirmar lá. */
fun enderecoDaQuestao(repositorio: String, corpo: String) = "https://github.com/$repositorio/issues/new?body=${codificar(corpo)}"

fun enderecoDoEmail(para: String, assunto: String, corpo: String) = "mailto:$para?subject=${codificar(assunto)}&body=${codificar(corpo)}"

/** Se já dá para perguntar o que a pessoa acha: três dias com o app e vinte músicas ouvidas. */
fun horaDoConvite(instaladoEm: Long, agora: Long, ouvidas: Int) = agora - instaladoEm >= 3 * DIA_MS && ouvidas >= 20
