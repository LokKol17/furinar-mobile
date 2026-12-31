package furinar

import android.app.Application
import android.content.Context
import furinar.biblioteca.Banco
import furinar.biblioteca.Biblioteca
import furinar.letras.Letras
import furinar.som.LeitorDeMare
import furinar.som.Tocador
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Um de cada por processo; a tela e o serviço de música usam os mesmos. */
class App : Application() {
    val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val preferencias by lazy { Preferencias(this) }
    val banco by lazy { Banco(this) }
    val biblioteca by lazy { Biblioteca(this, banco, preferencias, escopo) }
    val tocador by lazy { Tocador(this, biblioteca, banco, preferencias, escopo) }
    val mares by lazy { LeitorDeMare(this, banco) }
    val letras by lazy { Letras(this, banco, preferencias) }
}

val Context.app: App get() = applicationContext as App
