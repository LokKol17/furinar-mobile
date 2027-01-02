package furinar.telas

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Os ícones do app, em 24 × 24, desenhados junto com os mockups. */
object Icones {
    private fun traco(vararg caminhos: String, espessura: Float = 1.9f) = lazy(LazyThreadSafetyMode.NONE) {
        icone { caminhos.forEach { addPath(addPathNodes(it), stroke = SolidColor(Color.White), strokeLineWidth = espessura, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) } }
    }

    private fun cheio(vararg caminhos: String) = lazy(LazyThreadSafetyMode.NONE) {
        icone { caminhos.forEach { addPath(addPathNodes(it), fill = SolidColor(Color.White)) } }
    }

    private fun icone(desenho: ImageVector.Builder.() -> Unit) =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply(desenho).build()

    private fun circulo(x: Float, y: Float, r: Float) = "M${x - r},${y}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0Z"

    private const val ESTRELA = "M12,2.8 L14.8,8.7 21.2,9.5 16.5,14 17.7,20.4 12,17.3 6.3,20.4 7.5,14 2.8,9.5 9.2,8.7Z"

    val desce by traco("M6,9 L12,15 18,9")
    val volta by traco("M15,5 L8,12 15,19")
    val mais by traco("M12,5h.01M12,12h.01M12,19h.01", espessura = 3f)
    val aleatorio by traco("M3,6h3.5c5,0 6,12 11,12H21M3,18h3.5c1.6,0 2.8,-1.2 3.8,-2.8M13.7,8.8C14.7,7.2 15.9,6 17.5,6H21M18.5,3.5 L21,6 18.5,8.5M18.5,15.5 L21,18 18.5,20.5")
    val semAleatorio by traco("M3,18h3.5c1.6,0 2.8,-1.2 3.8,-2.8M13.7,8.8C14.7,7.2 15.9,6 17.5,6H21M18.5,3.5 L21,6 18.5,8.5M4,4 L20,20")
    val compartilhar by traco(circulo(17.5f, 5.5f, 2.5f), circulo(6.5f, 12f, 2.5f), circulo(17.5f, 18.5f, 2.5f), "M8.7,10.7 L15.3,6.8M8.7,13.3 L15.3,17.2")
    private const val REPETE = "M17,2.5 L20,5.5 17,8.5M4,11.5V9.5a4,4 0 0,1 4,-4h12M7,21.5 L4,18.5 7,15.5M20,12.5v2a4,4 0 0,1 -4,4H4"
    val repetir by traco(REPETE)
    val repetirUma by traco(REPETE, "M11,10.5 L12.3,9.7V14.3")
    val lua by traco("M20,14.5A8.5,8.5 0 0,1 9.5,4a8.5,8.5 0 1,0 10.5,10.5Z")
    val letra by traco("M4,6h16M4,11h11M4,16h16M4,21h8")
    val fila by traco("M4,6h16M4,11.5h9M4,17h7M17,11v8.5M17,11 L20.5,12.5", circulo(15f, 19f, 2f))
    val saida by traco("M4,13a8,8 0 0,1 16,0M4,13v4.5A1.5,1.5 0 0,0 5.5,19H7v-6H4ZM20,13v4.5a1.5,1.5 0 0,1 -1.5,1.5H17v-6h3Z")
    val casa by traco("M4,10.5 L12,4 20,10.5V20h-5.5v-5.5h-5V20H4Z")
    val biblioteca by traco("M5,4v16M10,4v16M14.5,4.7 L19.2,19.7")
    val busca by traco(circulo(11f, 11f, 6.5f), "M20,20 L15.7,15.7")
    val ajustes by traco("M4,7h9M17,7h3M4,17h3M11,17h9", circulo(15f, 7f, 2f), circulo(9f, 17f, 2f))
    val equalizador by traco("M6,4v8M6,16v4M12,4v2M12,10v10M18,4v10M18,18v2", circulo(6f, 14f, 2f), circulo(12f, 8f, 2f), circulo(18f, 16f, 2f))
    val balao by traco("M4,5h16v11h-8.500l-4.500,4v-4H4Z")
    val carta by traco("M3.500,6h17v12.500h-17Z", "M4,7 L12,13.500 20,7")
    val arrastar by traco("M5,9h14M5,15h14")
    val ordem by traco("M4,7h14M4,12h9M4,17h5")
    val relogio by traco(circulo(12f, 12f, 8.5f), "M12,7v5.3l3.5,2")
    val onda by traco("M12,3v18M7,7v10M17,7v10M2.5,10v4M21.5,10v4")
    val nota by traco("M9,18V6 L19,4v12", circulo(6.5f, 18f, 2.5f), circulo(16.5f, 16f, 2.5f))
    val adicionar by traco("M12,5v14M5,12h14")
    val fechar by traco("M6,6 L18,18M18,6 L6,18")
    val certo by traco("M5,12.5 L10,17.5 19.5,7")
    val aSeguir by traco("M4,6h16M4,12h7M4,18h7M15,11.5 L20.5,15 15,18.5Z")
    val disco by traco(circulo(12f, 12f, 9f), circulo(12f, 12f, 2.5f))
    val pessoa by traco(circulo(12f, 8f, 4f), "M4.5,20.5c1,-4 4,-6 7.500,-6s6.500,2 7.500,6")
    val lapis by traco("M4,20l1,-4.500L16,4.500a2,2 0 0,1 3.500,3.500L8.500,19Z")
    val lixo by traco("M4,6.500h16M9,6.500V4h6v2.500M6,6.500 L7,20h10L18,6.500")
    val pasta by traco("M3,6.500a1.500,1.500 0 0,1 1.500,-1.500H9l2.500,2.500h8a1.500,1.500 0 0,1 1.500,1.500v9a1.500,1.500 0 0,1 -1.500,1.500h-15a1.500,1.500 0 0,1 -1.500,-1.500Z")
    val nuvem by traco("M7,18.500a4.500,4.500 0 0,1 -.4,-9a5.800,5.800 0 0,1 11.200,1.200a3.900,3.900 0 0,1 -.8,7.800Z")
    val baixada by traco("M12,3.500V15M7,10.500L12,15.500 17,10.500M4.500,20h15")
    val filtro by traco("M4,6h16M7,12h10M10,18h4")
    val video by traco("M4.500,5.500h15a1.500,1.500 0 0,1 1.500,1.500v10a1.500,1.500 0 0,1 -1.500,1.500h-15a1.500,1.500 0 0,1 -1.500,-1.500v-10a1.500,1.500 0 0,1 1.500,-1.500Z", "M10,9v6L15,12Z")
    val telaCheia by traco("M4,9V4h5M20,9V4h-5M4,15v5h5M20,15v5h-5")
    val telaNormal by traco("M9,4v5H4M15,4v5h5M9,20v-5H4M15,20v-5h5")
    val estrelaVazia by traco(ESTRELA)
    val estrela by cheio(ESTRELA)
    val tocar by cheio("M7,4.2v15.6c0,.9 1,1.5 1.8,1L21,13c.7,-.5 .7,-1.5 0,-2L8.8,3.2c-.8,-.5 -1.8,.1 -1.8,1Z")
    val pausar by cheio(
        "M7,4h1.6a1.5,1.5 0 0,1 1.5,1.5v13a1.5,1.5 0 0,1 -1.5,1.5h-1.600a1.5,1.5 0 0,1 -1.5,-1.5v-13a1.5,1.5 0 0,1 1.5,-1.500Z",
        "M15.4,4h1.6a1.5,1.5 0 0,1 1.5,1.5v13a1.5,1.5 0 0,1 -1.5,1.5h-1.600a1.5,1.5 0 0,1 -1.5,-1.5v-13a1.5,1.5 0 0,1 1.5,-1.500Z",
    )
    val anterior by cheio(
        "M5.200,5h.2a1.200,1.200 0 0,1 1.200,1.200v11.600a1.200,1.200 0 0,1 -1.200,1.200h-.2a1.200,1.200 0 0,1 -1.200,-1.200v-11.600a1.200,1.200 0 0,1 1.200,-1.200Z",
        "M20,6.2v11.6c0,.9 -1,1.4 -1.7,.9L9.9,13a1.2,1.2 0 0,1 0,-2l8.4,-5.7c.7,-.5 1.700,0 1.700,.9Z",
    )
    val proxima by cheio(
        "M18.600,5h.2a1.200,1.200 0 0,1 1.200,1.200v11.600a1.200,1.200 0 0,1 -1.200,1.200h-.2a1.200,1.200 0 0,1 -1.200,-1.200v-11.600a1.200,1.200 0 0,1 1.200,-1.200Z",
        "M4,6.2v11.6c0,.9 1,1.4 1.7,.9l8.4,-5.7a1.2,1.2 0 0,0 0,-2L5.700,5.300C5,4.800 4,5.300 4,6.200Z",
    )
}
