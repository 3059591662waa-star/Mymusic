package com.example

import android.app.Application
import android.content.Context
import com.example.data.DsfLibraryRepository
import com.example.data.DspPreferencesRepository
import com.example.data.LyricsRepository
import com.example.data.PureDsfDatabase
import com.example.data.StreamingAccountStore
import com.example.data.StreamingPlatformRepository
import com.example.data.UserPlaylistStore
import com.example.player.DesktopLyricsOverlayManager
import com.example.player.DsfPlayerEngine
import com.example.update.AppUpdateManager

class AppContainer(context: Context) {
    private val database = PureDsfDatabase.getInstance(context)
    val lyricsDao = database.lyricsDao()
    val dspPreferences = DspPreferencesRepository(context)
    val libraryRepository = DsfLibraryRepository(context, database.trackDao())
    val lyricsRepository = LyricsRepository(lyricsDao)
    val streamingAccountStore = StreamingAccountStore(context)
    val userPlaylistStore = UserPlaylistStore(context)
    val streamingRepository = StreamingPlatformRepository(
        accountStore = streamingAccountStore,
        platformFavoriteDao = database.platformFavoriteDao(),
        userPlaylistStore = userPlaylistStore,
    )
    val overlayManager = DesktopLyricsOverlayManager(context)
    val appUpdateManager = AppUpdateManager(context)
    val appleCredentialStore = com.example.player.AppleCredentialStore(context)
    val playbackQueueStore = com.example.data.PlaybackQueueStore(context)
    val playerEngine = DsfPlayerEngine(
        context = context,
        libraryRepository = libraryRepository,
        dspPreferencesRepository = dspPreferences,
        streamingRepository = streamingRepository,
        queueStore = playbackQueueStore,
        appleCredentialStore = appleCredentialStore,
    )
}

class PureDsfApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
