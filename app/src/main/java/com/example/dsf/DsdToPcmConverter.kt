package com.example.dsf

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

enum class TargetSampleRateSetting(val label: String, val base44kHz: Int?, val base48kHz: Int?) {
    AUTO("自适应 (最佳)", null, null),
    PCM_44_1("44.1 / 48 kHz", 44_100, 48_000),
    PCM_88_2("88.2 / 96 kHz", 88_200, 96_000),
    PCM_176_4("176.4 / 192 kHz", 176_400, 192_000),
    PCM_352_8("352.8 / 384 kHz", 352_800, 384_000),
}

enum class DsdFirOrder(
    val label: String,
    val bytesMultiplier: Int,
    val minBytes: Int,
    val maxBytes: Int,
) {
    STANDARD("标准阶数 (1x)", 4, 16, 64),
    HIGH("高阶精度 (2x)", 6, 24, 96),
    ULTRA("极高阶 (4x)", 8, 32, 128),
}

enum class LpfCutoffSetting(val hz: Int, val label: String) {
    CUTOFF_24K(24_000, "24 kHz (温润)"),
    CUTOFF_30K(30_000, "30 kHz (录音室)"),
    CUTOFF_40K(40_000, "40 kHz (宽频)"),
    CUTOFF_50K(50_000, "50 kHz (极净)"),
}

enum class FirWindowType(val label: String, val description: String) {
    BLACKMAN_HARRIS("Blackman-Harris", "-92 dB 极深阻带抑制，超高频噪声最干净"),
    KAISER("Kaiser-Bessel", "-75 dB 均衡过渡带，瞬态与相位兼顾"),
    HANN("Hann 顺滑", "缓降滚降特性，听感更柔和自然"),
}

enum class OutputBitFormat(val label: String) {
    FLOAT_32("32-bit 浮点直通"),
    PCM_16_TPDF("16-bit + TPDF 抖动"),
}

enum class StereoOutputMode(val label: String, val subtitle: String) {
    STEREO("原生立体声", "保持左右声道原始分离度"),
    HEADPHONE_CROSSFEED("耳机声场交叉馈送", "模拟音箱自然听感，缓解头中效应"),
    MONO_SUM("单声道合并", "L+R 等电平混合输出"),
    SWAP_LR("左右声道互换", "反转 L/R 声道输出"),
}

enum class AudioBufferMode(val label: String, val multiplier: Int) {
    LOW_LATENCY("低延迟 (4x)", 4),
    HIGH_STABILITY("抗抖动高缓冲 (8x)", 8),
}

enum class AudioFocusMode(val label: String, val subtitle: String) {
    NONE("不请求焦点", "完全不影响其他应用音量，支持自由混音"),
    TRANSIENT_MAY_DUCK("允许混音 (May Duck)", "请求 AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK 允许系统混音"),
    GAIN("独占焦点 (Gain)", "接管系统音频焦点，来电或切歌时自动暂停或降音"),
}

data class DspSettings(
    val targetSampleRate: TargetSampleRateSetting = TargetSampleRateSetting.AUTO,
    val lpfCutoff: LpfCutoffSetting = LpfCutoffSetting.CUTOFF_30K,
    val firWindowType: FirWindowType = FirWindowType.BLACKMAN_HARRIS,
    val dsdFirOrder: DsdFirOrder = DsdFirOrder.STANDARD,
    val outputBitFormat: OutputBitFormat = OutputBitFormat.FLOAT_32,
    val stereoMode: StereoOutputMode = StereoOutputMode.STEREO,
    val bufferMode: AudioBufferMode = AudioBufferMode.LOW_LATENCY,
    val sacdGainBoost6Db: Boolean = true,
    val dsdDcBlockerEnabled: Boolean = true,
    val dsdDeEmphasisEnabled: Boolean = false,
    val dsdPhaseInvert: Boolean = false,
    val preampGainDb: Float = 0.0f,
    val channelBalance: Float = 0.0f, // -1.0f (全左) .. 0.0f (居中) .. +1.0f (全右)
    val softLimiterEnabled: Boolean = false,
    val usbExclusiveMode: Boolean = false,
    val antiStutterBufferEnabled: Boolean = true,
    val backgroundThreadBoost: Boolean = true,
    val audioFocusMode: AudioFocusMode = AudioFocusMode.NONE,
)

/**
 * High-precision polyphase lookup-table (LUT) FIR decimator for 1-bit DSD to 32-bit float PCM.
 * Supports Blackman-Harris / Kaiser / Hann windowing, preamp trim, channel balance,
 * headphone crossfeed, and TPDF dithering for 16-bit DAC compatibility.
 */
class DsdToPcmConverter(
    val dsdSampleRateHz: Int,
    val channelCount: Int,
    val isLsbFirst: Boolean,
    val targetRateSetting: TargetSampleRateSetting,
    val lpfCutoffHz: Int,
    val firWindowType: FirWindowType = FirWindowType.BLACKMAN_HARRIS,
    val sacdGainBoost6Db: Boolean = true,
    val softLimiterEnabled: Boolean = false,
    val firOrder: DsdFirOrder = DsdFirOrder.STANDARD,
    val dcBlockerEnabled: Boolean = true,
    val deEmphasisEnabled: Boolean = false,
    val phaseInvert: Boolean = false,
) {
    val outputSampleRateHz: Int
    val bytesPerStep: Int
    private val filterBytes: Int
    private val lut: Array<FloatArray>
    private val ringBuffers: Array<ByteArray>
    private val ringIndices: IntArray
    private val baseSacdGain: Float = if (sacdGainBoost6Db) 10.0.pow(6.0 / 20.0).toFloat() else 1.0f

    // 5 Hz DC blocker state per channel
    private val dcAlpha: Float
    private val dcPrevX = FloatArray(channelCount.coerceAtLeast(1))
    private val dcPrevY = FloatArray(channelCount.coerceAtLeast(1))

    // 50/15 us SACD/CD de-emphasis bilinear IIR filter state per channel
    private val deEmphB0: Float
    private val deEmphB1: Float
    private val deEmphA1: Float
    private val deEmphPrevX = FloatArray(channelCount.coerceAtLeast(1))
    private val deEmphPrevY = FloatArray(channelCount.coerceAtLeast(1))

    // Crossfeed state (single-pole ~700Hz low-pass for opposite channel bleed)
    private var cfStateL = 0f
    private var cfStateR = 0f
    private val cfAlpha: Float
    private var ditherSeed: Int = 0x13579BDF
    private lateinit var peakLimiter: PurePeakLimiter

    private fun nextDitherUnit(): Float {
        var x = ditherSeed
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        ditherSeed = x
        val r1 = ((x ushr 8) and 0xFFFF) / 65535.0f
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        ditherSeed = x
        val r2 = ((x ushr 8) and 0xFFFF) / 65535.0f
        return r1 - r2
    }

    init {
        val is48kFamily = (dsdSampleRateHz % 48_000 == 0) && (dsdSampleRateHz % 44_100 != 0)
        val desiredRate = when (targetRateSetting) {
            TargetSampleRateSetting.AUTO -> {
                when {
                    dsdSampleRateHz >= 11_289_600 -> if (is48kFamily) 192_000 else 176_400
                    dsdSampleRateHz >= 5_644_800 -> if (is48kFamily) 96_000 else 88_200
                    else -> if (is48kFamily) 96_000 else 88_200
                }
            }
            else -> {
                if (is48kFamily) targetRateSetting.base48kHz!! else targetRateSetting.base44kHz!!
            }
        }

        val rawByteStep = (dsdSampleRateHz / (desiredRate * 8)).coerceAtLeast(1)
        bytesPerStep = rawByteStep.coerceAtMost(64)
        outputSampleRateHz = (dsdSampleRateHz / (bytesPerStep * 8)).coerceIn(22_050, 384_000)

        cfAlpha = (1.0 - exp(-2.0 * PI * 700.0 / outputSampleRateHz)).toFloat().coerceIn(0.01f, 0.5f)
        dcAlpha = exp(-2.0 * PI * 5.0 / outputSampleRateHz).toFloat().coerceIn(0.95f, 0.9999f)
        val kDeEmph = 2.0 * outputSampleRateHz.toDouble()
        val a0DeEmph = 1.0 + kDeEmph * 50e-6
        deEmphB0 = ((1.0 + kDeEmph * 15e-6) / a0DeEmph).toFloat()
        deEmphB1 = ((1.0 - kDeEmph * 15e-6) / a0DeEmph).toFloat()
        deEmphA1 = ((1.0 - kDeEmph * 50e-6) / a0DeEmph).toFloat()
        peakLimiter = PurePeakLimiter(outputSampleRateHz)

        filterBytes = (bytesPerStep * firOrder.bytesMultiplier).coerceIn(firOrder.minBytes, firOrder.maxBytes)
        val numTaps = filterBytes * 8

        val nyquistSafeCutoff = outputSampleRateHz * 0.43
        val effectiveCutoff = minOf(lpfCutoffHz.toDouble(), nyquistSafeCutoff)
        val normalizedCutoff = (effectiveCutoff / dsdSampleRateHz.toDouble()).coerceIn(0.0005, 0.45)

        val coeffs = DoubleArray(numTaps)
        val center = (numTaps - 1) / 2.0
        var sum = 0.0
        val kaiserBeta = 7.5
        val i0Beta = besselI0(kaiserBeta)

        for (n in 0 until numTaps) {
            val m = n - center
            val sinc = if (m == 0.0) {
                2.0 * normalizedCutoff
            } else {
                sin(2.0 * PI * normalizedCutoff * m) / (PI * m)
            }
            val window = when (firWindowType) {
                FirWindowType.BLACKMAN_HARRIS -> {
                    val ratio = (2.0 * PI * n) / (numTaps - 1).toDouble()
                    0.35875 -
                        0.48829 * cos(ratio) +
                        0.14128 * cos(2.0 * ratio) -
                        0.01168 * cos(3.0 * ratio)
                }
                FirWindowType.KAISER -> {
                    val x = (2.0 * n / (numTaps - 1).toDouble()) - 1.0
                    val arg = kaiserBeta * sqrt((1.0 - x * x).coerceAtLeast(0.0))
                    besselI0(arg) / i0Beta
                }
                FirWindowType.HANN -> {
                    val ratio = (2.0 * PI * n) / (numTaps - 1).toDouble()
                    0.5 * (1.0 - cos(ratio))
                }
            }
            val v = sinc * window
            coeffs[n] = v
            sum += v
        }
        val invSum = if (sum != 0.0) 1.0 / sum else 1.0
        for (n in 0 until numTaps) {
            coeffs[n] *= invSum
        }

        lut = Array(filterBytes) { byteIdx ->
            FloatArray(256) { byteVal ->
                var acc = 0.0
                for (bit in 0 until 8) {
                    val bitSet = if (isLsbFirst) {
                        ((byteVal ushr bit) and 1) != 0
                    } else {
                        ((byteVal ushr (7 - bit)) and 1) != 0
                    }
                    val dsdBit = if (bitSet) 1.0 else -1.0
                    acc += dsdBit * coeffs[byteIdx * 8 + bit]
                }
                acc.toFloat()
            }
        }

        ringBuffers = Array(channelCount) { ByteArray(filterBytes) { 0x69.toByte() } }
        ringIndices = IntArray(channelCount) { 0 }
    }

    fun reset() {
        for (ch in 0 until channelCount) {
            ringBuffers[ch].fill(0x69.toByte())
            ringIndices[ch] = 0
        }
        dcPrevX.fill(0f)
        dcPrevY.fill(0f)
        deEmphPrevX.fill(0f)
        deEmphPrevY.fill(0f)
        cfStateL = 0f
        cfStateR = 0f
        peakLimiter.reset()
    }

    fun convertInterleavedBlock(
        channelBlocks: Array<ByteArray>,
        validBytesPerChannel: Int,
        outPcm: FloatArray,
        preampGainDb: Float = 0.0f,
    ): Int {
        val steps = validBytesPerChannel / bytesPerStep
        if (steps <= 0) return 0

        val channels = channelCount
        val fBytes = filterBytes
        val stepBytes = bytesPerStep
        val phaseSign = if (phaseInvert) -1.0f else 1.0f
        val totalGain = baseSacdGain * 10.0.pow(preampGainDb / 20.0).toFloat() * phaseSign

        var outIdx = 0
        for (step in 0 until steps) {
            val srcOffset = step * stepBytes
            for (ch in 0 until channels) {
                val ring = ringBuffers[ch]
                var rPos = ringIndices[ch]
                val src = channelBlocks[ch]

                for (s in 0 until stepBytes) {
                    ring[rPos] = src[srcOffset + s]
                    rPos++
                    if (rPos == fBytes) rPos = 0
                }
                ringIndices[ch] = rPos

                var sum = 0.0f
                var idx = rPos
                for (k in 0 until fBytes) {
                    sum += lut[k][ring[idx].toInt() and 0xFF]
                    idx++
                    if (idx == fBytes) idx = 0
                }

                val scaled = sum * totalGain
                var sample = if (scaled.isFinite()) scaled else 0f

                if (dcBlockerEnabled) {
                    val dcOut = sample - dcPrevX[ch] + dcAlpha * dcPrevY[ch]
                    dcPrevX[ch] = sample
                    dcPrevY[ch] = if (dcOut.isFinite()) dcOut else 0f
                    sample = dcPrevY[ch]
                }

                if (deEmphasisEnabled) {
                    val deOut = deEmphB0 * sample + deEmphB1 * deEmphPrevX[ch] - deEmphA1 * deEmphPrevY[ch]
                    deEmphPrevX[ch] = sample
                    deEmphPrevY[ch] = if (deOut.isFinite()) deOut else 0f
                    sample = deEmphPrevY[ch]
                }

                if (outIdx < outPcm.size) {
                    outPcm[outIdx++] = sample
                }
            }
        }
        return outIdx
    }

    fun applyStereoPostProcessing(
        stereoBuffer: FloatArray,
        floatCount: Int,
        outputChannels: Int,
        stereoMode: StereoOutputMode,
        channelBalance: Float,
    ) {
        if (outputChannels != 2) {
            for (i in 0 until floatCount) {
                if (!stereoBuffer[i].isFinite()) stereoBuffer[i] = 0f
            }
            return
        }

        val leftGain = (1.0f - channelBalance.coerceAtLeast(0f)).coerceIn(0f, 1f)
        val rightGain = (1.0f + channelBalance.coerceAtMost(0f)).coerceIn(0f, 1f)

        var i = 0
        while (i + 1 < floatCount) {
            var l = if (stereoBuffer[i].isFinite()) stereoBuffer[i] else 0f
            var r = if (stereoBuffer[i + 1].isFinite()) stereoBuffer[i + 1] else 0f

            when (stereoMode) {
                StereoOutputMode.STEREO -> Unit
                StereoOutputMode.HEADPHONE_CROSSFEED -> {
                    cfStateL += cfAlpha * (l - cfStateL)
                    cfStateR += cfAlpha * (r - cfStateR)
                    l = l * 0.86f + cfStateR * 0.28f
                    r = r * 0.86f + cfStateL * 0.28f
                }
                StereoOutputMode.MONO_SUM -> {
                    val m = (l + r) * 0.5f
                    l = m
                    r = m
                }
                StereoOutputMode.SWAP_LR -> {
                    val tmp = l
                    l = r
                    r = tmp
                }
            }

            stereoBuffer[i] = l * leftGain
            stereoBuffer[i + 1] = r * rightGain
            i += 2
        }
    }

    fun applyFinalSafetyCeiling(
        buffer: FloatArray,
        floatCount: Int,
        channels: Int,
        softLimiterEnabled: Boolean,
    ) {
        val ceiling = if (softLimiterEnabled) 0.950f else 0.992f
        peakLimiter.process(buffer, floatCount, channels, ceiling)
    }

    fun quantizeTo16BitTpdf(srcFloat: FloatArray, floatCount: Int, dstShort: ShortArray) {
        val scale = 32767.0f
        for (i in 0 until floatCount) {
            val raw = srcFloat[i]
            val safe = if (raw.isFinite()) raw.coerceIn(-1.0f, 1.0f) else 0f
            val scaled = (safe * scale) + nextDitherUnit()
            dstShort[i] = scaled.toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private fun besselI0(x: Double): Double {
        var sum = 1.0
        var term = 1.0
        val y = x * x / 4.0
        for (k in 1..20) {
            term *= y / (k * k)
            sum += term
            if (term < 1e-12 * sum) break
        }
        return sum
    }
}

/**
 * Shared real-time PCM post-processor for standard formats (FLAC, MP3, WAV, AAC, OGG, OPUS, etc.).
 * Provides preamp trim, tanh soft limiter, headphone crossfeed, mono/swap, balance, and 16-bit TPDF dither.
 */
class PcmPostProcessor(sampleRateHz: Int) {
    private var cfStateL = 0f
    private var cfStateR = 0f
    private val cfAlpha: Float = (1.0 - exp(-2.0 * PI * 700.0 / sampleRateHz.coerceAtLeast(8000)))
        .toFloat()
        .coerceIn(0.01f, 0.5f)
    private val fadeInTotalFrames: Int = (sampleRateHz / 200).coerceIn(64, 512)
    private var fadeInFramePos: Int = 0
    private var ditherSeed: Int = 0x2468ACE1
    private val peakLimiter = PurePeakLimiter(sampleRateHz)

    private fun nextDitherUnit(): Float {
        var x = ditherSeed
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        ditherSeed = x
        val r1 = ((x ushr 8) and 0xFFFF) / 65535.0f
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        ditherSeed = x
        val r2 = ((x ushr 8) and 0xFFFF) / 65535.0f
        return r1 - r2
    }

    fun reset() {
        cfStateL = 0f
        cfStateR = 0f
        fadeInFramePos = 0
        peakLimiter.reset()
    }

    fun applyGainAndLimiter(
        buffer: FloatArray,
        floatCount: Int,
        preampGainDb: Float,
        @Suppress("UNUSED_PARAMETER") softLimiterEnabled: Boolean,
    ) {
        val hasPreamp = abs(preampGainDb) >= 0.01f
        val gain = if (hasPreamp) 10.0.pow(preampGainDb / 20.0).toFloat() else 1.0f
        for (i in 0 until floatCount) {
            val raw = buffer[i]
            buffer[i] = if (raw.isFinite()) (if (hasPreamp) raw * gain else raw) else 0f
        }
    }

    fun applyStereoPostProcessing(
        stereoBuffer: FloatArray,
        floatCount: Int,
        outputChannels: Int,
        stereoMode: StereoOutputMode,
        channelBalance: Float,
    ) {
        if (outputChannels != 2) {
            if (fadeInFramePos < fadeInTotalFrames) {
                for (i in 0 until floatCount) {
                    val ramp = (fadeInFramePos.toFloat() / fadeInTotalFrames).coerceIn(0f, 1f)
                    val s = stereoBuffer[i]
                    stereoBuffer[i] = if (s.isFinite()) s * ramp else 0f
                    if (fadeInFramePos < fadeInTotalFrames) fadeInFramePos++
                }
            }
            return
        }

        val leftGain = (1.0f - channelBalance.coerceAtLeast(0f)).coerceIn(0f, 1f)
        val rightGain = (1.0f + channelBalance.coerceAtMost(0f)).coerceIn(0f, 1f)

        var i = 0
        while (i + 1 < floatCount) {
            var l = if (stereoBuffer[i].isFinite()) stereoBuffer[i] else 0f
            var r = if (stereoBuffer[i + 1].isFinite()) stereoBuffer[i + 1] else 0f

            when (stereoMode) {
                StereoOutputMode.STEREO -> Unit
                StereoOutputMode.HEADPHONE_CROSSFEED -> {
                    cfStateL += cfAlpha * (l - cfStateL)
                    cfStateR += cfAlpha * (r - cfStateR)
                    l = l * 0.86f + cfStateR * 0.28f
                    r = r * 0.86f + cfStateL * 0.28f
                }
                StereoOutputMode.MONO_SUM -> {
                    val m = (l + r) * 0.5f
                    l = m
                    r = m
                }
                StereoOutputMode.SWAP_LR -> {
                    val tmp = l
                    l = r
                    r = tmp
                }
            }

            val ramp = if (fadeInFramePos < fadeInTotalFrames) {
                val g = fadeInFramePos.toFloat() / fadeInTotalFrames
                fadeInFramePos++
                g
            } else {
                1.0f
            }

            stereoBuffer[i] = l * leftGain * ramp
            stereoBuffer[i + 1] = r * rightGain * ramp
            i += 2
        }
    }

    fun applyFinalSafetyCeiling(
        buffer: FloatArray,
        floatCount: Int,
        softLimiterEnabled: Boolean,
        channels: Int = 2,
    ) {
        val ceiling = if (softLimiterEnabled) 0.950f else 0.992f
        peakLimiter.process(buffer, floatCount, channels, ceiling)
    }

    fun quantizeTo16BitTpdf(srcFloat: FloatArray, floatCount: Int, dstShort: ShortArray) {
        val scale = 32767.0f
        for (i in 0 until floatCount) {
            val raw = srcFloat[i]
            val safe = if (raw.isFinite()) raw.coerceIn(-1.0f, 1.0f) else 0f
            val scaled = (safe * scale) + nextDitherUnit()
            dstShort[i] = scaled.toInt().coerceIn(-32768, 32767).toShort()
        }
    }
}

/**
 * Pure transparent envelope peak limiter:
 * - Strictly 1:1 unity gain (no compression, no waveshaping) whenever signal peaks <= ceiling.
 * - Smoothly attenuates transient overs above ceiling with instant peak-tracking attack
 *   and gentle ~80ms exponential release, eliminating harmonic distortion and hard clipping.
 */
class PurePeakLimiter(sampleRateHz: Int) {
    private val releaseCoeff: Float = exp(-1.0 / (0.080 * sampleRateHz.coerceAtLeast(8000))).toFloat()
    private var envelopeGain: Float = 1.0f

    fun reset() {
        envelopeGain = 1.0f
    }

    fun process(
        buffer: FloatArray,
        floatCount: Int,
        channels: Int,
        ceiling: Float,
    ) {
        if (floatCount <= 0) return
        val ch = channels.coerceAtLeast(1)
        var i = 0
        while (i < floatCount) {
            var framePeak = 0f
            val end = (i + ch).coerceAtMost(floatCount)
            for (c in i until end) {
                val raw = buffer[c]
                if (!raw.isFinite()) {
                    buffer[c] = 0f
                } else {
                    val a = abs(raw)
                    if (a > framePeak) framePeak = a
                }
            }

            val neededGain = if (framePeak > ceiling && framePeak > 1e-6f) {
                (ceiling / framePeak).coerceIn(0.01f, 1.0f)
            } else {
                1.0f
            }

            envelopeGain = if (neededGain < envelopeGain) {
                neededGain
            } else {
                1.0f - releaseCoeff * (1.0f - envelopeGain)
            }

            if (envelopeGain < 0.99999f) {
                for (c in i until end) {
                    buffer[c] = (buffer[c] * envelopeGain).coerceIn(-0.999f, 0.999f)
                }
            } else if (framePeak > 0.999f) {
                for (c in i until end) {
                    buffer[c] = buffer[c].coerceIn(-0.999f, 0.999f)
                }
            }
            i += ch
        }
    }
}

/**
 * Stateful multi-channel linear resampler used whenever hardware AudioTrack forces
 * a different sample rate than the upstream decoder so Decoder -> DSP/EQ -> AudioTrack stay locked.
 */
class InterleavedLinearResampler(
    private val inputRateHz: Int,
    private val outputRateHz: Int,
    private val channels: Int,
) {
    private val step = inputRateHz.toDouble() / outputRateHz.toDouble().coerceAtLeast(1.0)
    private var phase = 0.0
    private val prevFrame = FloatArray(channels.coerceAtLeast(1))
    private var hasPrev = false

    fun reset() {
        phase = 0.0
        prevFrame.fill(0f)
        hasPrev = false
    }

    fun resample(
        src: FloatArray,
        srcFloatCount: Int,
        ensureCapacity: (Int) -> FloatArray,
    ): Int {
        val ch = channels.coerceAtLeast(1)
        val inFrames = srcFloatCount / ch
        if (inFrames <= 0) return 0
        if (inputRateHz == outputRateHz) {
            val out = ensureCapacity(srcFloatCount)
            System.arraycopy(src, 0, out, 0, srcFloatCount)
            return srcFloatCount
        }

        val estimatedOutFrames = ((inFrames / step).toInt() + 8).coerceAtLeast(16)
        val out = ensureCapacity(estimatedOutFrames * ch)
        var outIdx = 0

        if (!hasPrev) {
            for (c in 0 until ch) prevFrame[c] = src[c]
            hasPrev = true
        }

        while (phase < inFrames.toDouble()) {
            val idx0 = kotlin.math.floor(phase).toInt()
            val frac = (phase - idx0).toFloat()
            if (idx0 < 0) {
                for (c in 0 until ch) {
                    val s0 = prevFrame[c]
                    val s1 = src[c]
                    out[outIdx++] = s0 + (s1 - s0) * (1.0f + frac)
                }
            } else if (idx0 + 1 < inFrames) {
                val base0 = idx0 * ch
                val base1 = (idx0 + 1) * ch
                for (c in 0 until ch) {
                    val s0 = src[base0 + c]
                    val s1 = src[base1 + c]
                    out[outIdx++] = s0 + (s1 - s0) * frac
                }
            } else {
                // Need next block's frame 0 for exact boundary interpolation; stop cleanly and carry prevFrame
                break
            }
            phase += step
        }

        val lastBase = (inFrames - 1) * ch
        for (c in 0 until ch) prevFrame[c] = src[lastBase + c]
        phase -= inFrames.toDouble()
        return outIdx
    }
}
