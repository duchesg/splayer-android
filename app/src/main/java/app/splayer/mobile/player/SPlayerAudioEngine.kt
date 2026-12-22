package app.splayer.mobile.player

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure-Kotlin audio DSP core (zero Android dependencies for JVM unit testing).
 * Provides: 10-band ISO peaking EQ + preamp, ReplayGain parser, dynamic loudness normalizer,
 * soft-knee limiter, and 512-point radix-2 FFT spectrum analyzer (32 log-spaced bars).
 */
data class EqPreset(
    val id: String,
    val label: String,
    val bandsDb: FloatArray,
    val preampDb: Float = 0f,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EqPreset) return false
        return id == other.id && bandsDb.contentEquals(other.bandsDb) && preampDb == other.preampDb
    }
    override fun hashCode(): Int = 31 * id.hashCode() + bandsDb.contentHashCode()
}

object EqPresets {
    val FREQUENCIES_HZ = floatArrayOf(
        31.25f, 62.5f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f,
    )
    val LABELS = listOf("31", "63", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    val ALL: List<EqPreset> = listOf(
        EqPreset("flat", "平直", floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), 0f),
        EqPreset("bass", "重低音", floatArrayOf(6f, 5.5f, 4f, 2f, 0f, 0f, 0f, 0f, 1f, 1.5f), -2.5f),
        EqPreset("vocal", "人声", floatArrayOf(-2f, -1.5f, 0f, 1.5f, 3.5f, 4f, 3.5f, 1.5f, 0f, -1f), -1.5f),
        EqPreset("pop", "流行", floatArrayOf(-1f, 1f, 2.5f, 3f, 1.5f, -0.5f, -1f, 1f, 2.5f, 3f), -1.5f),
        EqPreset("rock", "摇滚", floatArrayOf(4.5f, 3.5f, 1.5f, -1f, -2f, -1f, 1.5f, 3.5f, 4.5f, 4.5f), -2.5f),
        EqPreset("jazz", "爵士", floatArrayOf(3f, 2f, 1f, 1.5f, -1f, -1f, 0f, 1.5f, 2.5f, 3f), -1.5f),
        EqPreset("treble", "明亮", floatArrayOf(-1f, -1f, 0f, 0f, 0.5f, 1.5f, 3f, 4.5f, 5.5f, 6f), -2f),
        EqPreset("electronic", "电子", floatArrayOf(5f, 4f, 1.5f, 0f, -1.5f, 1f, 0f, 2f, 4f, 5f), -2.5f),
    )

    fun byId(id: String): EqPreset? = ALL.firstOrNull { it.id == id }
}

const val NORM_OFF = 0
const val NORM_AUTO = 1       // ReplayGain if present, else gentle dynamic loudness leveling
const val NORM_REPLAYGAIN = 2 // Tag-based ReplayGain only

data class DspConfig(
    val eqEnabled: Boolean = false,
    val preampDb: Float = 0f,
    val bandsDb: FloatArray = FloatArray(10),
    val normalizationMode: Int = NORM_OFF,
    val replayGainDb: Float = 0f,
    val replayGainPeak: Float = 1f,
    val hasReplayGainTag: Boolean = false,
    val spectrumEnabled: Boolean = true,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DspConfig) return false
        return eqEnabled == other.eqEnabled &&
            preampDb == other.preampDb &&
            bandsDb.contentEquals(other.bandsDb) &&
            normalizationMode == other.normalizationMode &&
            replayGainDb == other.replayGainDb &&
            replayGainPeak == other.replayGainPeak &&
            hasReplayGainTag == other.hasReplayGainTag &&
            spectrumEnabled == other.spectrumEnabled
    }
    override fun hashCode(): Int {
        var r = eqEnabled.hashCode()
        r = 31 * r + preampDb.hashCode()
        r = 31 * r + bandsDb.contentHashCode()
        r = 31 * r + normalizationMode
        r = 31 * r + replayGainDb.hashCode()
        r = 31 * r + spectrumEnabled.hashCode()
        return r
    }
}

data class ReplayGainInfo(
    val gainDb: Float,
    val peak: Float,
)

object ReplayGainParser {
    private val DB_REGEX = Regex("([+-]?\\d+(?:\\.\\d+)?)")

    fun parseGainDb(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val m = DB_REGEX.find(raw.trim()) ?: return null
        return m.groupValues[1].toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(-24f, 24f)
    }

    fun parseR128GainDb(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val q78 = raw.trim().toIntOrNull() ?: return null
        // R128 track gain is Q7.8 relative to -23 LUFS; shift +5 dB toward -18 LUFS ReplayGain target.
        return (q78 / 256f + 5f).coerceIn(-24f, 24f)
    }

    fun parsePeak(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        return raw.trim().toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.01f, 4f)
    }

    fun fromTags(tags: Map<String, String>): ReplayGainInfo? {
        val norm = HashMap<String, String>(tags.size)
        for ((k, v) in tags) norm[k.uppercase().trim()] = v.trim()

        val trackGain = parseGainDb(norm["REPLAYGAIN_TRACK_GAIN"])
            ?: parseR128GainDb(norm["R128_TRACK_GAIN"])
            ?: parseGainDb(norm["REPLAYGAIN_ALBUM_GAIN"])
            ?: parseR128GainDb(norm["R128_ALBUM_GAIN"])
            ?: return null

        val peak = parsePeak(norm["REPLAYGAIN_TRACK_PEAK"])
            ?: parsePeak(norm["REPLAYGAIN_ALBUM_PEAK"])
            ?: 1f

        return ReplayGainInfo(trackGain, peak)
    }

    fun linearGain(gainDb: Float, peak: Float = 1f): Float {
        val clampedDb = gainDb.coerceIn(-15f, 12f)
        val raw = dbToLinear(clampedDb)
        // Prevent inter-sample clipping when peak tag is known.
        return if (peak > 0f && raw * peak > 0.99f) (0.99f / peak).coerceAtMost(raw) else raw
    }
}

fun dbToLinear(db: Float): Float = 10.0.pow(db / 20.0).toFloat()

/**
 * Direct Form II Transposed peaking EQ biquad (Robert Bristow-Johnson Audio EQ Cookbook).
 */
class PeakingBiquad(private val maxChannels: Int = 8) {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private var bypass = true
    private val z1 = DoubleArray(maxChannels)
    private val z2 = DoubleArray(maxChannels)

    fun configure(centerHz: Float, sampleRate: Int, gainDb: Float, q: Float = 1.41f) {
        if (abs(gainDb) < 0.05f || sampleRate <= 0 || centerHz >= sampleRate * 0.48f) {
            bypass = true
            return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * centerHz / sampleRate
        val cosW = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val a0 = 1.0 + alpha / a
        b0 = (1.0 + alpha * a) / a0
        b1 = (-2.0 * cosW) / a0
        b2 = (1.0 - alpha * a) / a0
        a1 = (-2.0 * cosW) / a0
        a2 = (1.0 - alpha / a) / a0
        bypass = false
    }

    fun reset() {
        z1.fill(0.0)
        z2.fill(0.0)
    }

    fun process(sample: Float, channel: Int): Float {
        if (bypass) return sample
        val ch = channel.coerceIn(0, maxChannels - 1)
        val x = sample.toDouble()
        val y = b0 * x + z1[ch]
        z1[ch] = b1 * x - a1 * y + z2[ch]
        z2[ch] = b2 * x - a2 * y
        return y.toFloat()
    }
}

/**
 * Gentle RMS loudness normalizer for tracks lacking ReplayGain tags.
 * Targets -16 dBFS, bounded between -9 dB and +6 dB with slow attack/release to avoid pumping.
 */
class LoudnessNormalizer(private var sampleRate: Int = 44100) {
    private var rmsSq = 0.0256 // (-16 dBFS)^2
    private var currentGain = 1f
    private var coeffTrack = 0.0005f
    private var coeffGain = 0.0002f
    private val targetRms = dbToLinear(-16f)
    private val minGain = dbToLinear(-9f)
    private val maxGain = dbToLinear(6f)

    fun setSampleRate(sr: Int) {
        sampleRate = sr.coerceAtLeast(8000)
        coeffTrack = (1.0 - exp(-1.0 / (sampleRate * 0.4))).toFloat()
        coeffGain = (1.0 - exp(-1.0 / (sampleRate * 0.6))).toFloat()
    }

    fun reset() {
        rmsSq = 0.0256
        currentGain = 1f
    }

    fun nextGain(monoAbsSq: Float): Float {
        rmsSq += coeffTrack * (monoAbsSq - rmsSq)
        val rms = sqrt(max(rmsSq, 1e-6))
        val desired = if (rms < 0.004) 1f else (targetRms / rms.toFloat()).coerceIn(minGain, maxGain)
        currentGain += coeffGain * (desired - currentGain)
        return currentGain
    }
}

object SoftLimiter {
    private const val THRESHOLD = 0.90f
    private const val RANGE = 0.095f

    fun process(sample: Float): Float {
        val a = abs(sample)
        if (a <= THRESHOLD) return sample
        val excess = (a - THRESHOLD) / RANGE
        val limited = THRESHOLD + RANGE * tanh(excess.toDouble()).toFloat()
        return if (sample >= 0f) limited else -limited
    }
}

/**
 * Iterative Cooley-Tukey radix-2 FFT (size must be a power of 2).
 */
class Radix2Fft(val size: Int = 512) {
    private val cosTable = FloatArray(size / 2)
    private val sinTable = FloatArray(size / 2)
    private val bitRev = IntArray(size)

    init {
        require(size > 0 && (size and (size - 1)) == 0) { "FFT size must be power of 2" }
        val bits = Integer.numberOfTrailingZeros(size)
        for (i in 0 until size / 2) {
            val angle = -2.0 * PI * i / size
            cosTable[i] = cos(angle).toFloat()
            sinTable[i] = sin(angle).toFloat()
        }
        for (i in 0 until size) {
            bitRev[i] = Integer.reverse(i) ushr (32 - bits)
        }
    }

    fun compute(real: FloatArray, imag: FloatArray) {
        for (i in 0 until size) {
            val j = bitRev[i]
            if (j > i) {
                val tr = real[i]; real[i] = real[j]; real[j] = tr
                val ti = imag[i]; imag[i] = imag[j]; imag[j] = ti
            }
        }
        var len = 2
        while (len <= size) {
            val half = len / 2
            val step = size / len
            var start = 0
            while (start < size) {
                var k = 0
                for (i in 0 until half) {
                    val idx = start + i
                    val match = idx + half
                    val wr = cosTable[k]
                    val wi = sinTable[k]
                    val tr = wr * real[match] - wi * imag[match]
                    val ti = wr * imag[match] + wi * real[match]
                    real[match] = real[idx] - tr
                    imag[match] = imag[idx] - ti
                    real[idx] += tr
                    imag[idx] += ti
                    k += step
                }
                start += len
            }
            len = len shl 1
        }
    }
}

/**
 * Lock-free-friendly 32-bar log-frequency spectrum analyzer matching desktop 80 Hz+ musical range.
 */
class SpectrumAnalyzer(
    val barCount: Int = 32,
    private val fftSize: Int = 512,
) {
    private val fft = Radix2Fft(fftSize)
    private val window = FloatArray(fftSize) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
    }
    private val ring = FloatArray(fftSize)
    private var ringPos = 0
    private var sampleRate = 44100
    private val real = FloatArray(fftSize)
    private val imag = FloatArray(fftSize)
    private val bandLo = IntArray(barCount)
    private val bandHi = IntArray(barCount)
    private val smoothed = FloatArray(barCount)
    private val outBars = FloatArray(barCount)
    private val lock = Any()

    init {
        rebuildBands(sampleRate)
    }

    fun setSampleRate(sr: Int) {
        val safe = sr.coerceAtLeast(8000)
        if (safe != sampleRate) {
            sampleRate = safe
            rebuildBands(safe)
        }
    }

    private fun rebuildBands(sr: Int) {
        val minFreq = 60.0
        val maxFreq = min(14000.0, sr * 0.45)
        val logMin = ln(minFreq)
        val logMax = ln(maxFreq)
        val maxBin = fftSize / 2 - 1
        for (i in 0 until barCount) {
            val f0 = exp(logMin + (logMax - logMin) * i / barCount)
            val f1 = exp(logMin + (logMax - logMin) * (i + 1) / barCount)
            val lo = ((f0 * fftSize) / sr).toInt().coerceIn(1, maxBin)
            val hi = ((f1 * fftSize) / sr).toInt().coerceIn(lo, maxBin)
            bandLo[i] = lo
            bandHi[i] = hi
        }
    }

    fun pushMono(sample: Float) {
        ring[ringPos++] = sample
        if (ringPos >= fftSize) {
            ringPos = 0
            analyzeFrame()
        }
    }

    private fun analyzeFrame() {
        for (i in 0 until fftSize) {
            real[i] = ring[i] * window[i]
            imag[i] = 0f
        }
        fft.compute(real, imag)
        val scale = 2.0f / fftSize
        for (i in 0 until barCount) {
            val lo = bandLo[i]
            val hi = bandHi[i]
            var peak = 0f
            for (b in lo..hi) {
                val mag = sqrt(real[b] * real[b] + imag[b] * imag[b]) * scale
                if (mag > peak) peak = mag
            }
            // Musical perceptual scaling (log-like curve for clear dynamics without clipping).
            val db = 20f * kotlin.math.log10(max(peak, 1e-5f))
            val norm = ((db + 54f) / 48f).coerceIn(0f, 1f).pow(1.25f)
            val prev = smoothed[i]
            smoothed[i] = if (norm > prev) prev + (norm - prev) * 0.62f else prev + (norm - prev) * 0.25f
        }
        synchronized(lock) {
            smoothed.copyInto(outBars)
        }
    }

    fun copyBars(dst: FloatArray) {
        synchronized(lock) {
            val n = min(dst.size, outBars.size)
            for (i in 0 until n) dst[i] = outBars[i]
        }
    }

    fun reset() {
        ring.fill(0f)
        ringPos = 0
        smoothed.fill(0f)
        synchronized(lock) {
            outBars.fill(0f)
        }
    }
}

/**
 * Full per-player DSP pipeline combining 10-band EQ + preamp + loudness/ReplayGain + soft limiter + FFT tap.
 */
class DspPipeline {
    private val filters = Array(10) { PeakingBiquad(8) }
    private val normalizer = LoudnessNormalizer()
    val spectrum = SpectrumAnalyzer(32, 512)

    @Volatile
    private var config = DspConfig()
    private var appliedConfig: DspConfig? = null
    private var sampleRate = 44100
    private var channelCount = 2
    private var preampLinear = 1f
    private var rgLinear = 1f

    fun updateConfig(next: DspConfig) {
        config = next
    }

    fun configureFormat(sampleRateHz: Int, channels: Int) {
        sampleRate = sampleRateHz.coerceAtLeast(8000)
        channelCount = channels.coerceIn(1, 8)
        normalizer.setSampleRate(sampleRate)
        spectrum.setSampleRate(sampleRate)
        appliedConfig = null
        reset()
    }

    fun reset() {
        for (f in filters) f.reset()
        normalizer.reset()
        spectrum.reset()
    }

    private fun applyIfNeeded() {
        val cfg = config
        if (cfg === appliedConfig) return
        appliedConfig = cfg
        preampLinear = if (cfg.eqEnabled) dbToLinear(cfg.preampDb.coerceIn(-12f, 12f)) else 1f
        rgLinear = if (cfg.hasReplayGainTag) {
            ReplayGainParser.linearGain(cfg.replayGainDb, cfg.replayGainPeak)
        } else 1f
        for (i in filters.indices) {
            val gain = if (cfg.eqEnabled && i < cfg.bandsDb.size) cfg.bandsDb[i].coerceIn(-12f, 12f) else 0f
            filters[i].configure(EqPresets.FREQUENCIES_HZ[i], sampleRate, gain)
        }
    }

    fun processInterleaved(samples: FloatArray, frameCount: Int, channels: Int) {
        applyIfNeeded()
        val cfg = config
        val chCount = channels.coerceIn(1, 8)
        val useEq = cfg.eqEnabled
        val useRg = cfg.hasReplayGainTag && (cfg.normalizationMode == NORM_REPLAYGAIN || cfg.normalizationMode == NORM_AUTO)
        val useDynamic = !cfg.hasReplayGainTag && cfg.normalizationMode == NORM_AUTO
        val useSpectrum = cfg.spectrumEnabled
        val needLimiter = useEq || useRg || useDynamic

        var idx = 0
        for (f in 0 until frameCount) {
            var mono = 0f
            var monoSq = 0f
            for (c in 0 until chCount) {
                var s = samples[idx + c]
                if (useEq) {
                    s *= preampLinear
                    for (b in filters.indices) s = filters[b].process(s, c)
                }
                if (useRg) s *= rgLinear
                mono += s
                monoSq += s * s
                samples[idx + c] = s
            }
            val invCh = 1f / chCount
            mono *= invCh
            val dynGain = if (useDynamic) normalizer.nextGain(monoSq * invCh) else 1f
            for (c in 0 until chCount) {
                var s = samples[idx + c] * dynGain
                if (needLimiter) s = SoftLimiter.process(s)
                samples[idx + c] = s.coerceIn(-1f, 1f)
            }
            if (useSpectrum) spectrum.pushMono(mono * dynGain)
            idx += chCount
        }
    }
}
