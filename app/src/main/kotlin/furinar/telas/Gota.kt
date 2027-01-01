package furinar.telas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import furinar.biblioteca.Faixa
import furinar.nucleo.tonsDaGota

/** O quadrado em que o desenho foi pensado. */
private const val LADO = 412f
private const val ACHATADO = .3f
private val RAIOS = floatArrayOf(300f, 236f, 178f, 126f, 80f, 40f)
/** A gota do Furinar, a mesma da barra de progresso. */
const val FORMA_DA_GOTA = "M0,-19C5,-10 9.5,-5 9.5,1.5a9.5,9.5 0 0,1 -19,0C-9.5,-5 -5,-10 0,-19Z"

/** O desenho de uma música sem capa: uma gota caindo na água, numa cor tirada do [nome] dela. */
class Gota(nome: String) {
    private val tons = tonsDaGota(nome)
    private val tinta = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 2.5f }
    private val fundo = Paint().apply { shader = LinearGradient(0f, 0f, 0f, LADO, tons.alto, tons.baixo, Shader.TileMode.CLAMP) }
    private val forma = PathParser().parsePathString(FORMA_DA_GOTA).toPath().asAndroidPath()

    /** Cobre a área toda; o que não é quadrado corta as sobras. */
    private fun pintar(tela: Canvas, largura: Float, altura: Float) {
        val escala = maxOf(largura, altura) / LADO
        tela.save()
        tela.clipRect(0f, 0f, largura, altura)
        tela.translate((largura - LADO * escala) / 2, (altura - LADO * escala) / 2)
        tela.scale(escala, escala)
        tela.drawRect(0f, 0f, LADO, LADO, fundo)
        RAIOS.forEachIndexed { i, r ->
            val (meio, borda) = tons.aneis[i]
            tinta.style = Paint.Style.FILL
            tinta.color = meio
            tela.drawOval(206 - r, 292 - r * ACHATADO, 206 + r, 292 + r * ACHATADO, tinta)
            tinta.style = Paint.Style.STROKE
            tinta.color = borda
            tela.drawOval(206 - r, 292 - r * ACHATADO, 206 + r, 292 + r * ACHATADO, tinta)
        }
        tela.translate(206f, 196f)
        tela.scale(3.3f, 3.3f)
        tinta.style = Paint.Style.FILL
        tinta.color = tons.gota
        tela.drawPath(forma, tinta)
        tela.restore()
    }

    fun imagem(largura: Int, altura: Int = largura): Bitmap =
        Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888).also { pintar(Canvas(it), largura.toFloat(), altura.toFloat()) }
}

val Faixa.gota get() = Gota("$titulo ${artista.orEmpty()}")
