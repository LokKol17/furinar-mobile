package furinar

import android.content.Context
import androidx.core.content.edit
import furinar.biblioteca.Banco
import furinar.biblioteca.Faixa
import furinar.nucleo.ErroServidor
import furinar.nucleo.LastFm
import furinar.nucleo.ListenBrainz
import furinar.nucleo.Ouvida
import furinar.servidor.Cofre
import furinar.servidor.Rede
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

private const val ESPERA = "espera"

enum class Onde { LISTENBRAINZ, LASTFM }

/**
 * As contas do ListenBrainz e do Last.fm. O que não chega lá, por falta de rede,
 * espera no banco. Os acessos ficam cifrados pelo [Cofre] e fora do backup.
 */
class Contas(contexto: Context, private val banco: Banco, private val rede: Rede, private val escopo: CoroutineScope) {
    private val sp = contexto.getSharedPreferences("contas", Context.MODE_PRIVATE)
    private val agente = "Furinar-Android/${BuildConfig.VERSION_NAME}"
    private val enviando = Mutex()

    private val _nomes = MutableStateFlow(Onde.entries.mapNotNull { o -> sp.getString("${o.name}_nome", null)?.let { o to it } }.toMap())
    /** As contas ligadas e o nome do usuário em cada uma. */
    val nomes: StateFlow<Map<Onde, String>> = _nomes.asStateFlow()

    private val _recusadas = MutableStateFlow<Set<Onde>>(emptySet())
    /** As que não aceitam mais o acesso guardado: é preciso ligar de novo. */
    val recusadas: StateFlow<Set<Onde>> = _recusadas.asStateFlow()

    private val _autorizando = MutableStateFlow(sp.contains(ESPERA))
    /** O usuário foi autorizar na página do Last.fm. */
    val autorizando: StateFlow<Boolean> = _autorizando.asStateFlow()

    init {
        escopo.launch { rede.ligada.filter { it }.collect { enviar() } }
    }

    // ---- ligar e desligar; tudo aqui pode lançar ErroServidor ----

    suspend fun ligarListenBrainz(token: String) = rodar {
        guardar(Onde.LISTENBRAINZ, ListenBrainz(token, agente, BuildConfig.VERSION_NAME).validar(), token)
    }

    /** Devolve a página em que o usuário autoriza. */
    suspend fun comecarLastFm(chave: String, segredo: String): String = rodar {
        val fm = LastFm(chave, segredo, agente)
        val token = fm.token()
        sp.edit { putString(ESPERA, Cofre.fechar("$chave\n$segredo\n$token")) }
        _autorizando.value = true
        fm.paginaDe(token)
    }

    suspend fun concluirLastFm() = rodar {
        val partes = abrir(ESPERA, 3) ?: return@rodar desistirDoLastFm()
        val (chave, segredo, token) = partes
        val (sessao, nome) = LastFm(chave, segredo, agente).sessao(token)
        desistirDoLastFm()
        guardar(Onde.LASTFM, nome, "$chave\n$segredo\n$sessao")
    }

    fun desistirDoLastFm() {
        sp.edit { remove(ESPERA) }
        _autorizando.value = false
    }

    suspend fun desligar(onde: Onde) = withContext(Dispatchers.IO) {
        sp.edit(commit = true) {
            remove("${onde.name}_nome")
            remove(onde.name)
        }
        _nomes.update { it - onde }
        _recusadas.update { it - onde }
        banco.esquecerPorEnviar(onde.name)
    }

    private fun guardar(onde: Onde, nome: String, acesso: String) {
        sp.edit(commit = true) {
            putString(onde.name, Cofre.fechar(acesso))
            putString("${onde.name}_nome", nome)
        }
        _recusadas.update { it - onde }
        _nomes.update { it + (onde to nome) }
        escopo.launch { enviar() }
    }

    private suspend fun <T> rodar(bloco: () -> T): T = withContext(Dispatchers.IO) { runInterruptible { bloco() } }

    private fun abrir(nome: String, partes: Int) =
        sp.getString(nome, null)?.let(Cofre::abrir)?.split('\n')?.takeIf { it.size == partes }

    // ---- escutas ----

    fun comecou(faixa: Faixa) {
        val o = faixa.ouvida(System.currentTimeMillis()) ?: return
        // "Tocando agora" que não chegou não interessa mais
        if (rede.ligada.value) _nomes.value.keys.forEach { onde ->
            escopo.launch(Dispatchers.IO) { runCatching { canal(onde)?.invoke(o, false) } }
        }
    }

    fun ouviu(faixa: Faixa, inicioMs: Long) {
        val o = faixa.ouvida(inicioMs) ?: return
        val contas = _nomes.value.keys
        if (contas.isEmpty()) return
        escopo.launch {
            withContext(Dispatchers.IO) { contas.forEach { banco.guardarPorEnviar(it.name, o) } }
            enviar()
        }
    }

    private fun Faixa.ouvida(quandoMs: Long): Ouvida? =
        artista?.let { Ouvida(it, titulo, album, (duracaoMs / 1000).toInt(), quandoMs / 1000) }?.takeIf { it.conta }

    /** Manda uma escuta (`true`) ou o "tocando agora" (`false`). Bloqueia. */
    private fun canal(onde: Onde): ((Ouvida, Boolean) -> Unit)? = when (onde) {
        Onde.LISTENBRAINZ -> abrir(onde.name, 1)?.let { (token) ->
            val lb = ListenBrainz(token, agente, BuildConfig.VERSION_NAME)
            return { o, ouvida -> if (ouvida) lb.ouvida(o) else lb.tocando(o) }
        }
        Onde.LASTFM -> abrir(onde.name, 3)?.let { (chave, segredo, sessao) ->
            val fm = LastFm(chave, segredo, agente)
            return { o, ouvida -> if (ouvida) fm.ouvida(sessao, o) else fm.tocando(sessao, o) }
        }
    }

    private suspend fun enviar() = enviando.withLock {
        if (!rede.ligada.value) return@withLock
        withContext(Dispatchers.IO) {
            for (onde in _nomes.value.keys - _recusadas.value) {
                val mandar = canal(onde)
                if (mandar == null) {
                    _recusadas.update { it + onde }
                    continue
                }
                for ((id, ouvida) in banco.porEnviar(onde.name)) {
                    try {
                        mandar(ouvida, true)
                    } catch (e: IOException) {
                        val erro = e as? ErroServidor ?: break
                        if (erro.tipo == ErroServidor.Tipo.LOGIN) _recusadas.update { it + onde }
                        // Só uma recusa desta escuta a descarta; o resto tenta de novo depois
                        if (erro.tipo != ErroServidor.Tipo.RECUSA) break
                    }
                    banco.enviada(id)
                }
            }
        }
    }
}
