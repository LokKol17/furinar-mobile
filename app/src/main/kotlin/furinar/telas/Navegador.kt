package furinar.telas

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import furinar.biblioteca.Faixa
import furinar.biblioteca.Playlist
import furinar.nucleo.Paleta
import furinar.nucleo.Periodo

enum class Aba { INICIO, BIBLIOTECA, BUSCAR }

sealed interface Destino {
    data class DoAlbum(val chave: String) : Destino
    data class DoArtista(val nome: String) : Destino
    data class DaPlaylist(val id: String) : Destino
    data class DoGenero(val chave: String) : Destino
    data class DaDecada(val ano: Int) : Destino
    data object Favoritas : Destino
    data object MaisTocadas : Destino
    data object Baixadas : Destino
    data object Videos : Destino
    /** As adicionadas por último. */
    data object Novas : Destino
    /** As que não tocam há um mês. */
    data object Esquecidas : Destino
    data object ForaDoAleatorio : Destino
    /** [periodo]: o que abre primeiro; sem ele, o mês atual. */
    data class Retrospectiva(val periodo: Periodo? = null) : Destino
    data object Configuracoes : Destino
    data object Servidor : Destino
    /** Last.fm e ListenBrainz. */
    data object Contas : Destino
    /** O pedido de acesso às músicas do celular, para quem começou só com o servidor. */
    data object Permissao : Destino
}

/** O que sobe por cima da tela. */
sealed interface Folha {
    /** [playlist]: de onde a faixa foi aberta, para poder tirá-la de lá. */
    data class DaFaixa(val faixa: Faixa, val playlist: Playlist? = null) : Folha
    data class DoGrupo(val nome: String, val faixas: List<Faixa>, val playlist: Playlist? = null) : Folha
    data class EscolherPlaylist(val faixas: List<Faixa>) : Folha
    data class NovaPlaylist(val faixas: List<Faixa>) : Folha
    data class RenomearPlaylist(val playlist: Playlist) : Folha
    data class ApagarPlaylist(val playlist: Playlist) : Folha
    data class OrdenarPlaylist(val playlist: Playlist) : Folha
    data object Fila : Folha
    data object Dormir : Folha
    /** Equalizador e velocidade. */
    data object Som : Folha
    data object SairDoServidor : Folha
    data object Opiniao : Folha
    data object ApagarHistorico : Folha
}

/** Onde o usuário está no app. */
@Stable
class Navegador {
    var aba by mutableStateOf(Aba.INICIO)
    val pilha = mutableStateListOf<Destino>()
    var player by mutableStateOf(false)
    var verLetra by mutableStateOf(false)
    /** Pedida pelo botão; com o celular deitado, a tela cheia vem sozinha. */
    var telaCheia by mutableStateOf(false)
    /** Saiu da tela cheia com o celular deitado: não volta até ficar em pé. */
    var semCheia by mutableStateOf(false)
    var folha by mutableStateOf<Folha?>(null)
    /** O convite para contar o que acha do app está à vista no Início. */
    var convite by mutableStateOf(false)
    /** Sobe quando o histórico é apagado, para a retrospectiva se refazer. */
    var historicoMudou by mutableIntStateOf(0)
    /** Se o Android deixa ler as músicas do celular. */
    var permitido by mutableStateOf(false)
    val recados = SnackbarHostState()
    /** O palco do Início está à vista: ele já tem os controles, e o player pequeno sai. */
    var palcoNaTela by mutableStateOf(true)
    /** A música que o Início mostra para quem ainda não ouviu nada. */
    var sorteada by mutableStateOf<Faixa?>(null)

    /** As cores das páginas já abertas, tiradas das capas delas. Com a página à vista, o app as usa. */
    val paletas = mutableStateMapOf<Destino, Paleta>()

    val podeVoltar get() = player || pilha.isNotEmpty() || aba != Aba.INICIO

    fun abrir(destino: Destino) {
        player = false
        folha = null
        if (pilha.lastOrNull() != destino) pilha += destino
    }

    /** O recado mais novo toma o lugar do anterior, em vez de esperar a vez. */
    suspend fun recado(texto: String, acao: String? = null, aoAgir: () -> Unit = {}) {
        recados.currentSnackbarData?.dismiss()
        val r = recados.showSnackbar(texto, acao, duration = if (acao == null) SnackbarDuration.Short else SnackbarDuration.Long)
        if (r == SnackbarResult.ActionPerformed) aoAgir()
    }

    fun sairDaTelaCheia() {
        telaCheia = false
        semCheia = true
    }

    fun irPara(nova: Aba) {
        pilha.clear()
        aba = nova
    }

    fun voltar() {
        when {
            player -> player = false
            pilha.isNotEmpty() -> pilha.removeAt(pilha.lastIndex)
            else -> aba = Aba.INICIO
        }
    }
}
