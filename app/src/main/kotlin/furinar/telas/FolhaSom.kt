package furinar.telas

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.nucleo.EQ_PLANO
import furinar.nucleo.FAIXAS_EQ
import furinar.nucleo.LIMITE_EQ
import furinar.nucleo.arredondarEq
import furinar.nucleo.escreverEq
import furinar.nucleo.lerEq
import java.text.NumberFormat
import kotlin.math.roundToInt

private val PRONTOS = listOf(
    R.string.eq_plano to EQ_PLANO,
    R.string.eq_graves to listOf(6f, 5.5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
    R.string.eq_agudos to listOf(0f, 0f, 0f, 0f, 0f, 0f, 1.5f, 3f, 4.5f, 5f),
    R.string.eq_voz to listOf(-3f, -2.5f, -1.5f, 0f, 1.5f, 3f, 3f, 2f, 0f, -1f),
    R.string.eq_rock to listOf(4f, 3f, 1.5f, 0f, -1f, -.5f, 1f, 2.5f, 3.5f, 3.5f),
    R.string.eq_eletronica to listOf(5f, 4f, 1.5f, 0f, -1.5f, .5f, 0f, 1.5f, 3.5f, 4.5f),
    R.string.eq_acustico to listOf(2.5f, 2.5f, 1.5f, .5f, 1f, 1f, 2f, 2.5f, 2f, 1f),
    R.string.eq_baixinho to listOf(6f, 5f, 3f, 1f, 0f, 0f, .5f, 2f, 4f, 5f),
)

private val ALTURA_EQ = 184.dp

@Composable
fun nomeDoEq(ligado: Boolean, ganhos: String): String {
    val lidos = remember(ganhos) { lerEq(ganhos) }
    return stringResource(if (!ligado) R.string.eq_desligado else PRONTOS.firstOrNull { it.second == lidos }?.first ?: R.string.eq_proprio)
}

/** Equalizador e velocidade, por cima do player, para ouvir a mudança na hora. */
@Composable
fun FolhaSom() {
    val app = lembrarApp()
    val p = app.preferencias
    val estado by app.tocador.estado.collectAsStateWithLifecycle()
    val ligado by p.eqLigado.fluxo.collectAsStateWithLifecycle()
    val texto by p.eqGanhos.fluxo.collectAsStateWithLifecycle()
    val ganhos = remember(texto) { lerEq(texto) }
    fun usar(novos: List<Float>) {
        p.eqGanhos.valor = escreverEq(novos)
        p.eqLigado.valor = true
    }

    Column(Modifier.verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().toggleable(ligado, role = Role.Switch) { p.eqLigado.valor = it }.heightIn(min = 52.dp).padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.equalizador), Modifier.weight(1f).semantics { heading() }, style = TituloSecao)
            Switch(ligado, null)
        }
        Curva(ganhos, Modifier.padding(horizontal = 14.dp).alpha(if (ligado) 1f else .45f)) { i, db ->
            // Lido agora, e não da tela: dois dedos podem mexer em duas faixas
            val agora = lerEq(p.eqGanhos.valor)
            if (agora[i] != db || !ligado) usar(agora.mapIndexed { k, g -> if (k == i) db else g })
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PRONTOS.forEach { (nome, valores) -> 
                FilterChip(
                    ligado && valores == ganhos, { usar(valores) }, { Text(stringResource(nome)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        }
        Text(
            stringResource(R.string.eq_texto), Modifier.padding(horizontal = 24.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp, lineHeight = 19.sp,
        )

        val nome = stringResource(R.string.velocidade)
        val valor = "${numero(estado.velocidade, 2)}×"
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 18.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(nome, Modifier.semantics { heading() }, style = TituloSecao)
            Text(valor, Modifier.weight(1f).padding(start = 12.dp), color = MaterialTheme.colorScheme.primary, fontSize = 17.sp, style = Tabular)
            if (estado.velocidade != 1f) TextButton({ app.tocador.andar(1f) }) { Text(stringResource(R.string.velocidade_normal)) }
        }
        Slider(
            estado.velocidade, { app.tocador.andar((it * 20).roundToInt() / 20f) },
            Modifier.padding(horizontal = 24.dp).semantics { contentDescription = nome; stateDescription = valor }, valueRange = .5f..2f,
        )
    }
}

private fun numero(v: Float, casas: Int) = NumberFormat.getNumberInstance().apply { maximumFractionDigits = casas }.format(v)

/** As dez faixas como a superfície da água: cada coluna sobe e desce com o dedo. */
@Composable
private fun Curva(ganhos: List<Float>, modifier: Modifier, aoMudar: (Int, Float) -> Unit) {
    val esquema = MaterialTheme.colorScheme
    val mudar by rememberUpdatedState(aoMudar)
    var mexendo by remember { mutableStateOf<Int?>(null) }
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().height(ALTURA_EQ).drawBehind {
                val borda = 14.dp.toPx()
                val coluna = size.width / ganhos.size
                fun y(db: Float) = size.height / 2 - db / LIMITE_EQ * (size.height / 2 - borda)
                val pontos = ganhos.mapIndexed { i, db -> Offset(coluna * (i + .5f), y(db)) }
                val linha = Path().apply {
                    moveTo(0f, pontos.first().y)
                    lineTo(pontos.first().x, pontos.first().y)
                    pontos.zipWithNext { a, b -> cubicTo((a.x + b.x) / 2, a.y, (a.x + b.x) / 2, b.y, b.x, b.y) }
                    lineTo(size.width, pontos.last().y)
                }
                val agua = Path().apply {
                    addPath(linha)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(agua, esquema.primary.copy(alpha = .2f))
                drawLine(esquema.onSurface.copy(alpha = .22f), Offset(0f, y(0f)), Offset(size.width, y(0f)), 1.dp.toPx())
                drawPath(linha, esquema.primary, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                pontos.forEachIndexed { i, o -> drawCircle(esquema.onSurface, (if (i == mexendo) 10.dp else 7.dp).toPx(), o) }
            },
        ) {
            FAIXAS_EQ.forEachIndexed { i, hz ->
                val nome = if (hz < 1_000) "$hz Hz" else "${hz / 1_000} kHz"
                val valor = stringResource(R.string.decibeis, comSinal(ganhos[i]))
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .semantics {
                            contentDescription = nome
                            stateDescription = valor
                            progressBarRangeInfo = ProgressBarRangeInfo(ganhos[i], -LIMITE_EQ..LIMITE_EQ)
                            setProgress { mudar(i, arredondarEq(it)); true }
                        }
                        .pointerInput(i) {
                            val borda = 14.dp.toPx()
                            fun em(y: Float) = arredondarEq((size.height / 2 - y) / (size.height / 2 - borda) * LIMITE_EQ)
                            awaitEachGesture {
                                val dedo = awaitFirstDown()
                                dedo.consume()
                                mexendo = i
                                mudar(i, em(dedo.position.y))
                                verticalDrag(dedo.id) {
                                    mudar(i, em(it.position.y))
                                    it.consume()
                                }
                                mexendo = null
                            }
                        },
                )
            }
        }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
            FAIXAS_EQ.forEachIndexed { i, hz ->
                val este = i == mexendo
                Text(
                    if (este) comSinal(ganhos[i]) else if (hz < 1_000) "$hz" else "${hz / 1_000}k",
                    Modifier.weight(1f), color = if (este) esquema.primary else esquema.onSurfaceVariant,
                    fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, style = Tabular,
                )
            }
        }
    }
}

private fun comSinal(db: Float) = (if (db > 0) "+" else "") + numero(db, 1)
