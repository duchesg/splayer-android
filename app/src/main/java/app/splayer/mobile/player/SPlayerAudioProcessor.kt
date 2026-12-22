package app.splayer.mobile.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Media3 AudioProcessor wrapping DspPipeline (10-band EQ, preamp, ReplayGain/loudness, limiter, FFT).
 * Processes PCM_16BIT in-place on ExoPlayer's audio thread with zero extra permissions.
 */
@OptIn(UnstableApi::class)
class SPlayerAudioProcessor : BaseAudioProcessor() {
    val pipeline = DspPipeline()
    private var scratch = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        pipeline.configureFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun onFlush() {
        pipeline.reset()
    }

    override fun onReset() {
        pipeline.reset()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val channels = inputAudioFormat.channelCount
        val bytesPerSample = if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val sampleCount = remaining / bytesPerSample
        val frameCount = sampleCount / channels
        if (frameCount <= 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }
        if (scratch.size < sampleCount) scratch = FloatArray(sampleCount)

        val src = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            for (i in 0 until sampleCount) scratch[i] = src.float
        } else {
            for (i in 0 until sampleCount) scratch[i] = src.short / 32768f
        }

        pipeline.processInterleaved(scratch, frameCount, channels)

        val out = replaceOutputBuffer(sampleCount * bytesPerSample).order(ByteOrder.LITTLE_ENDIAN)
        if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            for (i in 0 until sampleCount) out.putFloat(scratch[i])
        } else {
            for (i in 0 until sampleCount) {
                val pcm = (scratch[i] * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                out.putShort(pcm)
            }
        }
        out.flip()
        inputBuffer.position(inputBuffer.limit())
    }
}
