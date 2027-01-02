package furinar.telas

import androidx.compose.runtime.Immutable
import furinar.biblioteca.Biblioteca
import furinar.biblioteca.Escuta
import furinar.biblioteca.FORA_DO_ALEATORIO
import furinar.biblioteca.Faixa
import furinar.biblioteca.agruparArtistas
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

/** Os cartões de Explorar, na Busca; com poucos gêneros e décadas, os artistas completam. */
private const val EXPLORAR = 16
private const val POUCOS = 8

/** Até [quantas] músicas de álbuns diferentes, para mostrar as capas delas. Pelo nome: o mesmo álbum pode estar no celular e no servidor. */
fun capasDe(faixas: List<Faixa>, quantas: Int): List<Faixa> =
    faixas.asSequence().distinctBy { it.album?.lowercase() ?: it.chave }.take(quantas).toList()

/** As mesmas num cartão e na página que ele abre; mudam a cada dia. */
fun capasDoDia(destino: Destino, faixas: List<Faixa>, quantas: Int, dia: Long = System.currentTimeMillis() / DIA_MS): List<Faixa> =
    capasDe(faixas.sortedBy { sorteDoDia("$destino ${it.chave}", dia) }, quantas)

/** Um cartão de "Embaralhar só…" ou de Explorar. */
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
    /** Gêneros e décadas, para a Busca antes de digitar. */
    val explorar: List<Mistura> = emptyList(),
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
        biblioteca.gostos,
    ) { porte, favoritas, escutas, baixadas, gostos -> montar(porte, favoritas, escutas, baixadas, gostos, System.currentTimeMillis()) }
        .flowOn(Dispatchers.Default)
        .stateIn(escopo, SharingStarted.Lazily, Hoje())

    private fun montar(p: Porte, favoritas: Set<String>, escutas: Map<String, Escuta>, baixadas: Set<String>, gostos: Map<String, Int>, agora: Long): Hoje {
        val dia = agora / DIA_MS
        val novas = p.faixas.sortedByDescending { it.adicionada }.take(NOVAS)
        val esquecidas = p.faixas.filter { agora - (escutas[it.chave]?.ultima ?: 0) > ESQUECIDA_MS && gostos[it.chave] != FORA_DO_ALEATORIO }.sortedBy { sorteDoDia(it.chave, dia) }
        val tocadas = escutas.entries.sortedWith(compareBy({ -it.value.vezes }, { -it.value.ultima }))
            .asSequence().mapNotNull { p.porChave[it.key] }.take(MAIS_TOCADAS).toList()

        fun mistura(destino: Destino, faixas: List<Faixa>, nome: String? = null): Mistura? {
            if (faixas.size < MINIMO) return null
            return Mistura(destino, nome, faixas, capasDoDia(destino, faixas, 3, dia))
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
        return Hoje(novas, esquecidas, colorir(misturas), colorir(explorar(p, ::mistura)))
    }

    /** Duas de gênero para cada década, das maiores para as menores. */
    private fun explorar(p: Porte, mistura: (Destino, List<Faixa>, String?) -> Mistura?): List<Mistura> {
        val generos = p.generos.take(EXPLORAR).mapNotNull { mistura(Destino.DoGenero(it.chave), it.faixas, it.nome) }.iterator()
        val decadas = p.decadas.entries.sortedByDescending { it.value.size }.mapNotNull { mistura(Destino.DaDecada(it.key), it.value, null) }.iterator()
        val lista = ArrayList<Mistura>()
        while (lista.size < EXPLORAR && (generos.hasNext() || decadas.hasNext())) {
            repeat(2) { if (generos.hasNext()) lista += generos.next() }
            if (decadas.hasNext()) lista += decadas.next()
        }
        if (lista.size < POUCOS) {
            lista += agruparArtistas(p.faixas).sortedByDescending { it.faixas.size }.take(POUCOS - lista.size)
                .mapNotNull { mistura(Destino.DoArtista(it.nome), it.faixas, it.nome) }
        }
        return lista
    }

    private fun colorir(misturas: List<Mistura>): List<Mistura> {
        val cores = coresLadoALado(misturas.map { it.destino.toString() })
        return misturas.mapIndexed { i, m -> if (m.destino == Destino.Favoritas) m else Mistura(m.destino, m.nome, m.faixas, m.capas, cores[i]) }
    }
}
