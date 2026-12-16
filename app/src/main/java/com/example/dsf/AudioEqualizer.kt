package com.example.dsf

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

val EQ_BAND_LABELS = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")
private val EQ_CENTER_FREQS_HZ = floatArrayOf(60f, 230f, 910f, 3600f, 14000f)

enum class PlaybackQualityPreference(
    val label: String,
    val shortBadge: String,
    val description: String,
    val targetDsdRate: TargetSampleRateSetting,
    val neteaseLevel: String,
    val neteaseBr: Int,
) {
    AUTO(
        label = "智能自适应",
        shortBadge = "AUTO",
        description = "按平台与当前网络优先匹配最高可用音质",
        targetDsdRate = TargetSampleRateSetting.AUTO,
        neteaseLevel = "lossless",
        neteaseBr = 999000,
    ),
    MASTER(
        label = "超清母带 / Hi-Res",
        shortBadge = "HR",
        description = "优先请求母带级 / Hi-Res 最高规格无损音频流",
        targetDsdRate = TargetSampleRateSetting.PCM_176_4,
        neteaseLevel = "jymaster",
        neteaseBr = 999000,
    ),
    LOSSLESS(
        label = "SQ 无损 FLAC",
        shortBadge = "SQ",
        description = "CD 级无损 FLAC（96kHz 精解输出，兼顾流量与音质）",
        targetDsdRate = TargetSampleRateSetting.PCM_88_2,
        neteaseLevel = "lossless",
        neteaseBr = 999000,
    ),
    HIGH(
        label = "HQ 极高 320k",
        shortBadge = "HQ",
        description = "320 kbps 高码率 MP3 / AAC，弱网环境依然稳定",
        targetDsdRate = TargetSampleRateSetting.PCM_88_2,
        neteaseLevel = "exhigh",
        neteaseBr = 320000,
    ),
    STANDARD(
        label = "标准流畅 128k",
        shortBadge = "STD",
        description = "128 kbps 标准压缩流，节省移动流量",
        targetDsdRate = TargetSampleRateSetting.PCM_44_1,
        neteaseLevel = "standard",
        neteaseBr = 128000,
    ),
}

enum class SoundEffectPreset(
    val label: String,
    val subtitle: String,
    val bandGainsDb: List<Float>,
    val spatialWidening: Float,
) {
    ORIGINAL(
        label = "原声直通",
        subtitle = "零染色原声直通输出",
        bandGainsDb = listOf(0f, 0f, 0f, 0f, 0f),
        spatialWidening = 0f,
    ),
    VOCAL(
        label = "人声清澈",
        subtitle = "突出人声细节与齿音通透度",
        bandGainsDb = listOf(-1.5f, 1.0f, 3.5f, 2.5f, 1.0f),
        spatialWidening = 0.1f,
    ),
    BASS(
        label = "重低音增强",
        subtitle = "饱满弹性低频下潜",
        bandGainsDb = listOf(5.0f, 3.0f, 0f, 0.5f, 1.0f),
        spatialWidening = 0.15f,
    ),
    ACG(
        label = "二次元 / ACG",
        subtitle = "明亮高频与清脆鼓点",
        bandGainsDb = listOf(2.5f, 0.5f, 1.5f, 3.5f, 4.0f),
        spatialWidening = 0.25f,
    ),
    CONCERT(
        label = "Live 现场声场",
        subtitle = "宽广立体环绕空间感",
        bandGainsDb = listOf(3.0f, 1.0f, -0.5f, 2.5f, 3.0f),
        spatialWidening = 0.45f,
    ),
    CLASSICAL(
        label = "古典厅堂",
        subtitle = "自然延伸弦乐与泛音",
        bandGainsDb = listOf(1.5f, 0.5f, 0f, 2.0f, 3.5f),
        spatialWidening = 0.3f,
    ),
    CUSTOM(
        label = "自定义音效",
        subtitle = "5 段手工微调与空间延展",
        bandGainsDb = listOf(0f, 0f, 0f, 0f, 0f),
        spatialWidening = 0f,
    ),
}

data class EqualizerSettings(
    val enabled: Boolean = false,
    val preset: SoundEffectPreset = SoundEffectPreset.ORIGINAL,
    val bandGainsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val spatialWidening: Float = 0f,
)

class RealTimeEqualizerProcessor(private val sampleRateHz: Int) {

    private class BiquadBand {
        var b0 = 1f
        var b1 = 0f
        var b2 = 0f
        var a1 = 0f
        var a2 = 0f
        var z1L = 0f
        var z2L = 0f
        var z1R = 0f
        var z2R = 0f
        var lastGainDb = Float.NaN
        var active = false

        fun updatePeaking(sampleRate: Int, centerFreqHz: Float, gainDb: Float, q: Float = 1.0f) {
            if (gainDb == lastGainDb) return
            lastGainDb = gainDb
            if (abs(gainDb) < 0.05f || centerFreqHz >= sampleRate * 0.45f) {
                active = false
                b0 = 1f
                b1 = 0f
                b2 = 0f
                a1 = 0f
                a2 = 0f
                return
            }
            active = true
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * centerFreqHz / sampleRate.coerceAtLeast(8000)
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha / a
            b0 = ((1.0 + alpha * a) / a0).toFloat()
            b1 = ((-2.0 * cosW0) / a0).toFloat()
            b2 = ((1.0 - alpha * a) / a0).toFloat()
            a1 = ((-2.0 * cosW0) / a0).toFloat()
            a2 = ((1.0 - alpha / a) / a0).toFloat()
        }

        fun resetState() {
            z1L = 0f
            z2L = 0f
            z1R = 0f
            z2R = 0f
        }

        fun processMono(sample: Float): Float {
            if (!active) return sample
            val out = b0 * sample + z1L
            z1L = b1 * sample - a1 * out + z2L
            z2L = b2 * sample - a2 * out
            return out
        }

        fun processLeft(sample: Float): Float {
            if (!active) return sample
            val out = b0 * sample + z1L
            z1L = b1 * sample - a1 * out + z2L
            z2L = b2 * sample - a2 * out
            return out
        }

        fun processRight(sample: Float): Float {
            if (!active) return sample
            val out = b0 * sample + z1R
            z1R = b1 * sample - a1 * out + z2R
            z2R = b2 * sample - a2 * out
            return out
        }
    }

    private val bands = Array(5) { BiquadBand() }

    fun reset() {
        bands.forEach { it.resetState() }
    }

    fun process(
        buffer: FloatArray,
        floatCount: Int,
        channels: Int,
        settings: EqualizerSettings,
    ) {
        if (!settings.enabled || floatCount <= 0 || channels <= 0) return

        var anyBandActive = false
        for (i in bands.indices) {
            val gain = settings.bandGainsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f)
            bands[i].updatePeaking(sampleRateHz, EQ_CENTER_FREQS_HZ[i], gain)
            if (bands[i].active) anyBandActive = true
        }
        val widen = settings.spatialWidening.coerceIn(0f, 0.7f)
        if (!anyBandActive && widen < 0.01f) return

        val sideGain = 1f + widen
        if (channels == 1) {
            for (i in 0 until floatCount) {
                var s = buffer[i]
                if (anyBandActive) {
                    for (b in bands) s = b.processMono(s)
                }
                buffer[i] = if (abs(s) > 0.99f) tanh(s.toDouble()).toFloat() else s
            }
        } else {
            val frames = floatCount / channels
            for (f in 0 until frames) {
                val idx = f * channels
                var l = buffer[idx]
                var r = buffer[idx + 1]
                if (anyBandActive) {
                    for (b in bands) {
                        l = b.processLeft(l)
                        r = b.processRight(r)
                    }
                }
                if (widen >= 0.01f) {
                    val mid = 0.5f * (l + r)
                    val side = 0.5f * (l - r) * sideGain
                    l = mid + side
                    r = mid - side
                }
                buffer[idx] = if (abs(l) > 0.99f) tanh(l.toDouble()).toFloat() else l
                buffer[idx + 1] = if (abs(r) > 0.99f) tanh(r.toDouble()).toFloat() else r
            }
        }
    }
}
