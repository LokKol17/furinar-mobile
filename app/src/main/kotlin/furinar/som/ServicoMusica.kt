package furinar.som

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import furinar.app
import furinar.biblioteca.lerCapa
import furinar.telas.Principal
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * Mostra o [Tocador] ao sistema: notificação, tela de bloqueio, fone e relógio.
 * É também o que deixa a música viva com o app fechado.
 */
class ServicoMusica : MediaSessionService() {
    private var sessao: MediaSession? = null
    private var trocas: Job? = null

    override fun onCreate() {
        super.onCreate()
        val abrir = PendingIntent.getActivity(
            this, 0,
            Intent(this, Principal::class.java).putExtra(Principal.ABRIR_PLAYER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val sessao = MediaSession.Builder(this, app.tocador.principal.value)
            .setSessionActivity(abrir)
            .setBitmapLoader(CacheBitmapLoader(Capas()))
            .setCallback(Portaria)
            .build()
        this.sessao = sessao
        addSession(sessao)
        // Na transição entre músicas, o som passa de um player para o outro
        trocas = app.escopo.launch { app.tocador.principal.collect { if (sessao.player !== it) sessao.player = it } }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = sessao

    override fun onDestroy() {
        // Só a sessão: o player é do Tocador, e a tela pode continuar aberta
        trocas?.cancel()
        sessao?.release()
        sessao = null
        super.onDestroy()
    }

    /** De fora dá para controlar o som, mas a fila e a ordem são do app. */
    private object Portaria : MediaSession.Callback {
        override fun onConnect(sessao: MediaSession, quem: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(sessao, quem).apply {
                // Quem o Android não reconhece como confiável fica com o mínimo do Media3
                if (quem.isTrusted) setAvailablePlayerCommands(
                    MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                        .removeAll(
                            Player.COMMAND_CHANGE_MEDIA_ITEMS, Player.COMMAND_SET_MEDIA_ITEM,
                            Player.COMMAND_SET_SHUFFLE_MODE, Player.COMMAND_SET_REPEAT_MODE, Player.COMMAND_SET_VOLUME,
                            Player.COMMAND_SET_SPEED_AND_PITCH,
                        )
                        .build(),
                )
            }.build()
    }

    private inner class Capas : BitmapLoader {
        private val fio = Executors.newSingleThreadExecutor()

        override fun supportsMimeType(tipo: String) = tipo.startsWith("image/")

        override fun decodeBitmap(dados: ByteArray) = fazer { BitmapFactory.decodeByteArray(dados, 0, dados.size) }

        override fun loadBitmap(uri: Uri) = fazer { lerCapa(applicationContext, uri, 512, grande = false) }

        private fun fazer(bloco: () -> Bitmap?): ListenableFuture<Bitmap> {
            val futuro = SettableFuture.create<Bitmap>()
            fio.execute {
                runCatching { bloco() ?: error("sem capa") }.fold({ futuro.set(it) }, { futuro.setException(it) })
            }
            return futuro
        }
    }
}
