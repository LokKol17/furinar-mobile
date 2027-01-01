package furinar.telas

import androidx.compose.runtime.Immutable
import furinar.biblioteca.Biblioteca
import furinar.biblioteca.Escuta
import furinar.biblioteca.Faixa
import furinar.biblioteca.agruparDecadas
import furinar.biblioteca.agruparGeneros
import furinar.biblioteca.chaveDoServidor
import furinar.nucleo.OURO
import furinar.nucleo.coresLadoALado
import furinar.nucleo.sorteDoDia
import furinar.servidor.Armazem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private const val DIA_MS = 86_400_000L
private const val ESQUECIDA_MS = 30 * DIA_MS
private const val NOVAS = 100
private const val MAIS_TOCADAS = 100
/** Embaralhar menos que isto não tem graça. */
private const val MINIMO = 3
/** Um gênero que é quase a biblioteca inteira é o mesmo que embaralhar tudo. */
private const val QUASE_TUDO = .8

/** Um cartão de "Embaralhar só…". */
@Immutable
class Mistura(
    val destino: Destino,
    /** O do gênero; os outros a tela escreve no idioma dela. */
    val nome: String?,
    val faixas: List<Faixa>,
    /** As que mostram a capa no cartão, de álbuns diferentes. */
    val capas: List<Faixa>,
    val cor: Int = OURO,
)

/** O que o Início oferece. */
@Immutable
class Hoje(
    val novas: List<Faixa> = emptyList(),
    val esquecidas: List<Faixa> = emptyList(),
    val misturas: List<Mistura> = emptyList(),
)

/** Monta o Início fora da tela, para ele já estar pronto quando ela aparece. */
class Vitrine(biblioteca: Biblioteca, armazem: Armazem, escopo: CoroutineScope) {
    private class Porte(val faixas: List<Faixa>) {
        val porChave = faixas.associateBy { it.chave }
        val generos = agruparGeneros(faixas)
        val decadas = agruparDecadas(faixas)
    }

    val hoje: StateFlow<Hoje> = combine(
        biblioteca.faixas.map { Porte(it.orEmpty()) },
        biblioteca.favoritas,
        biblioteca.escutas,
        armazem.guardadas.map { g -> g.filterValues { it.fixada }.keys }.distinctUntilChanged(),
    ) { porte, favoritas, escutas, baixadas -> montar(porte, favoritas, escutas, baixadas, System.currentTimeMillis()) }
        .flowOn(Dispatchers.Default)
        .stateIn(escopo, SharingStarted.Lazily, Hoje())

    private fun montar(p: Porte, favoritas: Set<String>, escutas: Map<String, Escuta>, baixadas: Set<String>, agora: Long): Hoje {
        val dia = agora / DIA_MS
        val novas = p.faixas.sortedByDescending { it.adicionada }.take(NOVAS)
        val esquecidas = p.faixas.filter { agora - (escutas[it.chave]?.ultima ?: 0) > ESQUECIDA_MS }.sortedBy { sorteDoDia(it.chave, dia) }
        val tocadas = escutas.entries.sortedWith(compareBy({ -it.value.vezes }, { -it.value.ultima }))
            .asSequence().mapNotNull { p.porChave[it.key] }.take(MAIS_TOCADAS).toList()

        fun mistura(destino: Destino, faixas: List<Faixa>, nome: String? = null): Mistura? {
            if (faixas.size < MINIMO) return null
            val capas = faixas.sortedBy { sorteDoDia("$destino ${it.chave}", dia) }.distinctBy { if (it.album != null) it.albumChave else it.chave }.take(3)
            return Mistura(destino, nome, faixas, capas)
        }
        val cabe = p.faixas.size * QUASE_TUDO
        val generos = p.generos.asSequence().filter { it.faixas.size <= cabe }.take(4).mapNotNull { mistura(Destino.DoGenero(it.chave), it.faixas, it.nome) }.toList()
        val decadas = p.decadas.entries.filter { it.value.size <= cabe }.sortedByDescending { it.value.size }.take(2).mapNotNull { mistura(Destino.DaDecada(it.key), it.value) }
        val misturas = listOfNotNull(
            mistura(Destino.Favoritas, favoritas.mapNotNull(p.porChave::get)),
            generos.getOrNull(0), decadas.getOrNull(0),
            mistura(Destino.MaisTocadas, tocadas),
            generos.getOrNull(1), decadas.getOrNull(1), generos.getOrNull(2), generos.getOrNull(3),
            mistura(Destino.Esquecidas, esquecidas).takeIf { esquecidas.size <= cabe },
            mistura(Destino.Novas, novas).takeIf { novas.size <= cabe },
            mistura(Destino.Baixadas, baixadas.mapNotNull { p.porChave[chaveDoServidor(it)] }),
        )
        val cores = coresLadoALado(misturas.map { it.destino.toString() })
        return Hoje(novas, esquecidas, misturas.mapIndexed { i, m -> if (m.destino == Destino.Favoritas) m else Mistura(m.destino, m.nome, m.faixas, m.capas, cores[i]) })
    }
}
