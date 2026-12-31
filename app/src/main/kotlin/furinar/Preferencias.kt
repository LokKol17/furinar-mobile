package furinar

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Uma preferência: lê e observa por `fluxo`, muda por `valor`. */
class Preferencia<T>(inicial: T, private val gravar: (T) -> Unit) {
    private val estado = MutableStateFlow(inicial)
    val fluxo: StateFlow<T> = estado.asStateFlow()
    var valor: T
        get() = estado.value
        set(novo) {
            if (novo == estado.value) return
            estado.value = novo
            gravar(novo)
        }
}

class Preferencias(contexto: Context) {
    private val sp = contexto.getSharedPreferences("furinar", Context.MODE_PRIVATE)

    val letrasDaInternet = logica("letras_da_internet", true)
    val nivelarVolume = logica("nivelar_volume", true)
    /** Pasta escolhida para os `.lrc` (uma árvore do seletor de documentos), ou vazio. */
    val pastaDeLetras = texto("pasta_de_letras", "")
    val pastasExcluidas = Preferencia(sp.getStringSet("pastas_excluidas", null)?.toSet() ?: emptySet()) { novo ->
        sp.edit { putStringSet("pastas_excluidas", novo) }
    }
    /** Pastas escolhidas para os vídeos (árvores do seletor de documentos). */
    val pastasDeVideo = Preferencia(sp.getStringSet("pastas_de_video", null)?.toSet() ?: emptySet()) { novo ->
        sp.edit { putStringSet("pastas_de_video", novo) }
    }
    val letraNoVideo = logica("letra_no_video", true)
    val ordemMusicas = texto("ordem_musicas", "")
    val ordemAlbuns = texto("ordem_albuns", "")
    val ordemArtistas = texto("ordem_artistas", "")

    /** De onde são as listas da Biblioteca: o nome de uma [furinar.biblioteca.Origem]. */
    val origem = texto("origem", "")

    /** Quanto as músicas do servidor já ouvidas podem ocupar. */
    val limiteMb = numero("limite_mb", 2_000)
    /** Trazer a próxima música do servidor também em rede paga por uso. */
    val adiantarNosDados = logica("adiantar_nos_dados", true)
    val avisarServidor = logica("avisar_servidor", true)
    /** Segundos de transição entre as músicas; 0 = sem. */
    val transicao = numero("transicao", 0)

    val eqLigado = logica("eq_ligado", false)
    /** Os dB de cada faixa, como [furinar.nucleo.escreverEq] os escreve. */
    val eqGanhos = texto("eq_ganhos", "")
    /** A tela não apaga com a letra sincronizada aberta e tocando. */
    val telaAcesa = logica("tela_acesa", false)

    val aleatorio = logica("aleatorio", false)
    val repetir = texto("repetir", "")
    val pediuPermissao = logica("pediu_permissao", false)

    /** Já houve uma fila, que pode ser retomada. */
    val temFila get() = sp.contains("fila_indice")
    fun esquecerFila() = sp.edit { remove("fila_indice") }
    var filaIndice: Int
        get() = sp.getInt("fila_indice", 0)
        set(v) = sp.edit { putInt("fila_indice", v) }
    var filaPosicaoMs: Long
        get() = sp.getLong("fila_posicao", 0)
        set(v) = sp.edit { putLong("fila_posicao", v) }

    private fun logica(chave: String, padrao: Boolean) = nova(sp.getBoolean(chave, padrao)) { putBoolean(chave, it) }
    private fun numero(chave: String, padrao: Int) = nova(sp.getInt(chave, padrao)) { putInt(chave, it) }
    private fun texto(chave: String, padrao: String) = nova(sp.getString(chave, padrao)!!) { putString(chave, it) }
    private fun <T> nova(inicial: T, por: SharedPreferences.Editor.(T) -> Unit) =
        Preferencia(inicial) { sp.edit { por(it) } }
}
