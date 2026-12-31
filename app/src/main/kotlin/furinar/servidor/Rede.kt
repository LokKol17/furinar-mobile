package furinar.servidor

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Se há rede, e se ela é paga por uso. */
class Rede(contexto: Context) {
    private val gerente = contexto.getSystemService(ConnectivityManager::class.java)
    private val _ligada = MutableStateFlow(gerente.activeNetwork != null)
    val ligada: StateFlow<Boolean> = _ligada.asStateFlow()

    val medida get() = gerente.isActiveNetworkMetered

    init {
        gerente.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(rede: Network) {
                _ligada.value = true
            }

            override fun onLost(rede: Network) {
                _ligada.value = false
            }
        })
    }
}
