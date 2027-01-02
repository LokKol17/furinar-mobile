package furinar.telas

import android.graphics.Paint
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Em quantas tiras o reflexo se dobra. */
private const val TIRAS = 28
/** Quanto o reflexo sai do lugar na batida mais forte; menos que a sobra que ele tem dos lados. */
private val ALCANCE = 15.dp
const val BRILHO_DA_BATIDA = .2f
/** Quanto dura a ondulação depois da batida, em segundos. */
private const val SOSSEGO_S = .3f
/** A água não precisa de mais que uns 30 quadros por segundo. */
private const val ENTRE_QUADROS_MS = 20L

/** O quanto a água balança. Só o desenho lê, e a tela não se refaz. */
@Stable
class Balanco {
    var forca by mutableFloatStateOf(0f)
    var fase by mutableFloatStateOf(0f)
    private val pontos = FloatArray((TIRAS + 1) * 4)
    private val tinta = Paint(Paint.FILTER_BITMAP_FLAG)

    fun desenhar(onde: DrawScope, reflexo: ImageBitmap, x: Float, y: Float, tamanho: IntSize) = with(onde) {
        val alcance = ALCANCE.toPx() * forca
        for (i in 0..TIRAS) {
            val u = i / TIRAS.toFloat()
            // Perto da superfície a água mexe menos: a onda da barra fica firme
            val dx = alcance * (.25f + .75f * u) * (.7f * sin(u * 15 - fase) + .3f * sin(u * 34 - fase * 1.7f))
            val k = i * 4
            pontos[k] = x + dx
            pontos[k + 1] = y + tamanho.height * u
            pontos[k + 2] = x + tamanho.width + dx
            pontos[k + 3] = pontos[k + 1]
        }
        drawContext.canvas.nativeCanvas.drawBitmapMesh(reflexo.asAndroidBitmap(), 1, TIRAS, pontos, 0, null, 0, tinta)
    }
}

/** Segue o grave da música enquanto ela toca com a tela à vista. Parado na economia de bateria e com as animações do Android desligadas. */
@Composable
fun lembrarBalanco(tocando: Boolean): Balanco {
    val app = lembrarApp()
    val contexto = LocalContext.current
    val dono = LocalLifecycleOwner.current
    val ligado by app.preferencias.aguaNaBatida.fluxo.collectAsStateWithLifecycle()
    val balanco = remember { Balanco() }
    LaunchedEffect(ligado, tocando) {
        val semAnimacao = Settings.Global.getFloat(contexto.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        if (!ligado || semAnimacao) {
            balanco.forca = 0f
            return@LaunchedEffect
        }
        dono.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val energia = contexto.getSystemService(PowerManager::class.java)
            if (energia.isPowerSaveMode) {
                balanco.forca = 0f
                return@repeatOnLifecycle
            }
            app.tocador.medirBatida(tocando)
            try {
                var antes = withFrameNanos { it }
                var alvo = balanco.forca
                // Na pausa, a água sossega e o laço acaba
                while (tocando || balanco.forca > 0f) {
                    delay(ENTRE_QUADROS_MS)
                    val agora = withFrameNanos { it }
                    val s = ((agora - antes) / 1e9f).coerceAtMost(.1f)
                    antes = agora
                    alvo = maxOf(if (tocando) app.tocador.batida() else 0f, alvo * exp(-s / SOSSEGO_S))
                    // Sobe em dois ou três quadros: de uma vez, pareceria um tranco
                    val nova = balanco.forca + (alvo - balanco.forca) * .6f
                    balanco.forca = if (nova < .015f) 0f else nova
                    if (balanco.forca > 0f) balanco.fase += s * 5
                }
            } finally {
                app.tocador.medirBatida(false)
            }
        }
    }
    return balanco
}
