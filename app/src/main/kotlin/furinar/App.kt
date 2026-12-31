package furinar

import android.app.Application
import android.content.Context
import coil3.PlatformContext
import coil3.SingletonImageLoader
import furinar.biblioteca.Banco
import furinar.biblioteca.Biblioteca
import furinar.biblioteca.Ordenadas
import furinar.letras.Letras
import furinar.som.LeitorDeMare
import furinar.som.Tocador
import furinar.telas.Artes
import furinar.telas.Navegador
import furinar.telas.carregadorDeCapas
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Um de cada por processo; a tela e o serviço de música usam os mesmos. */
class App : Application(), SingletonImageLoader.Factory {
    val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val preferencias by lazy { Preferencias(this) }
    val banco by lazy { Banco(this) }
    val biblioteca by lazy { Biblioteca(this, banco, preferencias, escopo) }
    val ordenadas by lazy { Ordenadas(biblioteca, preferencias, escopo) }
    val tocador by lazy { Tocador(this, biblioteca, banco, preferencias, escopo) }
    val mares by lazy { LeitorDeMare(this, banco) }
    val letras by lazy { Letras(this, banco, preferencias) }
    /** Aqui, e não na tela, para continuar no mesmo lugar quando o Android a recria. */
    val navegador by lazy { Navegador() }
    val artes by lazy { Artes(this) }

    override fun newImageLoader(context: PlatformContext) = carregadorDeCapas(this)
}

val Context.app: App get() = applicationContext as App
