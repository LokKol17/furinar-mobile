package furinar.servidor

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import furinar.R
import furinar.app
import furinar.biblioteca.chaveDoServidor
import furinar.biblioteca.lerCapa
import furinar.nucleo.ErroServidor
import furinar.telas.Principal
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CANAL = "downloads"
private const val AVISO = 2
private const val TENTATIVAS = 6

/** O que está sendo baixado a pedido agora. */
data class Andamento(val titulo: String, val feitas: Int, val total: Int, /** Da faixa, de 0 a 1. */ val fracao: Float)

/** Baixa, uma por uma, as músicas que o usuário pediu para guardar, mesmo com o app fechado. */
class ServicoDownloads : Service() {
    companion object {
        private val _andamento = MutableStateFlow<Andamento?>(null)
        val andamento: StateFlow<Andamento?> = _andamento

        /** Se ainda falta alguma. O Android não deixa começar com o app fora da tela: fica para a próxima vez. */
        fun comecar(contexto: Context) {
            if (contexto.app.armazem.guardadas.value.none { it.value.fixada && !it.value.completa }) return
            runCatching { ContextCompat.startForegroundService(contexto, Intent(contexto, ServicoDownloads::class.java)) }
        }
    }

    private var trabalho: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CANAL, getString(R.string.downloads), NotificationManager.IMPORTANCE_LOW))
        ServiceCompat.startForeground(this, AVISO, aviso(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (trabalho?.isActive != true) trabalho = app.escopo.launch {
            try {
                baixar()
            } finally {
                _andamento.value = null
                ServiceCompat.stopForeground(this@ServicoDownloads, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        trabalho?.cancel()
        super.onDestroy()
    }

    /** O Android 15 dá um tempo máximo por dia a este tipo de serviço. */
    override fun onTimeout(startId: Int, tipo: Int) = stopSelf()

    private suspend fun baixar() {
        val armazem = app.armazem
        val faixas = app.biblioteca.prontas()
        val desistidas = HashSet<String>()
        var feitas = 0
        var falhas = 0
        while (true) {
            val faltam = armazem.guardadas.value.filter { (id, g) -> g.fixada && !g.completa && id !in desistidas }.keys
            val id = faltam.firstOrNull() ?: return
            val titulo = faixas[chaveDoServidor(id)]?.titulo.orEmpty()
            fun mostrar(fracao: Float) {
                _andamento.value = Andamento(titulo, feitas, feitas + faltam.size, fracao)
                getSystemService(NotificationManager::class.java).notify(AVISO, aviso(_andamento.value))
            }
            mostrar(0f)
            var ultimo = 0L
            try {
                armazem.trazer(id) { recebido, total ->
                    val agora = SystemClock.elapsedRealtime()
                    if (total > 0 && agora - ultimo > 700) {
                        ultimo = agora
                        mostrar(recebido.toFloat() / total)
                    }
                }
                feitas++
                // A capa vem junto, para aparecer sem internet
                faixas[chaveDoServidor(id)]?.takeIf { !it.noCelular }?.let { f ->
                    withContext(Dispatchers.IO) { listOf(false, true).forEach { lerCapa(this@ServicoDownloads, f.uri, 320, it) } }
                }
                falhas = 0
            } catch (e: ErroServidor) {
                when {
                    e.passageiro -> {
                        if (++falhas == TENTATIVAS) return
                        delay(4_000L * falhas)
                    }
                    e.tipo == ErroServidor.Tipo.NAO_ENCONTRADO || e.tipo == ErroServidor.Tipo.RECUSA -> desistidas += id
                    else -> return
                }
            } catch (_: IOException) {
                // Tirada da lista no meio, ou o celular encheu
                if (armazem.guardadas.value[id]?.fixada == true) return
            }
        }
    }

    private fun aviso(a: Andamento?) = NotificationCompat.Builder(this, CANAL)
        .setSmallIcon(R.drawable.baixar)
        .setContentTitle(if (a == null) getString(R.string.baixando) else getString(R.string.baixando_n, a.feitas + 1, a.total))
        .setContentText(a?.titulo)
        .setProgress(100, ((a?.fracao ?: 0f) * 100).toInt(), a == null)
        .setOngoing(true)
        .setSilent(true)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, Principal::class.java), PendingIntent.FLAG_IMMUTABLE))
        .build()
}
