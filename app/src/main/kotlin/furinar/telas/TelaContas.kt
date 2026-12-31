package furinar.telas

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.Onde
import furinar.R
import furinar.nucleo.ErroServidor
import kotlinx.coroutines.launch

val Onde.nome get() = when (this) {
    Onde.LISTENBRAINZ -> "ListenBrainz"
    Onde.LASTFM -> "Last.fm"
}

/** Ligar e desligar o envio do que se ouve. */
@Composable
fun TelaContas(nav: Navegador) {
    val contas = lembrarApp().contas
    val nomes by contas.nomes.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        TopoComVolta(nav, stringResource(R.string.contas))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            Text(
                stringResource(R.string.contas_texto), Modifier.padding(horizontal = 24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 22.sp,
            )
            Onde.entries.forEach { onde ->
                Text(onde.nome, Modifier.padding(start = 24.dp, top = 28.dp, bottom = 4.dp), style = TituloSecao)
                val nome = nomes[onde]
                when {
                    nome != null -> Ligada(onde, nome)
                    onde == Onde.LISTENBRAINZ -> LigarListenBrainz()
                    else -> LigarLastFm()
                }
            }
        }
    }
}

@Composable
private fun Ligada(onde: Onde, nome: String) {
    val contas = lembrarApp().contas
    val escopo = rememberCoroutineScope()
    val recusadas by contas.recusadas.collectAsStateWithLifecycle()
    Text(stringResource(R.string.conta_ligada, nome), Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (onde in recusadas) Text(stringResource(R.string.conta_recusada), Modifier.padding(24.dp, 8.dp), color = MaterialTheme.colorScheme.error, lineHeight = 21.sp)
    LinhaDeMenu(null, stringResource(R.string.sair), cor = MaterialTheme.colorScheme.error) { escopo.launch { contas.desligar(onde) } }
}

/** Um pedido ao site de cada vez, e o que deu errado no último. */
private class Tentativa(val ocupada: Boolean, val erro: String?, val fazer: (suspend () -> Unit) -> Unit)

@Composable
private fun lembrarTentativa(recusa: Int = R.string.erro_conta): Tentativa {
    val escopo = rememberCoroutineScope()
    val recursos = LocalResources.current
    var ocupada by remember { mutableStateOf(false) }
    var erro by remember { mutableStateOf<String?>(null) }
    return Tentativa(ocupada, erro) { bloco ->
        if (!ocupada) {
            ocupada = true
            erro = null
            escopo.launch {
                try {
                    bloco()
                } catch (e: ErroServidor) {
                    erro = recursos.getString(
                        when (e.tipo) {
                            ErroServidor.Tipo.LOGIN -> R.string.erro_conta
                            ErroServidor.Tipo.RECUSA -> recusa
                            else -> R.string.erro_conta_rede
                        },
                    )
                } finally {
                    ocupada = false
                }
            }
        }
    }
}

@Composable
private fun LigarListenBrainz() {
    val contas = lembrarApp().contas
    val contexto = LocalContext.current
    val t = lembrarTentativa()
    var token by remember { mutableStateOf("") }
    Text(stringResource(R.string.lb_texto), Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 21.sp)
    LinhaDeMenu(null, stringResource(R.string.lb_abrir), cor = MaterialTheme.colorScheme.primary) { abrirPagina(contexto, "https://listenbrainz.org/settings/") }
    Campos {
        Codigo(R.string.lb_token, token, t.ocupada, ImeAction.Done) { token = it }
        Erro(t.erro)
        BotaoCheio(stringResource(R.string.entrar), modifier = Modifier.fillMaxWidth(), forte = token.isNotBlank() && !t.ocupada) {
            if (token.isNotBlank()) t.fazer { contas.ligarListenBrainz(token.trim()) }
        }
    }
}

@Composable
private fun LigarLastFm() {
    val contas = lembrarApp().contas
    val contexto = LocalContext.current
    val autorizando by contas.autorizando.collectAsStateWithLifecycle()
    var chave by remember { mutableStateOf("") }
    var segredo by remember { mutableStateOf("") }
    if (autorizando) {
        val t = lembrarTentativa(recusa = R.string.fm_ainda)
        // Voltou do navegador: se já autorizou, não precisa tocar em nada
        var saiu by remember { mutableStateOf(false) }
        LifecycleResumeEffect(Unit) {
            if (saiu) t.fazer { contas.concluirLastFm() }
            onPauseOrDispose { saiu = true }
        }
        Text(stringResource(R.string.fm_espera), Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 21.sp)
        Campos {
            Erro(t.erro)
            BotaoCheio(stringResource(R.string.fm_concluir), modifier = Modifier.fillMaxWidth(), forte = !t.ocupada) { t.fazer { contas.concluirLastFm() } }
        }
        LinhaDeMenu(null, stringResource(R.string.fm_recomecar), cor = MaterialTheme.colorScheme.primary) { contas.desistirDoLastFm() }
        return
    }
    val t = lembrarTentativa()
    val pronto = chave.isNotBlank() && segredo.isNotBlank()
    Text(stringResource(R.string.fm_texto), Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 21.sp)
    LinhaDeMenu(null, stringResource(R.string.fm_abrir), cor = MaterialTheme.colorScheme.primary) { abrirPagina(contexto, "https://www.last.fm/api/account/create") }
    Campos {
        Codigo(R.string.fm_chave, chave, t.ocupada, ImeAction.Next) { chave = it }
        Codigo(R.string.fm_segredo, segredo, t.ocupada, ImeAction.Done) { segredo = it }
        Erro(t.erro)
        BotaoCheio(stringResource(R.string.fm_autorizar), modifier = Modifier.fillMaxWidth(), forte = pronto && !t.ocupada) {
            if (pronto) t.fazer { abrirPagina(contexto, contas.comecarLastFm(chave.trim(), segredo.trim())) }
        }
    }
}

@Composable
private fun Campos(conteudo: @Composable () -> Unit) =
    Column(Modifier.padding(24.dp, 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { conteudo() }

/** Um código secreto: escondido, e fora do que o Android guarda ao recriar a tela. */
@Composable
private fun Codigo(nome: Int, valor: String, ocupada: Boolean, acao: ImeAction, aoMudar: (String) -> Unit) = OutlinedTextField(
    valor, aoMudar, Modifier.fillMaxWidth(), enabled = !ocupada, singleLine = true, label = { Text(stringResource(nome)) },
    visualTransformation = PasswordVisualTransformation(),
    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Password, acao),
)

@Composable
private fun Erro(texto: String?) {
    if (texto != null) Text(texto, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, lineHeight = 21.sp)
}

private fun abrirPagina(contexto: Context, endereco: String) {
    // Um celular sem navegador não abre, e não há o que fazer por ele
    runCatching { contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(endereco))) }
}
