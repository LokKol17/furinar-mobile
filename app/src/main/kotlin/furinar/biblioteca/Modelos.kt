package furinar.biblioteca

import android.net.Uri
import androidx.compose.runtime.Immutable
import furinar.nucleo.normalizarBusca

private const val DO_SERVIDOR = "srv:"
/** Um arquivo que outro app mandou abrir e que não está na biblioteca. */
internal const val DE_FORA = "fora:"

/** A chave de uma faixa ou playlist do servidor. */
fun chaveDoServidor(id: String) = DO_SERVIDOR + id

/** O que o Furinar sabe de uma faixa que está no servidor. */
@Immutable
data class Remota(val id: String, val tamanho: Long, val capa: String?, val ganho: Float?)

/** Uma música (ou vídeo), do celular ou do servidor. */
@Immutable
data class Faixa(
    /**
     * O que o Furinar usa para guardar favorita, contagem e playlist: o caminho
     * do arquivo, `srv:<id>`, ou `vid:<documento>` num vídeo. O id do Android muda se o índice dele for refeito.
     */
    val chave: String,
    val uri: Uri,
    val titulo: String,
    val artista: String?,
    val album: String?,
    val albumChave: String,
    /** Disco × 1000 + número. */
    val numero: Int,
    val ano: Int,
    val duracaoMs: Long,
    /** Em segundos, como o Android guarda. */
    val adicionada: Long,
    val modificada: Long,
    /** Se também está no servidor; numa faixa só do servidor, sempre. */
    val remota: Remota? = null,
    val video: Boolean = false,
    val generos: List<String> = emptyList(),
) {
    val noCelular get() = !chave.startsWith(DO_SERVIDOR)
    /** Só para tocar agora: não entra em favoritas, playlists nem contagem. */
    val deFora get() = chave.startsWith(DE_FORA)
    val pasta: String get() = chave.substringBeforeLast('/', "")
    val busca: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        normalizarBusca("$titulo ${artista.orEmpty()} ${album.orEmpty()}")
    }
}

@Immutable
data class Album(val chave: String, val nome: String, val artista: String?, val ano: Int, val faixas: List<Faixa>) {
    val busca: String by lazy(LazyThreadSafetyMode.PUBLICATION) { normalizarBusca("$nome ${artista.orEmpty()}") }
}

@Immutable
data class Artista(val nome: String, val faixas: List<Faixa>) {
    val busca: String by lazy(LazyThreadSafetyMode.PUBLICATION) { normalizarBusca(nome) }
}

/** [chave] junta as grafias; [nome] é a mais comum delas. */
@Immutable
data class Genero(val chave: String, val nome: String, val faixas: List<Faixa>)

/** `loc:<número>` para as do celular, `srv:<id>` para as do servidor. */
@Immutable
data class Playlist(val id: String, val nome: String, val chaves: List<String>, val soLeitura: Boolean = false) {
    val doServidor get() = id.startsWith(DO_SERVIDOR)
}

/** Quantas vezes tocou e quando foi a última (em milissegundos). */
@Immutable
data class Escuta(val vezes: Int, val ultima: Long)

/** O que o usuário acha de uma música no aleatório; o normal não é guardado. */
const val FORA_DO_ALEATORIO = -1
const val TOCAR_MAIS = 1

/** Ao pôr faixas numa playlist. */
enum class Adicao { FEITA, JA_ESTAVA, SO_NO_CELULAR }

enum class Origem { TUDO, CELULAR, SERVIDOR }
