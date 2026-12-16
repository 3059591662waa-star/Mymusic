package com.example.dsf

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

enum class TargetSampleRateSetting(val label: String, val base44kHz: Int?, val base48kHz: Int?) {
    AUTO("自适应 (最佳)", null, null),
    PCM_44_1("44.1 / 48 kHz", 44_100, 48_000),
    PCM_88_2("88.2 / 96 kHz", 88_200, 96_000),
    PCM_176_4("176.4 / 192 kHz", 176_400, 192_000),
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
    LOW_LATENCY("低延迟 (2x)", 2),
    HIGH_STABILITY("抗抖动高缓冲 (4x)", 4),
}

data class DspSettings(
    val targetSampleRate: TargetSampleRateSetting = TargetSampleRateSetting.AUTO,
    val lpfCutoff: LpfCutoffSetting = LpfCutoffSetting.CUTOFF_30K,
    val firWindowType: FirWindowType = FirWindowType.BLACKMAN_HARRIS,
    val outputBitFormat: OutputBitFormat = OutputBitFormat.FLOAT_32,
    val stereoMode: StereoOutputMode = StereoOutputMode.STEREO,
    val bufferMode: AudioBufferMode = AudioBufferMode.LOW_LATENCY,
    val sacdGainBoost6Db: Boolean = true,
    val preampGainDb: Float = 0.0f,
    val channelBalance: Float = 0.0f, // -1.0f (全左) .. 0.0f (居中) .. +1.0f (全右)
    val softLimiterEnabled: Boolean = false,
    val usbExclusiveMode: Boolean = false,
    val antiStutterBufferEnabled: Boolean = true,
    val backgroundThreadBoost: Boolean = true,
    val audioFocusEnabled: Boolean = true,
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
) {
    val outputSampleRateHz: Int
    val bytesPerStep: Int
    private val filterBytes: Int
    private val lut: Array<FloatArray>
    private val ringBuffers: Array<ByteArray>
    private val ringIndices: IntArray
    private val baseSacdGain: Float = if (sacdGainBoost6Db) 10.0.pow(6.0 / 20.0).toFloat() else 1.0f

    // Crossfeed state (single-pole ~700Hz low-pass for opposite channel bleed)
    private var cfStateL = 0f
    private var cfStateR = 0f
    private val cfAlpha: Float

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

        filterBytes = (bytesPerStep * 4).coerceIn(16, 64)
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
        cfStateL = 0f
        cfStateR = 0f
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
        val totalGain = baseSacdGain * 10.0.pow(preampGainDb / 20.0).toFloat()
        val useLimiter = softLimiterEnabled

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

                var sample = sum * totalGain
                if (useLimiter) {
                    if (sample > 0.90f || sample < -0.90f) {
                        sample = tanh(sample.toDouble()).toFloat()
                    }
                } else {
                    sample = sample.coerceIn(-1.0f, 1.0f)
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
            // Mono source: balance doesn't apply meaningfully, keep as-is
            return
        }

        val leftGain = (1.0f - channelBalance.coerceAtLeast(0f)).coerceIn(0f, 1f)
        val rightGain = (1.0f + channelBalance.coerceAtMost(0f)).coerceIn(0f, 1f)

        var i = 0
        while (i + 1 < floatCount) {
            var l = stereoBuffer[i]
            var r = stereoBuffer[i + 1]

            when (stereoMode) {
                StereoOutputMode.STEREO -> Unit
                StereoOutputMode.HEADPHONE_CROSSFEED -> {
                    cfStateL += cfAlpha * (l - cfStateL)
                    cfStateR += cfAlpha * (r - cfStateR)
                    val newL = (l * 0.86f + cfStateR * 0.28f).coerceIn(-1f, 1f)
                    val newR = (r * 0.86f + cfStateL * 0.28f).coerceIn(-1f, 1f)
                    l = newL
                    r = newR
                }
                StereoOutputMode.MONO_SUM -> {
                    val m = ((l + r) * 0.5f).coerceIn(-1f, 1f)
                    l = m
                    r = m
                }
                StereoOutputMode.SWAP_LR -> {
                    val tmp = l
                    l = r
                    r = tmp
                }
            }

            stereoBuffer[i] = (l * leftGain).coerceIn(-1f, 1f)
            stereoBuffer[i + 1] = (r * rightGain).coerceIn(-1f, 1f)
            i += 2
        }
    }

    fun quantizeTo16BitTpdf(srcFloat: FloatArray, floatCount: Int, dstShort: ShortArray) {
        val scale = 32767.0f
        for (i in 0 until floatCount) {
            val tpdfDither = (Random.nextFloat() - Random.nextFloat())
            val scaled = (srcFloat[i] * scale) + tpdfDither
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

    fun reset() {
        cfStateL = 0f
        cfStateR = 0f
    }

    fun applyGainAndLimiter(
        buffer: FloatArray,
        floatCount: Int,
        preampGainDb: Float,
        softLimiterEnabled: Boolean,
    ) {
        val gain = 10.0.pow(preampGainDb / 20.0).toFloat()
        for (i in 0 until floatCount) {
            var sample = buffer[i] * gain
            if (softLimiterEnabled) {
                if (sample > 0.90f || sample < -0.90f) {
                    sample = tanh(sample.toDouble()).toFloat()
                }
            } else {
                sample = sample.coerceIn(-1.0f, 1.0f)
            }
            buffer[i] = sample
        }
    }

    fun applyStereoPostProcessing(
        stereoBuffer: FloatArray,
        floatCount: Int,
        outputChannels: Int,
        stereoMode: StereoOutputMode,
        channelBalance: Float,
    ) {
        if (outputChannels != 2) return

        val leftGain = (1.0f - channelBalance.coerceAtLeast(0f)).coerceIn(0f, 1f)
        val rightGain = (1.0f + channelBalance.coerceAtMost(0f)).coerceIn(0f, 1f)

        var i = 0
        while (i + 1 < floatCount) {
            var l = stereoBuffer[i]
            var r = stereoBuffer[i + 1]

            when (stereoMode) {
                StereoOutputMode.STEREO -> Unit
                StereoOutputMode.HEADPHONE_CROSSFEED -> {
                    cfStateL += cfAlpha * (l - cfStateL)
                    cfStateR += cfAlpha * (r - cfStateR)
                    val newL = (l * 0.86f + cfStateR * 0.28f).coerceIn(-1f, 1f)
                    val newR = (r * 0.86f + cfStateL * 0.28f).coerceIn(-1f, 1f)
                    l = newL
                    r = newR
                }
                StereoOutputMode.MONO_SUM -> {
                    val m = ((l + r) * 0.5f).coerceIn(-1f, 1f)
                    l = m
                    r = m
                }
                StereoOutputMode.SWAP_LR -> {
                    val tmp = l
                    l = r
                    r = tmp
                }
            }

            stereoBuffer[i] = (l * leftGain).coerceIn(-1f, 1f)
            stereoBuffer[i + 1] = (r * rightGain).coerceIn(-1f, 1f)
            i += 2
        }
    }

    fun quantizeTo16BitTpdf(srcFloat: FloatArray, floatCount: Int, dstShort: ShortArray) {
        val scale = 32767.0f
        for (i in 0 until floatCount) {
            val tpdfDither = (Random.nextFloat() - Random.nextFloat())
            val scaled = (srcFloat[i] * scale) + tpdfDither
            dstShort[i] = scaled.toInt().coerceIn(-32768, 32767).toShort()
        }
    }
}
