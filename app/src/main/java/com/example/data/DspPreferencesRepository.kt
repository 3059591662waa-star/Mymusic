package com.example.data

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.dsf.AudioBufferMode
import com.example.dsf.AudioFocusMode
import com.example.dsf.DsdFirOrder
import com.example.dsf.DspSettings
import com.example.dsf.EOCO_EQ_CENTER_FREQS_HZ
import com.example.dsf.EocoEqPreset
import com.example.dsf.EocoEqSettings
import com.example.dsf.FirWindowType
import com.example.dsf.LpfCutoffSetting
import com.example.dsf.OutputBitFormat
import com.example.dsf.PlaybackQualityPreference
import com.example.dsf.StereoOutputMode
import com.example.dsf.TargetSampleRateSetting
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

enum class RepeatMode(val labelZh: String) {
    OFF("关闭循环"),
    ALL("列表循环"),
    ONE("单曲循环"),
}

enum class LightBackgroundPreset(
    val label: String,
    val bgHex: Long,
    val surfaceHex: Long,
    val containerHex: Long,
    val containerHighHex: Long,
    val isBlushTint: Boolean = false,
) {
    PURE_WHITE("纯白", 0xFFFFFFFF, 0xFFFFFFFF, 0xFFF5F5F7, 0xFFECEEF2),
    SOFT_GRAY("柔灰", 0xFFF4F6F9, 0xFFF4F6F9, 0xFFE9EDF3, 0xFFDFE4EC),
    WARM_IVORY("暖白", 0xFFFAF6EE, 0xFFFAF6EE, 0xFFF2ECE0, 0xFFE8E0CF),
    BLUSH_WHITE("樱粉", 0xFFFFF8FA, 0xFFFFF8FA, 0xFFFFEDF1, 0xFFFFE1E8, isBlushTint = true),
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "puredsf_prefs")

class DspPreferencesRepository(private val context: Context) {

    private object Keys {
        val TARGET_SAMPLE_RATE = stringPreferencesKey("target_sample_rate")
        val LPF_CUTOFF = stringPreferencesKey("lpf_cutoff")
        val FIR_WINDOW = stringPreferencesKey("fir_window")
        val DSD_FIR_ORDER = stringPreferencesKey("dsd_fir_order")
        val OUTPUT_BIT_FORMAT = stringPreferencesKey("output_bit_format")
        val STEREO_MODE = stringPreferencesKey("stereo_mode")
        val BUFFER_MODE = stringPreferencesKey("buffer_mode")
        val SACD_GAIN_BOOST = booleanPreferencesKey("sacd_gain_boost")
        val DSD_DC_BLOCKER = booleanPreferencesKey("dsd_dc_blocker")
        val DSD_DE_EMPHASIS = booleanPreferencesKey("dsd_de_emphasis")
        val DSD_PHASE_INVERT = booleanPreferencesKey("dsd_phase_invert")
        val PREAMP_GAIN_DB = floatPreferencesKey("preamp_gain_db")
        val CHANNEL_BALANCE = floatPreferencesKey("channel_balance")
        val SOFT_LIMITER = booleanPreferencesKey("soft_limiter")
        val USB_EXCLUSIVE_MODE = booleanPreferencesKey("usb_exclusive_mode")
        val ANTI_STUTTER_BUFFER = booleanPreferencesKey("anti_stutter_buffer")
        val BACKGROUND_THREAD_BOOST = booleanPreferencesKey("background_thread_boost")
        val AUDIO_FOCUS_MODE = stringPreferencesKey("audio_focus_mode")
        val PLAYBACK_QUALITY = stringPreferencesKey("playback_quality_pref")
        val EOCO_EQ_ENABLED = booleanPreferencesKey("eoco_eq_enabled")
        val EOCO_EQ_PRESET = stringPreferencesKey("eoco_eq_preset")
        val EOCO_EQ_BANDS = stringPreferencesKey("eoco_eq_bands")
        val EOCO_EQ_PREAMP = floatPreferencesKey("eoco_eq_preamp")
        val EOCO_EQ_BASS = floatPreferencesKey("eoco_eq_bass")
        val EOCO_EQ_CLARITY = floatPreferencesKey("eoco_eq_clarity")
        val EOCO_EQ_SPATIAL = floatPreferencesKey("eoco_eq_spatial")
        val ENABLED_PLATFORMS = stringPreferencesKey("enabled_platforms")
        val SODA_DEFAULT_OFF_MIGRATED = booleanPreferencesKey("soda_default_off_migrated_v1")
        val REPEAT_MODE = stringPreferencesKey("repeat_mode")
        val SHUFFLE_ENABLED = booleanPreferencesKey("shuffle_enabled")
        val DESKTOP_LYRICS_ENABLED = booleanPreferencesKey("desktop_lyrics_enabled")
        val DESKTOP_LYRICS_LOCKED = booleanPreferencesKey("desktop_lyrics_locked")
        val DESKTOP_LYRICS_COLOR_ARGB = intPreferencesKey("desktop_lyrics_color_argb")
        val USE_DARK_THEME = booleanPreferencesKey("use_dark_theme")
        val LIGHT_BG_PRESET = stringPreferencesKey("light_bg_preset")
        val LIGHT_BG_CUSTOM_COLOR_ARGB = intPreferencesKey("light_bg_custom_color_argb")
        val LIGHT_BG_IMAGE_PATH = stringPreferencesKey("light_bg_image_path")
    }

    val dspSettings: Flow<DspSettings> = context.dataStore.data.map { prefs ->
        val sampleRate = prefs[Keys.TARGET_SAMPLE_RATE]?.let { name ->
            TargetSampleRateSetting.entries.find { it.name == name }
        } ?: TargetSampleRateSetting.AUTO

        val lpf = prefs[Keys.LPF_CUTOFF]?.let { name ->
            LpfCutoffSetting.entries.find { it.name == name }
        } ?: LpfCutoffSetting.CUTOFF_30K

        val window = prefs[Keys.FIR_WINDOW]?.let { name ->
            FirWindowType.entries.find { it.name == name }
        } ?: FirWindowType.BLACKMAN_HARRIS

        val dsdFirOrder = prefs[Keys.DSD_FIR_ORDER]?.let { name ->
            DsdFirOrder.entries.find { it.name == name }
        } ?: DsdFirOrder.STANDARD

        val bitFormat = prefs[Keys.OUTPUT_BIT_FORMAT]?.let { name ->
            OutputBitFormat.entries.find { it.name == name }
        } ?: OutputBitFormat.FLOAT_32

        val stereoMode = prefs[Keys.STEREO_MODE]?.let { name ->
            StereoOutputMode.entries.find { it.name == name }
        } ?: StereoOutputMode.STEREO

        val bufferMode = prefs[Keys.BUFFER_MODE]?.let { name ->
            AudioBufferMode.entries.find { it.name == name }
        } ?: AudioBufferMode.LOW_LATENCY

        val audioFocusMode = prefs[Keys.AUDIO_FOCUS_MODE]?.let { name ->
            AudioFocusMode.entries.find { it.name == name }
        } ?: AudioFocusMode.NONE

        DspSettings(
            targetSampleRate = sampleRate,
            lpfCutoff = lpf,
            firWindowType = window,
            dsdFirOrder = dsdFirOrder,
            outputBitFormat = bitFormat,
            stereoMode = stereoMode,
            bufferMode = bufferMode,
            sacdGainBoost6Db = prefs[Keys.SACD_GAIN_BOOST] ?: true,
            dsdDcBlockerEnabled = prefs[Keys.DSD_DC_BLOCKER] ?: true,
            dsdDeEmphasisEnabled = prefs[Keys.DSD_DE_EMPHASIS] ?: false,
            dsdPhaseInvert = prefs[Keys.DSD_PHASE_INVERT] ?: false,
            preampGainDb = prefs[Keys.PREAMP_GAIN_DB] ?: 0.0f,
            channelBalance = prefs[Keys.CHANNEL_BALANCE] ?: 0.0f,
            softLimiterEnabled = prefs[Keys.SOFT_LIMITER] ?: false,
            usbExclusiveMode = prefs[Keys.USB_EXCLUSIVE_MODE] ?: false,
            antiStutterBufferEnabled = prefs[Keys.ANTI_STUTTER_BUFFER] ?: true,
            backgroundThreadBoost = prefs[Keys.BACKGROUND_THREAD_BOOST] ?: true,
            audioFocusMode = audioFocusMode,
        )
    }

    val playbackQuality: Flow<PlaybackQualityPreference> = context.dataStore.data.map { prefs ->
        prefs[Keys.PLAYBACK_QUALITY]?.let { name ->
            PlaybackQualityPreference.entries.find { it.name == name }
        } ?: PlaybackQualityPreference.AUTO
    }

    val eocoEqSettings: Flow<EocoEqSettings> = context.dataStore.data.map { prefs ->
        val preset = prefs[Keys.EOCO_EQ_PRESET]?.let { name ->
            EocoEqPreset.entries.find { it.name == name }
        } ?: EocoEqPreset.EOCO_HARMAN
        val bandCount = EOCO_EQ_CENTER_FREQS_HZ.size
        val rawBands = prefs[Keys.EOCO_EQ_BANDS]?.split(",")
            ?.mapNotNull { it.toFloatOrNull()?.coerceIn(-12f, 12f) }
            ?.takeIf { it.size == bandCount }
            ?: preset.bandGainsDb
        EocoEqSettings(
            enabled = prefs[Keys.EOCO_EQ_ENABLED] ?: true,
            preset = preset,
            bandGainsDb = rawBands,
            preampDb = (prefs[Keys.EOCO_EQ_PREAMP] ?: preset.preampDb).coerceIn(-12f, 12f),
            bassBoost = (prefs[Keys.EOCO_EQ_BASS] ?: preset.bassBoost).coerceIn(0f, 1f),
            clarityBoost = (prefs[Keys.EOCO_EQ_CLARITY] ?: preset.clarityBoost).coerceIn(0f, 1f),
            spatialWidening = (prefs[Keys.EOCO_EQ_SPATIAL] ?: preset.spatialWidening).coerceIn(0f, 0.7f),
        )
    }

    val enabledPlatforms: Flow<Set<MusicPlatform>> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.ENABLED_PLATFORMS]
        val parsed = if (raw.isNullOrBlank()) {
            MusicPlatform.DEFAULT_ENABLED_PLATFORMS
        } else {
            raw.split(",")
                .mapNotNull { token -> runCatching { MusicPlatform.valueOf(token.trim()) }.getOrNull() }
                .toSet()
                .ifEmpty { MusicPlatform.DEFAULT_ENABLED_PLATFORMS }
        }
        if (prefs[Keys.SODA_DEFAULT_OFF_MIGRATED] != true) {
            (parsed - MusicPlatform.SODA).ifEmpty { MusicPlatform.DEFAULT_ENABLED_PLATFORMS }
        } else {
            parsed
        }
    }

    val repeatMode: Flow<RepeatMode> = context.dataStore.data.map { prefs ->
        prefs[Keys.REPEAT_MODE]?.let { name ->
            RepeatMode.entries.find { it.name == name }
        } ?: RepeatMode.OFF
    }

    val shuffleEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.SHUFFLE_ENABLED] ?: false
    }

    val desktopLyricsEnabled: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.DESKTOP_LYRICS_ENABLED] ?: false
    }

    val desktopLyricsLocked: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.DESKTOP_LYRICS_LOCKED] ?: false
    }

    val desktopLyricsColorArgb: Flow<Int> = context.dataStore.data.map { prefs ->
        prefs[Keys.DESKTOP_LYRICS_COLOR_ARGB] ?: DEFAULT_DESKTOP_LYRIC_COLOR_ARGB
    }

    val useDarkTheme: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.USE_DARK_THEME] ?: true
    }

    val lightBackgroundPreset: Flow<LightBackgroundPreset> = context.dataStore.data.map { prefs ->
        prefs[Keys.LIGHT_BG_PRESET]?.let { name ->
            LightBackgroundPreset.entries.find { it.name == name }
        } ?: LightBackgroundPreset.PURE_WHITE
    }

    val lightBackgroundCustomColorArgb: Flow<Int?> = context.dataStore.data.map { prefs ->
        prefs[Keys.LIGHT_BG_CUSTOM_COLOR_ARGB]
    }

    val lightBackgroundImagePath: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[Keys.LIGHT_BG_IMAGE_PATH]?.takeIf { path ->
            path.isNotBlank() && File(path).exists()
        }
    }

    suspend fun setTargetSampleRate(setting: TargetSampleRateSetting) {
        context.dataStore.edit { it[Keys.TARGET_SAMPLE_RATE] = setting.name }
    }

    suspend fun setLpfCutoff(setting: LpfCutoffSetting) {
        context.dataStore.edit { it[Keys.LPF_CUTOFF] = setting.name }
    }

    suspend fun setFirWindowType(window: FirWindowType) {
        context.dataStore.edit { it[Keys.FIR_WINDOW] = window.name }
    }

    suspend fun setDsdFirOrder(order: DsdFirOrder) {
        context.dataStore.edit { it[Keys.DSD_FIR_ORDER] = order.name }
    }

    suspend fun setOutputBitFormat(format: OutputBitFormat) {
        context.dataStore.edit { it[Keys.OUTPUT_BIT_FORMAT] = format.name }
    }

    suspend fun setStereoOutputMode(mode: StereoOutputMode) {
        context.dataStore.edit { it[Keys.STEREO_MODE] = mode.name }
    }

    suspend fun setAudioBufferMode(mode: AudioBufferMode) {
        context.dataStore.edit { it[Keys.BUFFER_MODE] = mode.name }
    }

    suspend fun setSacdGainBoost(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SACD_GAIN_BOOST] = enabled }
    }

    suspend fun setDsdDcBlocker(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DSD_DC_BLOCKER] = enabled }
    }

    suspend fun setDsdDeEmphasis(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DSD_DE_EMPHASIS] = enabled }
    }

    suspend fun setDsdPhaseInvert(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DSD_PHASE_INVERT] = enabled }
    }

    suspend fun setPreampGainDb(db: Float) {
        context.dataStore.edit { it[Keys.PREAMP_GAIN_DB] = db.coerceIn(-6.0f, 6.0f) }
    }

    suspend fun setChannelBalance(balance: Float) {
        context.dataStore.edit { it[Keys.CHANNEL_BALANCE] = balance.coerceIn(-1.0f, 1.0f) }
    }

    suspend fun setSoftLimiter(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SOFT_LIMITER] = enabled }
    }

    suspend fun setUsbExclusiveMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USB_EXCLUSIVE_MODE] = enabled }
    }

    suspend fun setAntiStutterBuffer(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ANTI_STUTTER_BUFFER] = enabled }
    }

    suspend fun setBackgroundThreadBoost(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BACKGROUND_THREAD_BOOST] = enabled }
    }

    suspend fun setAudioFocusMode(mode: AudioFocusMode) {
        context.dataStore.edit { it[Keys.AUDIO_FOCUS_MODE] = mode.name }
    }

    suspend fun setPlaybackQuality(quality: PlaybackQualityPreference) {
        context.dataStore.edit { it[Keys.PLAYBACK_QUALITY] = quality.name }
    }

    suspend fun setEocoEqSettings(eq: EocoEqSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.EOCO_EQ_ENABLED] = eq.enabled
            prefs[Keys.EOCO_EQ_PRESET] = eq.preset.name
            prefs[Keys.EOCO_EQ_BANDS] = eq.bandGainsDb
                .take(EOCO_EQ_CENTER_FREQS_HZ.size)
                .joinToString(",") { String.format(Locale.US, "%.1f", it) }
            prefs[Keys.EOCO_EQ_PREAMP] = eq.preampDb.coerceIn(-12f, 12f)
            prefs[Keys.EOCO_EQ_BASS] = eq.bassBoost.coerceIn(0f, 1f)
            prefs[Keys.EOCO_EQ_CLARITY] = eq.clarityBoost.coerceIn(0f, 1f)
            prefs[Keys.EOCO_EQ_SPATIAL] = eq.spatialWidening.coerceIn(0f, 0.7f)
        }
    }

    suspend fun ensureDefaultPlatformsMigrated() {
        context.dataStore.edit { prefs ->
            if (prefs[Keys.SODA_DEFAULT_OFF_MIGRATED] != true) {
                val raw = prefs[Keys.ENABLED_PLATFORMS]
                val current = if (raw.isNullOrBlank()) {
                    MusicPlatform.DEFAULT_ENABLED_PLATFORMS
                } else {
                    raw.split(",")
                        .mapNotNull { token -> runCatching { MusicPlatform.valueOf(token.trim()) }.getOrNull() }
                        .toSet()
                        .ifEmpty { MusicPlatform.DEFAULT_ENABLED_PLATFORMS }
                }
                val migrated = (current - MusicPlatform.SODA).ifEmpty {
                    MusicPlatform.DEFAULT_ENABLED_PLATFORMS
                }
                prefs[Keys.ENABLED_PLATFORMS] = MusicPlatform.entries
                    .filter { it in migrated }
                    .joinToString(",") { it.name }
                prefs[Keys.SODA_DEFAULT_OFF_MIGRATED] = true
            }
        }
    }

    suspend fun setEnabledPlatforms(platforms: Set<MusicPlatform>) {
        val safe = platforms.ifEmpty { MusicPlatform.DEFAULT_ENABLED_PLATFORMS }
        context.dataStore.edit { prefs ->
            prefs[Keys.ENABLED_PLATFORMS] = MusicPlatform.entries
                .filter { it in safe }
                .joinToString(",") { it.name }
            prefs[Keys.SODA_DEFAULT_OFF_MIGRATED] = true
        }
    }

    suspend fun setRepeatMode(mode: RepeatMode) {
        context.dataStore.edit { it[Keys.REPEAT_MODE] = mode.name }
    }

    suspend fun setShuffleEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHUFFLE_ENABLED] = enabled }
    }

    suspend fun setDesktopLyricsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DESKTOP_LYRICS_ENABLED] = enabled }
    }

    suspend fun setDesktopLyricsLocked(locked: Boolean) {
        context.dataStore.edit { it[Keys.DESKTOP_LYRICS_LOCKED] = locked }
    }

    suspend fun setDesktopLyricsColorArgb(argb: Int) {
        context.dataStore.edit { it[Keys.DESKTOP_LYRICS_COLOR_ARGB] = argb }
    }

    suspend fun setUseDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_DARK_THEME] = enabled }
    }

    suspend fun setLightBackgroundPreset(preset: LightBackgroundPreset) {
        context.dataStore.edit { it[Keys.LIGHT_BG_PRESET] = preset.name }
    }

    suspend fun setLightBackgroundCustomColorArgb(argb: Int?) {
        context.dataStore.edit { prefs ->
            if (argb == null) {
                prefs.remove(Keys.LIGHT_BG_CUSTOM_COLOR_ARGB)
            } else {
                prefs[Keys.LIGHT_BG_CUSTOM_COLOR_ARGB] = argb or 0xFF000000.toInt()
            }
        }
    }

    suspend fun saveLightBackgroundImageFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "theme_bg").apply { mkdirs() }
            val oldFiles = dir.listFiles()?.toList().orEmpty()
            val outFile = File(dir, "light_bg_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: error("无法读取所选图片")
            oldFiles.filter { it.absolutePath != outFile.absolutePath }.forEach { runCatching { it.delete() } }
            context.dataStore.edit { it[Keys.LIGHT_BG_IMAGE_PATH] = outFile.absolutePath }
            outFile.absolutePath
        }
    }

    suspend fun clearLightBackgroundImage() {
        withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, "theme_bg")
            dir.listFiles()?.forEach { runCatching { it.delete() } }
        }
        context.dataStore.edit { it.remove(Keys.LIGHT_BG_IMAGE_PATH) }
    }

    companion object {
        const val DEFAULT_DESKTOP_LYRIC_COLOR_ARGB: Int = 0xFFFFB6C1.toInt()
    }
}
