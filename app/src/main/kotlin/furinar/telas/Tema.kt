package furinar.telas

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import furinar.R
import furinar.nucleo.OURO
import furinar.nucleo.Paleta

/** As cores da capa atual, passando de uma para outra. Ler na fase de desenho evita refazer a tela. */
@Stable
class Cores(private val estados: List<State<Color>>) {
    val alto get() = estados[0].value
    val fundo get() = estados[1].value
    val agua get() = estados[2].value
    val fundoAgua get() = estados[3].value
    val chapa get() = estados[4].value
    val acento get() = estados[5].value
    val sobreAcento get() = estados[6].value
    val texto get() = estados[7].value
    val suave get() = texto.copy(alpha = .68f)
    val fraco get() = texto.copy(alpha = .38f)
}

val Ouro = Color(OURO)

val LocalCores = staticCompositionLocalOf<Cores> { error("fora do Tema") }

@OptIn(ExperimentalTextApi::class)
val Familjen = FontFamily(
    listOf(400, 600, 700).map {
        Font(R.font.familjen, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    },
)

val TituloTela = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 32.sp, letterSpacing = (-.015).em)
val TituloFaixa = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 29.sp, letterSpacing = (-.01).em)
val TituloSecao = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 21.sp)

@Composable
fun Tema(paleta: Paleta, conteudo: @Composable () -> Unit) {
    @Composable
    fun cor(argb: Int) = animateColorAsState(Color(argb), tween(700), label = "cor")
    val estados = with(paleta) {
        listOf(cor(alto), cor(fundo), cor(agua), cor(fundoAgua), cor(chapa), cor(acento), cor(sobreAcento), cor(texto))
    }
    val cores = remember { Cores(estados) }
    val texto = Color(paleta.texto)
    val chapa = Color(paleta.chapa)
    val esquema = remember(paleta) {
        darkColorScheme(
            primary = Color(paleta.acento), onPrimary = Color(paleta.sobreAcento),
            secondary = Color(paleta.acento), onSecondary = Color(paleta.sobreAcento),
            primaryContainer = chapa, onPrimaryContainer = texto,
            secondaryContainer = chapa, onSecondaryContainer = texto,
            background = Color(paleta.fundo), onBackground = texto,
            surface = Color(paleta.fundo), onSurface = texto, onSurfaceVariant = texto.copy(alpha = .68f),
            surfaceVariant = chapa, surfaceContainerLow = Color(paleta.agua), surfaceContainer = chapa,
            surfaceContainerHigh = chapa, surfaceContainerHighest = chapa,
            outline = texto.copy(alpha = .4f), outlineVariant = texto.copy(alpha = .16f),
        )
    }
    MaterialTheme(colorScheme = esquema) {
        CompositionLocalProvider(
            LocalCores provides cores,
            LocalContentColor provides texto,
            LocalTextStyle provides TextStyle(fontSize = 16.sp),
            content = conteudo,
        )
    }
}
