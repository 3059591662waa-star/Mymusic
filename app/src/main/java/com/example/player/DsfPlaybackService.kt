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
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.PureDsfApplication
import com.example.R

class DsfPlaybackService : Service() {

    private lateinit var mediaSession: MediaSession
    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannel()

        val engine = (application as PureDsfApplication).container.playerEngine
        mediaSession = MediaSession(this, "PureDSF_MediaSession").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() = engine.resume()
                    override fun onPause() = engine.pause()
                    override fun onSkipToNext() = engine.skipNext()
                    override fun onSkipToPrevious() = engine.skipPrevious()
                    override fun onSeekTo(pos: Long) = engine.seekTo(pos)
                    override fun onStop() = engine.stopAndClear()
                },
            )
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val engine = (application as PureDsfApplication).container.playerEngine
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> engine.togglePlayPause()
            ACTION_NEXT -> engine.skipNext()
            ACTION_PREV -> engine.skipPrevious()
            ACTION_STOP -> {
                engine.stopAndClear()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val state = engine.state.value
        if (state.currentTrack == null) {
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        updateMediaSession(state)
        val notification = buildNotification(state)

        if (state.isPlaying) {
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
        mediaSession.isActive = false
        mediaSession.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateMediaSession(state: PlayerUiState) {
        val track = state.currentTrack ?: return
        val artBitmap = loadArtworkBitmap(track.artworkPath)

        val metaBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "${track.artist} • ${track.dsdRateLabel}")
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
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val prevPending = serviceActionPendingIntent(1, ACTION_PREV)
        val playPausePending = serviceActionPendingIntent(2, ACTION_PLAY_PAUSE)
        val nextPending = serviceActionPendingIntent(3, ACTION_NEXT)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }

        val subtitle = buildString {
            append(track?.artist ?: "")
            if (track != null) {
                append(" • ")
                append(track.dsdRateLabel)
                if (state.outputPcmSampleRateHz > 0) {
                    append(" → ")
                    append(String.format(java.util.Locale.US, "%.1f kHz", state.outputPcmSampleRateHz / 1000.0))
                }
            }
        }

        val artBitmap = loadArtworkBitmap(track?.artworkPath)

        builder
            .setContentTitle(track?.title ?: getString(R.string.app_name))
            .setContentText(subtitle)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openAppIntent)
            .setOngoing(state.isPlaying)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_previous,
                    getString(R.string.action_previous),
                    prevPending,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    if (state.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (state.isPlaying) getString(R.string.action_pause) else getString(R.string.action_play),
                    playPausePending,
                ).build(),
            )
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_next,
                    getString(R.string.action_next),
                    nextPending,
                ).build(),
            )
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )

        if (artBitmap != null) {
            builder.setLargeIcon(artBitmap)
        }

        return builder.build()
    }

    private fun loadArtworkBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)) {
            return null
        }
        return runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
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
        const val ACTION_STOP = "com.musicplayer.anan.ACTION_STOP"
        private const val ACTION_SYNC = "com.musicplayer.anan.ACTION_SYNC"

        fun sync(context: Context, state: PlayerUiState) {
            if (state.currentTrack == null) return
            val intent = Intent(context, DsfPlaybackService::class.java).setAction(ACTION_SYNC)
            runCatching {
                if (state.isPlaying) {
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
