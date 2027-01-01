package furinar

import furinar.nucleo.maisNova
import furinar.nucleo.numeroDaVersao
import furinar.servidor.Rede
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

private const val REPOSITORIO = "LokKol17/furinar-mobile"
private const val DIA_MS = 86_400_000L
private const val LIMITE = 512 * 1024

/** Pergunta ao GitHub, no máximo uma vez por dia, se saiu uma versão nova. Só avisa: quem baixa é o usuário. */
class Atualizacao(private val preferencias: Preferencias, private val rede: Rede, private val escopo: CoroutineScope) {
    /** O número da versão nova, ou `null` se esta é a última ou o aviso está desligado. */
    val nova: StateFlow<String?> = combine(preferencias.versaoVista.fluxo, preferencias.avisarVersao.fluxo) { vista, avisar -> mostrar(vista, avisar) }
        .stateIn(escopo, SharingStarted.Eagerly, mostrar(preferencias.versaoVista.valor, preferencias.avisarVersao.valor))

    private fun mostrar(vista: String, avisar: Boolean) = vista.takeIf { avisar && maisNova(it, BuildConfig.VERSION_NAME) }

    fun olhar() {
        val agora = System.currentTimeMillis()
        if (!preferencias.avisarVersao.valor || !rede.ligada.value || agora - preferencias.olhouVersaoEm in 0 until DIA_MS) return
        preferencias.olhouVersaoEm = agora
        escopo.launch {
            try {
                runInterruptible(Dispatchers.IO) { publicada() }?.let { preferencias.versaoVista.valor = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Sem resposta hoje; amanhã pergunta de novo
            }
        }
    }

    private fun publicada(): String? {
        val c = URL("https://api.github.com/repos/$REPOSITORIO/releases?per_page=5").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 12_000
            c.setRequestProperty("User-Agent", "Furinar-Android")
            c.setRequestProperty("Accept", "application/vnd.github+json")
            if (c.responseCode != 200) throw IOException("GitHub: ${c.responseCode}")
            val lista = JSONArray(String(c.inputStream.use { it.lerAte(LIMITE) }))
            return (0 until lista.length()).map(lista::getJSONObject)
                .filter { !it.optBoolean("draft") }
                .mapNotNull { numeroDaVersao(it.optString("tag_name")) }
                .reduceOrNull { a, b -> if (maisNova(b, a)) b else a }
        } finally {
            c.disconnect()
        }
    }

    companion object {
        /** Montado aqui, e não lido da resposta: o app só abre a página do próprio projeto. */
        fun pagina(versao: String) = "https://github.com/$REPOSITORIO/releases/tag/v$versao"
    }
}

/** O começo de uma resposta, até o [limite]: nenhum servidor enche a memória do celular. */
internal fun InputStream.lerAte(limite: Int): ByteArray {
    val saida = ByteArrayOutputStream()
    val pedaco = ByteArray(16 * 1024)
    while (saida.size() < limite) {
        val n = read(pedaco)
        if (n < 0) break
        saida.write(pedaco, 0, n)
    }
    return saida.toByteArray()
}
