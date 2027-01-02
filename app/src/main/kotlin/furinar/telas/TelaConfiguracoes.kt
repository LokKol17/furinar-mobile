package furinar.telas

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.BotaoRapido
import furinar.BuildConfig
import furinar.Preferencias
import furinar.R
import furinar.biblioteca.FORA_DO_ALEATORIO
import furinar.biblioteca.escreverArquivo
import furinar.biblioteca.lerArquivoDeCopia
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TelaConfiguracoes(nav: Navegador) {
    val app = lembrarApp()
    val p = app.preferencias
    val contexto = LocalContext.current
    val daInternet by p.letrasDaInternet.fluxo.collectAsStateWithLifecycle()
    val nivelar by p.nivelarVolume.fluxo.collectAsStateWithLifecycle()
    val pastaLrc by p.pastaDeLetras.fluxo.collectAsStateWithLifecycle()
    val excluidas by p.pastasExcluidas.fluxo.collectAsStateWithLifecycle()
    val faixas by app.biblioteca.faixas.collectAsStateWithLifecycle()
    val conta by app.servidor.conta.collectAsStateWithLifecycle()
    val contas by app.contas.nomes.collectAsStateWithLifecycle()
    val transicao by p.transicao.fluxo.collectAsStateWithLifecycle()
    val pastasDeVideo by p.pastasDeVideo.fluxo.collectAsStateWithLifecycle()
    val escolherVideos = lembrarEscolhaDeVideos()
    val pastas = remember(faixas, excluidas) { (faixas.orEmpty().filter { it.noCelular }.map { it.pasta } + excluidas).distinct().sorted() }

    val eqLigado by p.eqLigado.fluxo.collectAsStateWithLifecycle()
    val eqGanhos by p.eqGanhos.fluxo.collectAsStateWithLifecycle()
    val telaAcesa by p.telaAcesa.fluxo.collectAsStateWithLifecycle()
    val escolherLrc = lembrarEscolhaDeLrc()
    val aguaNaBatida by p.aguaNaBatida.fluxo.collectAsStateWithLifecycle()
    val gostos by app.biblioteca.gostos.collectAsStateWithLifecycle()
    val fora = remember(gostos) { gostos.count { it.value == FORA_DO_ALEATORIO } }
    val continuar by p.continuarTocando.fluxo.collectAsStateWithLifecycle()
    val avisarVersao by p.avisarVersao.fluxo.collectAsStateWithLifecycle()
    val versaoNova by app.atualizacao.nova.collectAsStateWithLifecycle()
    val abrirVersao = lembrarPaginaDaVersao()
    val recursos = LocalResources.current
    // Do app, e não da tela: sair dela não interrompe
    val guardarCopia = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { arquivo ->
        if (arquivo != null) app.escopo.launch {
            val texto = app.biblioteca.copiar()
            val deu = withContext(Dispatchers.IO) { escreverArquivo(contexto.applicationContext, arquivo, texto) }
            nav.recado(recursos.getString(if (deu) R.string.copia_feita else R.string.copia_falhou))
        }
    }
    val reporCopia = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { arquivo ->
        if (arquivo != null) app.escopo.launch {
            val r = withContext(Dispatchers.IO) { lerArquivoDeCopia(contexto.applicationContext, arquivo) }?.let { app.biblioteca.repor(it) }
            nav.recado(
                when {
                    r == null -> recursos.getString(R.string.copia_invalida)
                    r.first == r.second -> recursos.getString(R.string.copia_reposta)
                    else -> recursos.getString(R.string.copia_reposta_parte, r.first, r.second)
                },
            )
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopoComVolta(nav, stringResource(R.string.configuracoes))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                LinhaDeMenu(
                    Icones.nuvem, stringResource(R.string.servidor), Modifier.padding(top = 4.dp),
                    detalhe = conta?.endereco?.substringAfter("://") ?: stringResource(R.string.servidor_resumo),
                ) { nav.abrir(Destino.Servidor) }
                LinhaDeMenu(
                    Icones.onda, stringResource(R.string.contas),
                    detalhe = contas.keys.sorted().joinToString { it.nome }.ifEmpty { stringResource(R.string.contas_resumo) },
                ) { nav.abrir(Destino.Contas) }
                if (!nav.permitido) LinhaDeMenu(Icones.pasta, stringResource(R.string.musicas_do_celular), detalhe = stringResource(R.string.musicas_do_celular_texto)) { nav.abrir(Destino.Permissao) }
                Secao(R.string.som)
                LinhaDeMenu(null, stringResource(R.string.eq_e_velocidade), detalhe = nomeDoEq(eqLigado, eqGanhos)) { nav.folha = Folha.Som }
                Escolha(
                    R.string.transicao, listOf(0, 3, 6, 10).map { it to if (it == 0) stringResource(R.string.transicao_sem) else stringResource(R.string.segundos, it) },
                    transicao, detalhe = R.string.transicao_texto,
                ) { p.transicao.valor = it }
                Chave(R.string.continuar_tocando, R.string.continuar_tocando_texto, continuar) { p.continuarTocando.valor = it }
                if (fora > 0) LinhaDeMenu(null, stringResource(R.string.fora_do_aleatorio), detalhe = pluralStringResource(R.plurals.n_musicas, fora, fora)) { nav.abrir(Destino.ForaDoAleatorio) }
                if (Build.VERSION.SDK_INT >= 33) LinhaDeMenu(null, stringResource(R.string.botao_rapido), detalhe = stringResource(R.string.botao_rapido_texto)) {
                    porBotaoRapido(contexto) { app.escopo.launch { nav.recado(recursos.getString(R.string.botao_rapido_ja)) } }
                }
                Chave(R.string.nivelar, R.string.nivelar_texto, nivelar) { p.nivelarVolume.valor = it }
                Chave(R.string.agua_na_batida, R.string.agua_na_batida_texto, aguaNaBatida) { p.aguaNaBatida.valor = it }
                LinhaDeMenu(null, stringResource(R.string.som_para), detalhe = stringResource(R.string.som_para_texto)) {
                    val app = Uri.fromParts("package", contexto.packageName, null)
                    runCatching { contexto.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)) }
                }
                Secao(R.string.letras)
                Chave(R.string.letras_internet, R.string.letras_internet_texto, daInternet) { p.letrasDaInternet.valor = it }
                Chave(R.string.tela_acesa, R.string.tela_acesa_texto, telaAcesa) { p.telaAcesa.valor = it }
                LinhaDeMenu(
                    null, stringResource(R.string.usar_lrc),
                    detalhe = if (pastaLrc.isEmpty()) stringResource(R.string.usar_lrc_texto) else nomeDaPasta(pastaLrc),
                ) { escolherLrc() }
                if (pastaLrc.isNotEmpty()) LinhaDeMenu(null, stringResource(R.string.parar_lrc), cor = MaterialTheme.colorScheme.primary) { soltarPastaDeLrc(contexto, p) }
                Secao(R.string.videos)
                pastasDeVideo.sorted().forEach { pasta ->
                    val nome = nomeDaPasta(pasta)
                    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(nome, Modifier.weight(1f))
                        Botao(Icones.fechar, stringResource(R.string.tirar_pasta, nome), tamanho = 20.dp) {
                            p.pastasDeVideo.valor -= pasta
                            if (pasta != p.pastaDeLetras.valor) soltarAcesso(contexto, pasta)
                        }
                    }
                }
                LinhaDeMenu(null, stringResource(R.string.adicionar_pasta_video), cor = MaterialTheme.colorScheme.primary, aoTocar = escolherVideos)
                if (pastas.isNotEmpty()) Secao(R.string.pastas)
            }
            items(pastas, key = { it }) { pasta ->
                Linha(pasta.substringAfterLast('/'), pasta.removePrefix("/storage/emulated/0/"), pasta !in excluidas) { mostrar ->
                    p.pastasExcluidas.valor = if (mostrar) excluidas - pasta else excluidas + pasta
                }
            }
            item {
                Secao(R.string.copia)
                LinhaDeMenu(null, stringResource(R.string.copia_guardar), detalhe = stringResource(R.string.copia_guardar_texto)) {
                    runCatching { guardarCopia.launch("furinar-${LocalDate.now()}.json") }
                }
                LinhaDeMenu(null, stringResource(R.string.copia_repor), detalhe = stringResource(R.string.copia_repor_texto)) {
                    runCatching { reporCopia.launch(arrayOf("*/*")) }
                }
                Secao(R.string.sobre)
                LinhaDeMenu(null, stringResource(R.string.opiniao), detalhe = stringResource(R.string.opiniao_resumo)) { nav.folha = Folha.Opiniao }
                versaoNova?.let { v -> LinhaDeMenu(null, stringResource(R.string.versao_nova, v), detalhe = stringResource(R.string.versao_nova_ver), cor = MaterialTheme.colorScheme.primary) { abrirVersao(v) } }
                Chave(R.string.avisar_versao, R.string.avisar_versao_texto, avisarVersao) {
                    p.avisarVersao.valor = it
                    app.atualizacao.olhar()
                }
                Text(
                    stringResource(R.string.sobre_texto, BuildConfig.VERSION_NAME), Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, lineHeight = 21.sp,
                )
            }
        }
    }
}

/** O Android pergunta se põe o botão, mas não diz nada a quem já o tem. */
@RequiresApi(33)
private fun porBotaoRapido(contexto: Context, jaTem: () -> Unit) {
    runCatching {
        contexto.getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(contexto, BotaoRapido::class.java), contexto.getString(R.string.embaralhar),
            android.graphics.drawable.Icon.createWithResource(contexto, R.drawable.embaralhar), contexto.mainExecutor,
        ) { if (it == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) jaTem() }
    }
}

/** Onde o seletor de pastas do Android abre. */
val PASTA_MUSICA: Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Music")

private fun nomeDaPasta(arvore: String) = Uri.parse(arvore).lastPathSegment?.substringAfter(':')?.ifEmpty { "/" } ?: "/"

/** Abre o seletor de pastas do Android e passa a procurar os `.lrc` na escolhida. */
@Composable
fun lembrarEscolhaDeLrc(): () -> Unit {
    val p = lembrarApp().preferencias
    val contexto = LocalContext.current
    val escolher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            soltarPastaDeLrc(contexto, p)
            guardarAcesso(contexto, uri)
            p.pastaDeLetras.valor = uri.toString()
        }
    }
    return { runCatching { escolher.launch(PASTA_MUSICA) } }
}

private fun soltarPastaDeLrc(contexto: Context, p: Preferencias) {
    val velha = p.pastaDeLetras.valor
    p.pastaDeLetras.valor = ""
    if (velha.isNotEmpty() && velha !in p.pastasDeVideo.valor) soltarAcesso(contexto, velha)
}

/** O acesso a uma pasta escolhida continua valendo depois de reiniciar o celular. */
fun guardarAcesso(contexto: Context, pasta: Uri) =
    contexto.contentResolver.takePersistableUriPermission(pasta, Intent.FLAG_GRANT_READ_URI_PERMISSION)

private fun soltarAcesso(contexto: Context, pasta: String) {
    runCatching { contexto.contentResolver.releasePersistableUriPermission(Uri.parse(pasta), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
}

@Composable
fun Secao(texto: Int) =
    Text(stringResource(texto), Modifier.padding(start = 24.dp, top = 22.dp, bottom = 4.dp).semantics { heading() }, style = TituloSecao)

@Composable
fun Chave(titulo: Int, texto: Int, ligada: Boolean, aoMudar: (Boolean) -> Unit) =
    Linha(stringResource(titulo), stringResource(texto), ligada, aoMudar)

@Composable
private fun Linha(titulo: String, texto: String, ligada: Boolean, aoMudar: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(ligada, role = Role.Switch, onValueChange = aoMudar).heightIn(min = 60.dp).padding(horizontal = 24.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(titulo)
            Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp, lineHeight = 19.sp)
        }
        Switch(ligada, null)
    }
}

/** Uma linha que mostra o valor atual e abre as opções. */
@Composable
fun <T> Escolha(titulo: Int, opcoes: List<Pair<T, String>>, atual: T, detalhe: Int? = null, aoEscolher: (T) -> Unit) {
    var aberta by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().clickable { aberta = true }.heightIn(min = 60.dp).padding(horizontal = 24.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 16.dp)) {
                Text(stringResource(titulo))
                if (detalhe != null) Text(stringResource(detalhe), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp, lineHeight = 19.sp)
            }
            Text(opcoes.firstOrNull { it.first == atual }?.second.orEmpty(), color = MaterialTheme.colorScheme.primary)
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(end = 24.dp)) {
            DropdownMenu(aberta, { aberta = false }) {
                opcoes.forEach { (valor, texto) ->
                    DropdownMenuItem(
                        { Text(texto) }, { aberta = false; aoEscolher(valor) },
                        trailingIcon = if (valor == atual) ({ Icon(Icones.certo, stringResource(R.string.escolhido), Modifier.size(20.dp)) }) else null,
                    )
                }
            }
        }
    }
}
