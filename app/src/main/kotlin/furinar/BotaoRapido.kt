package furinar

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import furinar.som.ServicoMusica
import furinar.telas.Principal
import kotlinx.coroutines.launch

/** "Embaralhar" nas configurações rápidas: um toque, e a biblioteca inteira toca sem abrir o app. */
class BotaoRapido : TileService() {
    override fun onStartListening() {
        // É uma ação, e não algo que fica ligado
        qsTile?.run {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        app.escopo.launch { if (!app.embaralharTudo() || !ServicoMusica.tocar(app)) abrir() }
    }

    /** Sem músicas à vista ou sem licença para tocar daqui, o app aberto resolve. */
    private fun abrir() {
        val intent = pedidoDeEmbaralhar(this).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 2, intent, PendingIntent.FLAG_IMMUTABLE))
            else @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated") startActivityAndCollapse(intent)
        }
    }
}

private fun pedidoDeEmbaralhar(contexto: Context) = Intent(contexto, Principal::class.java).setAction(Principal.EMBARALHAR)

/** O atalho que aparece ao segurar o ícone do app. Refeito a cada partida, porque o idioma pode ter mudado. */
fun criarAtalho(contexto: Context) {
    ShortcutManagerCompat.setDynamicShortcuts(
        contexto,
        listOf(
            ShortcutInfoCompat.Builder(contexto, "embaralhar")
                .setShortLabel(contexto.getString(R.string.embaralhar_a_biblioteca))
                .setIcon(IconCompat.createWithResource(contexto, R.drawable.atalho_embaralhar))
                .setIntent(pedidoDeEmbaralhar(contexto))
                .build(),
        ),
    )
}
