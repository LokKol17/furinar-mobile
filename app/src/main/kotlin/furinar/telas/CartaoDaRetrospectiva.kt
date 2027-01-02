package furinar.telas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import furinar.R
import furinar.biblioteca.Faixa
import furinar.biblioteca.lerCapa
import furinar.biblioteca.semHardware
import furinar.nucleo.Paleta
import furinar.nucleo.Periodo
import furinar.nucleo.Posto
import furinar.nucleo.Resumo
import furinar.nucleo.corDominante
import furinar.nucleo.paletaDa
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.sin

/** O tamanho de um story: cabe em pé na tela de qualquer celular. */
private const val LARGURA = 1080
private const val ALTURA = 1920
private const val LINHA_DAGUA = 700f
private const val MARGEM = 76f
private const val NO_CARTAO = 5
private const val ENDERECO = "lokkol17.github.io/furinar"

/** "janeiro de 2027" ou "2027", na língua dos textos do app. */
fun nomeDoPeriodo(contexto: Context, p: Periodo): String {
    val mes = p.mes ?: return "${p.ano}"
    val lingua = Locale.forLanguageTag(contexto.getString(R.string.lingua))
    return LocalDate.of(p.ano, mes, 1).format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(lingua, "MMMMyyyy"), lingua))
}

fun tempoOuvido(contexto: Context, minutos: Long): String =
    if (minutos < 60) contexto.getString(R.string.tempo_minutos, minutos.toInt())
    else contexto.getString(R.string.tempo_horas, (minutos / 60).toInt(), (minutos % 60).toInt())

/**
 * A imagem da retrospectiva, com as cores da capa da mais ouvida. [porChave]
 * acha as músicas que ainda estão na biblioteca; as outras ganham a gota. Bloqueia.
 */
fun desenharCartao(contexto: Context, periodo: Periodo, r: Resumo, porChave: Map<String, Faixa>): Pair<Bitmap, Paleta> {
    fun capaDe(p: Posto, lado: Int): Bitmap =
        (porChave[p.chave]?.let { lerCapa(contexto, it.uri, lado, grande = lado > 400) } ?: Gota("${p.titulo} ${p.artista.orEmpty()}").imagem(lado)).semHardware()

    val capa = capaDe(r.musicas.first(), LARGURA)
    val cores = paletaDa(corDominante(pixels(capa, 160)))
    val suave = ColorUtils.setAlphaComponent(cores.texto, 178)
    val familjen = contexto.resources.getFont(R.font.familjen)
    val imagem = createBitmap(LARGURA, ALTURA)
    val tela = Canvas(imagem)

    fun letra(tamanho: Float, cor: Int, titulo: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = tamanho
        color = cor
        if (titulo) {
            typeface = familjen
            fontVariationSettings = "'wght' 700"
        } else typeface = Typeface.DEFAULT
    }
    fun escrever(texto: String, x: Float, y: Float, tinta: TextPaint, ate: Float = LARGURA - MARGEM) =
        tela.drawText(TextUtils.ellipsize(texto, tinta, ate - x, TextUtils.TruncateAt.END).toString(), x, y, tinta)

    tela.drawColor(cores.fundo)
    tela.drawBitmap(capa, null, recorte(capa, RectF(0f, 0f, LARGURA.toFloat(), LINHA_DAGUA + 60)), Paint(Paint.FILTER_BITMAP_FLAG))

    // A água, com a capa de ponta-cabeça sumindo nela
    val onda = Path()
    for (i in 0..120) {
        val u = i / 120f
        val y = LINHA_DAGUA - 34 * (.5f + .36f * sin(u * 8 + periodo.hashCode() % 7) + .14f * sin(u * 23))
        if (i == 0) onda.moveTo(0f, y) else onda.lineTo(LARGURA * u, y)
    }
    val corpo = Path(onda).apply {
        lineTo(LARGURA.toFloat(), ALTURA.toFloat())
        lineTo(0f, ALTURA.toFloat())
        close()
    }
    tela.withSave {
        clipPath(corpo)
        drawColor(cores.agua)
        withSave {
            scale(1f, -1f, 0f, LINHA_DAGUA)
            drawBitmap(capa, null, recorte(capa, RectF(0f, 0f, LARGURA.toFloat(), LINHA_DAGUA + 60)), Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 110 })
        }
        val fundo = Paint().apply {
            shader = LinearGradient(
                0f, LINHA_DAGUA - 60, 0f, LINHA_DAGUA + 420,
                ColorUtils.setAlphaComponent(cores.agua, 90), cores.fundoAgua, Shader.TileMode.CLAMP,
            )
        }
        drawRect(0f, 0f, LARGURA.toFloat(), ALTURA.toFloat(), fundo)
    }
    tela.drawPath(onda, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 7f; color = cores.acento })

    val titulo = contexto.getString(R.string.meu_periodo, nomeDoPeriodo(contexto, periodo))
    val doTitulo = letra(92f, cores.texto, titulo = true)
    while (doTitulo.measureText(titulo) > LARGURA - 2 * MARGEM && doTitulo.textSize > 50) doTitulo.textSize -= 2
    escrever(titulo, MARGEM, 832f, doTitulo)
    val musicas = contexto.resources.getQuantityString(R.plurals.n_musicas, r.distintas, r.distintas)
    escrever(contexto.getString(R.string.tempo_e_musicas, tempoOuvido(contexto, r.minutos), musicas), MARGEM, 900f, letra(46f, cores.acento))

    var y = 1010f
    r.artistas.firstOrNull()?.let { (quem, _) ->
        escrever(contexto.getString(R.string.quem_mais_ouvi), MARGEM, y, letra(36f, suave))
        escrever(quem, MARGEM, y + 62, letra(60f, cores.texto, titulo = true))
        y += 122
    }
    val vezes = letra(42f, cores.acento)
    r.musicas.take(NO_CARTAO).forEach { p ->
        val quadro = RectF(MARGEM, y, MARGEM + 96, y + 96)
        val pequena = capaDe(p, 192)
        tela.drawRoundRect(quadro, 16f, 16f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(pequena, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                val onde = recorte(pequena, quadro)
                setLocalMatrix(Matrix().apply { setRectToRect(RectF(0f, 0f, pequena.width.toFloat(), pequena.height.toFloat()), onde, Matrix.ScaleToFit.FILL) })
            }
        })
        val quantas = contexto.getString(R.string.n_vezes, p.vezes)
        val x = LARGURA - MARGEM - vezes.measureText(quantas)
        tela.drawText(quantas, x, y + 62, vezes)
        escrever(p.titulo, MARGEM + 124, y + 42, letra(42f, cores.texto), x - 28)
        escrever(p.artista ?: contexto.getString(R.string.artista_desconhecido), MARGEM + 124, y + 86, letra(33f, suave), x - 28)
        y += 122
    }

    tela.withTranslation(MARGEM + 20, ALTURA - 84f) {
        scale(2.1f, 2.1f)
        drawPath(PathParser().parsePathString(FORMA_DA_GOTA).toPath().asAndroidPath(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cores.acento })
    }
    escrever("Furinar", MARGEM + 58, ALTURA - 72f, letra(50f, cores.texto, titulo = true))
    val rodape = letra(32f, suave)
    tela.drawText(ENDERECO, LARGURA - MARGEM - rodape.measureText(ENDERECO), ALTURA - 74f, rodape)
    return imagem to cores
}

/** Onde desenhar a imagem inteira para ela cobrir [area], centrada. O que sobra sai dos lados. */
private fun recorte(imagem: Bitmap, area: RectF): RectF {
    val escala = maxOf(area.width() / imagem.width, area.height() / imagem.height)
    val w = imagem.width * escala / 2
    val h = imagem.height * escala / 2
    return RectF(area.centerX() - w, area.centerY() - h, area.centerX() + w, area.centerY() + h)
}
