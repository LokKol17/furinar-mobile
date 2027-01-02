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

    /** O reflexo da capa balança com o grave da música. */
    val aguaNaBatida = logica("agua_na_batida", true)

    /** No fim da fila, segue com músicas parecidas. */
    val continuarTocando = logica("continuar_tocando", true)

    /** Perguntar ao GitHub se saiu uma versão nova. */
    val avisarVersao = logica("avisar_versao", true)
    /** A mais nova que o GitHub mostrou. */
    val versaoVista = texto("versao_vista", "")
    /** A que o usuário mandou parar de mostrar no início. */
    val versaoDispensada = texto("versao_dispensada", "")

    /** O convite para contar o que acha do app já apareceu; é um só. */
    val convidou = logica("convidou", false)

    /** A última retrospectiva oferecida no Início e já aberta ou dispensada. */
    val retroVista = texto("retro_vista", "")

    /** As últimas buscas, uma por linha, da mais nova para a mais antiga. Só neste celular. */
    val buscas = texto("buscas", "")

    val aleatorio = logica("aleatorio", false)
    val repetir = texto("repetir", "")
    val pediuPermissao = logica("pediu_permissao", false)

    private val logicasDaCopia = mapOf(
        "letras_da_internet" to letrasDaInternet, "nivelar_volume" to nivelarVolume, "letra_no_video" to letraNoVideo,
        "adiantar_nos_dados" to adiantarNosDados, "avisar_servidor" to avisarServidor, "eq_ligado" to eqLigado,
        "tela_acesa" to telaAcesa, "continuar_tocando" to continuarTocando,
        "avisar_versao" to avisarVersao, "agua_na_batida" to aguaNaBatida,
    )
    private val textosDaCopia = mapOf(
        "ordem_musicas" to ordemMusicas, "ordem_albuns" to ordemAlbuns, "ordem_artistas" to ordemArtistas, "origem" to origem, "eq_ganhos" to eqGanhos,
    )

    /** Os ajustes que fazem sentido em outro celular: sem pastas, contas nem permissões. */
    fun copiar(): Map<String, Any> =
        logicasDaCopia.mapValues { it.value.valor } + textosDaCopia.mapValues { it.value.valor } + ("transicao" to transicao.valor) + ("limite_mb" to limiteMb.valor)

    /** Põe os de uma cópia; o que não serve é ignorado. */
    fun repor(ajustes: Map<String, Any>) {
        logicasDaCopia.forEach { (k, p) -> (ajustes[k] as? Boolean)?.let { p.valor = it } }
        textosDaCopia.forEach { (k, p) -> (ajustes[k] as? String)?.let { p.valor = it } }
        (ajustes["transicao"] as? Int)?.takeIf { it in 0..10 }?.let { transicao.valor = it }
        (ajustes["limite_mb"] as? Int)?.takeIf { it in 100..1_000_000 }?.let { limiteMb.valor = it }
    }

    /** Já houve uma fila, que pode ser retomada. */
    val temFila get() = sp.contains("fila_indice")
    fun esquecerFila() = sp.edit { remove("fila_indice") }
    var filaIndice: Int
        get() = sp.getInt("fila_indice", 0)
        set(v) = sp.edit { putInt("fila_indice", v) }
    var filaPosicaoMs: Long
        get() = sp.getLong("fila_posicao", 0)
        set(v) = sp.edit { putLong("fila_posicao", v) }

    var olhouVersaoEm: Long
        get() = sp.getLong("olhou_versao_em", 0)
        set(v) = sp.edit { putLong("olhou_versao_em", v) }

    private fun logica(chave: String, padrao: Boolean) = nova(sp.getBoolean(chave, padrao)) { putBoolean(chave, it) }
    private fun numero(chave: String, padrao: Int) = nova(sp.getInt(chave, padrao)) { putInt(chave, it) }
    private fun texto(chave: String, padrao: String) = nova(sp.getString(chave, padrao)!!) { putString(chave, it) }
    private fun <T> nova(inicial: T, por: SharedPreferences.Editor.(T) -> Unit) =
        Preferencia(inicial) { sp.edit { por(it) } }
}
