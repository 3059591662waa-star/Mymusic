package com.example.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import com.example.data.DsfLibraryRepository
import com.example.data.DsfTrackEntity
import com.example.data.DspPreferencesRepository
import com.example.data.MusicPlatform
import com.example.data.PlatformAccountSession
import com.example.data.PlaybackResolutionOutcome
import com.example.data.RepeatMode
import com.example.data.ResolvedStreamInfo
import com.example.data.StreamingPlatformRepository
import com.example.data.VipSwitchCandidate
import com.example.data.VipSwitchPromptState
import com.example.dsf.AudioBufferMode
import com.example.dsf.AudioFocusMode
import com.example.dsf.DsdToPcmConverter
import com.example.dsf.DsfByteSource
import com.example.dsf.DspSettings
import com.example.dsf.EocoEqProcessor
import com.example.dsf.EocoEqSettings
import com.example.dsf.InterleavedLinearResampler
import com.example.dsf.OutputBitFormat
import com.example.dsf.PcmPostProcessor
import com.example.dsf.PlaybackQualityPreference
import com.example.dsf.TargetSampleRateSetting
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlayerUiState(
    val queue: List<DsfTrackEntity> = emptyList(),
    val currentIndex: Int = -1,
    val currentTrack: DsfTrackEntity? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val outputPcmSampleRateHz: Int = 0,
    val outputBitFormat: OutputBitFormat = OutputBitFormat.FLOAT_32,
    val decimationRatio: Int = 0,
    val lpfCutoffHz: Int = 30_000,
    val sacdGainBoost6Db: Boolean = true,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val waveformLevels: List<Float> = List(28) { 0.04f },
    val peakDbLeft: Float = -60f,
    val peakDbRight: Float = -60f,
    val outputDeviceSummary: String = "系统默认音频输出",
    val usbDacConnected: Boolean = false,
    val usbExclusiveActive: Boolean = false,
    val activeStreamQualityLabel: String? = null,
    val actualSourceBitrateBps: Int = 0,
    val actualSourceSampleRateHz: Int = 0,
    val actualSourceMime: String? = null,
    val vipSwitchPrompt: VipSwitchPromptState? = null,
    val errorMessage: String? = null,
)

class DsfPlayerEngine(
    private val context: Context,
    private val libraryRepository: DsfLibraryRepository,
    private val dspPreferencesRepository: DspPreferencesRepository,
    private val streamingRepository: StreamingPlatformRepository,
    private val queueStore: com.example.data.PlaybackQueueStore? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "MyMusic-AudioDecode").apply {
            priority = Thread.MAX_PRIORITY
        }
    }

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private val isPausedFlag = AtomicBoolean(false)
    private val pendingSeekMs = AtomicLong(-1L)
    private val outputLock = Any()

    @Volatile
    private var activeTaskCancelFlag = AtomicBoolean(false)

    @Volatile
    private var activeDspSettings: DspSettings = DspSettings()

    @Volatile
    private var activePlaybackQuality: PlaybackQualityPreference = PlaybackQualityPreference.AUTO

    @Volatile
    private var activeEocoEqSettings: EocoEqSettings = EocoEqSettings()

    @Volatile
    private var activeTrackTaskId = 0L

    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    @Volatile
    private var activeTrackStarted = false

    @Volatile
    private var activeMediaPlayer: MediaPlayer? = null

    private val appleWebPlayer = AppleMusicWebPlayer(context = context)
    private val applePreviewRetryTracker = ApplePreviewRetryTracker(maxRetries = 1)

    private val _appleLoginExpiredEvent = MutableStateFlow(0L)
    val appleLoginExpiredEvent: StateFlow<Long> = _appleLoginExpiredEvent.asStateFlow()

    @Volatile
    private var lastQueuePersistMs: Long = 0L

    @Volatile
    private var isAppleWebPlaybackActive: Boolean = false

    @Volatile
    private var pausedByTransientFocusLoss: Boolean = false

    @Volatile
    private var isAudioFocusDucked: Boolean = false

    fun attachAppleWebHostContainer(container: ViewGroup?) {
        appleWebPlayer.attachHostContainer(container)
    }

    fun resetAppleMusicWebSession(clearAuthData: Boolean = false) {
        appleWebPlayer.resetSessionAndDestroy(clearAuthData)
    }

    private var vipSwitchCountdownJob: Job? = null
    private val nextVipPromptId = AtomicLong(1L)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var becomingNoisyRegistered = false
    private var audioDeviceCallbackRegistered = false

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                handleAudioBecomingNoisy()
            }
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshOutputDeviceInfo()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshOutputDeviceInfo()
            val removedExternal = removedDevices?.any { isExternalHeadsetOrBtDevice(it.type) } == true
            if (removedExternal && (_state.value.isPlaying || !isPausedFlag.get()) && !hasConnectedExternalHeadsetOrBt()) {
                handleAudioBecomingNoisy()
            }
        }
    }

    init {
        registerAudioRouteListeners()
        refreshOutputDeviceInfo()
        restorePersistedQueue()
        scope.launch {
            var hasInitialEmission = false
            dspPreferencesRepository.dspSettings.collect { settings ->
                val prev = activeDspSettings
                activeDspSettings = settings
                val track = _state.value.currentTrack
                val pcmStructuralChanged =
                    prev.outputBitFormat != settings.outputBitFormat ||
                        prev.bufferMode != settings.bufferMode ||
                        prev.usbExclusiveMode != settings.usbExclusiveMode ||
                        prev.antiStutterBufferEnabled != settings.antiStutterBufferEnabled
                val dsdStructuralChanged =
                    prev.targetSampleRate != settings.targetSampleRate ||
                        prev.lpfCutoff != settings.lpfCutoff ||
                        prev.firWindowType != settings.firWindowType ||
                        prev.dsdFirOrder != settings.dsdFirOrder ||
                        prev.sacdGainBoost6Db != settings.sacdGainBoost6Db ||
                        prev.dsdDcBlockerEnabled != settings.dsdDcBlockerEnabled ||
                        prev.dsdDeEmphasisEnabled != settings.dsdDeEmphasisEnabled ||
                        prev.dsdPhaseInvert != settings.dsdPhaseInvert

                if (hasInitialEmission && prev.audioFocusMode != settings.audioFocusMode) {
                    pausedByTransientFocusLoss = false
                    isAudioFocusDucked = false
                    abandonAudioFocus()
                    runCatching { activeAudioTrack?.setVolume(1.0f) }
                    runCatching { activeMediaPlayer?.setVolume(1.0f, 1.0f) }
                    if (isAppleWebPlaybackActive) {
                        appleWebPlayer.setVolume(1.0f)
                    }
                    if (settings.audioFocusMode != AudioFocusMode.NONE && _state.value.isPlaying) {
                        requestAudioFocus()
                    }
                }
                refreshOutputDeviceInfo()
                _state.update {
                    it.copy(
                        lpfCutoffHz = if (track?.isDsd == true) settings.lpfCutoff.hz else 0,
                        sacdGainBoost6Db = if (track?.isDsd == true) settings.sacdGainBoost6Db else false,
                        outputBitFormat = settings.outputBitFormat,
                    )
                }
                if (hasInitialEmission && track != null && (pcmStructuralChanged || (track.isDsd && dsdStructuralChanged))) {
                    reloadCurrentTrackAtCurrentPosition()
                }
                hasInitialEmission = true
            }
        }
        scope.launch {
            var hasInitialEmission = false
            dspPreferencesRepository.playbackQuality.collect { quality ->
                val prev = activePlaybackQuality
                activePlaybackQuality = quality
                val track = _state.value.currentTrack
                if (hasInitialEmission && prev != quality && track != null && !track.isDsd && isRemoteSource(track)) {
                    reloadCurrentTrackAtCurrentPosition()
                }
                hasInitialEmission = true
            }
        }
        scope.launch {
            dspPreferencesRepository.eocoEqSettings.collect { eq ->
                activeEocoEqSettings = eq
            }
        }
        scope.launch {
            dspPreferencesRepository.repeatMode.collect { mode ->
                _state.update { it.copy(repeatMode = mode) }
            }
        }
        scope.launch {
            dspPreferencesRepository.shuffleEnabled.collect { enabled ->
                _state.update { it.copy(shuffleEnabled = enabled) }
            }
        }
    }

    private fun isRemoteSource(track: DsfTrackEntity): Boolean {
        return !track.uriString.startsWith("file://") && (
            track.platformSource != null ||
                track.uriString.startsWith("http://", ignoreCase = true) ||
                track.uriString.startsWith("https://", ignoreCase = true) ||
                track.uriString.startsWith("platform://", ignoreCase = true)
            )
    }

    private fun isTaskCancelled(taskId: Long, cancelFlag: AtomicBoolean): Boolean {
        return taskId != activeTrackTaskId || cancelFlag.get()
    }

    private fun applyAudioThreadPriority(boost: Boolean) {
        val target = if (boost) Process.THREAD_PRIORITY_URGENT_AUDIO else Process.THREAD_PRIORITY_AUDIO
        runCatching { Process.setThreadPriority(target) }
    }

    private fun isExternalHeadsetOrBtDevice(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_HEARING_AID
        ) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER) {
                return true
            }
        }
        return false
    }

    private fun hasConnectedExternalHeadsetOrBt(): Boolean {
        return runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .any { isExternalHeadsetOrBtDevice(it.type) }
        }.getOrDefault(false)
    }

    private fun registerAudioRouteListeners() {
        if (!becomingNoisyRegistered) {
            becomingNoisyRegistered = runCatching {
                ContextCompat.registerReceiver(
                    context,
                    becomingNoisyReceiver,
                    IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_EXPORTED,
                )
                true
            }.getOrDefault(false)
        }
        if (!audioDeviceCallbackRegistered) {
            audioDeviceCallbackRegistered = runCatching {
                audioManager.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
                true
            }.getOrDefault(false)
        }
    }

    internal fun handleAudioBecomingNoisy() {
        if (!_state.value.isPlaying && isPausedFlag.get()) return
        isPausedFlag.set(true)
        runCatching { activeAudioTrack?.pause() }
        runCatching {
            activeMediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.pause()
            }
        }
        if (isAppleWebPlaybackActive) {
            appleWebPlayer.pause()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            pause()
        } else {
            mainHandler.post { pause() }
        }
    }

    fun persistQueueNow() {
        val current = _state.value
        lastQueuePersistMs = SystemClock.elapsedRealtime()
        queueStore?.save(current.queue, current.currentIndex, current.positionMs)
    }

    private fun maybePersistQueueThrottled() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastQueuePersistMs >= 5_000L) {
            persistQueueNow()
        }
    }

    private fun restorePersistedQueue() {
        val restored = queueStore?.load() ?: return
        val tracks = restored.tracks
        if (tracks.isEmpty()) return
        val idx = restored.currentIndex.coerceIn(0, tracks.lastIndex)
        val track = tracks[idx]
        _state.update {
            it.copy(
                queue = tracks,
                currentIndex = idx,
                currentTrack = track,
                isPlaying = false,
                isBuffering = false,
                positionMs = restored.positionMs.coerceIn(0L, track.durationMs.coerceAtLeast(restored.positionMs)),
                durationMs = track.durationMs,
                errorMessage = null,
            )
        }
    }

    fun release() {
        persistQueueNow()
        if (becomingNoisyRegistered) {
            runCatching { context.unregisterReceiver(becomingNoisyReceiver) }
            becomingNoisyRegistered = false
        }
        if (audioDeviceCallbackRegistered) {
            runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
            audioDeviceCallbackRegistered = false
        }
        stopAndClear()
        appleWebPlayer.release()
    }

    private fun findPreferredUsbDevice(): AudioDeviceInfo? {
        return runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
        }.getOrNull()
    }

    fun refreshOutputDeviceInfo() {
        val usbDevice = findPreferredUsbDevice()
        val usbExclusiveActive = usbDevice != null && activeDspSettings.usbExclusiveMode
        val summary = runCatching {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val preferred = usbDevice ?: devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            } ?: devices.firstOrNull()

            if (preferred == null) {
                "系统默认音频输出"
            } else {
                val typeLabel = when (preferred.type) {
                    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET ->
                        if (usbExclusiveActive) "USB DAC 独占直通" else "USB DAC 外接声卡"
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "有线耳机 / Line-Out"
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "蓝牙 A2DP 音频"
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "内置扬声器"
                    else -> preferred.productName?.toString()?.ifBlank { null } ?: "音频输出设备"
                }
                val rates = preferred.sampleRates
                if (rates.isNotEmpty()) {
                    val maxK = rates.maxOrNull()?.div(1000) ?: 48
                    "$typeLabel（硬件最高支持 ${maxK} kHz）"
                } else {
                    typeLabel
                }
            }
        }.getOrDefault("系统默认音频输出")

        _state.update {
            it.copy(
                outputDeviceSummary = summary,
                usbDacConnected = usbDevice != null,
                usbExclusiveActive = usbExclusiveActive,
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun acquirePlaybackLocks(force: Boolean = false) {
        if (!force && !activeDspSettings.backgroundThreadBoost) return
        runCatching {
            val wl = wakeLock ?: powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "MyMusic:AudioEngineWakeLock",
            ).apply { setReferenceCounted(false) }.also { wakeLock = it }
            if (!wl.isHeld) wl.acquire(60 * 60 * 1000L)
        }
        runCatching {
            val wfl = wifiLock ?: wifiManager?.createWifiLock(
                WifiManager.WIFI_MODE_FULL_HIGH_PERF,
                "MyMusic:AudioStreamWifiLock",
            )?.apply { setReferenceCounted(false) }?.also { wifiLock = it }
            if (wfl != null && !wfl.isHeld) wfl.acquire()
        }
    }

    private fun releasePlaybackLocks() {
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        runCatching { wifiLock?.let { if (it.isHeld) it.release() } }
    }

    fun playQueue(tracks: List<DsfTrackEntity>, startIndex: Int) {
        if (tracks.isEmpty() || startIndex !in tracks.indices) return
        refreshOutputDeviceInfo()
        _state.update {
            it.copy(
                queue = tracks,
                currentIndex = startIndex,
                currentTrack = tracks[startIndex],
                errorMessage = null,
            )
        }
        persistQueueNow()
        startPlaybackOfTrack(tracks[startIndex], startPositionMs = 0L, autoPlay = true)
    }

    fun addToQueue(track: DsfTrackEntity) {
        val currentQueue = _state.value.queue.toMutableList()
        if (currentQueue.isEmpty()) {
            playQueue(listOf(track), 0)
            return
        }
        if (currentQueue.none { it.uriString == track.uriString }) {
            currentQueue.add(track)
            _state.update { it.copy(queue = currentQueue) }
            persistQueueNow()
        }
    }

    fun removeFromQueue(index: Int) {
        val current = _state.value
        val queue = current.queue.toMutableList()
        if (index !in queue.indices) return

        val removedCurrent = index == current.currentIndex
        queue.removeAt(index)

        if (queue.isEmpty()) {
            stopAndClear()
            return
        }

        val newIndex = when {
            removedCurrent -> index.coerceAtMost(queue.lastIndex)
            index < current.currentIndex -> current.currentIndex - 1
            else -> current.currentIndex
        }
        _state.update {
            it.copy(
                queue = queue,
                currentIndex = newIndex,
                currentTrack = queue[newIndex],
            )
        }
        persistQueueNow()
        if (removedCurrent) {
            startPlaybackOfTrack(queue[newIndex], 0L, autoPlay = current.isPlaying)
        }
    }

    fun clearQueue() {
        stopAndClear()
    }

    fun togglePlayPause() {
        val track = _state.value.currentTrack ?: return
        if (_state.value.isPlaying) {
            pause()
        } else {
            if (activeAudioTrack == null && activeMediaPlayer == null && !isAppleWebPlaybackActive) {
                startPlaybackOfTrack(track, _state.value.positionMs, autoPlay = true)
            } else {
                resume()
            }
        }
    }

    fun pause(clearTransientFlag: Boolean = true) {
        if (clearTransientFlag) {
            pausedByTransientFocusLoss = false
        }
        isPausedFlag.set(true)
        releasePlaybackLocks()
        runCatching { activeAudioTrack?.pause() }
        runCatching {
            activeMediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.pause()
            }
        }
        if (isAppleWebPlaybackActive) {
            appleWebPlayer.pause()
        }
        _state.update {
            it.copy(
                isPlaying = false,
                waveformLevels = List(28) { 0.04f },
                peakDbLeft = -60f,
                peakDbRight = -60f,
            )
        }
        persistQueueNow()
        DsfPlaybackService.sync(context, _state.value)
    }

    fun resume() {
        pausedByTransientFocusLoss = false
        if (!requestAudioFocus()) {
            _state.update { it.copy(errorMessage = "无法获取系统音频焦点") }
            return
        }
        refreshOutputDeviceInfo()
        acquirePlaybackLocks()
        isPausedFlag.set(false)
        val vol = if (isAudioFocusDucked) 0.25f else 1.0f
        synchronized(outputLock) {
            runCatching {
                activeAudioTrack?.let {
                    it.setVolume(vol)
                    if (activeTrackStarted) {
                        it.play()
                    }
                }
            }
            runCatching {
                activeMediaPlayer?.let { mp ->
                    mp.setVolume(vol, vol)
                    if (!mp.isPlaying) mp.start()
                }
            }
        }
        if (isAppleWebPlaybackActive) {
            appleWebPlayer.setVolume(vol)
            appleWebPlayer.resume()
        }
        _state.update { it.copy(isPlaying = true, errorMessage = null) }
        DsfPlaybackService.sync(context, _state.value)
    }

    fun seekTo(positionMs: Long) {
        val current = _state.value
        val track = current.currentTrack ?: return
        val maxDur = current.durationMs.coerceAtLeast(track.durationMs)
        val clamped = positionMs.coerceIn(0L, maxDur)
        pendingSeekMs.set(clamped)
        _state.update { it.copy(positionMs = clamped) }
        if (isAppleWebPlaybackActive) {
            appleWebPlayer.seekTo(clamped)
        } else if (activeAudioTrack == null && activeMediaPlayer == null) {
            startPlaybackOfTrack(track, clamped, autoPlay = current.isPlaying)
        }
    }

    fun skipNext() {
        val current = _state.value
        val queue = current.queue
        if (queue.isEmpty()) return

        val nextIdx = if (current.shuffleEnabled && queue.size > 1) {
            val candidates = queue.indices.filter { it != current.currentIndex }
            candidates.random()
        } else if (current.currentIndex + 1 < queue.size) {
            current.currentIndex + 1
        } else if (current.repeatMode == RepeatMode.ALL) {
            0
        } else {
            return
        }
        playIndex(nextIdx)
    }

    fun skipPrevious() {
        val current = _state.value
        val queue = current.queue
        if (queue.isEmpty()) return

        if (current.positionMs > 3000L) {
            seekTo(0L)
            return
        }

        val prevIdx = if (current.currentIndex - 1 >= 0) {
            current.currentIndex - 1
        } else if (current.repeatMode == RepeatMode.ALL) {
            queue.lastIndex
        } else {
            0
        }
        playIndex(prevIdx)
    }

    fun playIndex(index: Int) {
        val queue = _state.value.queue
        if (index !in queue.indices) return
        val track = queue[index]
        _state.update {
            it.copy(
                currentIndex = index,
                currentTrack = track,
                positionMs = 0L,
                durationMs = track.durationMs,
                errorMessage = null,
            )
        }
        persistQueueNow()
        startPlaybackOfTrack(track, 0L, autoPlay = true)
    }

    fun toggleShuffle() {
        scope.launch {
            val next = !_state.value.shuffleEnabled
            dspPreferencesRepository.setShuffleEnabled(next)
        }
    }

    fun cycleRepeatMode() {
        scope.launch {
            val next = when (_state.value.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            dspPreferencesRepository.setRepeatMode(next)
        }
    }

    fun stopAndClear() {
        cancelVipSwitchCountdownOnly()
        activeTrackTaskId++
        activeTaskCancelFlag.set(true)
        isPausedFlag.set(false)
        pausedByTransientFocusLoss = false
        isAudioFocusDucked = false
        releasePlaybackLocks()
        releaseActiveOutputs()
        abandonAudioFocus()
        queueStore?.clear()
        _state.update {
            it.copy(
                queue = emptyList(),
                currentIndex = -1,
                currentTrack = null,
                isPlaying = false,
                isBuffering = false,
                positionMs = 0L,
                durationMs = 0L,
                waveformLevels = List(28) { 0.04f },
                peakDbLeft = -60f,
                peakDbRight = -60f,
                activeStreamQualityLabel = null,
                actualSourceBitrateBps = 0,
                actualSourceSampleRateHz = 0,
                actualSourceMime = null,
                vipSwitchPrompt = null,
            )
        }
        DsfPlaybackService.stop(context)
    }

    fun selectVipSwitchCandidate(index: Int) {
        _state.update { cur ->
            val prompt = cur.vipSwitchPrompt ?: return@update cur
            if (index !in prompt.candidates.indices) return@update cur
            cur.copy(vipSwitchPrompt = prompt.copy(selectedIndex = index))
        }
    }

    fun confirmVipSwitch(candidateIndex: Int = _state.value.vipSwitchPrompt?.selectedIndex ?: 0) {
        val prompt = _state.value.vipSwitchPrompt ?: return
        val chosen = prompt.candidates.getOrNull(candidateIndex)
            ?: prompt.candidates.firstOrNull()
            ?: return
        cancelVipSwitchCountdownOnly()
        val switchedTrack = chosen.track.toPlayableTrackEntity()
        _state.update { cur ->
            val updatedQueue = cur.queue.toMutableList()
            val idx = cur.currentIndex
            if (idx in updatedQueue.indices && updatedQueue[idx].uriString == prompt.originalTrack.uriString) {
                updatedQueue[idx] = switchedTrack
            }
            cur.copy(
                queue = updatedQueue,
                currentTrack = switchedTrack,
                vipSwitchPrompt = null,
                errorMessage = null,
            )
        }
        startPlaybackOfTrack(
            track = switchedTrack,
            startPositionMs = 0L,
            autoPlay = true,
            preResolvedStream = chosen.streamInfo,
            allowVipSearchFallback = false,
        )
    }

    fun cancelVipSwitch(playTrialIfAvailable: Boolean = false) {
        val prompt = _state.value.vipSwitchPrompt ?: return
        cancelVipSwitchCountdownOnly()
        _state.update { it.copy(vipSwitchPrompt = null) }
        val fallbackTrial = prompt.fallbackTrialStream
        if (playTrialIfAvailable && fallbackTrial != null) {
            startPlaybackOfTrack(
                track = prompt.originalTrack,
                startPositionMs = 0L,
                autoPlay = true,
                preResolvedStream = fallbackTrial,
                allowVipSearchFallback = false,
            )
        } else {
            releasePlaybackLocks()
            DsfPlaybackService.sync(context, _state.value)
        }
    }

    private fun cancelVipSwitchCountdownOnly() {
        vipSwitchCountdownJob?.cancel()
        vipSwitchCountdownJob = null
    }

    private fun presentVipSwitchPrompt(
        taskId: Long,
        originalTrack: DsfTrackEntity,
        reasonText: String,
        candidates: List<VipSwitchCandidate>,
        fallbackTrialStream: ResolvedStreamInfo?,
    ) {
        if (taskId != activeTrackTaskId || candidates.isEmpty()) return
        cancelVipSwitchCountdownOnly()
        val promptId = nextVipPromptId.getAndIncrement()
        val prompt = VipSwitchPromptState(
            promptId = promptId,
            originalTrack = originalTrack,
            reasonText = reasonText,
            candidates = candidates,
            selectedIndex = 0,
            secondsRemaining = 5,
            fallbackTrialStream = fallbackTrialStream,
        )
        acquirePlaybackLocks(force = true)
        _state.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                vipSwitchPrompt = prompt,
                errorMessage = null,
            )
        }
        DsfPlaybackService.sync(context, _state.value)
        vipSwitchCountdownJob = scope.launch {
            val deadlineMs = SystemClock.elapsedRealtime() + 5_000L
            while (isActive) {
                val curPrompt = _state.value.vipSwitchPrompt ?: break
                if (curPrompt.promptId != promptId || taskId != activeTrackTaskId) break
                val remainingMs = deadlineMs - SystemClock.elapsedRealtime()
                if (remainingMs <= 0L) {
                    confirmVipSwitch(curPrompt.selectedIndex)
                    break
                }
                val sec = ((remainingMs + 999L) / 1000L).toInt().coerceIn(1, 5)
                if (curPrompt.secondsRemaining != sec) {
                    _state.update { cur ->
                        val p = cur.vipSwitchPrompt
                        if (p != null && p.promptId == promptId) {
                            cur.copy(vipSwitchPrompt = p.copy(secondsRemaining = sec))
                        } else {
                            cur
                        }
                    }
                }
                delay(200L)
            }
        }
    }

    private fun reloadCurrentTrackAtCurrentPosition() {
        val current = _state.value
        val track = current.currentTrack ?: return
        startPlaybackOfTrack(track, current.positionMs, autoPlay = current.isPlaying)
    }

    private fun startPlaybackOfTrack(
        track: DsfTrackEntity,
        startPositionMs: Long,
        autoPlay: Boolean,
        preResolvedStream: ResolvedStreamInfo? = null,
        allowVipSearchFallback: Boolean = true,
    ) {
        cancelVipSwitchCountdownOnly()
        pausedByTransientFocusLoss = false
        if (autoPlay && !requestAudioFocus()) {
            _state.update { it.copy(errorMessage = "无法获取系统音频焦点") }
            return
        }

        val taskId = ++activeTrackTaskId
        activeTaskCancelFlag.set(true)
        val cancelFlag = AtomicBoolean(false)
        activeTaskCancelFlag = cancelFlag
        isPausedFlag.set(!autoPlay)
        pendingSeekMs.set(-1L)
        releaseActiveOutputs()

        _state.update {
            it.copy(
                currentTrack = track,
                isBuffering = true,
                isPlaying = autoPlay,
                positionMs = startPositionMs,
                durationMs = track.durationMs,
                lpfCutoffHz = if (track.isDsd) activeDspSettings.lpfCutoff.hz else 0,
                sacdGainBoost6Db = if (track.isDsd) activeDspSettings.sacdGainBoost6Db else false,
                activeStreamQualityLabel = null,
                actualSourceBitrateBps = track.bitrateBps,
                actualSourceSampleRateHz = track.samplingFrequencyHz,
                actualSourceMime = track.mimeType,
                vipSwitchPrompt = null,
                errorMessage = null,
            )
        }
        DsfPlaybackService.sync(context, _state.value)

        audioExecutor.execute {
            if (isTaskCancelled(taskId, cancelFlag)) return@execute
            if (autoPlay) acquirePlaybackLocks() else releasePlaybackLocks()
            try {
                if (track.isDsd) {
                    applyAudioThreadPriority(activeDspSettings.backgroundThreadBoost)
                    runDsdPlaybackLoop(taskId, cancelFlag, track, startPositionMs, autoPlay)
                } else {
                    val isRemoteTrack = isRemoteSource(track)
                    val isAppleTrack = track.platformSource == MusicPlatform.APPLE_MUSIC.name &&
                        (preResolvedStream == null || preResolvedStream.url.startsWith("applemusic-drm://")) &&
                        !track.platformTrackId.isNullOrBlank()
                    if (isAppleTrack) {
                        val appleSession = runBlocking { streamingRepository.getApplePlaybackSession() }
                        if (isTaskCancelled(taskId, cancelFlag)) return@execute
                        if (appleSession.isLoggedIn && !appleSession.isSessionExpired && appleSession.authCookieOrToken.isNotBlank()) {
                            startAppleMusicWebPlayback(
                                taskId = taskId,
                                cancelFlag = cancelFlag,
                                track = track,
                                appleSession = appleSession,
                                startPositionMs = startPositionMs,
                                autoPlay = autoPlay,
                                allowVipSearchFallback = allowVipSearchFallback,
                            )
                            return@execute
                        }
                    }

                    var resolvedUrl: String? = null
                    var headers: Map<String, String> = emptyMap()
                    var activeStreamInfo: ResolvedStreamInfo? = preResolvedStream
                    if (isRemoteTrack && activeStreamInfo == null) {
                        val qualityPref = activePlaybackQuality
                        if (allowVipSearchFallback) {
                            val outcome = runBlocking {
                                streamingRepository.resolveForPlaybackWithVipFallback(track, qualityPref)
                            }
                            if (isTaskCancelled(taskId, cancelFlag)) return@execute
                            when (outcome) {
                                is PlaybackResolutionOutcome.Playable -> {
                                    activeStreamInfo = outcome.stream
                                }
                                is PlaybackResolutionOutcome.NeedsVipSwitch -> {
                                    scope.launch {
                                        presentVipSwitchPrompt(
                                            taskId = taskId,
                                            originalTrack = track,
                                            reasonText = outcome.reasonText,
                                            candidates = outcome.candidates,
                                            fallbackTrialStream = outcome.fallbackTrialStream,
                                        )
                                    }
                                    return@execute
                                }
                                is PlaybackResolutionOutcome.Failed -> {
                                    releasePlaybackLocks()
                                    _state.update {
                                        it.copy(
                                            isPlaying = false,
                                            isBuffering = false,
                                            errorMessage = outcome.message,
                                        )
                                    }
                                    DsfPlaybackService.sync(context, _state.value)
                                    return@execute
                                }
                            }
                        } else {
                            val resolved = runCatching {
                                runBlocking { streamingRepository.resolvePlayableStream(track, qualityPref) }
                            }
                            if (isTaskCancelled(taskId, cancelFlag)) return@execute
                            if (resolved.isFailure) {
                                releasePlaybackLocks()
                                _state.update {
                                    it.copy(
                                        isPlaying = false,
                                        isBuffering = false,
                                        errorMessage = resolved.exceptionOrNull()?.message ?: "无法解析在线音源",
                                    )
                                }
                                DsfPlaybackService.sync(context, _state.value)
                                return@execute
                            }
                            activeStreamInfo = resolved.getOrNull()
                        }
                    }

                    if (activeStreamInfo != null && !isTaskCancelled(taskId, cancelFlag)) {
                        resolvedUrl = activeStreamInfo.url
                        headers = activeStreamInfo.headers
                        _state.update {
                            it.copy(
                                activeStreamQualityLabel = activeStreamInfo.qualityLabel.ifBlank { null },
                                actualSourceBitrateBps = activeStreamInfo.bitrateBps,
                                actualSourceMime = activeStreamInfo.codecFormat.ifBlank { null },
                            )
                        }
                    }

                    if (isTaskCancelled(taskId, cancelFlag)) return@execute
                    applyAudioThreadPriority(activeDspSettings.backgroundThreadBoost)

                    var cachedFallbackFile: File? = null
                    val handledByCodec = runStandardCodecPlaybackLoop(
                        taskId = taskId,
                        cancelFlag = cancelFlag,
                        track = track,
                        startPositionMs = startPositionMs,
                        autoPlay = autoPlay,
                        remoteUrl = resolvedUrl,
                        remoteHeaders = headers,
                        onCachedStreamFile = { cachedFallbackFile = it },
                    )
                    if (!handledByCodec && !isTaskCancelled(taskId, cancelFlag)) {
                        runMediaPlayerFallbackLoop(
                            taskId = taskId,
                            cancelFlag = cancelFlag,
                            track = track,
                            startPositionMs = startPositionMs,
                            autoPlay = autoPlay,
                            remoteUrl = resolvedUrl,
                            remoteHeaders = headers,
                            preCachedFile = cachedFallbackFile,
                            allowVipSearchFallback = allowVipSearchFallback && isRemoteTrack,
                        )
                    }
                }
            } finally {
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT) }
            }
        }
    }

    private fun startAppleMusicWebPlayback(
        taskId: Long,
        cancelFlag: AtomicBoolean,
        track: DsfTrackEntity,
        appleSession: PlatformAccountSession,
        startPositionMs: Long,
        autoPlay: Boolean,
        allowVipSearchFallback: Boolean,
        forceReload: Boolean = false,
    ) {
        val storefront = appleSession.effectiveStorefront()
        val trackId = track.platformTrackId.orEmpty()
        isAppleWebPlaybackActive = true
        var appleTick = 0L
        var lastSyncedPlaying: Boolean? = null
        var hasConfirmedActive = false

        appleWebPlayer.setVolume(if (isAudioFocusDucked) 0.25f else 1.0f)
        val hasValidatedToken = appleSession.isLoggedIn &&
            !appleSession.isSessionExpired &&
            appleSession.authCookieOrToken.isNotBlank()
        appleWebPlayer.playTrack(
            sessionId = taskId,
            trackId = trackId,
            title = track.title,
            artist = track.artist,
            expectedDurationMs = track.durationMs,
            storefront = storefront,
            developerToken = appleSession.refreshToken,
            userToken = if (hasValidatedToken) appleSession.authCookieOrToken else "",
            tokenValidated = hasValidatedToken,
            startPositionMs = startPositionMs,
            autoPlay = autoPlay,
            forceReload = forceReload,
            listener = object : AppleMusicWebPlayer.Listener {
                override fun onStateChanged(
                    sessionId: Long,
                    isPlaying: Boolean,
                    positionMs: Long,
                    durationMs: Long,
                    storefront: String,
                ) {
                    if (sessionId != activeTrackTaskId || cancelFlag.get()) return
                    if (isPausedFlag.get() && isPlaying) {
                        appleWebPlayer.pause()
                    }
                    val effectivePlaying = !isPausedFlag.get() && isPlaying
                    if (effectivePlaying || positionMs > 0L) {
                        hasConfirmedActive = true
                    }
                    val effectiveDuration = durationMs.takeIf { it > 0L } ?: track.durationMs
                    val bars = if (effectivePlaying) {
                        val phase = appleTick * 0.28
                        appleTick++
                        List(28) { i ->
                            (0.28f + 0.44f * abs(sin(phase + i * 0.37)).toFloat()).coerceIn(0.08f, 0.90f)
                        }
                    } else {
                        List(28) { 0.04f }
                    }
                    _state.update { cur ->
                        cur.copy(
                            isBuffering = !hasConfirmedActive,
                            isPlaying = if (hasConfirmedActive) effectivePlaying else !isPausedFlag.get() && autoPlay,
                            positionMs = positionMs.coerceIn(0L, effectiveDuration.coerceAtLeast(positionMs)),
                            durationMs = effectiveDuration,
                            outputPcmSampleRateHz = 44_100,
                            decimationRatio = 1,
                            lpfCutoffHz = 0,
                            sacdGainBoost6Db = false,
                            activeStreamQualityLabel = if (hasConfirmedActive) {
                                "Apple Music · DRM 完整播放 (${storefront.uppercase()})"
                            } else {
                                cur.activeStreamQualityLabel
                            },
                            actualSourceBitrateBps = 256_000,
                            actualSourceSampleRateHz = 44_100,
                            actualSourceMime = "audio/mp4",
                            waveformLevels = bars,
                            peakDbLeft = if (effectivePlaying) -8f else -60f,
                            peakDbRight = if (effectivePlaying) -8f else -60f,
                            errorMessage = null,
                        )
                    }
                    if (effectivePlaying) {
                        maybePersistQueueThrottled()
                        if (positionMs >= 1_500L && effectiveDuration >= 45_000L) {
                            applePreviewRetryTracker.reset(track.platformTrackId ?: track.uriString)
                        }
                    }
                    if (lastSyncedPlaying != effectivePlaying) {
                        lastSyncedPlaying = effectivePlaying
                        DsfPlaybackService.sync(context, _state.value)
                    }
                }

                override fun onEnded(sessionId: Long) {
                    if (sessionId != activeTrackTaskId || cancelFlag.get()) return
                    isAppleWebPlaybackActive = false
                    scope.launch { handleTrackCompleted(taskId) }
                }

                override fun onFailure(
                    sessionId: Long,
                    reason: String,
                    previewOnly: Boolean,
                    failureType: ApplePlaybackFailureType,
                ) {
                    if (sessionId != activeTrackTaskId || cancelFlag.get()) return
                    isAppleWebPlaybackActive = false
                    val key = track.platformTrackId ?: track.uriString
                    when (failureType) {
                        ApplePlaybackFailureType.PREVIEW_DOWNGRADE -> {
                            val retryNum = applePreviewRetryTracker.recordFailureAndNextRetry(key)
                            if (retryNum != null) {
                                _state.update {
                                    it.copy(
                                        isPlaying = false,
                                        isBuffering = true,
                                        errorMessage = "Apple Music 跳回试听，正在自动重试...",
                                    )
                                }
                                scope.launch {
                                    delay(900L)
                                    if (isTaskCancelled(taskId, cancelFlag)) return@launch
                                    startAppleMusicWebPlayback(
                                        taskId = taskId,
                                        cancelFlag = cancelFlag,
                                        track = track,
                                        appleSession = appleSession,
                                        startPositionMs = startPositionMs,
                                        autoPlay = autoPlay,
                                        allowVipSearchFallback = allowVipSearchFallback,
                                        forceReload = true,
                                    )
                                }
                                return
                            }
                            // 2nd cumulative preview detection: prompt user that Apple Music login may have expired
                            releasePlaybackLocks()
                            applePreviewRetryTracker.reset(key)
                            _appleLoginExpiredEvent.update { it + 1L }
                            _state.update {
                                it.copy(
                                    isPlaying = false,
                                    isBuffering = false,
                                    errorMessage = "Apple Music 累计 2 次跳回试听，登录可能已失效，请重新登录。",
                                )
                            }
                            DsfPlaybackService.sync(context, _state.value)
                            return
                        }

                        ApplePlaybackFailureType.AUTH_EXPIRED -> {
                            releasePlaybackLocks()
                            applePreviewRetryTracker.reset(key)
                            _appleLoginExpiredEvent.update { it + 1L }
                            _state.update {
                                it.copy(
                                    isPlaying = false,
                                    isBuffering = false,
                                    errorMessage = reason.ifBlank { "Apple Music 登录已失效，请重新登录。" },
                                )
                            }
                            DsfPlaybackService.sync(context, _state.value)
                            return
                        }

                        ApplePlaybackFailureType.REGION_OR_VPN_MISMATCH,
                        ApplePlaybackFailureType.NO_SUBSCRIPTION,
                        ApplePlaybackFailureType.NETWORK_ERROR,
                        -> {
                            releasePlaybackLocks()
                            applePreviewRetryTracker.reset(key)
                            _state.update {
                                it.copy(
                                    isPlaying = false,
                                    isBuffering = false,
                                    errorMessage = reason,
                                )
                            }
                            DsfPlaybackService.sync(context, _state.value)
                            return
                        }

                        ApplePlaybackFailureType.GENERAL_ERROR -> {
                            // Ordinary playback error must NOT trigger login-expired dialog
                            if (!allowVipSearchFallback) {
                                releasePlaybackLocks()
                                _state.update {
                                    it.copy(
                                        isPlaying = false,
                                        isBuffering = false,
                                        errorMessage = reason,
                                    )
                                }
                                DsfPlaybackService.sync(context, _state.value)
                                return
                            }
                        }
                    }
                    audioExecutor.execute {
                        if (isTaskCancelled(taskId, cancelFlag)) return@execute
                        val outcome = runBlocking {
                            streamingRepository.resolveForPlaybackWithVipFallback(track, activePlaybackQuality)
                        }
                        if (isTaskCancelled(taskId, cancelFlag)) return@execute
                        when (outcome) {
                            is PlaybackResolutionOutcome.Playable -> {
                                scope.launch {
                                    startPlaybackOfTrack(
                                        track = track,
                                        startPositionMs = startPositionMs,
                                        autoPlay = autoPlay,
                                        preResolvedStream = outcome.stream,
                                        allowVipSearchFallback = false,
                                    )
                                }
                            }
                            is PlaybackResolutionOutcome.NeedsVipSwitch -> {
                                scope.launch {
                                    presentVipSwitchPrompt(
                                        taskId = taskId,
                                        originalTrack = track,
                                        reasonText = reason,
                                        candidates = outcome.candidates,
                                        fallbackTrialStream = outcome.fallbackTrialStream,
                                    )
                                }
                            }
                            is PlaybackResolutionOutcome.Failed -> {
                                releasePlaybackLocks()
                                _state.update {
                                    it.copy(
                                        isPlaying = false,
                                        isBuffering = false,
                                        errorMessage = reason,
                                    )
                                }
                                DsfPlaybackService.sync(context, _state.value)
                            }
                        }
                    }
                }
            },
        )
    }

    private fun runDsdPlaybackLoop(
        taskId: Long,
        cancelFlag: AtomicBoolean,
        track: DsfTrackEntity,
        startPositionMs: Long,
        autoPlay: Boolean,
    ) {
        var byteSource: DsfByteSource? = null
        var audioTrack: AudioTrack? = null

        try {
            byteSource = libraryRepository.openByteSource(track.uriString)
            if (isTaskCancelled(taskId, cancelFlag)) return
            val initSettings = activeDspSettings
            val outputChannels = if (track.channelCount == 1) 1 else 2

            val (converter, createdTrack, actualBitFormat) = createConverterAndAudioTrack(
                dsdSampleRateHz = track.samplingFrequencyHz,
                sourceChannelCount = track.channelCount,
                outputChannels = outputChannels,
                isLsbFirst = track.bitsPerSample == 1,
                settings = initSettings,
            )
            if (!registerActiveAudioTrack(createdTrack, taskId, cancelFlag)) {
                runCatching { createdTrack.release() }
                return
            }
            audioTrack = createdTrack
            if (isAudioFocusDucked) {
                runCatching { createdTrack.setVolume(0.25f) }
            }
            val actualTrackRate = createdTrack.sampleRate.takeIf { it > 0 } ?: converter.outputSampleRateHz
            val resampler = if (actualTrackRate != converter.outputSampleRateHz) {
                InterleavedLinearResampler(converter.outputSampleRateHz, actualTrackRate, outputChannels)
            } else {
                null
            }
            val eqProcessor = EocoEqProcessor(actualTrackRate)

            val decimationRatio = track.samplingFrequencyHz / converter.outputSampleRateHz
            _state.update {
                it.copy(
                    isBuffering = false,
                    outputPcmSampleRateHz = actualTrackRate,
                    outputBitFormat = actualBitFormat,
                    decimationRatio = decimationRatio,
                    lpfCutoffHz = initSettings.lpfCutoff.hz,
                    sacdGainBoost6Db = initSettings.sacdGainBoost6Db,
                    activeStreamQualityLabel = "${track.dsdRateLabel} · 1-Bit DSD 无损",
                    actualSourceSampleRateHz = track.samplingFrequencyHz,
                    actualSourceMime = "audio/dsd",
                )
            }
            DsfPlaybackService.sync(context, _state.value)

            val isByteInterleavedDff = track.containerFormat == "DFF" || track.blockSizePerChannel <= 1
            val blockSize = if (isByteInterleavedDff) 8192 else track.blockSizePerChannel.coerceAtLeast(1)
            val bytesPerChunkTotal = blockSize.toLong() * track.channelCount
            val totalBlocks = ((track.dataByteSize + bytesPerChunkTotal - 1L) / bytesPerChunkTotal).coerceAtLeast(1L)
            val samplesPerBlock = blockSize.toLong() * 8L

            var currentBlock = ((startPositionMs * track.samplingFrequencyHz) / (1000L * samplesPerBlock))
                .coerceIn(0L, totalBlocks - 1L)

            val rawFrameBuffer = ByteArray(blockSize * track.channelCount)
            val channelBlocks = Array(track.channelCount) { ByteArray(blockSize) }
            val maxSamplesPerBlock = (blockSize / converter.bytesPerStep) + 1
            val pcmSourceInterleaved = FloatArray(maxSamplesPerBlock * track.channelCount)
            var pcmOutputBuffer = FloatArray(maxSamplesPerBlock * outputChannels)
            var resampledBuffer = FloatArray(maxSamplesPerBlock * outputChannels)
            var pcm16OutputBuffer = ShortArray(maxSamplesPerBlock * outputChannels)

            val trackBufferFrames = createdTrack.bufferSizeInFrames.coerceAtLeast(2048)
            val preRollTargetFrames = minOf(actualTrackRate / 5, (trackBufferFrames * 2) / 3).coerceAtLeast(1024)
            var trackStarted = false
            var preRolledFrames = 0
            val fadeInTotalFrames = (actualTrackRate / 200).coerceIn(64, 512)
            var fadeInFramePos = 0
            var lastBoostSetting = initSettings.backgroundThreadBoost

            var lastUiUpdateMs = 0L
            var completedNaturally = false

            while (!isTaskCancelled(taskId, cancelFlag)) {
                val seekTarget = pendingSeekMs.getAndSet(-1L)
                if (seekTarget >= 0L) {
                    currentBlock = ((seekTarget * track.samplingFrequencyHz) / (1000L * samplesPerBlock))
                        .coerceIn(0L, totalBlocks - 1L)
                    converter.reset()
                    resampler?.reset()
                    eqProcessor.reset()
                    trackStarted = false
                    activeTrackStarted = false
                    preRolledFrames = 0
                    fadeInFramePos = 0
                    runCatching {
                        createdTrack.pause()
                        createdTrack.flush()
                    }
                }

                if (isPausedFlag.get()) {
                    Thread.sleep(25)
                    continue
                }

                if (currentBlock >= totalBlocks) {
                    if (!trackStarted && autoPlay && !isPausedFlag.get()) {
                        runCatching { createdTrack.play() }
                        trackStarted = true
                        activeTrackStarted = true
                    }
                    completedNaturally = true
                    break
                }

                val fileOffset = track.dataOffset + currentBlock * bytesPerChunkTotal
                val remainingDataBytes = (track.dataByteSize - currentBlock * bytesPerChunkTotal).coerceAtLeast(0L)
                val toRead = rawFrameBuffer.size.toLong().coerceAtMost(remainingDataBytes).toInt()
                if (toRead < track.channelCount * converter.bytesPerStep) {
                    if (!trackStarted && autoPlay && !isPausedFlag.get()) {
                        runCatching { createdTrack.play() }
                        trackStarted = true
                        activeTrackStarted = true
                    }
                    completedNaturally = true
                    break
                }

                val bytesRead = byteSource.readFully(fileOffset, rawFrameBuffer, 0, toRead)
                if (bytesRead < track.channelCount * converter.bytesPerStep) {
                    if (!trackStarted && autoPlay && !isPausedFlag.get()) {
                        runCatching { createdTrack.play() }
                        trackStarted = true
                        activeTrackStarted = true
                    }
                    completedNaturally = true
                    break
                }

                val actualBytesPerChannel = bytesRead / track.channelCount
                if (isByteInterleavedDff) {
                    val chCount = track.channelCount
                    for (b in 0 until actualBytesPerChannel) {
                        val base = b * chCount
                        for (ch in 0 until chCount) {
                            channelBlocks[ch][b] = rawFrameBuffer[base + ch]
                        }
                    }
                } else {
                    for (ch in 0 until track.channelCount) {
                        System.arraycopy(
                            rawFrameBuffer,
                            ch * blockSize,
                            channelBlocks[ch],
                            0,
                            actualBytesPerChannel.coerceAtMost(blockSize),
                        )
                    }
                }

                val samplesBeforeBlock = currentBlock * samplesPerBlock
                val remainingSamples = (track.sampleCountPerChannel - samplesBeforeBlock).coerceAtLeast(0L)
                val validBytes = ((remainingSamples + 7L) / 8L).toInt()
                    .coerceIn(0, actualBytesPerChannel)

                if (validBytes < converter.bytesPerStep) {
                    if (!trackStarted && autoPlay && !isPausedFlag.get()) {
                        runCatching { createdTrack.play() }
                        trackStarted = true
                        activeTrackStarted = true
                    }
                    completedNaturally = true
                    break
                }

                val liveSettings = activeDspSettings
                if (liveSettings.backgroundThreadBoost != lastBoostSetting) {
                    lastBoostSetting = liveSettings.backgroundThreadBoost
                    applyAudioThreadPriority(lastBoostSetting)
                }

                val decodedFloats = converter.convertInterleavedBlock(
                    channelBlocks = channelBlocks,
                    validBytesPerChannel = validBytes,
                    outPcm = pcmSourceInterleaved,
                    preampGainDb = liveSettings.preampGainDb,
                )

                var outFloatsCount = if (track.channelCount <= 2) {
                    System.arraycopy(pcmSourceInterleaved, 0, pcmOutputBuffer, 0, decodedFloats)
                    decodedFloats
                } else {
                    downmixToStereo(
                        src = pcmSourceInterleaved,
                        srcChannels = track.channelCount,
                        srcFloatCount = decodedFloats,
                        dst = pcmOutputBuffer,
                    )
                }

                var activeBuf = pcmOutputBuffer
                if (resampler != null && outFloatsCount > 0) {
                    outFloatsCount = resampler.resample(pcmOutputBuffer, outFloatsCount) { needed ->
                        if (resampledBuffer.size < needed) {
                            resampledBuffer = FloatArray(needed)
                        }
                        if (pcm16OutputBuffer.size < needed) {
                            pcm16OutputBuffer = ShortArray(needed)
                        }
                        resampledBuffer
                    }
                    activeBuf = resampledBuffer
                }

                converter.applyStereoPostProcessing(
                    stereoBuffer = activeBuf,
                    floatCount = outFloatsCount,
                    outputChannels = outputChannels,
                    stereoMode = liveSettings.stereoMode,
                    channelBalance = liveSettings.channelBalance,
                )

                eqProcessor.process(
                    buffer = activeBuf,
                    floatCount = outFloatsCount,
                    channels = outputChannels,
                    settings = activeEocoEqSettings,
                )

                converter.applyFinalSafetyCeiling(
                    buffer = activeBuf,
                    floatCount = outFloatsCount,
                    channels = outputChannels,
                    softLimiterEnabled = liveSettings.softLimiterEnabled,
                )

                if (outFloatsCount > 0) {
                    if (fadeInFramePos < fadeInTotalFrames) {
                        var idx = 0
                        while (idx < outFloatsCount && fadeInFramePos < fadeInTotalFrames) {
                            val ramp = fadeInFramePos.toFloat() / fadeInTotalFrames
                            for (c in 0 until outputChannels) {
                                if (idx + c < outFloatsCount) {
                                    activeBuf[idx + c] *= ramp
                                }
                            }
                            fadeInFramePos++
                            idx += outputChannels
                        }
                    }

                    val chunkFrames = outFloatsCount / outputChannels.coerceAtLeast(1)
                    if (!trackStarted && autoPlay && !isPausedFlag.get()) {
                        if (preRolledFrames + chunkFrames >= (trackBufferFrames * 3) / 4) {
                            runCatching { createdTrack.play() }
                            trackStarted = true
                            activeTrackStarted = true
                        }
                    }

                    val writeOk = if (actualBitFormat == OutputBitFormat.PCM_16_TPDF) {
                        if (pcm16OutputBuffer.size < outFloatsCount) {
                            pcm16OutputBuffer = ShortArray(outFloatsCount)
                        }
                        converter.quantizeTo16BitTpdf(activeBuf, outFloatsCount, pcm16OutputBuffer)
                        writeBlockingFullyShort(createdTrack, pcm16OutputBuffer, outFloatsCount, taskId, cancelFlag)
                    } else {
                        writeBlockingFullyFloat(createdTrack, activeBuf, outFloatsCount, taskId, cancelFlag)
                    }
                    if (!writeOk && isTaskCancelled(taskId, cancelFlag)) {
                        break
                    }

                    preRolledFrames += chunkFrames
                    if (!trackStarted && autoPlay && !isPausedFlag.get() && preRolledFrames >= preRollTargetFrames) {
                        runCatching { createdTrack.play() }
                        trackStarted = true
                        activeTrackStarted = true
                    }
                }

                currentBlock++

                val now = System.currentTimeMillis()
                if (now - lastUiUpdateMs >= 65L) {
                    lastUiUpdateMs = now
                    val posMs = ((currentBlock * samplesPerBlock * 1000L) / track.samplingFrequencyHz)
                        .coerceIn(0L, track.durationMs)
                    val (bars, dbL, dbR) = computeTelemetry(activeBuf, outFloatsCount, outputChannels)
                    _state.update {
                        it.copy(
                            positionMs = posMs,
                            waveformLevels = bars,
                            peakDbLeft = dbL,
                            peakDbRight = dbR,
                        )
                    }
                }
            }

            if (completedNaturally && !isTaskCancelled(taskId, cancelFlag)) {
                scope.launch { handleTrackCompleted(taskId) }
            }
        } catch (e: Exception) {
            if (!isTaskCancelled(taskId, cancelFlag)) {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = e.message ?: "DSD 音频流解码失败",
                    )
                }
                DsfPlaybackService.sync(context, _state.value)
            }
        } finally {
            if (taskId == activeTrackTaskId) {
                releasePlaybackLocks()
            }
            runCatching { byteSource?.close() }
            synchronized(outputLock) {
                if (activeAudioTrack === audioTrack) {
                    activeAudioTrack = null
                    activeTrackStarted = false
                }
                runCatching {
                    audioTrack?.pause()
                    audioTrack?.flush()
                    audioTrack?.release()
                }
            }
        }
    }

    /**
     * Decodes standard PCM & compressed audio (FLAC, MP3, WAV, AAC, M4A, ALAC, OGG, OPUS, AIFF,
     * AMR, WEBM, MKA, etc.) via MediaExtractor + MediaCodec and routes PCM frames through the
     * shared audiophile post-processor (gain, peak limiter, crossfeed, balance, 16-bit TPDF / 32f).
     * Returns false ONLY if MediaExtractor/MediaCodec cannot open the format before playback begins.
     */
    private fun runStandardCodecPlaybackLoop(
        taskId: Long,
        cancelFlag: AtomicBoolean,
        track: DsfTrackEntity,
        startPositionMs: Long,
        autoPlay: Boolean,
        remoteUrl: String?,
        remoteHeaders: Map<String, String>,
        onCachedStreamFile: (File) -> Unit,
    ): Boolean {
        val extractor = MediaExtractor()
        try {
            val uri = Uri.parse(remoteUrl ?: track.uriString)
            var activeExtractor = extractor
            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            var mime = ""

            val directOk = runCatching {
                if (remoteUrl != null) {
                    activeExtractor.setDataSource(remoteUrl, remoteHeaders)
                } else if (uri.scheme == "file" && uri.path != null) {
                    activeExtractor.setDataSource(uri.path!!)
                } else {
                    activeExtractor.setDataSource(context, uri, null)
                }
                true
            }.getOrDefault(false)

            if (isTaskCancelled(taskId, cancelFlag)) {
                runCatching { activeExtractor.release() }
                return true
            }

            if (directOk) {
                for (i in 0 until activeExtractor.trackCount) {
                    val fmt = activeExtractor.getTrackFormat(i)
                    val m = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (m.startsWith("audio/")) {
                        audioTrackIndex = i
                        inputFormat = fmt
                        mime = m
                        break
                    }
                }
            }

            // Fallback: download stream into cache via OkHttp if direct MediaExtractor HTTP fails
            if ((audioTrackIndex < 0 || inputFormat == null) && remoteUrl != null) {
                val cached = downloadRemoteStreamToCache(remoteUrl, remoteHeaders)
                if (isTaskCancelled(taskId, cancelFlag)) {
                    runCatching { activeExtractor.release() }
                    return true
                }
                if (cached != null && cached.exists() && cached.length() > 4096L) {
                    onCachedStreamFile(cached)
                    runCatching { activeExtractor.release() }
                    val cacheExtractor = MediaExtractor()
                    val cacheOk = runCatching {
                        cacheExtractor.setDataSource(cached.absolutePath)
                        true
                    }.getOrDefault(false)
                    if (cacheOk) {
                        for (i in 0 until cacheExtractor.trackCount) {
                            val fmt = cacheExtractor.getTrackFormat(i)
                            val m = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                            if (m.startsWith("audio/")) {
                                activeExtractor = cacheExtractor
                                audioTrackIndex = i
                                inputFormat = fmt
                                mime = m
                                break
                            }
                        }
                    } else {
                        runCatching { cacheExtractor.release() }
                    }
                }
            }

            if (audioTrackIndex < 0 || inputFormat == null) {
                runCatching { activeExtractor.release() }
                return false
            }
            return runCodecWithPreparedExtractor(
                taskId = taskId,
                cancelFlag = cancelFlag,
                track = track,
                startPositionMs = startPositionMs,
                autoPlay = autoPlay,
                extractor = activeExtractor,
                audioTrackIndex = audioTrackIndex,
                inputFormat = inputFormat,
                mime = mime,
            )
        } catch (_: Throwable) {
            runCatching { extractor.release() }
            return false
        }
    }

    private fun runCodecWithPreparedExtractor(
        taskId: Long,
        cancelFlag: AtomicBoolean,
        track: DsfTrackEntity,
        startPositionMs: Long,
        autoPlay: Boolean,
        extractor: MediaExtractor,
        audioTrackIndex: Int,
        inputFormat: MediaFormat,
        mime: String,
    ): Boolean {
        var codec: MediaCodec? = null
        var audioTrack: AudioTrack? = null
        var hasStartedOutput = false
        try {
            extractor.selectTrack(audioTrackIndex)
            if (startPositionMs > 0L) {
                extractor.seekTo(startPositionMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            var decoderSampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                track.samplingFrequencyHz.coerceAtLeast(44_100)
            }
            var sourceChannels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else {
                track.channelCount.coerceAtLeast(2)
            }
            var outputChannels = if (sourceChannels == 1) 1 else 2
            var pcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                inputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)
            ) {
                inputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
            val durationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                track.durationMs * 1000L
            }
            val resolvedDurationMs = (durationUs / 1000L).coerceAtLeast(track.durationMs)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            if (isTaskCancelled(taskId, cancelFlag)) return true

            val initSettings = activeDspSettings
            var (createdTrack, actualBitFormat, actualTrackRate) = createPcmAudioTrack(
                sampleRateHz = decoderSampleRate,
                outputChannels = outputChannels,
                settings = initSettings,
            )
            if (!registerActiveAudioTrack(createdTrack, taskId, cancelFlag)) {
                runCatching { createdTrack.release() }
                return true
            }
            hasStartedOutput = true
            audioTrack = createdTrack
            if (isAudioFocusDucked) {
                runCatching { createdTrack.setVolume(0.25f) }
            }

            var outputSampleRate = actualTrackRate
            var resampler: InterleavedLinearResampler? = if (outputSampleRate != decoderSampleRate) {
                InterleavedLinearResampler(decoderSampleRate, outputSampleRate, outputChannels)
            } else {
                null
            }
            var processor = PcmPostProcessor(outputSampleRate)
            var eqProcessor = EocoEqProcessor(outputSampleRate)

            val extractedBitrate = if (inputFormat.containsKey(MediaFormat.KEY_BIT_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_BIT_RATE)
            } else {
                0
            }

            _state.update {
                it.copy(
                    isBuffering = false,
                    durationMs = resolvedDurationMs,
                    outputPcmSampleRateHz = outputSampleRate,
                    outputBitFormat = actualBitFormat,
                    decimationRatio = 1,
                    lpfCutoffHz = 0,
                    sacdGainBoost6Db = false,
                    actualSourceSampleRateHz = decoderSampleRate,
                    actualSourceBitrateBps = if (extractedBitrate > 0) extractedBitrate else it.actualSourceBitrateBps,
                    actualSourceMime = mime,
                )
            }
            DsfPlaybackService.sync(context, _state.value)

            var trackBufferFrames = createdTrack.bufferSizeInFrames.coerceAtLeast(2048)
            var preRollTargetFrames = minOf(outputSampleRate / 5, (trackBufferFrames * 2) / 3).coerceAtLeast(1024)
            var trackStarted = false
            var preRolledFrames = 0
            var lastBoostSetting = initSettings.backgroundThreadBoost

            val bufferInfo = MediaCodec.BufferInfo()
            var inputEos = false
            var outputEos = false
            var completedNaturally = false
            var lastUiUpdateMs = 0L

            var floatScratch = FloatArray(16384)
            var outStereoBuffer = FloatArray(16384)
            var resampledBuffer = FloatArray(16384)
            var outShortBuffer = ShortArray(16384)

            while (!isTaskCancelled(taskId, cancelFlag) && !outputEos) {
                val seekTarget = pendingSeekMs.getAndSet(-1L)
                if (seekTarget >= 0L) {
                    extractor.seekTo(seekTarget * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    codec.flush()
                    resampler?.reset()
                    processor.reset()
                    eqProcessor.reset()
                    inputEos = false
                    outputEos = false
                    trackStarted = false
                    activeTrackStarted = false
                    preRolledFrames = 0
                    runCatching {
                        audioTrack?.pause()
                        audioTrack?.flush()
                    }
                }

                if (isPausedFlag.get()) {
                    Thread.sleep(25)
                    continue
                }

                var fedCount = 0
                while (!inputEos && fedCount < 4) {
                    val timeoutUs = if (fedCount == 0 && !trackStarted) 2000L else 0L
                    val inIdx = codec.dequeueInputBuffer(timeoutUs)
                    if (inIdx < 0) break
                    val inBuf = codec.getInputBuffer(inIdx)
                    if (inBuf != null) {
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputEos = true
                        } else {
                            val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                            codec.queueInputBuffer(inIdx, 0, sampleSize, ptsUs, 0)
                            extractor.advance()
                        }
                    }
                    fedCount++
                }

                var drainedAny = false
                while (!isTaskCancelled(taskId, cancelFlag) && !outputEos) {
                    val outTimeoutUs = if (!drainedAny) 2500L else 0L
                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, outTimeoutUs)
                    drainedAny = true
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val newFmt = codec.outputFormat
                            val newRate = if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            } else {
                                decoderSampleRate
                            }
                            val newCh = if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                            } else {
                                sourceChannels
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                                newFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
                            ) {
                                pcmEncoding = newFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                            val newOutCh = if (newCh == 1) 1 else 2
                            if (newRate != decoderSampleRate || newOutCh != outputChannels) {
                                decoderSampleRate = newRate
                                sourceChannels = newCh
                                outputChannels = newOutCh
                                val oldTrack = audioTrack
                                synchronized(outputLock) {
                                    if (activeAudioTrack === oldTrack) {
                                        activeAudioTrack = null
                                        activeTrackStarted = false
                                    }
                                    runCatching {
                                        oldTrack?.pause()
                                        oldTrack?.flush()
                                        oldTrack?.release()
                                    }
                                }
                                val (rebuiltTrack, rebuiltFmt, rebuiltActualRate) = createPcmAudioTrack(
                                    sampleRateHz = decoderSampleRate,
                                    outputChannels = outputChannels,
                                    settings = activeDspSettings,
                                )
                                if (!registerActiveAudioTrack(rebuiltTrack, taskId, cancelFlag)) {
                                    runCatching { rebuiltTrack.release() }
                                    return true
                                }
                                audioTrack = rebuiltTrack
                                actualBitFormat = rebuiltFmt
                                outputSampleRate = rebuiltActualRate
                                if (isAudioFocusDucked) {
                                    runCatching { rebuiltTrack.setVolume(0.25f) }
                                }
                                resampler = if (outputSampleRate != decoderSampleRate) {
                                    InterleavedLinearResampler(decoderSampleRate, outputSampleRate, outputChannels)
                                } else {
                                    null
                                }
                                processor = PcmPostProcessor(outputSampleRate)
                                eqProcessor = EocoEqProcessor(outputSampleRate)
                                trackBufferFrames = rebuiltTrack.bufferSizeInFrames.coerceAtLeast(2048)
                                preRollTargetFrames = minOf(outputSampleRate / 5, (trackBufferFrames * 2) / 3).coerceAtLeast(1024)
                                trackStarted = false
                                preRolledFrames = 0
                                _state.update {
                                    it.copy(
                                        outputPcmSampleRateHz = outputSampleRate,
                                        outputBitFormat = actualBitFormat,
                                        actualSourceSampleRateHz = decoderSampleRate,
                                        lpfCutoffHz = 0,
                                        sacdGainBoost6Db = false,
                                    )
                                }
                                DsfPlaybackService.sync(context, _state.value)
                            } else {
                                sourceChannels = newCh
                            }
                        }

                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val sampleCount = extractNormalizedPcm(
                                    buf = outBuf,
                                    byteCount = bufferInfo.size,
                                    pcmEncoding = pcmEncoding,
                                    ensureCapacity = { needed ->
                                        if (floatScratch.size < needed) {
                                            floatScratch = FloatArray(needed)
                                            outStereoBuffer = FloatArray(needed)
                                            resampledBuffer = FloatArray(needed)
                                            outShortBuffer = ShortArray(needed)
                                        }
                                        floatScratch
                                    },
                                )

                                if (sampleCount > 0) {
                                    val liveSettings = activeDspSettings
                                    if (liveSettings.backgroundThreadBoost != lastBoostSetting) {
                                        lastBoostSetting = liveSettings.backgroundThreadBoost
                                        applyAudioThreadPriority(lastBoostSetting)
                                    }

                                    processor.applyGainAndLimiter(
                                        buffer = floatScratch,
                                        floatCount = sampleCount,
                                        preampGainDb = liveSettings.preampGainDb,
                                        softLimiterEnabled = liveSettings.softLimiterEnabled,
                                    )

                                    var outFloatsCount = if (sourceChannels <= 2) {
                                        System.arraycopy(floatScratch, 0, outStereoBuffer, 0, sampleCount)
                                        sampleCount
                                    } else {
                                        downmixToStereo(
                                            src = floatScratch,
                                            srcChannels = sourceChannels,
                                            srcFloatCount = sampleCount,
                                            dst = outStereoBuffer,
                                        )
                                    }

                                    var activeBuf = outStereoBuffer
                                    val activeResampler = resampler
                                    if (activeResampler != null && outFloatsCount > 0) {
                                        outFloatsCount = activeResampler.resample(outStereoBuffer, outFloatsCount) { needed ->
                                            if (resampledBuffer.size < needed) {
                                                resampledBuffer = FloatArray(needed)
                                            }
                                            if (outShortBuffer.size < needed) {
                                                outShortBuffer = ShortArray(needed)
                                            }
                                            resampledBuffer
                                        }
                                        activeBuf = resampledBuffer
                                    }

                                    processor.applyStereoPostProcessing(
                                        stereoBuffer = activeBuf,
                                        floatCount = outFloatsCount,
                                        outputChannels = outputChannels,
                                        stereoMode = liveSettings.stereoMode,
                                        channelBalance = liveSettings.channelBalance,
                                    )

                                    eqProcessor.process(
                                        buffer = activeBuf,
                                        floatCount = outFloatsCount,
                                        channels = outputChannels,
                                        settings = activeEocoEqSettings,
                                    )

                                    processor.applyFinalSafetyCeiling(
                                        buffer = activeBuf,
                                        floatCount = outFloatsCount,
                                        softLimiterEnabled = liveSettings.softLimiterEnabled,
                                        channels = outputChannels,
                                    )

                                    val targetTrack = audioTrack
                                    if (targetTrack != null && outFloatsCount > 0) {
                                        val chunkFrames = outFloatsCount / outputChannels.coerceAtLeast(1)
                                        if (!trackStarted && autoPlay && !isPausedFlag.get()) {
                                            if (preRolledFrames + chunkFrames >= (trackBufferFrames * 3) / 4) {
                                                runCatching { targetTrack.play() }
                                                trackStarted = true
                                                activeTrackStarted = true
                                            }
                                        }

                                        val writeOk = if (actualBitFormat == OutputBitFormat.PCM_16_TPDF) {
                                            if (outShortBuffer.size < outFloatsCount) {
                                                outShortBuffer = ShortArray(outFloatsCount)
                                            }
                                            processor.quantizeTo16BitTpdf(activeBuf, outFloatsCount, outShortBuffer)
                                            writeBlockingFullyShort(targetTrack, outShortBuffer, outFloatsCount, taskId, cancelFlag)
                                        } else {
                                            writeBlockingFullyFloat(targetTrack, activeBuf, outFloatsCount, taskId, cancelFlag)
                                        }
                                        if (writeOk) {
                                            preRolledFrames += chunkFrames
                                            if (!trackStarted && autoPlay && !isPausedFlag.get() && preRolledFrames >= preRollTargetFrames) {
                                                runCatching { targetTrack.play() }
                                                trackStarted = true
                                                activeTrackStarted = true
                                            }
                                        }
                                    }

                                    val now = System.currentTimeMillis()
                                    if (now - lastUiUpdateMs >= 65L) {
                                        lastUiUpdateMs = now
                                        val posMs = (bufferInfo.presentationTimeUs / 1000L).coerceIn(0L, resolvedDurationMs)
                                        val (bars, dbL, dbR) = computeTelemetry(activeBuf, outFloatsCount, outputChannels)
                                        _state.update {
                                            it.copy(
                                                positionMs = posMs,
                                                waveformLevels = bars,
                                                peakDbLeft = dbL,
                                                peakDbRight = dbR,
                                            )
                                        }
                                    }
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                if (!trackStarted && autoPlay && !isPausedFlag.get()) {
                                    runCatching { audioTrack?.play() }
                                    trackStarted = true
                                    activeTrackStarted = true
                                }
                                outputEos = true
                                completedNaturally = true
                            }
                        }
                        else -> break
                    }
                }
            }

            if (completedNaturally && !isTaskCancelled(taskId, cancelFlag)) {
                scope.launch { handleTrackCompleted(taskId) }
            }
            return true
        } catch (t: Throwable) {
            if (!hasStartedOutput) {
                return false
            }
            if (!isTaskCancelled(taskId, cancelFlag)) {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = t.message ?: "音频解码异常中断",
                    )
                }
                DsfPlaybackService.sync(context, _state.value)
            }
            return true
        } finally {
            if (taskId == activeTrackTaskId) {
                releasePlaybackLocks()
            }
            runCatching {
                codec?.stop()
                codec?.release()
            }
            runCatching { extractor.release() }
            synchronized(outputLock) {
                if (activeAudioTrack === audioTrack) {
                    activeAudioTrack = null
                    activeTrackStarted = false
                }
                runCatching {
                    audioTrack?.pause()
                    audioTrack?.flush()
                    audioTrack?.release()
                }
            }
        }
    }

    private fun runMediaPlayerFallbackLoop(
        taskId: Long,
        cancelFlag: AtomicBoolean,
        track: DsfTrackEntity,
        startPositionMs: Long,
        autoPlay: Boolean,
        remoteUrl: String?,
        remoteHeaders: Map<String, String>,
        preCachedFile: File?,
        allowVipSearchFallback: Boolean = false,
    ) {
        var mp: MediaPlayer? = null
        val completed = AtomicBoolean(false)

        try {
            if (isTaskCancelled(taskId, cancelFlag)) return
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                val uri = Uri.parse(remoteUrl ?: track.uriString)
                val preparedPreCached = preCachedFile != null &&
                    preCachedFile.exists() &&
                    preCachedFile.length() > 4096L &&
                    runCatching {
                        setDataSource(preCachedFile.absolutePath)
                        setOnCompletionListener { completed.set(true) }
                        prepare()
                        true
                    }.getOrDefault(false)

                val preparedDirect = preparedPreCached || runCatching {
                    if (remoteUrl != null) {
                        setDataSource(context, uri, remoteHeaders)
                    } else if (uri.scheme == "file" && uri.path != null) {
                        setDataSource(uri.path!!)
                    } else {
                        setDataSource(context, uri)
                    }
                    setOnCompletionListener { completed.set(true) }
                    prepare()
                    true
                }.getOrDefault(false)

                if (!preparedDirect) {
                    if (remoteUrl != null) {
                        val cached = downloadRemoteStreamToCache(remoteUrl, remoteHeaders)
                        if (isTaskCancelled(taskId, cancelFlag)) return
                        if (cached != null && cached.exists() && cached.length() > 4096L) {
                            reset()
                            setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                    .build(),
                            )
                            setDataSource(cached.absolutePath)
                            setOnCompletionListener { completed.set(true) }
                            prepare()
                        } else {
                            error("远程流拉取失败或格式不受支持")
                        }
                    } else {
                        error("Prepare failed: 无法解码该音频源文件")
                    }
                }
                if (startPositionMs > 0L) {
                    seekTo(startPositionMs.toInt())
                }
            }
            if (!registerActiveMediaPlayer(player, taskId, cancelFlag)) {
                runCatching {
                    player.stop()
                    player.release()
                }
                return
            }
            mp = player
            if (isAudioFocusDucked) {
                runCatching { player.setVolume(0.25f, 0.25f) }
            }

            val duration = player.duration.toLong().coerceAtLeast(track.durationMs)
            _state.update {
                it.copy(
                    isBuffering = false,
                    durationMs = duration,
                    outputPcmSampleRateHz = track.samplingFrequencyHz.coerceAtLeast(44_100),
                    decimationRatio = 1,
                    lpfCutoffHz = 0,
                    sacdGainBoost6Db = false,
                )
            }
            DsfPlaybackService.sync(context, _state.value)

            if (autoPlay && !isPausedFlag.get()) {
                player.start()
            }

            var tick = 0L
            while (!isTaskCancelled(taskId, cancelFlag) && !completed.get()) {
                val seekTarget = pendingSeekMs.getAndSet(-1L)
                if (seekTarget >= 0L) {
                    runCatching { player.seekTo(seekTarget.toInt()) }
                }

                if (isPausedFlag.get()) {
                    if (player.isPlaying) runCatching { player.pause() }
                    Thread.sleep(50)
                    continue
                } else if (!player.isPlaying) {
                    runCatching { player.start() }
                }

                val posMs = runCatching { player.currentPosition.toLong() }.getOrDefault(0L)
                    .coerceIn(0L, duration)
                val phase = tick * 0.25
                val bars = List(28) { i ->
                    (0.28f + 0.45f * abs(sin(phase + i * 0.37)).toFloat()).coerceIn(0.08f, 0.92f)
                }
                _state.update {
                    it.copy(
                        positionMs = posMs,
                        waveformLevels = bars,
                        peakDbLeft = -9f,
                        peakDbRight = -9f,
                    )
                }
                tick++
                Thread.sleep(60)
            }

            if (completed.get() && !isTaskCancelled(taskId, cancelFlag)) {
                scope.launch { handleTrackCompleted(taskId) }
            }
        } catch (e: Exception) {
            if (!isTaskCancelled(taskId, cancelFlag)) {
                val vipCandidates = if (allowVipSearchFallback) {
                    runCatching {
                        runBlocking { streamingRepository.searchPlayableVipAlternatives(track, activePlaybackQuality) }
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                if (vipCandidates.isNotEmpty() && !isTaskCancelled(taskId, cancelFlag)) {
                    scope.launch {
                        presentVipSwitchPrompt(
                            taskId = taskId,
                            originalTrack = track,
                            reasonText = "当前音源无法播放",
                            candidates = vipCandidates,
                            fallbackTrialStream = null,
                        )
                    }
                    return
                }
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = "当前设备不支持播放 ${track.containerFormat} 格式：${e.message ?: "解码失败"}",
                    )
                }
                DsfPlaybackService.sync(context, _state.value)
            }
        } finally {
            if (taskId == activeTrackTaskId && _state.value.vipSwitchPrompt == null) {
                releasePlaybackLocks()
            }
            synchronized(outputLock) {
                if (activeMediaPlayer === mp) {
                    activeMediaPlayer = null
                }
                runCatching {
                    mp?.stop()
                    mp?.release()
                }
            }
        }
    }

    private fun downloadRemoteStreamToCache(
        url: String,
        headers: Map<String, String>,
    ): File? {
        return runCatching {
            val cacheDir = File(context.cacheDir, "stream_cache").apply { mkdirs() }
            val cacheSeed = "${activePlaybackQuality.name}:$url"
            val digest = MessageDigest.getInstance("SHA-1").digest(cacheSeed.toByteArray())
            val key = digest.joinToString("") { "%02x".format(it) }
            val outFile = File(cacheDir, "$key.tmp")
            if (outFile.exists() && outFile.length() > 16 * 1024L) {
                return@runCatching outFile
            }
            val partFile = File(cacheDir, "$key.part")
            val reqBuilder = Request.Builder().url(url)
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            streamingRepository.sharedHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val ct = resp.header("Content-Type").orEmpty().lowercase()
                if (ct.contains("text/html") || ct.contains("application/json")) return@runCatching null
                val body = resp.body ?: return@runCatching null
                FileOutputStream(partFile).use { fos ->
                    body.byteStream().copyTo(fos, bufferSize = 16 * 1024)
                }
            }
            if (!partFile.exists() || partFile.length() <= 1024L) {
                partFile.delete()
                return@runCatching null
            }
            if (outFile.exists()) outFile.delete()
            if (!partFile.renameTo(outFile)) {
                partFile.copyTo(outFile, overwrite = true)
                partFile.delete()
            }
            // Purge oldest cached tracks if cache exceeds 80 MB
            val all = cacheDir.listFiles()?.sortedBy { it.lastModified() }.orEmpty()
            var total = all.sumOf { it.length() }
            for (old in all) {
                if (total <= 80L * 1024L * 1024L) break
                if (old != outFile) {
                    total -= old.length()
                    old.delete()
                }
            }
            outFile
        }.getOrNull()
    }

    private fun extractNormalizedPcm(
        buf: java.nio.ByteBuffer,
        byteCount: Int,
        pcmEncoding: Int,
        ensureCapacity: (Int) -> FloatArray,
    ): Int {
        val dup = buf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        return when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val floatCount = byteCount / 4
                val out = ensureCapacity(floatCount)
                val fb = dup.asFloatBuffer()
                fb.get(out, 0, floatCount)
                for (i in 0 until floatCount) {
                    if (!out[i].isFinite()) out[i] = 0f
                }
                floatCount
            }
            21 -> {
                // ENCODING_PCM_24BIT_PACKED (3 bytes per sample, little-endian signed)
                val sampleCount = byteCount / 3
                val out = ensureCapacity(sampleCount)
                val invScale = 1.0f / 8388608.0f
                for (i in 0 until sampleCount) {
                    val b0 = dup.get().toInt() and 0xFF
                    val b1 = dup.get().toInt() and 0xFF
                    val b2 = dup.get().toInt()
                    val signed = (b2 shl 16) or (b1 shl 8) or b0
                    out[i] = signed * invScale
                }
                sampleCount
            }
            22 -> {
                // ENCODING_PCM_32BIT (4 bytes per sample, little-endian signed)
                val sampleCount = byteCount / 4
                val out = ensureCapacity(sampleCount)
                val ib = dup.asIntBuffer()
                val invScale = 1.0f / 2147483648.0f
                for (i in 0 until sampleCount) {
                    out[i] = ib.get() * invScale
                }
                sampleCount
            }
            AudioFormat.ENCODING_PCM_8BIT -> {
                val out = ensureCapacity(byteCount)
                for (i in 0 until byteCount) {
                    val unsigned = dup.get().toInt() and 0xFF
                    out[i] = (unsigned - 128) / 128.0f
                }
                byteCount
            }
            else -> {
                // ENCODING_PCM_16BIT (default)
                val sampleCount = byteCount / 2
                val out = ensureCapacity(sampleCount)
                val sb = dup.asShortBuffer()
                val invScale = 1.0f / 32768.0f
                for (i in 0 until sampleCount) {
                    out[i] = sb.get() * invScale
                }
                sampleCount
            }
        }
    }

    private fun handleTrackCompleted(taskId: Long) {
        if (taskId != activeTrackTaskId) return
        val current = _state.value
        val queue = current.queue
        if (queue.isEmpty()) return

        when (current.repeatMode) {
            RepeatMode.ONE -> {
                current.currentTrack?.let { startPlaybackOfTrack(it, 0L, autoPlay = true) }
            }
            RepeatMode.ALL -> {
                skipNext()
            }
            RepeatMode.OFF -> {
                if (current.shuffleEnabled || current.currentIndex + 1 < queue.size) {
                    skipNext()
                } else {
                    pausedByTransientFocusLoss = false
                    isAudioFocusDucked = false
                    releasePlaybackLocks()
                    abandonAudioFocus()
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            positionMs = it.durationMs,
                            waveformLevels = List(28) { 0.04f },
                            peakDbLeft = -60f,
                            peakDbRight = -60f,
                        )
                    }
                    DsfPlaybackService.sync(context, _state.value)
                }
            }
        }
    }

    private fun createPcmAudioTrack(
        sampleRateHz: Int,
        outputChannels: Int,
        settings: DspSettings,
    ): Triple<AudioTrack, OutputBitFormat, Int> {
        val candidateFormats = if (settings.outputBitFormat == OutputBitFormat.FLOAT_32) {
            listOf(OutputBitFormat.FLOAT_32, OutputBitFormat.PCM_16_TPDF)
        } else {
            listOf(OutputBitFormat.PCM_16_TPDF, OutputBitFormat.FLOAT_32)
        }
        val channelMask = if (outputChannels == 1) {
            AudioFormat.CHANNEL_OUT_MONO
        } else {
            AudioFormat.CHANNEL_OUT_STEREO
        }
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val usbDevice = if (settings.usbExclusiveMode) findPreferredUsbDevice() else null
        val usbSupportedRates = usbDevice?.sampleRates?.toSet().orEmpty()
        val baseRates = listOf(sampleRateHz, 48_000, 44_100).distinct()
        val candidateRates = if (
            settings.usbExclusiveMode &&
            usbSupportedRates.isNotEmpty() &&
            sampleRateHz !in usbSupportedRates
        ) {
            (baseRates.filter { it in usbSupportedRates } + baseRates).distinct()
        } else {
            baseRates
        }
        var lastError: Throwable? = null

        for (bitFmt in candidateFormats) {
            val encoding = if (bitFmt == OutputBitFormat.FLOAT_32) {
                AudioFormat.ENCODING_PCM_FLOAT
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
            val bytesPerSample = if (bitFmt == OutputBitFormat.FLOAT_32) 4 else 2
            for (rate in candidateRates) {
                try {
                    val minBuf = AudioTrack.getMinBufferSize(rate, channelMask, encoding)
                    if (minBuf <= 0) continue
                    val frameBytes = (outputChannels * bytesPerSample).coerceAtLeast(1)
                    val mult = if (settings.antiStutterBufferEnabled) {
                        settings.bufferMode.multiplier + 2
                    } else {
                        settings.bufferMode.multiplier
                    }
                    val minTargetMs = when {
                        settings.antiStutterBufferEnabled && settings.bufferMode == AudioBufferMode.HIGH_STABILITY -> 650L
                        settings.antiStutterBufferEnabled -> 420L
                        settings.bufferMode == AudioBufferMode.HIGH_STABILITY -> 480L
                        else -> 280L
                    }
                    val targetMinBytes = ((rate.toLong() * minTargetMs) / 1000L).toInt() * frameBytes
                    val rawSize = maxOf(minBuf * mult, targetMinBytes)
                    val bufferSize = ((rawSize + frameBytes - 1) / frameBytes) * frameBytes
                    val format = AudioFormat.Builder()
                        .setEncoding(encoding)
                        .setSampleRate(rate)
                        .setChannelMask(channelMask)
                        .build()
                    val track = AudioTrack.Builder()
                        .setAudioAttributes(attrs)
                        .setAudioFormat(format)
                        .setBufferSizeInBytes(bufferSize)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()
                    if (track.state == AudioTrack.STATE_INITIALIZED) {
                        if (usbDevice != null) {
                            runCatching { track.preferredDevice = usbDevice }
                        }
                        val actualRate = track.sampleRate.takeIf { it > 0 } ?: rate
                        return Triple(track, bitFmt, actualRate)
                    } else {
                        track.release()
                    }
                } catch (t: Throwable) {
                    lastError = t
                }
            }
        }
        throw IllegalStateException("未找到设备兼容的 PCM 输出轨", lastError)
    }

    private fun createConverterAndAudioTrack(
        dsdSampleRateHz: Int,
        sourceChannelCount: Int,
        outputChannels: Int,
        isLsbFirst: Boolean,
        settings: DspSettings,
    ): Triple<DsdToPcmConverter, AudioTrack, OutputBitFormat> {
        val candidateSettings = listOf(
            settings.targetSampleRate,
            TargetSampleRateSetting.PCM_88_2,
            TargetSampleRateSetting.PCM_44_1,
        ).distinct()

        val candidateFormats = if (settings.outputBitFormat == OutputBitFormat.FLOAT_32) {
            listOf(OutputBitFormat.FLOAT_32, OutputBitFormat.PCM_16_TPDF)
        } else {
            listOf(OutputBitFormat.PCM_16_TPDF, OutputBitFormat.FLOAT_32)
        }

        val channelMask = if (outputChannels == 1) {
            AudioFormat.CHANNEL_OUT_MONO
        } else {
            AudioFormat.CHANNEL_OUT_STEREO
        }

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val usbDevice = if (settings.usbExclusiveMode) findPreferredUsbDevice() else null
        var lastError: Throwable? = null
        for (bitFmt in candidateFormats) {
            val encoding = if (bitFmt == OutputBitFormat.FLOAT_32) {
                AudioFormat.ENCODING_PCM_FLOAT
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
            val bytesPerSample = if (bitFmt == OutputBitFormat.FLOAT_32) 4 else 2

            for (rateSetting in candidateSettings) {
                val converter = DsdToPcmConverter(
                    dsdSampleRateHz = dsdSampleRateHz,
                    channelCount = sourceChannelCount,
                    isLsbFirst = isLsbFirst,
                    targetRateSetting = rateSetting,
                    lpfCutoffHz = settings.lpfCutoff.hz,
                    firWindowType = settings.firWindowType,
                    sacdGainBoost6Db = settings.sacdGainBoost6Db,
                    softLimiterEnabled = settings.softLimiterEnabled,
                    firOrder = settings.dsdFirOrder,
                    dcBlockerEnabled = settings.dsdDcBlockerEnabled,
                    deEmphasisEnabled = settings.dsdDeEmphasisEnabled,
                    phaseInvert = settings.dsdPhaseInvert,
                )

                try {
                    val minBuf = AudioTrack.getMinBufferSize(
                        converter.outputSampleRateHz,
                        channelMask,
                        encoding,
                    )
                    if (minBuf <= 0) continue

                    val frameBytes = (outputChannels * bytesPerSample).coerceAtLeast(1)
                    val mult = if (settings.antiStutterBufferEnabled) {
                        settings.bufferMode.multiplier + 2
                    } else {
                        settings.bufferMode.multiplier
                    }
                    val minTargetMs = when {
                        settings.antiStutterBufferEnabled && settings.bufferMode == AudioBufferMode.HIGH_STABILITY -> 650L
                        settings.antiStutterBufferEnabled -> 420L
                        settings.bufferMode == AudioBufferMode.HIGH_STABILITY -> 480L
                        else -> 280L
                    }
                    val targetMinBytes = ((converter.outputSampleRateHz.toLong() * minTargetMs) / 1000L).toInt() * frameBytes
                    val rawSize = maxOf(minBuf * mult, targetMinBytes)
                    val bufferSize = ((rawSize + frameBytes - 1) / frameBytes) * frameBytes
                    val format = AudioFormat.Builder()
                        .setEncoding(encoding)
                        .setSampleRate(converter.outputSampleRateHz)
                        .setChannelMask(channelMask)
                        .build()

                    val track = AudioTrack.Builder()
                        .setAudioAttributes(attrs)
                        .setAudioFormat(format)
                        .setBufferSizeInBytes(bufferSize)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()

                    if (track.state == AudioTrack.STATE_INITIALIZED) {
                        if (usbDevice != null) {
                            runCatching { track.preferredDevice = usbDevice }
                        }
                        return Triple(converter, track, bitFmt)
                    } else {
                        track.release()
                    }
                } catch (t: Throwable) {
                    lastError = t
                }
            }
        }
        throw IllegalStateException("未找到设备兼容的 PCM 输出采样率", lastError)
    }

    private fun writeBlockingFullyFloat(
        track: AudioTrack,
        buffer: FloatArray,
        totalCount: Int,
        taskId: Long,
        cancelFlag: AtomicBoolean,
    ): Boolean {
        var offset = 0
        while (offset < totalCount && !isTaskCancelled(taskId, cancelFlag)) {
            if (isPausedFlag.get()) return false
            val written = track.write(buffer, offset, totalCount - offset, AudioTrack.WRITE_BLOCKING)
            if (written > 0) {
                offset += written
            } else if (written == 0) {
                Thread.sleep(2)
            } else {
                return false
            }
        }
        return offset == totalCount
    }

    private fun writeBlockingFullyShort(
        track: AudioTrack,
        buffer: ShortArray,
        totalCount: Int,
        taskId: Long,
        cancelFlag: AtomicBoolean,
    ): Boolean {
        var offset = 0
        while (offset < totalCount && !isTaskCancelled(taskId, cancelFlag)) {
            if (isPausedFlag.get()) return false
            val written = track.write(buffer, offset, totalCount - offset, AudioTrack.WRITE_BLOCKING)
            if (written > 0) {
                offset += written
            } else if (written == 0) {
                Thread.sleep(2)
            } else {
                return false
            }
        }
        return offset == totalCount
    }

    private fun downmixToStereo(
        src: FloatArray,
        srcChannels: Int,
        srcFloatCount: Int,
        dst: FloatArray,
    ): Int {
        val frames = srcFloatCount / srcChannels
        var outIdx = 0
        for (f in 0 until frames) {
            val base = f * srcChannels
            val fl = src[base]
            val fr = src[base + 1]
            val fc = if (srcChannels >= 3) src[base + 2] * 0.707f else 0f
            val sl = if (srcChannels >= 5) src[base + srcChannels - 2] * 0.707f else 0f
            val sr = if (srcChannels >= 5) src[base + srcChannels - 1] * 0.707f else 0f
            dst[outIdx++] = (fl + fc + sl) * 0.45f
            dst[outIdx++] = (fr + fc + sr) * 0.45f
        }
        return outIdx
    }

    private fun computeTelemetry(
        pcm: FloatArray,
        count: Int,
        channels: Int,
    ): Triple<List<Float>, Float, Float> {
        if (count <= 0) return Triple(List(28) { 0.04f }, -60f, -60f)

        var peakL = 0f
        var peakR = 0f
        var idx = 0
        while (idx < count) {
            val l = abs(pcm[idx])
            if (l > peakL) peakL = l
            if (channels > 1 && idx + 1 < count) {
                val r = abs(pcm[idx + 1])
                if (r > peakR) peakR = r
            } else {
                peakR = peakL
            }
            idx += channels
        }

        val dbL = if (peakL > 1e-4f) (20f * log10(peakL)).coerceIn(-60f, 0f) else -60f
        val dbR = if (peakR > 1e-4f) (20f * log10(peakR)).coerceIn(-60f, 0f) else -60f

        val barCount = 28
        val chunkSize = (count / barCount).coerceAtLeast(1)
        val bars = List(barCount) { b ->
            val start = b * chunkSize
            val end = ((b + 1) * chunkSize).coerceAtMost(count)
            var sumSq = 0f
            var n = 0
            for (i in start until end) {
                val s = pcm[i]
                sumSq += s * s
                n++
            }
            val rms = if (n > 0) sqrt(sumSq / n) else 0f
            (rms * 2.8f).coerceIn(0.05f, 1.0f)
        }
        return Triple(bars, dbL, dbR)
    }

    private fun registerActiveAudioTrack(
        track: AudioTrack,
        taskId: Long,
        cancelFlag: AtomicBoolean,
    ): Boolean = synchronized(outputLock) {
        if (isTaskCancelled(taskId, cancelFlag)) return false
        releaseOutputsLocked()
        activeAudioTrack = track
        activeTrackStarted = false
        true
    }

    private fun registerActiveMediaPlayer(
        player: MediaPlayer,
        taskId: Long,
        cancelFlag: AtomicBoolean,
    ): Boolean = synchronized(outputLock) {
        if (isTaskCancelled(taskId, cancelFlag)) return false
        releaseOutputsLocked()
        activeMediaPlayer = player
        activeTrackStarted = false
        true
    }

    private fun releaseOutputsLocked() {
        val track = activeAudioTrack
        activeAudioTrack = null
        activeTrackStarted = false
        if (track != null) {
            runCatching {
                track.pause()
                track.flush()
                track.release()
            }
        }
        val mp = activeMediaPlayer
        activeMediaPlayer = null
        if (mp != null) {
            runCatching {
                mp.stop()
                mp.release()
            }
        }
        if (isAppleWebPlaybackActive) {
            isAppleWebPlaybackActive = false
            appleWebPlayer.stop()
        }
    }

    private fun releaseActiveOutputs() {
        synchronized(outputLock) {
            releaseOutputsLocked()
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                // 永久失去焦点（如其他音乐App开始播放），暂停播放并释放焦点
                scope.launch {
                    pausedByTransientFocusLoss = false
                    isAudioFocusDucked = false
                    if (_state.value.isPlaying) {
                        pause(clearTransientFlag = false)
                    }
                    abandonAudioFocus()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                // 暂时失去焦点（如来电、导航语音），暂停播放，稍后可恢复
                scope.launch {
                    if (_state.value.isPlaying) {
                        pausedByTransientFocusLoss = true
                        pause(clearTransientFlag = false)
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // 允许降低音量（Duck），而不是完全暂停
                isAudioFocusDucked = true
                runCatching { activeAudioTrack?.setVolume(0.25f) }
                runCatching { activeMediaPlayer?.setVolume(0.25f, 0.25f) }
                if (isAppleWebPlaybackActive) {
                    appleWebPlayer.setVolume(0.25f)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                // 重新获得焦点，恢复音量或继续播放
                scope.launch {
                    val resumeNeeded = pausedByTransientFocusLoss
                    pausedByTransientFocusLoss = false
                    isAudioFocusDucked = false
                    runCatching { activeAudioTrack?.setVolume(1.0f) }
                    runCatching { activeMediaPlayer?.setVolume(1.0f, 1.0f) }
                    if (isAppleWebPlaybackActive) {
                        appleWebPlayer.setVolume(1.0f)
                    }
                    if (resumeNeeded && !_state.value.isPlaying) {
                        val track = _state.value.currentTrack
                        if (track != null) {
                            if (activeAudioTrack == null && activeMediaPlayer == null && !isAppleWebPlaybackActive) {
                                startPlaybackOfTrack(track, _state.value.positionMs, autoPlay = true)
                            } else {
                                resume()
                            }
                        }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun requestAudioFocus(): Boolean {
        val focusGainType = when (activeDspSettings.audioFocusMode) {
            AudioFocusMode.NONE -> return true
            AudioFocusMode.TRANSIENT_MAY_DUCK -> AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            AudioFocusMode.GAIN -> AudioManager.AUDIOFOCUS_GAIN
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(focusGainType)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
                .also { audioFocusRequest = it }
            audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                focusGainType,
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    @Suppress("DEPRECATION")
    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { req ->
                runCatching { audioManager.abandonAudioFocusRequest(req) }
            }
            audioFocusRequest = null
        } else {
            runCatching { audioManager.abandonAudioFocus(audioFocusListener) }
        }
    }
}
