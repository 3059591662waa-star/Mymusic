package com.example.dsf

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

val EOCO_EQ_BAND_LABELS = listOf(
    "31Hz",
    "62Hz",
    "125Hz",
    "250Hz",
    "500Hz",
    "1kHz",
    "2kHz",
    "4kHz",
    "8kHz",
    "16kHz",
)

val EOCO_EQ_CENTER_FREQS_HZ = floatArrayOf(
    31.25f,
    62.5f,
    125f,
    250f,
    500f,
    1000f,
    2000f,
    4000f,
    8000f,
    16000f,
)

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

enum class EocoEqPreset(
    val label: String,
    val subtitle: String,
    val bandGainsDb: List<Float>,
    val preampDb: Float = 0f,
    val bassBoost: Float = 0f,
    val clarityBoost: Float = 0f,
    val spatialWidening: Float = 0f,
) {
    BYPASS(
        label = "原声直通",
        subtitle = "零染色原声直通输出",
        bandGainsDb = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        preampDb = 0f,
        bassBoost = 0f,
        clarityBoost = 0f,
        spatialWidening = 0f,
    ),
    EOCO_HARMAN(
        label = "EocoEQ 哈曼参考",
        subtitle = "均衡饱满的现代声学参考曲线",
        bandGainsDb = listOf(2.8f, 2.2f, 1.0f, -0.5f, -0.8f, 0.2f, 1.6f, 2.6f, 2.2f, 1.4f),
        preampDb = -1.0f,
        bassBoost = 0.2f,
        clarityBoost = 0.2f,
        spatialWidening = 0.15f,
    ),
    VOCAL_CRYSTAL(
        label = "人声通透",
        subtitle = "突出人声细节与气声表现力",
        bandGainsDb = listOf(-1.8f, -1.0f, 0.2f, 1.4f, 2.4f, 3.6f, 3.2f, 2.2f, 1.2f, 0.4f),
        preampDb = -0.8f,
        bassBoost = 0f,
        clarityBoost = 0.35f,
        spatialWidening = 0.12f,
    ),
    DEEP_BASS(
        label = "超重低音",
        subtitle = "强劲下潜与弹性低频动态",
        bandGainsDb = listOf(6.0f, 5.2f, 3.6f, 1.5f, -0.5f, -0.5f, 0.4f, 1.0f, 1.4f, 0.8f),
        preampDb = -2.5f,
        bassBoost = 0.55f,
        clarityBoost = 0.1f,
        spatialWidening = 0.18f,
    ),
    HIGH_RES_AIR(
        label = "高解析空气感",
        subtitle = "细腻高频泛音与极低失真声底",
        bandGainsDb = listOf(0.8f, 0.5f, 0f, -0.4f, 0f, 0.8f, 2.0f, 3.4f, 4.2f, 4.8f),
        preampDb = -1.2f,
        bassBoost = 0.05f,
        clarityBoost = 0.48f,
        spatialWidening = 0.22f,
    ),
    ACG_LIVE(
        label = "ACG / Live",
        subtitle = "清脆鼓点、女声高频与现场包围感",
        bandGainsDb = listOf(3.2f, 2.4f, 0.8f, -0.8f, 0.5f, 1.8f, 2.6f, 3.8f, 3.6f, 2.4f),
        preampDb = -1.5f,
        bassBoost = 0.25f,
        clarityBoost = 0.3f,
        spatialWidening = 0.38f,
    ),
    CLASSICAL_HALL(
        label = "古典厅堂",
        subtitle = "自然管弦乐质感与开阔声场",
        bandGainsDb = listOf(2.0f, 1.4f, 0.6f, 0f, -0.4f, 0f, 1.2f, 2.4f, 3.0f, 3.6f),
        preampDb = -1.0f,
        bassBoost = 0.1f,
        clarityBoost = 0.25f,
        spatialWidening = 0.32f,
    ),
    ELECTRONIC_PULSE(
        label = "电音脉冲",
        subtitle = "深沉 Sub-Bass 与锐利高频瞬态",
        bandGainsDb = listOf(5.2f, 4.6f, 2.5f, 0f, -1.2f, -0.6f, 1.4f, 3.2f, 4.0f, 3.2f),
        preampDb = -2.2f,
        bassBoost = 0.45f,
        clarityBoost = 0.35f,
        spatialWidening = 0.28f,
    ),
    CUSTOM(
        label = "自定义曲线",
        subtitle = "10 段 EocoEQ 精细调音",
        bandGainsDb = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        preampDb = 0f,
        bassBoost = 0f,
        clarityBoost = 0f,
        spatialWidening = 0f,
    ),
}

data class EocoEqSettings(
    val enabled: Boolean = true,
    val preset: EocoEqPreset = EocoEqPreset.EOCO_HARMAN,
    val bandGainsDb: List<Float> = EocoEqPreset.EOCO_HARMAN.bandGainsDb,
    val preampDb: Float = EocoEqPreset.EOCO_HARMAN.preampDb,
    val bassBoost: Float = EocoEqPreset.EOCO_HARMAN.bassBoost,
    val clarityBoost: Float = EocoEqPreset.EOCO_HARMAN.clarityBoost,
    val spatialWidening: Float = EocoEqPreset.EOCO_HARMAN.spatialWidening,
) {
    fun isFlatZero(): Boolean {
        return bandGainsDb.all { abs(it) < 0.05f } &&
            abs(preampDb) < 0.05f &&
            bassBoost < 0.01f &&
            clarityBoost < 0.01f &&
            spatialWidening <= 0.01f
    }

    fun isEffectivelyBypassed(): Boolean = !enabled || isFlatZero()
}

/**
 * EocoEQ 10 段实时双二阶均衡器与声场处理引擎。
 * - 音乐化低 Q 值 (Peaking Q=0.85, Shelf Q=0.65)，降低相位振铃与刺耳感
 * - 逐样本参数平滑与滤波器状态保留，拖动滑块零爆音
 * - 开关关闭或全 0 参数时进入真正零接触旁路 (True Bypass)
 */
class EocoEqProcessor(private val sampleRateHz: Int) {

    private class Biquad {
        var b0 = 1.0
        var b1 = 0.0
        var b2 = 0.0
        var a1 = 0.0
        var a2 = 0.0

        var tb0 = 1.0
        var tb1 = 0.0
        var tb2 = 0.0
        var ta1 = 0.0
        var ta2 = 0.0

        var z1L = 0.0
        var z2L = 0.0
        var z1R = 0.0
        var z2R = 0.0
        var needsSmoothing = false
        var isTargetUnity = true

        fun reset() {
            z1L = 0.0
            z2L = 0.0
            z1R = 0.0
            z2R = 0.0
        }

        fun snapToTarget() {
            b0 = tb0
            b1 = tb1
            b2 = tb2
            a1 = ta1
            a2 = ta2
            needsSmoothing = false
        }

        fun configureUnity() {
            tb0 = 1.0
            tb1 = 0.0
            tb2 = 0.0
            ta1 = 0.0
            ta2 = 0.0
            isTargetUnity = true
            updateSmoothingFlag()
        }

        fun configurePeaking(freqHz: Double, q: Double, gainDb: Double, fs: Double) {
            if (abs(gainDb) < 0.05 || freqHz >= fs * 0.47) {
                configureUnity()
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * freqHz / fs
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q)

            val a0 = 1.0 + alpha / a
            tb0 = (1.0 + alpha * a) / a0
            tb1 = (-2.0 * cosW0) / a0
            tb2 = (1.0 - alpha * a) / a0
            ta1 = (-2.0 * cosW0) / a0
            ta2 = (1.0 - alpha / a) / a0
            isTargetUnity = false
            updateSmoothingFlag()
        }

        fun configureLowShelf(freqHz: Double, gainDb: Double, fs: Double) {
            if (abs(gainDb) < 0.05 || freqHz >= fs * 0.45) {
                configureUnity()
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * freqHz / fs
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * 0.65)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

            val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
            tb0 = (a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)) / a0
            tb1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)) / a0
            tb2 = (a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)) / a0
            ta1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cosW0)) / a0
            ta2 = ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha) / a0
            isTargetUnity = false
            updateSmoothingFlag()
        }

        fun configureHighShelf(freqHz: Double, gainDb: Double, fs: Double) {
            if (abs(gainDb) < 0.05 || freqHz >= fs * 0.47) {
                configureUnity()
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * freqHz / fs
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * 0.65)
            val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha

            val a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
            tb0 = (a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)) / a0
            tb1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)) / a0
            tb2 = (a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)) / a0
            ta1 = (2.0 * ((a - 1.0) - (a + 1.0) * cosW0)) / a0
            ta2 = ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha) / a0
            isTargetUnity = false
            updateSmoothingFlag()
        }

        private fun updateSmoothingFlag() {
            needsSmoothing = abs(tb0 - b0) > 1e-7 ||
                abs(tb1 - b1) > 1e-7 ||
                abs(tb2 - b2) > 1e-7 ||
                abs(ta1 - a1) > 1e-7 ||
                abs(ta2 - a2) > 1e-7
        }

        inline fun stepSmoothing(alpha: Double) {
            if (!needsSmoothing) return
            b0 += alpha * (tb0 - b0)
            b1 += alpha * (tb1 - b1)
            b2 += alpha * (tb2 - b2)
            a1 += alpha * (ta1 - a1)
            a2 += alpha * (ta2 - a2)
            if (abs(tb0 - b0) < 1e-7 &&
                abs(tb1 - b1) < 1e-7 &&
                abs(tb2 - b2) < 1e-7 &&
                abs(ta1 - a1) < 1e-7 &&
                abs(ta2 - a2) < 1e-7
            ) {
                snapToTarget()
            }
        }

        inline fun isActiveOrSmoothing(): Boolean = !isTargetUnity || needsSmoothing

        inline fun processLeft(x: Double): Double {
            val y = b0 * x + z1L
            z1L = b1 * x - a1 * y + z2L
            z2L = b2 * x - a2 * y
            return y
        }

        inline fun processRight(x: Double): Double {
            val y = b0 * x + z1R
            z1R = b1 * x - a1 * y + z2R
            z2R = b2 * x - a2 * y
            return y
        }
    }

    private val fs = sampleRateHz.toDouble().coerceAtLeast(8000.0)
    private val smoothAlpha = (1.0 - exp(-1.0 / (0.015 * fs))).coerceIn(1e-4, 0.25)

    private val bandCount = EOCO_EQ_CENTER_FREQS_HZ.size
    private val filters = Array(bandCount) { Biquad() }
    private val bassShelf = Biquad()
    private val clarityShelf = Biquad()
    private var lastAppliedSettings: EocoEqSettings? = null

    private var currentPreampLinear = 1.0
    private var targetPreampLinear = 1.0
    private var currentWidening = 0.0
    private var targetWidening = 0.0
    private var currentWetMix = 0.0
    private var targetWetMix = 0.0
    private var initializedTargets = false

    fun reset() {
        filters.forEach { it.reset() }
        bassShelf.reset()
        clarityShelf.reset()
        currentPreampLinear = targetPreampLinear
        currentWidening = targetWidening
        currentWetMix = targetWetMix
    }

    fun process(
        buffer: FloatArray,
        floatCount: Int,
        channels: Int,
        settings: EocoEqSettings,
    ) {
        if (floatCount <= 0 || channels <= 0) return

        if (lastAppliedSettings != settings) {
            val bypassed = settings.isEffectivelyBypassed()
            if (bypassed) {
                targetWetMix = 0.0
                targetPreampLinear = 1.0
                targetWidening = 0.0
                bassShelf.configureUnity()
                clarityShelf.configureUnity()
                for (b in 0 until bandCount) {
                    filters[b].configureUnity()
                }
            } else {
                val comingFromBypass = !initializedTargets || currentWetMix <= 1e-5
                targetWetMix = 1.0
                targetPreampLinear = 10.0.pow(settings.preampDb.coerceIn(-12f, 12f) / 20.0)
                targetWidening = if (channels >= 2) {
                    settings.spatialWidening.coerceIn(0f, 0.7f).toDouble()
                } else {
                    0.0
                }
                bassShelf.configureLowShelf(
                    freqHz = 85.0,
                    gainDb = (settings.bassBoost.coerceIn(0f, 1f) * 6.0).toDouble(),
                    fs = fs,
                )
                for (b in 0 until bandCount) {
                    val gain = settings.bandGainsDb.getOrElse(b) { 0f }.toDouble().coerceIn(-12.0, 12.0)
                    filters[b].configurePeaking(
                        freqHz = EOCO_EQ_CENTER_FREQS_HZ[b].toDouble(),
                        q = 0.85,
                        gainDb = gain,
                        fs = fs,
                    )
                }
                clarityShelf.configureHighShelf(
                    freqHz = 9500.0,
                    gainDb = (settings.clarityBoost.coerceIn(0f, 1f) * 5.0).toDouble(),
                    fs = fs,
                )
                if (comingFromBypass) {
                    reset()
                    bassShelf.snapToTarget()
                    filters.forEach { it.snapToTarget() }
                    clarityShelf.snapToTarget()
                    currentPreampLinear = targetPreampLinear
                    currentWidening = targetWidening
                }
            }
            initializedTargets = true
            lastAppliedSettings = settings
        }

        // True bit-perfect bypass: when disabled or all-0 and transition settled, never touch buffer
        if (targetWetMix <= 0.0 && currentWetMix <= 1e-5) {
            if (currentWetMix != 0.0) {
                currentWetMix = 0.0
                reset()
            }
            return
        }

        if (channels == 1) {
            for (i in 0 until floatCount) {
                stepScalarSmoothers()
                val raw = buffer[i].toDouble()
                val dry = if (raw.isFinite()) raw else 0.0
                var s = dry * currentPreampLinear
                if (bassShelf.isActiveOrSmoothing()) s = bassShelf.processLeft(s)
                for (b in 0 until bandCount) {
                    val f = filters[b]
                    if (f.isActiveOrSmoothing()) s = f.processLeft(s)
                }
                if (clarityShelf.isActiveOrSmoothing()) s = clarityShelf.processLeft(s)

                val out = if (currentWetMix >= 0.99999) {
                    s
                } else {
                    dry + currentWetMix * (s - dry)
                }
                buffer[i] = if (out.isFinite()) out.toFloat() else 0f
            }
            return
        }

        var i = 0
        while (i + 1 < floatCount) {
            stepScalarSmoothers()
            val rawL = buffer[i].toDouble()
            val rawR = buffer[i + 1].toDouble()
            val dryL = if (rawL.isFinite()) rawL else 0.0
            val dryR = if (rawR.isFinite()) rawR else 0.0
            var l = dryL * currentPreampLinear
            var r = dryR * currentPreampLinear

            if (bassShelf.isActiveOrSmoothing()) {
                l = bassShelf.processLeft(l)
                r = bassShelf.processRight(r)
            }
            for (b in 0 until bandCount) {
                val f = filters[b]
                if (f.isActiveOrSmoothing()) {
                    l = f.processLeft(l)
                    r = f.processRight(r)
                }
            }
            if (clarityShelf.isActiveOrSmoothing()) {
                l = clarityShelf.processLeft(l)
                r = clarityShelf.processRight(r)
            }

            if (currentWidening > 1e-4) {
                val mid = 0.5 * (l + r)
                val side = 0.5 * (l - r) * (1.0 + currentWidening)
                l = mid + side
                r = mid - side
            }

            val outL = if (currentWetMix >= 0.99999) l else dryL + currentWetMix * (l - dryL)
            val outR = if (currentWetMix >= 0.99999) r else dryR + currentWetMix * (r - dryR)
            buffer[i] = if (outL.isFinite()) outL.toFloat() else 0f
            buffer[i + 1] = if (outR.isFinite()) outR.toFloat() else 0f
            i += channels
        }
    }

    private inline fun stepScalarSmoothers() {
        val a = smoothAlpha
        if (abs(targetWetMix - currentWetMix) > 1e-6) {
            currentWetMix += a * (targetWetMix - currentWetMix)
        } else {
            currentWetMix = targetWetMix
        }
        if (abs(targetPreampLinear - currentPreampLinear) > 1e-6) {
            currentPreampLinear += a * (targetPreampLinear - currentPreampLinear)
        } else {
            currentPreampLinear = targetPreampLinear
        }
        if (abs(targetWidening - currentWidening) > 1e-6) {
            currentWidening += a * (targetWidening - currentWidening)
        } else {
            currentWidening = targetWidening
        }
        bassShelf.stepSmoothing(a)
        for (b in 0 until bandCount) {
            filters[b].stepSmoothing(a)
        }
        clarityShelf.stepSmoothing(a)
    }

    companion object {
        /**
         * 计算给定频率点（Hz）在当前 EocoEQ 参数下的综合频率响应（dB），用于绘制频响曲线。
         */
        fun evaluateCurveDb(settings: EocoEqSettings, freqHz: Double): Float {
            if (!settings.enabled) return 0f
            var db = 0.0
            val logF = ln(freqHz.coerceAtLeast(15.0))
            for (i in EOCO_EQ_CENTER_FREQS_HZ.indices) {
                val gain = settings.bandGainsDb.getOrElse(i) { 0f }.toDouble()
                if (abs(gain) < 0.01) continue
                val centerLog = ln(EOCO_EQ_CENTER_FREQS_HZ[i].toDouble())
                val distOctaves = (logF - centerLog) / ln(2.0)
                val bell = kotlin.math.exp(-(distOctaves * distOctaves) / (2.0 * 0.52 * 0.52))
                db += gain * bell
            }
            if (settings.bassBoost > 0.01f) {
                val t = 1.0 / (1.0 + (freqHz / 85.0).pow(2.0))
                db += settings.bassBoost * 6.0 * t
            }
            if (settings.clarityBoost > 0.01f) {
                val t = 1.0 / (1.0 + (9500.0 / freqHz.coerceAtLeast(20.0)).pow(2.0))
                db += settings.clarityBoost * 5.0 * t
            }
            return db.toFloat().coerceIn(-16f, 16f)
        }
    }
}
