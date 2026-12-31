package furinar.telas

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.nucleo.ErroServidor
import furinar.nucleo.normalizarEndereco
import furinar.servidor.Conta
import furinar.servidor.Sincronia
import kotlinx.coroutines.launch

/** Entrar num servidor Subsonic ou, já dentro, cuidar da conta e do espaço que ele ocupa. */
@Composable
fun TelaServidor(nav: Navegador) {
    val conta by lembrarApp().servidor.conta.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        TopoComVolta(nav, stringResource(R.string.servidor))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            conta?.let { Conectado(nav, it) } ?: Entrar()
        }
    }
}

@Composable
fun TopoComVolta(nav: Navegador, titulo: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Botao(Icones.volta, stringResource(R.string.voltar), aoTocar = nav::voltar)
        Text(titulo, Modifier.padding(start = 6.dp).semantics { heading() }, style = TituloTela.copy(fontSize = 26.sp))
    }
}

@Composable
private fun Entrar() {
    val app = lembrarApp()
    val recursos = LocalResources.current
    val escopo = rememberCoroutineScope()
    var endereco by rememberSaveable { mutableStateOf("") }
    var usuario by rememberSaveable { mutableStateOf("") }
    // Sem `saveable`: a senha não pode ir parar no estado que o Android guarda em disco
    var senha by remember { mutableStateOf("") }
    var entrando by remember { mutableStateOf(false) }
    var erro by remember { mutableStateOf<String?>(null) }
    val base = remember(endereco) { normalizarEndereco(endereco) }
    val semCifra = base?.startsWith("http://") == true

    fun entrar() {
        val para = normalizarEndereco(endereco)
        if (para == null) {
            erro = recursos.getString(R.string.erro_endereco)
            return
        }
        erro = null
        entrando = true
        escopo.launch {
            try {
                app.servidor.entrar(para, usuario.trim(), senha)
                senha = ""
            } catch (e: ErroServidor) {
                erro = recursos.getString(e.texto, e.detalhe)
            } finally {
                entrando = false
            }
        }
    }

    Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.servidor_texto), color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 22.sp)
        OutlinedTextField(
            endereco, { endereco = it }, Modifier.fillMaxWidth(), enabled = !entrando, singleLine = true,
            label = { Text(stringResource(R.string.endereco)) }, placeholder = { Text("https://") },
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Uri, ImeAction.Next),
        )
        if (semCifra) Text(stringResource(R.string.sem_cifra), color = Ouro, fontSize = 14.5.sp, lineHeight = 21.sp)
        OutlinedTextField(
            usuario, { usuario = it }, Modifier.fillMaxWidth(), enabled = !entrando, singleLine = true,
            label = { Text(stringResource(R.string.usuario)) },
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Text, ImeAction.Next),
        )
        OutlinedTextField(
            senha, { senha = it }, Modifier.fillMaxWidth(), enabled = !entrando, singleLine = true,
            label = { Text(stringResource(R.string.senha)) }, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Password, ImeAction.Done),
        )
        erro?.let {
            Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, lineHeight = 21.sp)
        }
        if (entrando) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(8.dp))
        } else {
            val pronto = endereco.isNotBlank() && usuario.isNotBlank() && senha.isNotEmpty()
            BotaoCheio(stringResource(if (semCifra) R.string.entrar_mesmo_assim else R.string.entrar), modifier = Modifier.fillMaxWidth(), forte = pronto) {
                if (pronto) entrar()
            }
        }
        Text(stringResource(R.string.senha_nao_fica), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp, lineHeight = 20.sp)
    }
}

@Composable
private fun Conectado(nav: Navegador, conta: Conta) {
    val app = lembrarApp()
    val p = app.preferencias
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    val sincronia by app.servidor.sincronia.collectAsStateWithLifecycle()
    val avisar by p.avisarServidor.fluxo.collectAsStateWithLifecycle()
    val adiantar by p.adiantarNosDados.fluxo.collectAsStateWithLifecycle()
    val limite by p.limiteMb.fluxo.collectAsStateWithLifecycle()
    val guardadas by app.armazem.guardadas.collectAsStateWithLifecycle()
    fun tamanho(fixadas: Boolean) =
        Formatter.formatShortFileSize(contexto, guardadas.values.filter { it.completa && it.fixada == fixadas }.sumOf { it.total })

    Column(Modifier.padding(horizontal = 24.dp)) {
        Text(conta.endereco.substringAfter("://"), style = TituloSecao)
        Text(stringResource(R.string.conta_de, conta.servidor, conta.usuario), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.5.sp)
        EstadoDaSincronia(Modifier.padding(top = 10.dp))
    }
    LinhaDeMenu(null, stringResource(R.string.atualizar_agora), cor = MaterialTheme.colorScheme.primary) {
        if (sincronia !is Sincronia.Andando) app.servidor.sincronizar(forcar = true)
    }
    Chave(R.string.avisar_servidor, R.string.avisar_servidor_texto, avisar) { p.avisarServidor.valor = it }
    Chave(R.string.adiantar_dados, R.string.adiantar_dados_texto, adiantar) { p.adiantarNosDados.valor = it }
    Secao(R.string.espaco)
    Text(
        stringResource(R.string.espaco_texto, tamanho(false), tamanho(true)), Modifier.padding(horizontal = 24.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, lineHeight = 21.sp,
    )
    Escolha(R.string.limite, listOf(500, 1_000, 2_000, 5_000, 10_000, 20_000).map { it to Formatter.formatShortFileSize(contexto, it * 1_000_000L) }, limite) { p.limiteMb.valor = it }
    LinhaDeMenu(null, stringResource(R.string.esvaziar), detalhe = stringResource(R.string.esvaziar_texto)) { escopo.launch { app.armazem.esvaziar() } }
    LinhaDeMenu(null, stringResource(R.string.sair), cor = MaterialTheme.colorScheme.error) { nav.folha = Folha.SairDoServidor }
}

/** Quantas músicas, ou por que não deu. */
@Composable
fun EstadoDaSincronia(modifier: Modifier = Modifier) {
    val servidor = lembrarApp().servidor
    val sincronia by servidor.sincronia.collectAsStateWithLifecycle()
    val faixas by servidor.faixas.collectAsStateWithLifecycle()
    when (val s = sincronia) {
        is Sincronia.Andando -> Text(stringResource(R.string.sincronizando, s.musicas), modifier)
        is Sincronia.Falhou -> Text(stringResource(s.erro.texto, s.erro.detalhe), modifier, color = MaterialTheme.colorScheme.error, lineHeight = 21.sp)
        Sincronia.Parada -> Text(androidx.compose.ui.res.pluralStringResource(R.plurals.n_musicas, faixas.orEmpty().size, faixas.orEmpty().size), modifier)
    }
}

/** O que houve e o que fazer. Recebe o detalhe do erro como `%1$s`, quando usa. */
val ErroServidor.texto
    get() = when (tipo) {
        ErroServidor.Tipo.SEM_CONEXAO -> R.string.erro_sem_conexao
        ErroServidor.Tipo.TEMPO_ESGOTADO -> R.string.erro_tempo
        ErroServidor.Tipo.CERTIFICADO -> R.string.erro_certificado
        ErroServidor.Tipo.REDIRECIONA -> if (detalhe.isEmpty()) R.string.erro_redireciona else R.string.erro_redireciona_para
        ErroServidor.Tipo.LOGIN -> R.string.erro_login
        ErroServidor.Tipo.SEM_TOKEN -> R.string.erro_sem_token
        ErroServidor.Tipo.NAO_SUBSONIC, ErroServidor.Tipo.NAO_ENCONTRADO -> R.string.erro_nao_subsonic
        ErroServidor.Tipo.HTTP, ErroServidor.Tipo.RECUSA -> R.string.erro_recusa
    }
