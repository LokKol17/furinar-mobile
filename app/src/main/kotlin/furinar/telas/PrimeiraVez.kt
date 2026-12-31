package furinar.telas

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R

/** Pede a permissão das músicas, dizendo para quê. */
@Composable
fun PrimeiraVez(nav: Navegador) {
    val app = lembrarApp()
    val tela = LocalActivity.current
    // Negada duas vezes, o Android não mostra mais o pedido: só pelas configurações dele
    fun paraSempre(t: Activity?) = t != null && app.preferencias.pediuPermissao.valor && !ActivityCompat.shouldShowRequestPermissionRationale(t, PERMISSAO_MUSICA)
    var negada by remember { mutableStateOf(paraSempre(tela)) }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { deu ->
        app.preferencias.pediuPermissao.valor = true
        negada = !deu && paraSempre(tela)
        nav.permitido = deu
        if (deu && nav.pilha.lastOrNull() == Destino.Permissao) nav.voltar()
    }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 40.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Image(painterResource(R.drawable.icone_chapeu), null, Modifier.size(96.dp).scale(1.75f))
        Text(stringResource(R.string.boas_vindas), style = TituloTela.copy(fontSize = 34.sp, lineHeight = 38.sp))
        Text(stringResource(R.string.boas_vindas_texto), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 17.sp, lineHeight = 25.sp)
        if (negada) {
            Text(stringResource(R.string.permissao_negada), fontSize = 16.sp, lineHeight = 23.sp)
            BotaoCheio(stringResource(R.string.abrir_configuracoes), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                tela?.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", tela.packageName, null)))
            }
        } else {
            BotaoCheio(stringResource(R.string.permitir), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { pedir.launch(PERMISSAO_MUSICA) }
        }
        if (nav.pilha.isEmpty()) BotaoCheio(stringResource(R.string.usar_servidor), modifier = Modifier.fillMaxWidth(), forte = false) { nav.abrir(Destino.Servidor) }
    }
}

@Composable
fun SemMusicas(nav: Navegador) {
    val conta by lembrarApp().servidor.conta.collectAsStateWithLifecycle()
    if (conta != null) return Column(Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 48.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        EstadoDaSincronia()
        BotaoCheio(stringResource(R.string.servidor), forte = false) { nav.abrir(Destino.Servidor) }
    }
    val excluiu = lembrarApp().preferencias.pastasExcluidas.valor.isNotEmpty()
    Vazio(stringResource(R.string.sem_musicas), stringResource(if (excluiu) R.string.sem_musicas_excluidas else R.string.sem_musicas_dica)) {
        if (excluiu) BotaoCheio(stringResource(R.string.configuracoes)) { nav.abrir(Destino.Configuracoes) }
        else BotaoCheio(stringResource(R.string.usar_servidor), forte = false) { nav.abrir(Destino.Servidor) }
    }
}
