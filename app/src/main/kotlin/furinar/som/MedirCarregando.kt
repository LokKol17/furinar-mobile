package furinar.som

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PowerManager
import furinar.app
import furinar.biblioteca.Biblioteca
import furinar.telas.podeLerMusicas
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TRABALHO = 1
/** O Android interrompe o trabalho em cinco ou dez minutos, conforme a versão; este para antes e marca a continuação. */
private const val LIMITE_MS = 4 * 60_000L
private const val LOGO_MS = 60_000L
private const val MAIS_TARDE_MS = 15 * 60_000L

/**
 * Mede as ondas que faltam na biblioteca com o celular carregando e a tela
 * apagada, para a maioria das músicas já ter a sua na primeira vez que toca.
 */
class MedirCarregando : JobService() {
    private var trabalho: Job? = null

    override fun onStartJob(parametros: JobParameters): Boolean {
        val app = app
        val energia = getSystemService(PowerManager::class.java)
        trabalho = app.escopo.launch {
            val acabou = withTimeoutOrNull(LIMITE_MS) {
                if (app.biblioteca.faixas.value == null) if (podeLerMusicas()) app.biblioteca.atualizar() else app.biblioteca.semCelular()
                app.mares.medirAsQueFaltam(app.biblioteca.faixas.filterNotNull().first()) { energia.livre() }
                true
            } ?: false
            jobFinished(parametros, false)
            if (!acabou) agendar(app, if (energia.livre()) LOGO_MS else MAIS_TARDE_MS)
        }
        return true
    }

    /** Saiu da tomada, por exemplo: continua na próxima carga. */
    override fun onStopJob(parametros: JobParameters): Boolean {
        trabalho?.cancel()
        return true
    }

    private fun PowerManager.livre() =
        !isInteractive && (Build.VERSION.SDK_INT < 29 || currentThermalStatus < PowerManager.THERMAL_STATUS_MODERATE)

    companion object {
        /** Marca o trabalho sempre que a biblioteca muda e há o que medir. */
        suspend fun acompanhar(contexto: Context, biblioteca: Biblioteca, mares: LeitorDeMare) =
            biblioteca.faixas.filterNotNull().collectLatest { faixas ->
                delay(LOGO_MS / 6) // a abertura do app vem primeiro
                val marcado = contexto.getSystemService(JobScheduler::class.java).getPendingJob(TRABALHO) != null
                if (!marcado && mares.faltam(faixas).isNotEmpty()) agendar(contexto, 0)
            }

        private fun agendar(contexto: Context, esperaMs: Long) {
            contexto.getSystemService(JobScheduler::class.java).schedule(
                JobInfo.Builder(TRABALHO, ComponentName(contexto, MedirCarregando::class.java))
                    .setRequiresCharging(true)
                    .setMinimumLatency(esperaMs)
                    .build(),
            )
        }
    }
}
