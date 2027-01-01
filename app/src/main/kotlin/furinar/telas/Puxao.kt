package furinar.telas

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Quanto o dedo puxou algo para fora do lugar. O movimento vale na hora, e só a
 * volta é animada: se cada movimento fosse agendado, um atrasado cancelaria a
 * volta, e a capa ficaria parada no meio do caminho.
 */
@Stable
class Puxao(private val escopo: CoroutineScope, private val minimo: Float) {
    var valor by mutableFloatStateOf(0f)
        private set
    private var puxado = 0f
    private var volta: Job? = null

    fun mover(quanto: Float) {
        volta?.cancel()
        puxado += quanto
        valor = (valor + quanto).coerceAtLeast(minimo)
    }

    /** Devolve ao lugar e diz quanto este gesto puxou, sem o que sobrou do anterior. */
    fun soltar(): Float {
        volta?.cancel()
        volta = escopo.launch { animate(valor, 0f) { x, _ -> valor = x } }
        return puxado.also { puxado = 0f }
    }
}

@Composable
fun lembrarPuxao(minimo: Float = Float.NEGATIVE_INFINITY): Puxao {
    val escopo = rememberCoroutineScope()
    return remember { Puxao(escopo, minimo) }
}
