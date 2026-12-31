package furinar.som

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import furinar.nucleo.Equalizador
import java.nio.ByteBuffer

/** O [Equalizador] no caminho do som de um player. [ganhos] é lido na thread do som. */
@OptIn(UnstableApi::class)
private class ProcessadorEq(private val ganhos: () -> List<Float>) : BaseAudioProcessor() {
    private var eq: Equalizador? = null
    private var formato = AudioFormat.NOT_SET
    /** O trecho acabou sozinho e o seguinte emenda nele, sem pausa. */
    private var emendando = false

    override fun onConfigure(entrada: AudioFormat): AudioFormat =
        if (entrada.encoding == C.ENCODING_PCM_16BIT) entrada else AudioFormat.NOT_SET

    override fun onFlush(trecho: StreamMetadata) {
        val emenda = emendando
        emendando = false
        if (formato == inputAudioFormat) {
            if (!emenda) eq?.esquecer()
        } else {
            formato = inputAudioFormat
            eq = if (formato == AudioFormat.NOT_SET) null else Equalizador(formato.sampleRate, formato.channelCount)
        }
    }

    override fun queueInput(entrada: ByteBuffer) {
        if (!entrada.hasRemaining()) return
        val eq = eq ?: return
        eq.ajustar(ganhos())
        val saida = replaceOutputBuffer(entrada.remaining())
        eq.processar(entrada, saida)
        saida.flip()
    }

    override fun onQueueEndOfStream() {
        emendando = true
    }

    override fun onReset() {
        eq = null
        formato = AudioFormat.NOT_SET
    }
}

@OptIn(UnstableApi::class)
class ComEqualizador(contexto: Context, private val ganhos: () -> List<Float>) : DefaultRenderersFactory(contexto) {
    override fun buildAudioSink(contexto: Context, emFloat: Boolean, velocidadeNaSaida: Boolean): AudioSink =
        DefaultAudioSink.Builder(contexto)
            .setEnableFloatOutput(emFloat)
            .setEnableAudioOutputPlaybackParameters(velocidadeNaSaida)
            .setAudioProcessors(arrayOf(ProcessadorEq(ganhos)))
            .build()
}
