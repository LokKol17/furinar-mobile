package furinar.telas

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.BuildConfig
import furinar.R
import furinar.REPOSITORIO
import furinar.nucleo.corpoDaOpiniao
import furinar.nucleo.enderecoDaQuestao
import furinar.nucleo.enderecoDoEmail
import furinar.nucleo.horaDoConvite
import furinar.nucleo.nomeDoAparelho

private const val EMAIL = "lokkie@tuta.io"

/** Os caminhos para falar com quem faz o app. Ele só abre a mensagem começada; quem envia é a pessoa. */
@Composable
fun FolhaOpiniao(recado: (Int) -> Unit, fechar: () -> Unit) {
    val contexto = LocalContext.current
    val recursos = LocalResources.current
    val corpo = { corpoDaOpiniao(recursos.getString(R.string.opiniao_pergunta), BuildConfig.VERSION_NAME, Build.VERSION.RELEASE, nomeDoAparelho(Build.MANUFACTURER, Build.MODEL)) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(stringResource(R.string.opiniao), Modifier.padding(horizontal = 24.dp), style = TituloSecao)
        Text(
            stringResource(R.string.opiniao_texto), Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.5.sp, lineHeight = 21.sp,
        )
        Spacer(Modifier.size(8.dp))
        LinhaDeMenu(Icones.balao, stringResource(R.string.opiniao_github), detalhe = stringResource(R.string.opiniao_github_texto)) {
            abrirPagina(contexto, enderecoDaQuestao(REPOSITORIO, corpo()))
            fechar()
        }
        LinhaDeMenu(Icones.carta, stringResource(R.string.opiniao_email), detalhe = EMAIL) {
            if (!escreverEmail(contexto, recursos.getString(R.string.opiniao_assunto), corpo())) recado(R.string.opiniao_sem_email)
            fechar()
        }
        LinhaDeMenu(Icones.estrelaVazia, stringResource(R.string.opiniao_estrela), detalhe = stringResource(R.string.opiniao_estrela_texto)) {
            abrirPagina(contexto, "https://github.com/$REPOSITORIO")
            fechar()
        }
    }
}

/** Sem um app de e-mail, copia o endereço e devolve `false`. */
private fun escreverEmail(contexto: Context, assunto: String, corpo: String): Boolean =
    try {
        contexto.startActivity(Intent(Intent.ACTION_SENDTO, enderecoDoEmail(EMAIL, assunto, corpo).toUri()))
        true
    } catch (_: ActivityNotFoundException) {
        contexto.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(EMAIL, EMAIL))
        false
    }

/** Pergunta uma única vez, depois de alguns dias de uso, o que a pessoa acha. */
@Composable
fun Convite(nav: Navegador) {
    val app = lembrarApp()
    val contexto = LocalContext.current
    val convidou = app.preferencias.convidou
    if (!nav.convite) {
        if (convidou.valor) return
        val escutas by app.biblioteca.escutas.collectAsStateWithLifecycle()
        val instaladoEm = remember { contexto.packageManager.getPackageInfo(contexto.packageName, 0).firstInstallTime }
        val hora = remember(escutas) { horaDoConvite(instaladoEm, System.currentTimeMillis(), escutas.values.sumOf { it.vezes }) }
        // Gravado já ao aparecer: quem não responder não vê de novo na próxima vez
        LaunchedEffect(hora) {
            if (hora) {
                convidou.valor = true
                nav.convite = true
            }
        }
        return
    }
    CartaoDeAviso(
        stringResource(R.string.convite), stringResource(R.string.convite_texto),
        aoAbrir = { nav.convite = false; nav.folha = Folha.Opiniao }, aoDispensar = { nav.convite = false },
    )
}

/** Um aviso discreto no Início, que abre algo ou é dispensado. */
@Composable
fun CartaoDeAviso(titulo: String, texto: String, aoAbrir: () -> Unit, aoDispensar: () -> Unit) {
    Row(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp).widthIn(max = 560.dp).fillMaxWidth().clip(CantoCartao)
            .background(MaterialTheme.colorScheme.surfaceVariant).clickable(role = Role.Button, onClick = aoAbrir).padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(titulo, fontWeight = FontWeight.SemiBold)
            Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp)
        }
        Botao(Icones.fechar, stringResource(R.string.dispensar), tamanho = 20.dp, aoTocar = aoDispensar)
    }
}
