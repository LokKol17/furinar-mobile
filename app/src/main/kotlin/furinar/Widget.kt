package furinar

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.view.KeyEvent
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import furinar.biblioteca.Faixa
import furinar.biblioteca.lerCapa
import furinar.som.ServicoMusica
import furinar.som.Tocador
import furinar.telas.Arte
import furinar.telas.Principal
import furinar.telas.gota
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val ALTERNAR = "furinar.widget.ALTERNAR"
private const val ANTERIOR = "furinar.widget.ANTERIOR"
private const val PROXIMA = "furinar.widget.PROXIMA"
/** O Android dá uns 10 s a quem recebe um aviso. */
private const val ESPERA_MS = 8_000L
private const val LADO = 256

/** O que toca, na tela inicial do celular, com as cores da capa. */
class Widget : AppWidgetProvider() {
    companion object {
        /** Mantém os widgets em dia com o tocador. */
        fun acompanhar(app: App, tocador: Tocador) {
            app.escopo.launch {
                tocador.pronta.await()
                tocador.estado.map { it.faixa to it.tocando }.distinctUntilChanged().collectLatest { (f, tocando) -> desenhar(app, f, tocando) }
            }
        }

        private suspend fun desenhar(app: App, faixa: Faixa?, tocando: Boolean) {
            val gerente = AppWidgetManager.getInstance(app) ?: return
            val quem = ComponentName(app, Widget::class.java)
            if (gerente.getAppWidgetIds(quem).isEmpty()) return
            val cores = (if (faixa == null) Arte.padrao else app.artes.de(faixa)).paleta
            val capa = faixa?.let { f -> withContext(Dispatchers.IO) { arredondar(lerCapa(app, f.uri, LADO, grande = false) ?: f.gota.imagem(LADO)) } }
            val v = RemoteViews(app.packageName, R.layout.widget)
            v.setInt(R.id.widget_fundo, "setColorFilter", cores.fundo)
            if (capa != null) v.setImageViewBitmap(R.id.widget_capa, capa) else v.setImageViewResource(R.id.widget_capa, R.drawable.icone_chapeu)
            v.setTextViewText(R.id.widget_titulo, faixa?.titulo ?: app.getString(R.string.app_nome))
            v.setTextViewText(R.id.widget_artista, if (faixa == null) app.getString(R.string.widget_vazio) else faixa.artista ?: app.getString(R.string.artista_desconhecido))
            v.setTextColor(R.id.widget_titulo, cores.texto)
            v.setTextColor(R.id.widget_artista, cores.texto and 0xFFFFFF or (0xAD shl 24))
            v.setImageViewResource(R.id.widget_tocar, if (tocando) R.drawable.widget_pausar else R.drawable.widget_tocar)
            v.setContentDescription(R.id.widget_tocar, app.getString(if (tocando) R.string.pausar else R.string.tocar))
            v.setInt(R.id.widget_tocar, "setColorFilter", cores.acento)
            val abrir = PendingIntent.getActivity(
                app, 1, Intent(app, Principal::class.java).putExtra(Principal.ABRIR_PLAYER, faixa != null),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            v.setOnClickPendingIntent(R.id.widget, abrir)
            for ((botao, acao) in listOf(R.id.widget_anterior to ANTERIOR, R.id.widget_tocar to ALTERNAR, R.id.widget_proxima to PROXIMA)) {
                if (botao != R.id.widget_tocar) v.setInt(botao, "setColorFilter", cores.texto)
                val aviso = PendingIntent.getBroadcast(app, 0, Intent(app, Widget::class.java).setAction(acao), PendingIntent.FLAG_IMMUTABLE)
                v.setOnClickPendingIntent(botao, if (faixa == null) abrir else aviso)
            }
            runCatching { gerente.updateAppWidget(quem, v) }
        }

        /** Um quadrado de cantos redondos: os do Android só existem a partir do 12. */
        private fun arredondar(capa: Bitmap): Bitmap {
            val menor = minOf(capa.width, capa.height)
            val escala = LADO.toFloat() / menor
            val saida = createBitmap(LADO, LADO)
            val tinta = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            tinta.shader = BitmapShader(capa.semHardware(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply {
                    setTranslate(-(capa.width - menor) / 2f, -(capa.height - menor) / 2f)
                    postScale(escala, escala)
                })
            }
            Canvas(saida).drawRoundRect(0f, 0f, LADO.toFloat(), LADO.toFloat(), 44f, 44f, tinta)
            return saida
        }

        private fun Bitmap.semHardware() = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this
    }

    override fun onUpdate(contexto: Context, gerente: AppWidgetManager, ids: IntArray) = esperar(contexto) { app ->
        val e = app.tocador.estado.value
        desenhar(app, e.faixa, e.tocando)
    }

    override fun onReceive(contexto: Context, intent: Intent) {
        when (intent.action) {
            ALTERNAR -> {
                val tocador = contexto.app.acordar()
                if (tocador.estado.value.tocando) return tocador.alternar()
                // Pelo serviço, para o som continuar depois deste aviso
                val tecla = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY)
                val tocar = Intent(contexto, ServicoMusica::class.java).setAction(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, tecla)
                runCatching { ContextCompat.startForegroundService(contexto, tocar) }
            }
            ANTERIOR -> esperar(contexto) { it.tocador.anterior() }
            PROXIMA -> esperar(contexto) { it.tocador.proxima() }
            else -> super.onReceive(contexto, intent)
        }
    }

    /** O app pode ter acabado de entrar na memória: a fila ainda está voltando. */
    private fun esperar(contexto: Context, bloco: suspend (App) -> Unit) {
        val app = contexto.app
        val fim = goAsync()
        app.escopo.launch {
            try {
                withTimeoutOrNull(ESPERA_MS) {
                    app.acordar().pronta.await()
                    bloco(app)
                }
            } finally {
                fim.finish()
            }
        }
    }
}
