package com.example.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.util.LruCache
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.AppContainer
import com.example.MainActivity
import com.example.PureDsfApplication
import com.example.R
import com.example.data.DsfTrackEntity
import com.example.data.LrcParser
import com.example.data.LyricLine
import com.example.data.MusicPlatform
import com.example.data.OnlineTrackItem
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.Request

@OptIn(ExperimentalCoroutinesApi::class)
class DsfPlaybackService : Service() {

    private lateinit var mediaSession: MediaSession
    private lateinit var notificationManager: NotificationManager
    private lateinit var container: AppContainer

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val artworkMemoryCache = LruCache<String, Bitmap>(16)
    private val pendingArtworkUrls = mutableSetOf<String>()

    @Volatile
    private var defaultCoverBitmap: Bitmap? = null

    @Volatile
    private var isDesktopLyricsEnabled: Boolean = false

    @Volatile
    private var isDesktopLyricsLocked: Boolean = false

    @Volatile
    private var currentDesktopLyricsColor: Int = DesktopLyricsOverlayManager.DEFAULT_LYRIC_COLOR

    @Volatile
    private var favoriteLocalUris: Set<String> = emptySet()

    @Volatile
    private var favoritePlatformKeys: Set<String> = emptySet()

    @Volatile
    private var currentLyricLines: List<LyricLine> = emptyList()

    @Volatile
    private var currentLyricsInstrumental: Boolean = false

    private var lastNotifSignature: String = ""

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannel()

        container = (application as PureDsfApplication).container
        val engine = container.playerEngine

        container.overlayManager.setOnCloseRequested {
            serviceScope.launch {
                container.dspPreferences.setDesktopLyricsEnabled(false)
            }
        }
        container.overlayManager.setOnLockRequested {
            serviceScope.launch {
                container.dspPreferences.setDesktopLyricsLocked(true)
                Toast.makeText(
                    this@DsfPlaybackService,
                    "桌面歌词已锁定，可在「设置」中解除锁定",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }

        mediaSession = MediaSession(this, "PureDSF_MediaSession").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() = engine.resume()
                    override fun onPause() = engine.pause()
                    override fun onSkipToNext() = engine.skipNext()
                    override fun onSkipToPrevious() = engine.skipPrevious()
                    override fun onSeekTo(pos: Long) = engine.seekTo(pos)
                    override fun onStop() = engine.stopAndClear()
                    override fun onCustomAction(action: String, extras: Bundle?) {
                        when (action) {
                            CUSTOM_ACTION_FAVORITE -> handleToggleFavorite()
                            CUSTOM_ACTION_DESKTOP_LYRICS -> handleToggleDesktopLyrics()
                        }
                    }
                },
            )
            isActive = true
        }

        observeReactiveState()
    }

    private fun observeReactiveState() {
        serviceScope.launch {
            container.dspPreferences.desktopLyricsEnabled.collect { enabled ->
                isDesktopLyricsEnabled = enabled
                updateDesktopOverlay(container.playerEngine.state.value)
                refreshNotificationOnly()
            }
        }

        serviceScope.launch {
            container.dspPreferences.desktopLyricsLocked.collect { locked ->
                isDesktopLyricsLocked = locked
                updateDesktopOverlay(container.playerEngine.state.value)
            }
        }

        serviceScope.launch {
            container.dspPreferences.desktopLyricsColorArgb.collect { argb ->
                currentDesktopLyricsColor = argb
                updateDesktopOverlay(container.playerEngine.state.value)
            }
        }

        serviceScope.launch {
            container.libraryRepository.allTracks.collect { list ->
                favoriteLocalUris = list.filter { it.isFavorite }.map { it.uriString }.toSet()
                refreshNotificationOnly()
            }
        }

        serviceScope.launch {
            container.streamingRepository.allPlatformFavorites.collect { list ->
                favoritePlatformKeys = list.map { it.idKey }.toSet()
                refreshNotificationOnly()
            }
        }

        serviceScope.launch {
            container.playerEngine.state
                .map { it.currentTrack?.uriString }
                .distinctUntilChanged()
                .flatMapLatest { trackUri ->
                    if (trackUri.isNullOrBlank()) {
                        flowOf(null)
                    } else {
                        container.lyricsRepository.observeCachedLyrics(trackUri)
                    }
                }
                .collect { entity ->
                    currentLyricLines = LrcParser.parse(entity?.syncedLyricsLrc)
                    currentLyricsInstrumental = entity?.isInstrumental == true
                    updateDesktopOverlay(container.playerEngine.state.value)
                }
        }

        serviceScope.launch {
            container.playerEngine.state.collect { state ->
                updateDesktopOverlay(state)
                val sig = buildNotifSignature(state)
                if (sig != lastNotifSignature && state.currentTrack != null) {
                    lastNotifSignature = sig
                    if (!state.isPlaying && state.vipSwitchPrompt == null) {
                        stopForeground(STOP_FOREGROUND_DETACH)
                    }
                    updateMediaSession(state)
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(state))
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val engine = container.playerEngine
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> engine.togglePlayPause()
            ACTION_NEXT -> engine.skipNext()
            ACTION_PREV -> engine.skipPrevious()
            ACTION_TOGGLE_FAVORITE -> handleToggleFavorite()
            ACTION_TOGGLE_DESKTOP_LYRICS -> handleToggleDesktopLyrics()
            ACTION_STOP -> {
                container.overlayManager.removeOverlay()
                engine.stopAndClear()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val state = engine.state.value
        if (state.currentTrack == null) {
            container.overlayManager.removeOverlay()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        lastNotifSignature = buildNotifSignature(state)
        updateMediaSession(state)
        val notification = buildNotification(state)

        val keepForeground = state.isPlaying || state.vipSwitchPrompt != null
        if (keepForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } else {
            stopForeground(STOP_FOREGROUND_DETACH)
            notificationManager.notify(NOTIFICATION_ID, notification)
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        container.overlayManager.removeOverlay()
        serviceScope.cancel()
        mediaSession.isActive = false
        mediaSession.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handleToggleFavorite() {
        val track = container.playerEngine.state.value.currentTrack ?: return
        serviceScope.launch {
            val platform = track.platformSource?.let { runCatching { MusicPlatform.valueOf(it) }.getOrNull() }
            val trackId = track.platformTrackId
            if (platform != null && !trackId.isNullOrBlank()) {
                val item = OnlineTrackItem(
                    id = trackId,
                    platform = platform,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    coverUrl = track.artworkPath,
                    durationMs = track.durationMs,
                    streamUrl = track.uriString,
                    platformUri = "platform://${platform.name.lowercase()}/$trackId",
                    tagLabel = track.dsdRateLabel,
                    extraId = track.platformExtraId.orEmpty(),
                )
                val nextLike: Boolean
                if (!track.uriString.startsWith("file://")) {
                    val key = "${platform.name}:$trackId"
                    val wasFav = key in favoritePlatformKeys
                    nextLike = !wasFav
                    if (wasFav) {
                        container.streamingRepository.removePlatformFavorite(key)
                    } else {
                        container.streamingRepository.bookmarkTrackToPlatformFavorites(item)
                    }
                } else {
                    val wasFav = track.uriString in favoriteLocalUris || track.isFavorite
                    nextLike = !wasFav
                    container.libraryRepository.setFavorite(track.uriString, nextLike)
                }
                container.streamingRepository.syncTrackLikeToPlatform(item, like = nextLike)
            } else {
                val nowFav = track.uriString in favoriteLocalUris || track.isFavorite
                container.libraryRepository.setFavorite(track.uriString, !nowFav)
            }
        }
    }

    private fun handleToggleDesktopLyrics() {
        val nextEnabled = !isDesktopLyricsEnabled
        if (nextEnabled && !container.overlayManager.canDrawOverlays()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Toast.makeText(this, "请授予悬浮窗权限以开启桌面歌词", Toast.LENGTH_SHORT).show()
                runCatching {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName"),
                        ).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                }
            }
        }
        serviceScope.launch {
            container.dspPreferences.setDesktopLyricsEnabled(nextEnabled)
        }
    }

    private fun updateDesktopOverlay(state: PlayerUiState) {
        container.overlayManager.update(
            enabled = isDesktopLyricsEnabled,
            locked = isDesktopLyricsLocked,
            track = state.currentTrack,
            lines = currentLyricLines,
            isInstrumental = currentLyricsInstrumental,
            positionMs = state.positionMs,
            lyricColorInt = currentDesktopLyricsColor,
        )
    }

    private fun isCurrentTrackFavorite(track: DsfTrackEntity?): Boolean {
        if (track == null) return false
        val platform = track.platformSource
        val trackId = track.platformTrackId
        return if (!platform.isNullOrBlank() && !trackId.isNullOrBlank() && !track.uriString.startsWith("file://")) {
            "${platform}:${trackId}" in favoritePlatformKeys
        } else {
            track.uriString in favoriteLocalUris || track.isFavorite
        }
    }

    private fun buildNotifSignature(state: PlayerUiState): String {
        val t = state.currentTrack
        val fav = isCurrentTrackFavorite(t)
        val promptId = state.vipSwitchPrompt?.promptId ?: 0L
        return "${t?.uriString}|${t?.artworkPath}|${state.isPlaying}|$fav|$isDesktopLyricsEnabled|$promptId"
    }

    private fun refreshNotificationOnly() {
        val state = container.playerEngine.state.value
        if (state.currentTrack == null) return
        val sig = buildNotifSignature(state)
        if (sig != lastNotifSignature) {
            lastNotifSignature = sig
            updateMediaSession(state)
            notificationManager.notify(NOTIFICATION_ID, buildNotification(state))
        }
    }

    private fun updateMediaSession(state: PlayerUiState) {
        val track = state.currentTrack ?: return
        val artBitmap = loadArtworkBitmapOrFetchAsync(track.artworkPath)
        val isFav = isCurrentTrackFavorite(track)

        val metaBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "${track.artist} - ${track.album}")
            .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, track.durationMs)
        if (artBitmap != null) {
            metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artBitmap)
        }
        mediaSession.setMetadata(metaBuilder.build())

        val playbackState = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackState.ACTION_SEEK_TO or
                    PlaybackState.ACTION_STOP,
            )
            .addCustomAction(
                PlaybackState.CustomAction.Builder(
                    CUSTOM_ACTION_FAVORITE,
                    if (isFav) "取消红心" else "红心收藏",
                    if (isFav) R.drawable.ic_notif_favorite_filled else R.drawable.ic_notif_favorite_border,
                ).build(),
            )
            .addCustomAction(
                PlaybackState.CustomAction.Builder(
                    CUSTOM_ACTION_DESKTOP_LYRICS,
                    if (isDesktopLyricsEnabled) "关闭桌面歌词" else "开启桌面歌词",
                    if (isDesktopLyricsEnabled) R.drawable.ic_notif_lyrics_on else R.drawable.ic_notif_lyrics_off,
                ).build(),
            )
            .setState(
                if (state.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                state.positionMs,
                1.0f,
            )
            .build()
        mediaSession.setPlaybackState(playbackState)
    }

    @Suppress("DEPRECATION")
    private fun buildNotification(state: PlayerUiState): Notification {
        val track = state.currentTrack
        val isFav = isCurrentTrackFavorite(track)
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val favPending = serviceActionPendingIntent(10, ACTION_TOGGLE_FAVORITE)
        val prevPending = serviceActionPendingIntent(1, ACTION_PREV)
        val playPausePending = serviceActionPendingIntent(2, ACTION_PLAY_PAUSE)
        val nextPending = serviceActionPendingIntent(3, ACTION_NEXT)
        val lyricsPending = serviceActionPendingIntent(11, ACTION_TOGGLE_DESKTOP_LYRICS)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }

        val prompt = state.vipSwitchPrompt
        val bestCandidate = prompt?.candidates?.getOrNull(prompt.selectedIndex)
            ?: prompt?.candidates?.firstOrNull()
        val subtitle = when {
            prompt != null && bestCandidate != null ->
                "检测到会员音源 · ${prompt.secondsRemaining}秒后自动切换至${bestCandidate.track.platform.displayName}"
            track != null ->
                if (track.album.isNotBlank()) "${track.artist} - ${track.album}" else track.artist
            else -> ""
        }

        val artBitmap = loadArtworkBitmapOrFetchAsync(track?.artworkPath)

        builder
            .setContentTitle(track?.title ?: getString(R.string.app_name))
            .setContentText(subtitle)
            .setSmallIcon(R.drawable.ic_notif_music)
            .setContentIntent(openAppIntent)
            .setOngoing(state.isPlaying || state.vipSwitchPrompt != null)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(
                Notification.Action.Builder(
                    if (isFav) R.drawable.ic_notif_favorite_filled else R.drawable.ic_notif_favorite_border,
                    if (isFav) "取消红心" else "红心收藏",
                    favPending,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    R.drawable.ic_notif_prev,
                    getString(R.string.action_previous),
                    prevPending,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    if (state.isPlaying) R.drawable.ic_notif_pause else R.drawable.ic_notif_play,
                    if (state.isPlaying) getString(R.string.action_pause) else getString(R.string.action_play),
                    playPausePending,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    R.drawable.ic_notif_next,
                    getString(R.string.action_next),
                    nextPending,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    if (isDesktopLyricsEnabled) R.drawable.ic_notif_lyrics_on else R.drawable.ic_notif_lyrics_off,
                    if (isDesktopLyricsEnabled) "关闭桌面歌词" else "桌面歌词",
                    lyricsPending,
                ).build(),
            )
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(1, 2, 3),
            )

        if (artBitmap != null) {
            builder.setLargeIcon(artBitmap)
        }

        return builder.build()
    }

    private fun getDefaultCover(): Bitmap? {
        defaultCoverBitmap?.let { return it }
        return runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeResource(resources, R.drawable.img_sacd_default_cover, opts)
        }.getOrNull()?.also { defaultCoverBitmap = it }
    }

    private fun loadArtworkBitmapOrFetchAsync(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return getDefaultCover()
        artworkMemoryCache.get(path)?.let { return it }

        if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
            val artDir = File(cacheDir, "notif_art_cache").apply { mkdirs() }
            val key = sha1Hex(path)
            val diskFile = File(artDir, "$key.img")
            if (diskFile.exists() && diskFile.length() > 100L) {
                val bmp = decodeSampledBitmapFromFile(diskFile.absolutePath)
                if (bmp != null) {
                    artworkMemoryCache.put(path, bmp)
                    return bmp
                }
            }
            val shouldFetch = synchronized(pendingArtworkUrls) {
                pendingArtworkUrls.add(path)
            }
            if (shouldFetch) {
                serviceScope.launch(Dispatchers.IO) {
                    try {
                        val req = Request.Builder().url(path).build()
                        container.streamingRepository.sharedHttpClient.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) {
                                val bytes = resp.body?.bytes()
                                if (bytes != null && bytes.size > 100) {
                                    FileOutputStream(diskFile).use { it.write(bytes) }
                                    val bmp = decodeSampledBitmapFromBytes(bytes)
                                    if (bmp != null) {
                                        artworkMemoryCache.put(path, bmp)
                                    }
                                }
                            }
                        }
                    } catch (_: Throwable) {
                    } finally {
                        synchronized(pendingArtworkUrls) { pendingArtworkUrls.remove(path) }
                        serviceScope.launch(Dispatchers.Main.immediate) {
                            val currentState = container.playerEngine.state.value
                            if (currentState.currentTrack?.artworkPath == path) {
                                updateMediaSession(currentState)
                                notificationManager.notify(NOTIFICATION_ID, buildNotification(currentState))
                            }
                        }
                    }
                }
            }
            return getDefaultCover()
        }

        if (path.startsWith("content://", ignoreCase = true)) {
            val bmp = runCatching {
                contentResolver.openInputStream(Uri.parse(path))?.use { input ->
                    val bytes = input.readBytes()
                    decodeSampledBitmapFromBytes(bytes)
                }
            }.getOrNull()
            if (bmp != null) {
                artworkMemoryCache.put(path, bmp)
                return bmp
            }
            return getDefaultCover()
        }

        val localPath = if (path.startsWith("file://")) Uri.parse(path).path else path
        val bmp = localPath?.let { decodeSampledBitmapFromFile(it) }
        if (bmp != null) {
            artworkMemoryCache.put(path, bmp)
            return bmp
        }
        return getDefaultCover()
    }

    private fun decodeSampledBitmapFromFile(filePath: String): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(filePath, bounds)
            val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 320, 320)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(filePath, opts)
        }.getOrNull()
    }

    private fun decodeSampledBitmapFromBytes(bytes: ByteArray): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 320, 320)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (height > reqH || width > reqW) {
            val halfH = height / 2
            val halfW = width / 2
            while (halfH / inSampleSize >= reqH && halfW / inSampleSize >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun serviceActionPendingIntent(requestCode: Int, action: String): PendingIntent {
        val intent = Intent(this, DsfPlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "我的音乐 音频播放",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "高解析全格式音频后台播放控制"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    companion object {
        private const val CHANNEL_ID = "musicplayer_anan_playback_channel"
        private const val NOTIFICATION_ID = 1042
        const val ACTION_PLAY_PAUSE = "com.musicplayer.anan.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.musicplayer.anan.ACTION_NEXT"
        const val ACTION_PREV = "com.musicplayer.anan.ACTION_PREV"
        const val ACTION_TOGGLE_FAVORITE = "com.musicplayer.anan.ACTION_TOGGLE_FAVORITE"
        const val ACTION_TOGGLE_DESKTOP_LYRICS = "com.musicplayer.anan.ACTION_TOGGLE_DESKTOP_LYRICS"
        const val ACTION_STOP = "com.musicplayer.anan.ACTION_STOP"
        private const val ACTION_SYNC = "com.musicplayer.anan.ACTION_SYNC"

        private const val CUSTOM_ACTION_FAVORITE = "com.musicplayer.anan.CUSTOM_FAVORITE"
        private const val CUSTOM_ACTION_DESKTOP_LYRICS = "com.musicplayer.anan.CUSTOM_DESKTOP_LYRICS"

        fun sync(context: Context, state: PlayerUiState) {
            if (state.currentTrack == null) return
            val intent = Intent(context, DsfPlaybackService::class.java).setAction(ACTION_SYNC)
            runCatching {
                if (state.isPlaying || state.vipSwitchPrompt != null) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, DsfPlaybackService::class.java))
            }
        }
    }
}
