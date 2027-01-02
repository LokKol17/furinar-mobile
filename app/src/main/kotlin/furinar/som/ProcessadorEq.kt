package furinar.som

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import furinar.nucleo.Batida
import furinar.nucleo.Equalizador
import furinar.nucleo.Pulso
import java.nio.ByteBuffer

/** O [Equalizador] no caminho do som de um player, e o ouvido da [batida]. [ganhos] é lido na thread do som. */
@OptIn(UnstableApi::class)
private class ProcessadorEq(private val batida: Batida, private val ganhos: () -> List<Float>) : BaseAudioProcessor() {
    private var eq: Equalizador? = null
    private var pulso: Pulso? = null
    private var formato = AudioFormat.NOT_SET
    /** O trecho acabou sozinho e o seguinte emenda nele, sem pausa. */
    private var emendando = false

    override fun onConfigure(entrada: AudioFormat): AudioFormat =
        if (entrada.encoding == C.ENCODING_PCM_16BIT) entrada else AudioFormat.NOT_SET

    override fun onFlush(trecho: StreamMetadata) {
        val emenda = emendando
        emendando = false
        if (!emenda) batida.esquecer()
        if (formato == inputAudioFormat) {
            if (!emenda) eq?.esquecer()
        } else {
            formato = inputAudioFormat
            val serve = formato != AudioFormat.NOT_SET
            eq = if (serve) Equalizador(formato.sampleRate, formato.channelCount) else null
            pulso = if (serve) Pulso(formato.sampleRate, formato.channelCount) else null
        }
    }

    override fun queueInput(entrada: ByteBuffer) {
        if (!entrada.hasRemaining()) return
        val eq = eq ?: return
        ouvir(entrada)
        eq.ajustar(ganhos())
        val saida = replaceOutputBuffer(entrada.remaining())
        eq.processar(entrada, saida)
        saida.flip()
    }

    /** O tempo é contado mesmo sem medir, para a batida cair na hora certa quando alguém olhar. */
    private fun ouvir(entrada: ByteBuffer) {
        val pulso = pulso ?: return
        val agora = SystemClock.elapsedRealtime()
        if (batida.ligada) pulso.medir(entrada) { batida.chegou(pulso.passoMs, it, agora) }
        else batida.chegou(entrada.remaining() * 1000.0 / (formato.bytesPerFrame * formato.sampleRate), null, agora)
    }

    override fun onQueueEndOfStream() {
        emendando = true
    }

    override fun onReset() {
        eq = null
        pulso = null
        formato = AudioFormat.NOT_SET
    }
}

@OptIn(UnstableApi::class)
class ComEqualizador(contexto: Context, private val batida: Batida, private val ganhos: () -> List<Float>) : DefaultRenderersFactory(contexto) {
    override fun buildAudioSink(contexto: Context, emFloat: Boolean, velocidadeNaSaida: Boolean): AudioSink =
        DefaultAudioSink.Builder(contexto)
            .setEnableFloatOutput(emFloat)
            .setEnableAudioOutputPlaybackParameters(velocidadeNaSaida)
            .setAudioProcessors(arrayOf(ProcessadorEq(batida, ganhos)))
            .build()
}
