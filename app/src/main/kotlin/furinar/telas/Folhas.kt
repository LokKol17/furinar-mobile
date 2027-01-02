package furinar.telas

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.MediaRouter2
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.biblioteca.Adicao
import furinar.biblioteca.FORA_DO_ALEATORIO
import furinar.biblioteca.Faixa
import furinar.biblioteca.TOCAR_MAIS
import furinar.nucleo.ErroServidor
import furinar.nucleo.chaveDoGenero
import furinar.servidor.ServicoDownloads
import furinar.som.Sono
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** O que estiver aberto por cima da tela: menus, fila, dormir e as janelas de playlist. */
@Composable
fun Folhas(nav: Navegador) {
    val app = lembrarApp()
    // Do app, e não da tela: a ação precisa terminar mesmo com a folha já fechada
    val escopo = app.escopo
    val telaEscopo = rememberCoroutineScope()
    val recursos = LocalResources.current
    val recado: (Int) -> Unit = { id -> telaEscopo.launch { nav.recado(recursos.getString(id)) } }
    val fechar = { nav.folha = null }
    when (val f = nav.folha) {
        null -> Unit
        is Folha.DaFaixa -> Subindo(fechar, inteira = true) { MenuDaFaixa(nav, f, escopo, recado) }
        is Folha.DoGrupo -> Subindo(fechar, inteira = true) { MenuDoGrupo(nav, f, recado) }
        is Folha.EscolherPlaylist -> Subindo(fechar) { EscolherPlaylist(nav, f.faixas, escopo, recado) }
        Folha.SairDoServidor -> AlertDialog(
            fechar,
            confirmButton = { TextButton({ fechar(); escopo.launch { app.sairDoServidor() } }) { Text(stringResource(R.string.sair)) } },
            dismissButton = { TextButton(fechar) { Text(stringResource(R.string.cancelar)) } },
            title = { Text(stringResource(R.string.sair_do_servidor)) },
            text = { Text(stringResource(R.string.sair_do_servidor_texto)) },
        )
        Folha.Fila -> Subindo(fechar, inteira = true) { FolhaFila() }
        is Folha.OrdenarPlaylist -> Subindo(fechar, inteira = true) { FolhaDaOrdem(f.playlist) }
        Folha.Dormir -> Subindo(fechar, inteira = true) { Dormir(fechar) }
        Folha.Som -> Subindo(fechar, inteira = true) { FolhaSom() }
        Folha.Opiniao -> Subindo(fechar, inteira = true) { FolhaOpiniao(recado, fechar) }
        Folha.ApagarHistorico -> AlertDialog(
            fechar,
            confirmButton = { TextButton({ fechar(); escopo.launch { app.biblioteca.apagarHistorico(); nav.historicoMudou++ } }) { Text(stringResource(R.string.apagar)) } },
            dismissButton = { TextButton(fechar) { Text(stringResource(R.string.cancelar)) } },
            title = { Text(stringResource(R.string.apagar_historico)) },
            text = { Text(stringResource(R.string.apagar_historico_texto)) },
        )
        is Folha.NovaPlaylist -> DialogoDeNome(R.string.nova_playlist, "", R.string.criar, fechar, app.servidor.conta.value != null) { nome, noServidor ->
            escopo.launch {
                try {
                    app.biblioteca.criarPlaylist(nome, f.faixas, noServidor)
                    if (f.faixas.isNotEmpty()) recado(R.string.adicionada_playlist)
                } catch (_: ErroServidor) {
                    recado(R.string.playlist_sem_rede)
                }
            }
        }
        is Folha.RenomearPlaylist -> DialogoDeNome(R.string.renomear, f.playlist.nome, R.string.renomear, fechar) { nome, _ ->
            escopo.launch { app.biblioteca.renomearPlaylist(f.playlist, nome) }
        }
        is Folha.ApagarPlaylist -> AlertDialog(
            fechar,
            confirmButton = {
                TextButton({
                    fechar()
                    if (nav.pilha.lastOrNull() == Destino.DaPlaylist(f.playlist.id)) nav.voltar()
                    escopo.launch { app.biblioteca.apagarPlaylist(f.playlist) }
                }) { Text(stringResource(R.string.apagar)) }
            },
            dismissButton = { TextButton(fechar) { Text(stringResource(R.string.cancelar)) } },
            title = { Text(stringResource(R.string.apagar_playlist, f.playlist.nome)) },
            text = { Text(stringResource(if (f.playlist.doServidor) R.string.apagar_playlist_servidor else R.string.apagar_playlist_texto)) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Subindo(fechar: () -> Unit, inteira: Boolean = false, conteudo: @Composable () -> Unit) {
    ModalBottomSheet(fechar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = inteira), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) { conteudo() }
    }
}

@Composable
private fun MenuDaFaixa(nav: Navegador, f: Folha.DaFaixa, escopo: CoroutineScope, recado: (Int) -> Unit) {
    val app = lembrarApp()
    val faixa = f.faixa
    val favoritas by app.biblioteca.favoritas.collectAsStateWithLifecycle()
    val favorita = faixa.chave in favoritas
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Row(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Miniatura(faixa, Modifier.size(52.dp))
            Column(Modifier.padding(start = 14.dp)) {
                Text(faixa.titulo, style = TituloSecao.copy(fontSize = 19.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(faixa.artista ?: stringResource(R.string.artista_desconhecido), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        LinhaDeMenu(Icones.aSeguir, stringResource(R.string.tocar_a_seguir)) { app.tocador.tocarASeguir(listOf(faixa)); nav.folha = null; recado(R.string.vai_tocar_a_seguir) }
        LinhaDeMenu(Icones.fila, stringResource(R.string.por_na_fila)) { app.tocador.porNaFila(listOf(faixa)); nav.folha = null; recado(R.string.posta_na_fila) }
        if (!faixa.deFora) LinhaDeMenu(Icones.adicionar, stringResource(R.string.adicionar_playlist)) { nav.folha = Folha.EscolherPlaylist(listOf(faixa)) }
        if (!faixa.deFora) LinhaDeMenu(if (favorita) Icones.estrela else Icones.estrelaVazia, stringResource(if (favorita) R.string.tirar_favorita else R.string.favoritar)) {
            nav.folha = null
            app.biblioteca.favoritar(faixa, !favorita)
        }
        if (!faixa.deFora) LinhasDoAleatorio(nav, faixa, recado)
        if (nav.player) LinhaDeMenu(Icones.equalizador, stringResource(R.string.eq_e_velocidade)) { nav.folha = Folha.Som }
        LinhasDeDownload(nav, listOf(faixa), recado)
        if (faixa.album != null && !faixa.deFora) LinhaDeMenu(Icones.disco, stringResource(R.string.ir_album), detalhe = faixa.album) { nav.abrir(Destino.DoAlbum(faixa.albumChave)) }
        if (faixa.artista != null && !faixa.video && !faixa.deFora) LinhaDeMenu(Icones.pessoa, stringResource(R.string.ir_artista), detalhe = faixa.artista) { nav.abrir(Destino.DoArtista(faixa.artista)) }
        faixa.generos.firstOrNull()?.let { g ->
            LinhaDeMenu(Icones.nota, stringResource(R.string.ir_genero), detalhe = g) { nav.abrir(Destino.DoGenero(chaveDoGenero(g))) }
        }
        if (f.playlist?.soLeitura == false) LinhaDeMenu(Icones.fechar, stringResource(R.string.tirar_playlist)) {
            nav.folha = null
            escopo.launch { app.biblioteca.tirar(f.playlist, faixa) }
        }
    }
}

/** Mais disso, menos disso. */
@Composable
private fun LinhasDoAleatorio(nav: Navegador, faixa: Faixa, recado: (Int) -> Unit) {
    val app = lembrarApp()
    val gostos by app.biblioteca.gostos.collectAsStateWithLifecycle()
    val gosto = gostos[faixa.chave] ?: 0
    fun mudar(novo: Int, aviso: Int) {
        nav.folha = null
        app.biblioteca.definirGosto(faixa, novo)
        if (novo == FORA_DO_ALEATORIO) app.tocador.tirarDoAleatorio(faixa)
        recado(aviso)
    }
    if (gosto == FORA_DO_ALEATORIO) return LinhaDeMenu(Icones.aleatorio, stringResource(R.string.voltar_ao_aleatorio)) { mudar(0, R.string.voltou_ao_aleatorio) }
    if (gosto == TOCAR_MAIS) LinhaDeMenu(Icones.aleatorio, stringResource(R.string.tocar_normal)) { mudar(0, R.string.toca_normal) }
    else LinhaDeMenu(Icones.aleatorio, stringResource(R.string.tocar_mais)) { mudar(TOCAR_MAIS, R.string.toca_mais) }
    LinhaDeMenu(Icones.semAleatorio, stringResource(R.string.tirar_do_aleatorio)) { mudar(FORA_DO_ALEATORIO, R.string.saiu_do_aleatorio) }
}

@Composable
private fun MenuDoGrupo(nav: Navegador, f: Folha.DoGrupo, recado: (Int) -> Unit) {
    val tocador = lembrarApp().tocador
    Text(f.nome, Modifier.padding(start = 24.dp, end = 24.dp, bottom = 10.dp), style = TituloSecao, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (f.faixas.isNotEmpty()) {
        LinhaDeMenu(Icones.aSeguir, stringResource(R.string.tocar_a_seguir)) { tocador.tocarASeguir(f.faixas); nav.folha = null; recado(R.string.vai_tocar_a_seguir) }
        LinhaDeMenu(Icones.fila, stringResource(R.string.por_na_fila)) { tocador.porNaFila(f.faixas); nav.folha = null; recado(R.string.posta_na_fila) }
        LinhaDeMenu(Icones.adicionar, stringResource(R.string.adicionar_playlist)) { nav.folha = Folha.EscolherPlaylist(f.faixas) }
        LinhasDeDownload(nav, f.faixas, recado)
    }
    if (f.playlist?.soLeitura == false) {
        if (f.faixas.size > 1) LinhaDeMenu(Icones.arrastar, stringResource(R.string.mudar_a_ordem)) { nav.folha = Folha.OrdenarPlaylist(f.playlist) }
        LinhaDeMenu(Icones.lapis, stringResource(R.string.renomear)) { nav.folha = Folha.RenomearPlaylist(f.playlist) }
        LinhaDeMenu(Icones.lixo, stringResource(R.string.apagar)) { nav.folha = Folha.ApagarPlaylist(f.playlist) }
    }
}

/** Guardar no celular o que só está no servidor, ou tirar o que foi guardado. */
@Composable
private fun LinhasDeDownload(nav: Navegador, faixas: List<Faixa>, recado: (Int) -> Unit) {
    val app = lembrarApp()
    val guardadas by app.armazem.guardadas.collectAsStateWithLifecycle()
    val ids = faixas.filter { !it.noCelular }.mapNotNull { it.remota?.id }
    if (ids.isEmpty()) return
    val fixadas = ids.filter { guardadas[it]?.fixada == true }
    if (fixadas.size < ids.size) LinhaDeMenu(Icones.baixada, stringResource(R.string.baixar)) {
        nav.folha = null
        app.escopo.launch {
            app.armazem.fixar(ids)
            ServicoDownloads.comecar(app)
            recado(R.string.baixando)
        }
    }
    if (fixadas.isNotEmpty()) LinhaDeMenu(Icones.lixo, stringResource(R.string.tirar_download)) {
        nav.folha = null
        app.escopo.launch { app.armazem.tirar(fixadas) }
    }
}

@Composable
private fun EscolherPlaylist(nav: Navegador, faixas: List<Faixa>, escopo: CoroutineScope, recado: (Int) -> Unit) {
    val app = lembrarApp()
    val playlists by app.biblioteca.playlists.collectAsStateWithLifecycle()
    Text(stringResource(R.string.adicionar_playlist), Modifier.padding(start = 24.dp, bottom = 8.dp), style = TituloSecao)
    LazyColumn {
        item { LinhaDeMenu(Icones.adicionar, stringResource(R.string.nova_playlist), cor = MaterialTheme.colorScheme.primary) { nav.folha = Folha.NovaPlaylist(faixas) } }
        items(playlists.filterNot { it.soLeitura }, key = { it.id }) { p ->
            LinhaDeMenu(Icones.ordem, p.nome, detalhe = if (p.doServidor) stringResource(R.string.origem_servidor) else null) {
                nav.folha = null
                escopo.launch { 
                    recado(
                        when (app.biblioteca.adicionar(p, faixas)) {
                            Adicao.FEITA -> R.string.adicionada_playlist
                            Adicao.JA_ESTAVA -> R.string.ja_na_playlist
                            Adicao.SO_NO_CELULAR -> R.string.so_no_celular
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Dormir(fechar: () -> Unit) {
    val tocador = lembrarApp().tocador
    val estado by tocador.estado.collectAsStateWithLifecycle()
    val sono = estado.sono
    Text(stringResource(R.string.dormir), Modifier.padding(start = 24.dp), style = TituloSecao)
    if (sono is Sono.Ate) {
        val falta = ((sono.fimMs - SystemClock.elapsedRealtime()) / 60_000 + 1).coerceAtLeast(1).toInt()
        Text(stringResource(R.string.dormir_falta, falta), Modifier.padding(start = 24.dp, top = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.size(8.dp))
    listOf(15, 30, 60).forEach { min ->
        LinhaDeMenu(null, stringResource(R.string.dormir_minutos, min)) {
            tocador.dormir(Sono.Ate(SystemClock.elapsedRealtime() + min * 60_000L))
            fechar()
        }
    }
    LinhaDeMenu(null, stringResource(R.string.dormir_fim), marcado = sono == Sono.FimDaFaixa) { tocador.dormir(Sono.FimDaFaixa); fechar() }
    if (sono != null) LinhaDeMenu(null, stringResource(R.string.dormir_cancelar), cor = MaterialTheme.colorScheme.primary) { tocador.dormir(null); fechar() }
}

@Composable
private fun DialogoDeNome(titulo: Int, inicial: String, confirmar: Int, fechar: () -> Unit, comServidor: Boolean = false, aoConfirmar: (nome: String, noServidor: Boolean) -> Unit) {
    var texto by remember { mutableStateOf(TextFieldValue(inicial, TextRange(0, inicial.length))) }
    var noServidor by remember { mutableStateOf(false) }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    AlertDialog(
        fechar,
        confirmButton = {
            TextButton({ fechar(); aoConfirmar(texto.text.trim(), noServidor) }, enabled = texto.text.isNotBlank()) { Text(stringResource(confirmar)) }
        },
        dismissButton = { TextButton(fechar) { Text(stringResource(R.string.cancelar)) } },
        title = { Text(stringResource(titulo)) },
        text = {
            Column {
                OutlinedTextField(texto, { texto = it }, Modifier.focusRequester(foco), singleLine = true, label = { Text(stringResource(R.string.nome)) })
                if (comServidor) Row(
                    Modifier.fillMaxWidth().toggleable(noServidor, role = Role.Switch) { noServidor = it }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.guardar_no_servidor), Modifier.weight(1f).padding(end = 12.dp))
                    Switch(noServidor, null)
                }
            }
        },
    )
}

/** O seletor de saída de som do próprio Android, que muda de lugar a cada versão. */
@Composable
fun lembrarSaidaDeAudio(): () -> Unit {
    val contexto = LocalContext.current
    return remember(contexto) { { abrirSaidaDeAudio(contexto) } }
}

private fun abrirSaidaDeAudio(contexto: Context) {
    if (Build.VERSION.SDK_INT >= 34 && MediaRouter2.getInstance(contexto).showSystemOutputSwitcher()) return
    if (Build.VERSION.SDK_INT in 31..33) {
        contexto.sendBroadcast(
            Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG")
                .setPackage("com.android.systemui").putExtra("package_name", contexto.packageName),
        )
        return
    }
    val painel = Intent("com.android.settings.panel.action.MEDIA_OUTPUT")
        .putExtra("com.android.settings.panel.extra.PACKAGE_NAME", contexto.packageName)
    try {
        contexto.startActivity(painel)
    } catch (_: ActivityNotFoundException) {
        runCatching { contexto.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
    }
}
