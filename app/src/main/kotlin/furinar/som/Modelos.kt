package furinar.som

import androidx.compose.runtime.Immutable
import furinar.biblioteca.Faixa

enum class Repetir { NAO, TUDO, UMA }

sealed interface Sono {
    /** Hora de parar, no relógio que não volta (`SystemClock.elapsedRealtime`). */
    data class Ate(val fimMs: Long) : Sono
    data object FimDaFaixa : Sono
}

sealed interface Aviso {
    data class NaoTocou(val titulo: String) : Aviso
    /** Várias faixas seguidas falharam: parou de tentar. */
    data object Desistiu : Aviso
    data object SemRede : Aviso
    /** O servidor não aceita mais a conta. */
    data object SemLogin : Aviso
}

/** Um lugar na fila. A mesma faixa pode aparecer mais de uma vez; a `chave` não. */
@Immutable
data class NaFila(
    val chave: Long,
    val faixa: Faixa,
    /** Lugar antes do aleatório. */
    val original: Int,
    /** Posta pelo app para a música não parar. */
    val sugerida: Boolean = false,
)

/** A fila como estava, para desfazer uma troca. */
class Foto(val fila: List<NaFila>, val posicao: Int, val posicaoMs: Long, val aleatorio: Boolean, val tocando: Boolean)

@Immutable
data class Estado(
    val faixa: Faixa? = null,
    val tocando: Boolean = false,
    /** Quer tocar, mas ainda espera o som chegar. */
    val carregando: Boolean = false,
    val duracaoMs: Long = 0,
    val aleatorio: Boolean = false,
    val repetir: Repetir = Repetir.NAO,
    /** Na ordem em que toca. */
    val fila: List<NaFila> = emptyList(),
    val posicao: Int = 0,
    val sono: Sono? = null,
    val velocidade: Float = 1f,
    val etiquetas: Etiquetas? = null,
    /** Largura ÷ altura do vídeo, ou 0 se não há um. */
    val proporcao: Float = 0f,
    /** É um vídeo, mas o celular não sabe decodificar a imagem dele: fica só o som. */
    val semImagem: Boolean = false,
)
