package furinar.telas

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import furinar.R
import furinar.biblioteca.Album
import furinar.biblioteca.Artista
import furinar.biblioteca.Faixa
import furinar.nucleo.normalizarBusca
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private class Achados(val artistas: List<Artista>, val albuns: List<Album>, val faixas: List<Faixa>, val videos: List<Faixa>) {
    val nada get() = artistas.isEmpty() && albuns.isEmpty() && faixas.isEmpty() && videos.isEmpty()
}

@Composable
fun TelaBusca(nav: Navegador) {
    val app = lembrarApp()
    val b = app.biblioteca
    val faixas by b.faixas.collectAsStateWithLifecycle()
    val videos by b.videos.collectAsStateWithLifecycle()
    val albuns by b.albuns.collectAsStateWithLifecycle()
    val artistas by b.artistas.collectAsStateWithLifecycle()
    val favoritas by b.favoritas.collectAsStateWithLifecycle()
    val guardadas by app.armazem.guardadas.collectAsStateWithLifecycle()
    val estado by app.tocador.estado.collectAsStateWithLifecycle()
    var texto by rememberSaveable { mutableStateOf("") }
    val foco = LocalFocusManager.current
    val achados by produceState<Achados?>(null, texto, faixas, videos, albuns, artistas) {
        val partes = normalizarBusca(texto).split(' ').filter { it.isNotEmpty() }
        if (partes.isEmpty()) {
            value = null
            return@produceState
        }
        delay(80) // ainda digitando
        value = withContext(Dispatchers.Default) {
            fun serve(busca: String) = partes.all { it in busca }
            Achados(artistas.filter { serve(it.busca) }.take(5), albuns.filter { serve(it.busca) }.take(8), faixas.orEmpty().filter { serve(it.busca) }.take(200), videos.orEmpty().filter { serve(it.busca) }.take(50))
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Topo(stringResource(R.string.buscar)) {}
        TextField(
            texto, { texto = it },
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            placeholder = { Text(stringResource(R.string.busca_dica)) },
            leadingIcon = { Icon(Icones.busca, null, Modifier.size(22.dp)) },
            trailingIcon = if (texto.isEmpty()) null else ({ Botao(Icones.fechar, stringResource(R.string.limpar), tamanho = 20.dp) { texto = "" } }),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { foco.clearFocus() }),
            colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
        )
        val a = achados ?: return@Column
        if (a.nada) return@Column Vazio(stringResource(R.string.nada_achado), stringResource(R.string.nada_achado_dica))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (a.artistas.isNotEmpty()) item { Titulo(R.string.artistas) }
            items(a.artistas, key = { "a" + it.nome }) { LinhaDeArtista(it) { nav.abrir(Destino.DoArtista(it.nome)) } }
            if (a.albuns.isNotEmpty()) item { Titulo(R.string.albuns) }
            items(a.albuns, key = { "b" + it.chave }) {
                LinhaComCapa(it.faixas.first(), it.nome, it.artista ?: stringResource(R.string.varios_artistas)) { nav.abrir(Destino.DoAlbum(it.chave)) }
            }
            for ((titulo, lista) in listOf(R.string.musicas to a.faixas, R.string.videos to a.videos)) {
                if (lista.isNotEmpty()) item { Titulo(titulo) }
                itemsIndexed(lista, key = { _, f -> f.chave }) { i, f ->
                    LinhaDeFaixa(
                        f, atual = f.chave == estado.faixa?.chave, favorita = f.chave in favoritas, guardadas = guardadas,
                        aoTocar = { foco.clearFocus(); app.tocador.tocar(lista, i) }, aoMenu = { nav.folha = Folha.DaFaixa(f) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Titulo(texto: Int) =
    Text(stringResource(texto), Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp).semantics { heading() }, style = TituloSecao, color = MaterialTheme.colorScheme.onSurface)
