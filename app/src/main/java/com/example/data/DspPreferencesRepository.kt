package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.dsf.AudioBufferMode
import com.example.dsf.DspSettings
import com.example.dsf.EqualizerSettings
import com.example.dsf.FirWindowType
import com.example.dsf.LpfCutoffSetting
import com.example.dsf.OutputBitFormat
import com.example.dsf.PlaybackQualityPreference
import com.example.dsf.SoundEffectPreset
import com.example.dsf.StereoOutputMode
import com.example.dsf.TargetSampleRateSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class RepeatMode(val labelZh: String) {
    OFF("关闭循环"),
    ALL("列表循环"),
    ONE("单曲循环"),
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "puredsf_prefs")

class DspPreferencesRepository(private val context: Context) {

    private object Keys {
        val TARGET_SAMPLE_RATE = stringPreferencesKey("target_sample_rate")
        val LPF_CUTOFF = stringPreferencesKey("lpf_cutoff")
        val FIR_WINDOW = stringPreferencesKey("fir_window")
        val OUTPUT_BIT_FORMAT = stringPreferencesKey("output_bit_format")
        val STEREO_MODE = stringPreferencesKey("stereo_mode")
        val BUFFER_MODE = stringPreferencesKey("buffer_mode")
        val SACD_GAIN_BOOST = booleanPreferencesKey("sacd_gain_boost")
        val PREAMP_GAIN_DB = floatPreferencesKey("preamp_gain_db")
        val CHANNEL_BALANCE = floatPreferencesKey("channel_balance")
        val SOFT_LIMITER = booleanPreferencesKey("soft_limiter")
        val USB_EXCLUSIVE_MODE = booleanPreferencesKey("usb_exclusive_mode")
        val ANTI_STUTTER_BUFFER = booleanPreferencesKey("anti_stutter_buffer")
        val BACKGROUND_THREAD_BOOST = booleanPreferencesKey("background_thread_boost")
        val PLAYBACK_QUALITY = stringPreferencesKey("playback_quality_pref")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS = stringPreferencesKey("eq_bands")
        val EQ_SPATIAL = floatPreferencesKey("eq_spatial")
        val REPEAT_MODE = stringPreferencesKey("repeat_mode")
        val SHUFFLE_ENABLED = booleanPreferencesKey("shuffle_enabled")
        val DESKTOP_LYRICS_ENABLED = booleanPreferencesKey("desktop_lyrics_enabled")
        val DESKTOP_LYRICS_LOCKED = booleanPreferencesKey("desktop_lyrics_locked")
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

        val bitFormat = prefs[Keys.OUTPUT_BIT_FORMAT]?.let { name ->
            OutputBitFormat.entries.find { it.name == name }
        } ?: OutputBitFormat.FLOAT_32

        val stereoMode = prefs[Keys.STEREO_MODE]?.let { name ->
            StereoOutputMode.entries.find { it.name == name }
        } ?: StereoOutputMode.STEREO

        val bufferMode = prefs[Keys.BUFFER_MODE]?.let { name ->
            AudioBufferMode.entries.find { it.name == name }
        } ?: AudioBufferMode.LOW_LATENCY

        DspSettings(
            targetSampleRate = sampleRate,
            lpfCutoff = lpf,
            firWindowType = window,
            outputBitFormat = bitFormat,
            stereoMode = stereoMode,
            bufferMode = bufferMode,
            sacdGainBoost6Db = prefs[Keys.SACD_GAIN_BOOST] ?: true,
            preampGainDb = prefs[Keys.PREAMP_GAIN_DB] ?: 0.0f,
            channelBalance = prefs[Keys.CHANNEL_BALANCE] ?: 0.0f,
            softLimiterEnabled = prefs[Keys.SOFT_LIMITER] ?: false,
            usbExclusiveMode = prefs[Keys.USB_EXCLUSIVE_MODE] ?: false,
            antiStutterBufferEnabled = prefs[Keys.ANTI_STUTTER_BUFFER] ?: true,
            backgroundThreadBoost = prefs[Keys.BACKGROUND_THREAD_BOOST] ?: true,
        )
    }

    val playbackQuality: Flow<PlaybackQualityPreference> = context.dataStore.data.map { prefs ->
        prefs[Keys.PLAYBACK_QUALITY]?.let { name ->
            PlaybackQualityPreference.entries.find { it.name == name }
        } ?: PlaybackQualityPreference.AUTO
    }

    val equalizerSettings: Flow<EqualizerSettings> = context.dataStore.data.map { prefs ->
        val preset = prefs[Keys.EQ_PRESET]?.let { name ->
            SoundEffectPreset.entries.find { it.name == name }
        } ?: SoundEffectPreset.ORIGINAL
        val rawBands = prefs[Keys.EQ_BANDS]?.split(",")
            ?.mapNotNull { it.toFloatOrNull()?.coerceIn(-12f, 12f) }
            ?.takeIf { it.size == 5 }
            ?: preset.bandGainsDb
        EqualizerSettings(
            enabled = prefs[Keys.EQ_ENABLED] ?: false,
            preset = preset,
            bandGainsDb = rawBands,
            spatialWidening = (prefs[Keys.EQ_SPATIAL] ?: preset.spatialWidening).coerceIn(0f, 0.7f),
        )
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

    suspend fun setTargetSampleRate(setting: TargetSampleRateSetting) {
        context.dataStore.edit { it[Keys.TARGET_SAMPLE_RATE] = setting.name }
    }

    suspend fun setLpfCutoff(setting: LpfCutoffSetting) {
        context.dataStore.edit { it[Keys.LPF_CUTOFF] = setting.name }
    }

    suspend fun setFirWindowType(window: FirWindowType) {
        context.dataStore.edit { it[Keys.FIR_WINDOW] = window.name }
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

    suspend fun setPlaybackQuality(quality: PlaybackQualityPreference) {
        context.dataStore.edit { it[Keys.PLAYBACK_QUALITY] = quality.name }
    }

    suspend fun setEqualizerSettings(eq: EqualizerSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.EQ_ENABLED] = eq.enabled
            prefs[Keys.EQ_PRESET] = eq.preset.name
            prefs[Keys.EQ_BANDS] = eq.bandGainsDb.take(5).joinToString(",") { "%.1f".format(it) }
            prefs[Keys.EQ_SPATIAL] = eq.spatialWidening.coerceIn(0f, 0.7f)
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
}
