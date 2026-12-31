package furinar.biblioteca

import furinar.Preferencias
import furinar.nucleo.normalizarBusca
import furinar.servidor.Armazem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class OrdemMusicas { TITULO, ARTISTA, ALBUM, RECENTES }
enum class OrdemAlbuns { NOME, ARTISTA, ANO, RECENTES }
enum class OrdemArtistas { NOME, MUSICAS }

inline fun <reified T : Enum<T>> ordemDe(nome: String): T = enumValues<T>().find { it.name == nome } ?: enumValues<T>().first()

/** As listas da Biblioteca na ordem escolhida, prontas fora da tela para a rolagem não se perder ao voltar. */
@OptIn(ExperimentalCoroutinesApi::class)
class Ordenadas(biblioteca: Biblioteca, armazem: Armazem, preferencias: Preferencias, private val escopo: CoroutineScope) {
    private val origem = preferencias.origem.fluxo.map { ordemDe<Origem>(it) }

    /** "No celular" inclui o que foi baixado do servidor. */
    private val escolhidas = combine(biblioteca.faixas, origem, armazem.guardadas) { faixas, de, guardadas ->
        when (de) {
            Origem.TUDO -> faixas
            Origem.CELULAR -> faixas?.filter { it.noCelular || guardadas[it.remota?.id]?.completa == true }
            Origem.SERVIDOR -> faixas?.filter { it.remota != null }
        }
    }.distinctUntilChanged()

    private fun <T> agrupadas(todas: Flow<List<T>>, agrupar: (List<Faixa>) -> List<T>): Flow<List<T>> =
        origem.distinctUntilChanged().flatMapLatest { if (it == Origem.TUDO) todas else escolhidas.map { l -> agrupar(l.orEmpty()) } }

    /** `null` enquanto a primeira lista não fica pronta. */
    val musicas = juntar(escolhidas, preferencias.ordemMusicas.fluxo) { faixas, ordem ->
        faixas?.let { l ->
            when (ordemDe<OrdemMusicas>(ordem)) {
                OrdemMusicas.TITULO -> l
                OrdemMusicas.ARTISTA -> l.porTexto({ it.artista }, compareBy({ it.album.orEmpty() }, { it.numero }))
                OrdemMusicas.ALBUM -> l.porTexto({ it.album }, compareBy({ it.albumChave }, { it.numero }))
                OrdemMusicas.RECENTES -> l.sortedByDescending { it.adicionada }
            }
        }
    }
    val albuns = juntar(agrupadas(biblioteca.albuns, ::agruparAlbuns), preferencias.ordemAlbuns.fluxo) { l, ordem ->
        when (ordemDe<OrdemAlbuns>(ordem)) {
            OrdemAlbuns.NOME -> l
            OrdemAlbuns.ARTISTA -> l.porTexto({ it.artista }, compareBy { it.ano })
            OrdemAlbuns.ANO -> l.sortedByDescending { it.ano }
            OrdemAlbuns.RECENTES -> l.sortedByDescending { a -> a.faixas.maxOf { it.adicionada } }
        }
    }
    val artistas = juntar(agrupadas(biblioteca.artistas, ::agruparArtistas), preferencias.ordemArtistas.fluxo) { l, ordem ->
        when (ordemDe<OrdemArtistas>(ordem)) {
            OrdemArtistas.NOME -> l
            OrdemArtistas.MUSICAS -> l.sortedByDescending { it.faixas.size }
        }
    }

    val generos = agrupadas(biblioteca.generos, ::agruparGeneros).flowOn(Dispatchers.Default).stateIn(escopo, SharingStarted.Lazily, null)

    private fun <T, R> juntar(lista: Flow<T>, ordem: Flow<String>, conta: (T, String) -> R): StateFlow<R?> =
        combine(lista, ordem, conta).flowOn(Dispatchers.Default).stateIn(escopo, SharingStarted.Lazily, null)
}

/** Sem ligar para acento e caixa; quem não tem o texto vai para o fim. */
private fun <T> List<T>.porTexto(texto: (T) -> String?, desempate: Comparator<T>): List<T> =
    map { texto(it)?.let(::normalizarBusca) to it }
        .sortedWith(compareBy<Pair<String?, T>> { it.first == null }.thenBy { it.first }.thenBy(desempate) { it.second })
        .map { it.second }
