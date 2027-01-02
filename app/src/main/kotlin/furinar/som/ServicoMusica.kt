package furinar.som

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaButtonReceiver
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import furinar.app
import furinar.biblioteca.lerCapa
import furinar.telas.Principal
import furinar.telas.gota
import java.util.concurrent.Executors
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** O carro e o assistente do Google: nem todo celular os trata como parte do sistema. */
private val CONHECIDOS = setOf(
    "com.google.android.projection.gearhead", "com.google.android.googlequicksearchbox", "com.google.android.carassistant",
)

private val MediaSession.ControllerInfo.confiavel get() = isTrusted || (isPackageNameVerified && packageName in CONHECIDOS)

/**
 * Mostra o [Tocador] ao sistema: notificação, tela de bloqueio, fone, relógio e
 * carro. É também o que deixa a música viva com o app fechado.
 */
class ServicoMusica : MediaLibraryService() {
    companion object {
        /** Manda tocar pelo serviço, para o som continuar sem a tela. `false` se o Android não deixou. */
        fun tocar(contexto: Context): Boolean {
            val tecla = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY)
            val pedido = Intent(contexto, ServicoMusica::class.java).setAction(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, tecla)
            return runCatching { ContextCompat.startForegroundService(contexto, pedido) }.isSuccess
        }
    }

    private var sessao: MediaLibrarySession? = null
    private var trocas: Job? = null

    override fun onCreate() {
        super.onCreate()
        val abrir = PendingIntent.getActivity(
            this, 0,
            Intent(this, Principal::class.java).putExtra(Principal.ABRIR_PLAYER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val tocador = app.acordar()
        val sessao = MediaLibrarySession.Builder(this, tocador.principal.value, Portaria())
            .setSessionActivity(abrir)
            .setBitmapLoader(CacheBitmapLoader(Capas()))
            .build()
        this.sessao = sessao
        addSession(sessao)
        // Na transição entre músicas, o som passa de um player para o outro
        trocas = app.escopo.launch { tocador.principal.collect { if (sessao.player !== it) sessao.player = it } }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = sessao

    override fun onDestroy() {
        // Só a sessão: o player é do Tocador, e a tela pode continuar aberta
        trocas?.cancel()
        sessao?.release()
        sessao = null
        super.onDestroy()
    }

    private fun <T : Any> futuro(bloco: suspend () -> T): ListenableFuture<T> {
        val futuro = SettableFuture.create<T>()
        app.escopo.launch {
            try {
                futuro.set(bloco())
            } catch (e: Exception) {
                futuro.setException(e)
            }
        }
        return futuro
    }

    /**
     * De fora dá para controlar o som e pedir uma lista, mas a fila e a ordem são do app.
     * Quem o Android não reconhece como confiável (o sistema, o carro, o assistente) não vê a biblioteca.
     */
    private inner class Portaria : MediaLibrarySession.Callback {
        override fun onConnect(sessao: MediaSession, quem: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(sessao, quem).apply {
                if (!quem.confiavel) {
                    setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS)
                } else {
                    setAvailablePlayerCommands(
                        MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                            .removeAll(
                                Player.COMMAND_CHANGE_MEDIA_ITEMS,
                                Player.COMMAND_SET_SHUFFLE_MODE, Player.COMMAND_SET_REPEAT_MODE, Player.COMMAND_SET_VOLUME,
                                Player.COMMAND_SET_SPEED_AND_PITCH,
                            )
                            .build(),
                    )
                }
            }.build()

        /** O pedido vai para o [Tocador], que monta a fila; o player não recebe nada por aqui. */
        override fun onSetMediaItems(
            sessao: MediaSession, quem: MediaSession.ControllerInfo, itens: List<MediaItem>, indice: Int, posicaoMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            if (quem.confiavel) itens.getOrNull(indice.coerceAtLeast(0))?.let { item ->
                app.escopo.launch { app.acervo.pedido(item)?.let { (lista, i) -> app.tocador.tocar(lista, i) } }
            }
            return Futures.immediateFailedFuture(UnsupportedOperationException())
        }

        override fun onAddMediaItems(sessao: MediaSession, quem: MediaSession.ControllerInfo, itens: List<MediaItem>) =
            Futures.immediateFailedFuture<List<MediaItem>>(UnsupportedOperationException())

        /** Alguém mandou tocar com o app fora da memória: a mesma fila, de onde parou. */
        override fun onPlaybackResumption(sessao: MediaSession, quem: MediaSession.ControllerInfo, paraTocar: Boolean) = futuro {
            app.tocador.pronta.await()
            val p = app.tocador.principal.value
            check(p.mediaItemCount > 0) { "sem fila" }
            MediaSession.MediaItemsWithStartPosition((0 until p.mediaItemCount).map(p::getMediaItemAt), p.currentMediaItemIndex, p.currentPosition)
        }

        override fun onGetLibraryRoot(sessao: MediaLibrarySession, quem: MediaSession.ControllerInfo, params: LibraryParams?) =
            Futures.immediateFuture(if (quem.confiavel) LibraryResult.ofItem(app.acervo.raiz, params) else negado())

        override fun onGetItem(sessao: MediaLibrarySession, quem: MediaSession.ControllerInfo, id: String): ListenableFuture<LibraryResult<MediaItem>> = futuro {
            if (!quem.confiavel) negado() else app.acervo.item(id)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onGetChildren(
            sessao: MediaLibrarySession, quem: MediaSession.ControllerInfo, id: String, pagina: Int, tamanho: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = futuro {
            if (!quem.confiavel) negado()
            else app.acervo.filhos(id)?.let { LibraryResult.ofItemList(it.pagina(pagina, tamanho), params) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(
            sessao: MediaLibrarySession, quem: MediaSession.ControllerInfo, consulta: String, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = futuro {
            if (!quem.confiavel) return@futuro negado()
            sessao.notifySearchResultChanged(quem, consulta, app.acervo.buscar(consulta).size, params)
            LibraryResult.ofVoid(params)
        }

        override fun onGetSearchResult(
            sessao: MediaLibrarySession, quem: MediaSession.ControllerInfo, consulta: String, pagina: Int, tamanho: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = futuro {
            if (!quem.confiavel) negado() else LibraryResult.ofItemList(app.acervo.buscar(consulta).pagina(pagina, tamanho), params)
        }

        private fun <T : Any> negado(): LibraryResult<T> = LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)

        private fun <T> List<T>.pagina(qual: Int, tamanho: Int): List<T> {
            val de = (qual.toLong() * tamanho).coerceIn(0, size.toLong()).toInt()
            return subList(de, (de.toLong() + tamanho).coerceAtMost(size.toLong()).toInt())
        }
    }

    private inner class Capas : BitmapLoader {
        private val fio = Executors.newSingleThreadExecutor()

        override fun supportsMimeType(tipo: String) = tipo.startsWith("image/")

        override fun decodeBitmap(dados: ByteArray) = fazer { BitmapFactory.decodeByteArray(dados, 0, dados.size) }

        override fun loadBitmap(uri: Uri) = fazer {
            lerCapa(applicationContext, uri, 512, grande = false) ?: app.tocador.estado.value.fila.find { it.faixa.uri == uri }?.faixa?.gota?.imagem(512)
        }

        private fun fazer(bloco: () -> Bitmap?): ListenableFuture<Bitmap> {
            val futuro = SettableFuture.create<Bitmap>()
            fio.execute {
                runCatching { bloco() ?: error("sem capa") }.fold({ futuro.set(it) }, { futuro.setException(it) })
            }
            return futuro
        }
    }
}

/** O botão do fone com o app fora da memória. Sem fila guardada, não há o que tocar. */
class BotaoDeMidia : MediaButtonReceiver() {
    override fun shouldStartForegroundService(contexto: Context, intent: Intent) = contexto.app.preferencias.temFila
}
