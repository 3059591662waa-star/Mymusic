package com.example.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.CacheBreakdown
import com.example.data.CacheCategory
import com.example.data.ChartGridItem
import com.example.data.DsfLibraryRepository
import com.example.data.DsfLyricsDao
import com.example.data.DsfTrackEntity
import com.example.data.DspPreferencesRepository
import com.example.data.FavoritePlaylistCard
import com.example.data.HomeFeedUiState
import com.example.data.HomePlaylistCard
import com.example.data.LightBackgroundPreset
import com.example.data.LyricsRepository
import com.example.data.LyricsUiState
import com.example.data.MusicPlatform
import com.example.data.OnlineLyricsCandidate
import com.example.data.OnlineTrackItem
import com.example.data.PlatformAccountSession
import com.example.data.PlatformFavoriteEntity
import com.example.data.PlatformLikeSyncStatus
import com.example.data.PlatformQuickPlaylist
import com.example.data.SearchDiscoverState
import com.example.data.StreamingPlatformRepository
import com.example.data.UserCustomPlaylist
import com.example.data.UserPlaylistStore
import com.example.dsf.AudioBufferMode
import com.example.dsf.AudioFocusMode
import com.example.dsf.AudioFormatSupport
import com.example.dsf.DsdFirOrder
import com.example.dsf.DspSettings
import com.example.dsf.EocoEqPreset
import com.example.dsf.EocoEqSettings
import com.example.dsf.FirWindowType
import com.example.dsf.LpfCutoffSetting
import com.example.dsf.OutputBitFormat
import com.example.dsf.PlaybackQualityPreference
import com.example.dsf.StereoOutputMode
import com.example.dsf.TargetSampleRateSetting
import com.example.player.DsfPlayerEngine
import com.example.player.PlayerUiState
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LibraryFilter(val label: String) {
    ALL("全部"),
    LOSSLESS("无损 FLAC/WAV"),
    DSD("DSD 无损"),
    LOSSY("流行 MP3/AAC"),
    FAVORITES("我的收藏"),
}

enum class LibraryViewMode {
    TRACKS,
    ALBUMS,
}

data class AlbumGroup(
    val albumName: String,
    val artistName: String,
    val artworkPath: String?,
    val tracks: List<DsfTrackEntity>,
    val dsdBadge: String,
)

data class LibraryUiState(
    val allTracks: List<DsfTrackEntity> = emptyList(),
    val filteredTracks: List<DsfTrackEntity> = emptyList(),
    val albumGroups: List<AlbumGroup> = emptyList(),
    val activeFilter: LibraryFilter = LibraryFilter.ALL,
    val viewMode: LibraryViewMode = LibraryViewMode.TRACKS,
    val isImporting: Boolean = false,
    val statusMessage: String? = null,
    val useDarkTheme: Boolean = true,
)

data class OnlineSearchUiState(
    val query: String = "",
    val selectedPlatform: MusicPlatform = MusicPlatform.NETEASE,
    val isSearching: Boolean = false,
    val onlineResults: List<OnlineTrackItem> = emptyList(),
    val recentQueries: List<String> = emptyList(),
    val hasSearched: Boolean = false,
    val currentPage: Int = 1,
    val isLoadingMore: Boolean = false,
    val hasMoreResults: Boolean = true,
)

data class OnlinePlaylistViewState(
    val id: String = "",
    val title: String = "",
    val subtitle: String = "",
    val coverUrl: String? = null,
    val badge: String = "",
    val platform: MusicPlatform? = null,
    val tracks: List<OnlineTrackItem> = emptyList(),
    val isLoading: Boolean = false,
)

data class LibresodaLoginUiState(
    val serverUrl: String = "http://127.0.0.1:3000",
    val qrSession: StreamingPlatformRepository.LibresodaQrSession? = null,
    val isLoadingQr: Boolean = false,
    val isPolling: Boolean = false,
    val statusMessage: String? = null,
)

private data class LibraryControlsState(
    val activeFilter: LibraryFilter = LibraryFilter.ALL,
    val viewMode: LibraryViewMode = LibraryViewMode.TRACKS,
    val isImporting: Boolean = false,
    val statusMessage: String? = null,
)

class PureDsfViewModel(
    private val libraryRepository: DsfLibraryRepository,
    private val lyricsDao: DsfLyricsDao,
    private val dspPreferences: DspPreferencesRepository,
    private val lyricsRepository: LyricsRepository,
    private val streamingRepository: StreamingPlatformRepository,
    private val userPlaylistStore: UserPlaylistStore,
    private val playerEngine: DsfPlayerEngine,
    private val appUpdateManager: AppUpdateManager,
) : ViewModel() {

    val appUpdateState: StateFlow<AppUpdateUiState> = appUpdateManager.state

    private val controls = MutableStateFlow(LibraryControlsState())

    private val _lyricsState = MutableStateFlow<LyricsUiState>(LyricsUiState.Idle)
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private val _lyricsSearchCandidates = MutableStateFlow<List<OnlineLyricsCandidate>>(emptyList())
    val lyricsSearchCandidates: StateFlow<List<OnlineLyricsCandidate>> = _lyricsSearchCandidates.asStateFlow()

    private val _isSearchingLyricsCandidates = MutableStateFlow(false)
    val isSearchingLyricsCandidates: StateFlow<Boolean> = _isSearchingLyricsCandidates.asStateFlow()

    private val _homeFeedState = MutableStateFlow(HomeFeedUiState(isLoading = true))
    val homeFeedState: StateFlow<HomeFeedUiState> = _homeFeedState.asStateFlow()

    private val _onlineSearchState = MutableStateFlow(OnlineSearchUiState())
    val onlineSearchState: StateFlow<OnlineSearchUiState> = _onlineSearchState.asStateFlow()

    private val _searchDiscoverState = MutableStateFlow(SearchDiscoverState(isLoading = true))
    val searchDiscoverState: StateFlow<SearchDiscoverState> = _searchDiscoverState.asStateFlow()

    private val _activeOnlinePlaylist = MutableStateFlow<OnlinePlaylistViewState?>(null)
    val activeOnlinePlaylist: StateFlow<OnlinePlaylistViewState?> = _activeOnlinePlaylist.asStateFlow()

    private val _selectedQuickPlatform = MutableStateFlow<MusicPlatform?>(null)
    val selectedQuickPlatform: StateFlow<MusicPlatform?> = _selectedQuickPlatform.asStateFlow()

    private val _platformQuickPlaylists = MutableStateFlow<List<PlatformQuickPlaylist>>(emptyList())
    val platformQuickPlaylists: StateFlow<List<PlatformQuickPlaylist>> = _platformQuickPlaylists.asStateFlow()

    private val _isLoadingPlatformPlaylists = MutableStateFlow(false)
    val isLoadingPlatformPlaylists: StateFlow<Boolean> = _isLoadingPlatformPlaylists.asStateFlow()

    private val _downloadingTrackIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadingTrackIds: StateFlow<Set<String>> = _downloadingTrackIds.asStateFlow()

    private val _pendingDownloadTrack = MutableStateFlow<DsfTrackEntity?>(null)
    val pendingDownloadTrack: StateFlow<DsfTrackEntity?> = _pendingDownloadTrack.asStateFlow()

    private val _syncedPlaylistTracksCache = MutableStateFlow<Map<String, List<DsfTrackEntity>>>(emptyMap())
    private val _neteaseCloudTracks = MutableStateFlow<List<DsfTrackEntity>>(emptyList())
    private val _loadingPlaylistId = MutableStateFlow<String?>(null)
    val loadingPlaylistId: StateFlow<String?> = _loadingPlaylistId.asStateFlow()

    // Full-screen selection contexts
    private val _activeLoginPlatform = MutableStateFlow(MusicPlatform.NETEASE)
    val activeLoginPlatform: StateFlow<MusicPlatform> = _activeLoginPlatform.asStateFlow()

    private val _libresodaLoginState = MutableStateFlow(LibresodaLoginUiState())
    val libresodaLoginState: StateFlow<LibresodaLoginUiState> = _libresodaLoginState.asStateFlow()

    private val _activePlaylistId = MutableStateFlow<String?>(null)
    val activePlaylistId: StateFlow<String?> = _activePlaylistId.asStateFlow()

    private val _inspectedTrack = MutableStateFlow<DsfTrackEntity?>(null)
    val inspectedTrack: StateFlow<DsfTrackEntity?> = _inspectedTrack.asStateFlow()

    private val _cacheBreakdown = MutableStateFlow(CacheBreakdown())
    val cacheBreakdown: StateFlow<CacheBreakdown> = _cacheBreakdown.asStateFlow()

    private val _expiredPlatformsPrompt = MutableStateFlow<List<MusicPlatform>>(emptyList())
    val expiredPlatformsPrompt: StateFlow<List<MusicPlatform>> = _expiredPlatformsPrompt.asStateFlow()

    private val _forceCleanAppleRelogin = MutableStateFlow(false)
    val forceCleanAppleRelogin: StateFlow<Boolean> = _forceCleanAppleRelogin.asStateFlow()

    private val _isRefreshingMine = MutableStateFlow(false)
    val isRefreshingMine: StateFlow<Boolean> = _isRefreshingMine.asStateFlow()

    private var homeRefreshSeed = 0
    private var lyricsFetchJob: Job? = null
    private var homeFetchJob: Job? = null
    private var searchJob: Job? = null
    private var searchLoadMoreJob: Job? = null
    private var discoverFetchJob: Job? = null

    val accountSessions: StateFlow<Map<MusicPlatform, PlatformAccountSession>> =
        streamingRepository.accountSessions.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = MusicPlatform.entries.associateWith { PlatformAccountSession(it) },
        )

    val allPlatformFavorites: StateFlow<List<PlatformFavoriteEntity>> =
        streamingRepository.allPlatformFavorites.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val customPlaylists: StateFlow<List<UserCustomPlaylist>> =
        userPlaylistStore.customPlaylists.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val platformSyncedPlaylists: StateFlow<List<PlatformQuickPlaylist>> =
        userPlaylistStore.platformSyncedPlaylists.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val downloadedTrackKeys: StateFlow<Set<String>> = libraryRepository.allTracks
        .map { tracks ->
            buildSet {
                tracks.forEach { t ->
                    add(t.uriString)
                    val p = t.platformSource
                    val id = t.platformTrackId
                    if (!p.isNullOrBlank() && !id.isNullOrBlank()) {
                        add("$p:$id")
                    }
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet(),
        )

    val favoritePlaylists: StateFlow<List<FavoritePlaylistCard>> = combine(
        combine(allPlatformFavorites, libraryRepository.allTracks) { favs, locals -> favs to locals },
        combine(customPlaylists, platformSyncedPlaylists, _syncedPlaylistTracksCache) { custom, synced, cache ->
            Triple(custom, synced, cache)
        },
        combine(_neteaseCloudTracks, accountSessions) { cloudTracks, sessions ->
            val neteaseReady = sessions[MusicPlatform.NETEASE]?.let { it.isLoggedIn && !it.isSessionExpired } == true
            cloudTracks to neteaseReady
        },
    ) { (platformFavs, localTracks), (customPls, syncedPlatformPls, cachedMap), (cloudTracks, neteaseReady) ->
        val platformTrackMap = platformFavs.associate { fav ->
            fav.idKey to fav.toOnlineTrackItem().toPlayableTrackEntity().copy(isFavorite = true)
        }
        val localTrackMap = localTracks.associateBy { it.uriString }
        val localFavTracks = localTracks.filter { it.isFavorite }
        val allFavTracks = (platformTrackMap.values.toList() + localFavTracks)
            .distinctBy { it.uriString }
        val resolvedCloudTracks = cachedMap[NETEASE_CLOUD_CARD_ID] ?: cloudTracks

        buildList {
            // 1. 本地音乐 (Placed FIRST above 云盘音乐 / 我喜欢的音乐)
            add(
                FavoritePlaylistCard(
                    id = LOCAL_MUSIC_CARD_ID,
                    title = "本地音乐",
                    subtitle = "${localTracks.size} 首",
                    coverUrl = localTracks.firstNotNullOfOrNull { it.artworkPath },
                    trackCount = localTracks.size,
                    isCustom = false,
                    tracks = localTracks,
                ),
            )

            // 2. 网易云音乐网盘（云盘音乐，位于本地音乐下一排）
            add(
                FavoritePlaylistCard(
                    id = NETEASE_CLOUD_CARD_ID,
                    title = "云盘音乐",
                    subtitle = if (resolvedCloudTracks.isEmpty() && !neteaseReady) {
                        "未登录网易云"
                    } else {
                        "${resolvedCloudTracks.size} 首"
                    },
                    coverUrl = resolvedCloudTracks.firstNotNullOfOrNull { it.artworkPath },
                    trackCount = resolvedCloudTracks.size,
                    isCustom = false,
                    customPlaylistId = NETEASE_CLOUD_CARD_ID,
                    platform = MusicPlatform.NETEASE,
                    isPlatformSynced = true,
                    tracks = resolvedCloudTracks,
                ),
            )

            // 3. 我喜欢的音乐 (本地红心 + 各平台自动同步的喜欢歌曲)
            add(
                FavoritePlaylistCard(
                    id = LIKED_MUSIC_CARD_ID,
                    title = "我喜欢的音乐",
                    subtitle = "${allFavTracks.size} 首",
                    coverUrl = allFavTracks.firstNotNullOfOrNull { it.artworkPath },
                    trackCount = allFavTracks.size,
                    isCustom = false,
                    tracks = allFavTracks,
                ),
            )

            // 4. 应用内自建歌单
            customPls.forEach { custom ->
                val resolvedTracks = custom.trackKeys.mapNotNull { key ->
                    platformTrackMap[key] ?: localTrackMap[key]
                }
                add(
                    FavoritePlaylistCard(
                        id = custom.id,
                        title = custom.title,
                        subtitle = custom.description.ifBlank { "${resolvedTracks.size} 首" },
                        coverUrl = resolvedTracks.firstNotNullOfOrNull { it.artworkPath },
                        trackCount = resolvedTracks.size,
                        isCustom = true,
                        customPlaylistId = custom.id,
                        tracks = resolvedTracks,
                    ),
                )
            }

            // 5. 来自已登录音乐平台的自定义歌单
            syncedPlatformPls.forEach { pl ->
                val cardId = "synced_${pl.platform.name}_${pl.id}"
                val cachedTracks = cachedMap[cardId] ?: pl.tracks.map { it.toPlayableTrackEntity() }
                add(
                    FavoritePlaylistCard(
                        id = cardId,
                        title = pl.title,
                        subtitle = pl.platform.displayName,
                        coverUrl = pl.coverUrl ?: cachedTracks.firstNotNullOfOrNull { it.artworkPath },
                        trackCount = maxOf(pl.trackCount, cachedTracks.size),
                        isCustom = false,
                        customPlaylistId = pl.id,
                        platform = pl.platform,
                        isPlatformSynced = true,
                        tracks = cachedTracks,
                    ),
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val libraryState: StateFlow<LibraryUiState> = combine(
        libraryRepository.allTracks,
        controls,
        dspPreferences.useDarkTheme,
    ) { tracks, ctrl, useDark ->
        val filtered = tracks.filter { track ->
            when (ctrl.activeFilter) {
                LibraryFilter.ALL -> true
                LibraryFilter.LOSSLESS ->
                    !track.isDsd && track.containerFormat in AudioFormatSupport.LOSSLESS_CONTAINERS
                LibraryFilter.DSD -> track.isDsd
                LibraryFilter.LOSSY ->
                    !track.isDsd && track.containerFormat !in AudioFormatSupport.LOSSLESS_CONTAINERS
                LibraryFilter.FAVORITES -> track.isFavorite
            }
        }

        val albums = filtered.groupBy { it.album }.map { (album, albumTracks) ->
            AlbumGroup(
                albumName = album,
                artistName = albumTracks.firstOrNull()?.artist ?: "未知艺术家",
                artworkPath = albumTracks.firstNotNullOfOrNull { it.artworkPath },
                tracks = albumTracks,
                dsdBadge = albumTracks.firstOrNull()?.dsdRateLabel ?: "音频",
            )
        }.sortedBy { it.albumName.lowercase() }

        LibraryUiState(
            allTracks = tracks,
            filteredTracks = filtered,
            albumGroups = albums,
            activeFilter = ctrl.activeFilter,
            viewMode = ctrl.viewMode,
            isImporting = ctrl.isImporting,
            statusMessage = ctrl.statusMessage,
            useDarkTheme = useDark,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LibraryUiState(),
    )

    val playerState: StateFlow<PlayerUiState> = playerEngine.state

    val dspSettings: StateFlow<DspSettings> = dspPreferences.dspSettings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DspSettings(),
    )

    val playbackQuality: StateFlow<PlaybackQualityPreference> = dspPreferences.playbackQuality.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PlaybackQualityPreference.AUTO,
    )

    val eocoEqSettings: StateFlow<EocoEqSettings> = dspPreferences.eocoEqSettings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = EocoEqSettings(),
    )

    val enabledPlatforms: StateFlow<Set<MusicPlatform>> = dspPreferences.enabledPlatforms.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MusicPlatform.DEFAULT_ENABLED_PLATFORMS,
    )

    val desktopLyricsEnabled: StateFlow<Boolean> = dspPreferences.desktopLyricsEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false,
    )

    val desktopLyricsLocked: StateFlow<Boolean> = dspPreferences.desktopLyricsLocked.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false,
    )

    val desktopLyricsColorArgb: StateFlow<Int> = dspPreferences.desktopLyricsColorArgb.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DspPreferencesRepository.DEFAULT_DESKTOP_LYRIC_COLOR_ARGB,
    )

    val lightBackgroundPreset: StateFlow<LightBackgroundPreset> = dspPreferences.lightBackgroundPreset.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LightBackgroundPreset.PURE_WHITE,
    )

    val lightBackgroundCustomColorArgb: StateFlow<Int?> = dspPreferences.lightBackgroundCustomColorArgb.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null,
    )

    val lightBackgroundImagePath: StateFlow<String?> = dspPreferences.lightBackgroundImagePath.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null,
    )

    init {
        viewModelScope.launch {
            dspPreferences.ensureDefaultPlatformsMigrated()
            val initialEnabled = dspPreferences.enabledPlatforms.first()
            if (_onlineSearchState.value.selectedPlatform !in initialEnabled) {
                _onlineSearchState.update {
                    it.copy(selectedPlatform = initialEnabled.firstOrNull() ?: MusicPlatform.NETEASE)
                }
            }
            refreshHomeFeed(null, advanceSeed = false, enabledOverride = initialEnabled)
            refreshSearchDiscoverBoards(enabledOverride = initialEnabled)
        }
        refreshCacheSize()
        appUpdateManager.checkForUpdates()
        validateAllPlatformSessions(showPromptOnExpire = true, showValidFeedback = false)
        autoSyncLoggedInPlatformLikes()
        viewModelScope.launch {
            playerEngine.state
                .distinctUntilChangedBy { it.currentTrack?.uriString }
                .collect { state ->
                    val track = state.currentTrack
                    _lyricsSearchCandidates.value = emptyList()
                    if (track == null) {
                        lyricsFetchJob?.cancel()
                        _lyricsState.value = LyricsUiState.Idle
                    } else {
                        matchLyricsForTrack(track, forceRefresh = false)
                    }
                }
        }
        viewModelScope.launch {
            playerEngine.appleLoginExpiredEvent.collect { seq ->
                if (seq > 0L) {
                    _expiredPlatformsPrompt.update { current ->
                        if (MusicPlatform.APPLE_MUSIC in current) current else current + MusicPlatform.APPLE_MUSIC
                    }
                }
            }
        }
    }

    fun matchLyricsForCurrentTrack(forceRefresh: Boolean = true) {
        val track = playerState.value.currentTrack ?: return
        matchLyricsForTrack(track, forceRefresh = forceRefresh)
    }

    fun matchLyricsWithCustomQuery(title: String, artist: String) {
        val track = playerState.value.currentTrack ?: return
        lyricsFetchJob?.cancel()
        lyricsFetchJob = viewModelScope.launch {
            _lyricsState.value = LyricsUiState.Loading
            _lyricsState.value = lyricsRepository.matchLyricsForTrack(
                track = track,
                customTitle = title,
                customArtist = artist,
                forceRefresh = true,
            )
        }
    }

    fun searchLyricsCandidates(title: String, artist: String) {
        viewModelScope.launch {
            _isSearchingLyricsCandidates.value = true
            val res = lyricsRepository.searchCandidateList(title, artist)
            _lyricsSearchCandidates.value = res.getOrDefault(emptyList())
            _isSearchingLyricsCandidates.value = false
        }
    }

    fun applyLyricsCandidate(candidate: OnlineLyricsCandidate) {
        val track = playerState.value.currentTrack ?: return
        viewModelScope.launch {
            _lyricsState.value = lyricsRepository.applyCandidate(track.uriString, candidate)
        }
    }

    private fun matchLyricsForTrack(track: DsfTrackEntity, forceRefresh: Boolean) {
        lyricsFetchJob?.cancel()
        lyricsFetchJob = viewModelScope.launch {
            _lyricsState.value = LyricsUiState.Loading
            _lyricsState.value = lyricsRepository.matchLyricsForTrack(
                track = track,
                forceRefresh = forceRefresh,
            )
        }
    }

    fun selectFilter(filter: LibraryFilter) {
        controls.update { it.copy(activeFilter = filter) }
    }

    fun setViewMode(mode: LibraryViewMode) {
        controls.update { it.copy(viewMode = mode) }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { dspPreferences.setUseDarkTheme(enabled) }
    }

    fun setLightBackgroundPreset(preset: LightBackgroundPreset) {
        viewModelScope.launch {
            dspPreferences.setLightBackgroundCustomColorArgb(null)
            dspPreferences.setLightBackgroundPreset(preset)
        }
    }

    fun setLightBackgroundCustomColorArgb(argb: Int?) {
        viewModelScope.launch {
            dspPreferences.setLightBackgroundCustomColorArgb(argb)
            if (argb != null && libraryState.value.useDarkTheme) {
                dspPreferences.setUseDarkTheme(false)
            }
        }
    }

    fun setLightBackgroundImage(uri: Uri?) {
        viewModelScope.launch {
            if (uri == null) {
                dspPreferences.clearLightBackgroundImage()
                controls.update { it.copy(statusMessage = "已恢复纯色背景。") }
            } else {
                dspPreferences.saveLightBackgroundImageFromUri(uri)
                    .onSuccess {
                        dspPreferences.setUseDarkTheme(false)
                        controls.update { it.copy(statusMessage = "已设置白色模式全局背景图片。") }
                    }
                    .onFailure { err ->
                        controls.update { it.copy(statusMessage = "设置背景失败：${err.message ?: "无法读取图片"}") }
                    }
            }
        }
    }

    fun clearStatusMessage() {
        controls.update { it.copy(statusMessage = null) }
    }

    fun importFiles(uris: List<Uri>, autoPlayFirst: Boolean = false) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            controls.update { it.copy(isImporting = true) }
            val result = libraryRepository.importDocumentUris(uris)
            val msg = when {
                result.importedCount > 0 && result.skippedCount > 0 ->
                    "成功导入 ${result.importedCount} 首音频曲目，跳过 ${result.skippedCount} 个非音频文件。"
                result.importedCount > 0 ->
                    "成功导入 ${result.importedCount} 首音频曲目。"
                else ->
                    "所选文件中未包含有效音频（支持 MP3/FLAC/WAV/AAC/OGG/DSF/DFF 等）。"
            }
            controls.update { it.copy(isImporting = false, statusMessage = msg) }
            if (autoPlayFirst && result.firstImportedTrack != null) {
                playerEngine.playQueue(listOf(result.firstImportedTrack), 0)
            }
        }
    }

    fun importFolder(treeUri: Uri) {
        viewModelScope.launch {
            controls.update { it.copy(isImporting = true) }
            val result = libraryRepository.importFolderTree(treeUri)
            val msg = if (result.importedCount > 0) {
                "文件夹扫描完成：已添加 ${result.importedCount} 首音频曲目。"
            } else {
                "所选文件夹中未找到支持的音频文件。"
            }
            controls.update { it.copy(isImporting = false, statusMessage = msg) }
        }
    }

    fun playTrackFromList(track: DsfTrackEntity, list: List<DsfTrackEntity>) {
        val index = list.indexOfFirst { it.uriString == track.uriString }.coerceAtLeast(0)
        playerEngine.playQueue(list, index)
    }

    fun playAlbum(album: AlbumGroup) {
        if (album.tracks.isNotEmpty()) {
            playerEngine.playQueue(album.tracks, 0)
        }
    }

    fun addToQueue(track: DsfTrackEntity) {
        playerEngine.addToQueue(track)
        controls.update { it.copy(statusMessage = "已将「${track.title}」加入播放队列。") }
    }

    fun toggleFavorite(track: DsfTrackEntity) {
        viewModelScope.launch {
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
                    val exists = allPlatformFavorites.value.any { it.idKey == key }
                    nextLike = !exists
                    if (exists) {
                        streamingRepository.removePlatformFavorite(key)
                    } else {
                        streamingRepository.bookmarkTrackToPlatformFavorites(item)
                    }
                } else {
                    nextLike = !track.isFavorite
                    libraryRepository.setFavorite(track.uriString, nextLike)
                }
                val syncRes = streamingRepository.syncTrackLikeToPlatform(item, like = nextLike)
                val msg = when (syncRes.status) {
                    PlatformLikeSyncStatus.SYNCED -> {
                        invalidateSyncedPlaylistsCacheForPlatform(platform)
                        syncRes.message
                    }
                    PlatformLikeSyncStatus.NOT_LOGGED_IN -> {
                        if (nextLike) {
                            "已红心收藏「${track.title}」（未登录${platform.displayName}，仅本地收藏）"
                        } else {
                            "已取消收藏「${track.title}」。"
                        }
                    }
                    PlatformLikeSyncStatus.FAILED -> syncRes.message
                }
                controls.update { it.copy(statusMessage = msg) }
            } else {
                libraryRepository.setFavorite(track.uriString, !track.isFavorite)
            }
        }
    }

    fun removeTrack(track: DsfTrackEntity) {
        viewModelScope.launch {
            libraryRepository.removeTrack(track.uriString)
            val queueIdx = playerState.value.queue.indexOfFirst { it.uriString == track.uriString }
            if (queueIdx >= 0) {
                playerEngine.removeFromQueue(queueIdx)
            }
        }
    }

    // ==================== 歌曲下载 (下载后自动加入本地音乐) ====================

    fun downloadOnlineTrack(item: OnlineTrackItem) {
        downloadTrack(item.toPlayableTrackEntity())
    }

    fun downloadTrack(track: DsfTrackEntity) {
        if (track.uriString.startsWith("file://") || track.uriString.startsWith("content://")) {
            controls.update { it.copy(statusMessage = "「${track.title}」已在本地音乐中。") }
            return
        }
        val trackKey = trackDownloadKey(track)
        if (_downloadingTrackIds.value.contains(trackKey)) return
        _pendingDownloadTrack.value = track
    }

    fun dismissDownloadQualityPicker() {
        _pendingDownloadTrack.value = null
    }

    fun confirmDownloadTrack(
        track: DsfTrackEntity,
        qualityPreference: PlaybackQualityPreference,
    ) {
        _pendingDownloadTrack.value = null
        if (track.uriString.startsWith("file://") || track.uriString.startsWith("content://")) {
            controls.update { it.copy(statusMessage = "「${track.title}」已在本地音乐中。") }
            return
        }
        val trackKey = trackDownloadKey(track)
        if (_downloadingTrackIds.value.contains(trackKey)) return

        viewModelScope.launch {
            _downloadingTrackIds.update { it + trackKey }
            controls.update {
                it.copy(statusMessage = "正在按「${qualityPreference.label}」下载「${track.title}」...")
            }
            runCatching {
                val resolved = streamingRepository.resolvePlayableStream(track, qualityPreference)
                libraryRepository.downloadOnlineTrack(
                    track = track,
                    resolved = resolved,
                    httpClient = streamingRepository.sharedHttpClient,
                )
                resolved
            }.onSuccess { resolved ->
                refreshCacheSize()
                val qTag = resolved.qualityLabel.ifBlank { qualityPreference.label }
                controls.update {
                    it.copy(statusMessage = "「${track.title}」($qTag) 已保存至系统 Download 文件夹并加入「本地音乐」。")
                }
            }.onFailure { err ->
                controls.update {
                    it.copy(statusMessage = "下载失败：${err.message ?: "无法获取可下载音源"}")
                }
            }
            _downloadingTrackIds.update { it - trackKey }
        }
    }

    fun trackDownloadKey(track: DsfTrackEntity): String {
        val p = track.platformSource
        val id = track.platformTrackId
        return if (!p.isNullOrBlank() && !id.isNullOrBlank()) "$p:$id" else track.uriString
    }

    suspend fun prepareAudioForShare(
        context: android.content.Context,
        track: DsfTrackEntity,
    ): Result<com.example.share.PreparedTrackShare> {
        val isLocal = track.uriString.startsWith("file://") || track.uriString.startsWith("content://")
        if (isLocal) {
            return com.example.share.TrackShareHelper.prepareLocalTrackShare(context, track)
        }
        return runCatching {
            val quality = playbackQuality.value
            val isAppleSource = track.platformSource == MusicPlatform.APPLE_MUSIC.name
            val resolved = if (isAppleSource) {
                val vipMatch = streamingRepository.searchPlayableVipAlternatives(
                    track = track,
                    qualityPreference = quality,
                    excludePlatform = MusicPlatform.APPLE_MUSIC,
                ).firstOrNull {
                    !it.streamInfo.isTrialPreview &&
                        (it.streamInfo.url.startsWith("http://") || it.streamInfo.url.startsWith("https://"))
                }
                vipMatch?.streamInfo
                    ?: streamingRepository.resolvePlayableStream(track, quality)
                        .takeIf { !it.isTrialPreview && !it.url.startsWith("applemusic-drm://", ignoreCase = true) }
                    ?: throw IllegalStateException("Apple Music 完整音源受 DRM 保护且暂无可匹配的无加密完整音源")
            } else {
                streamingRepository.resolvePlayableStream(track, quality)
            }
            val notice = if (isAppleSource) "已自动匹配完整无加密音源" else null
            com.example.share.TrackShareHelper.downloadOnlineTrackForShare(
                context = context,
                track = track,
                resolved = resolved,
                httpClient = streamingRepository.sharedHttpClient,
                noticeMessage = notice,
            ).getOrThrow()
        }
    }

    fun togglePlayPause() = playerEngine.togglePlayPause()
    fun seekTo(positionMs: Long) = playerEngine.seekTo(positionMs)
    fun skipNext() = playerEngine.skipNext()
    fun skipPrevious() = playerEngine.skipPrevious()
    fun playQueueIndex(index: Int) = playerEngine.playIndex(index)
    fun removeQueueIndex(index: Int) = playerEngine.removeFromQueue(index)
    fun clearQueue() = playerEngine.clearQueue()
    fun cycleRepeatMode() = playerEngine.cycleRepeatMode()
    fun refreshOutputDevices() = playerEngine.refreshOutputDeviceInfo()
    fun selectVipSwitchCandidate(index: Int) = playerEngine.selectVipSwitchCandidate(index)
    fun confirmVipSwitch(index: Int = playerState.value.vipSwitchPrompt?.selectedIndex ?: 0) =
        playerEngine.confirmVipSwitch(index)
    fun cancelVipSwitch(playTrialIfAvailable: Boolean = false) =
        playerEngine.cancelVipSwitch(playTrialIfAvailable)

    fun setTargetSampleRate(setting: TargetSampleRateSetting) {
        viewModelScope.launch { dspPreferences.setTargetSampleRate(setting) }
    }

    fun setLpfCutoff(setting: LpfCutoffSetting) {
        viewModelScope.launch { dspPreferences.setLpfCutoff(setting) }
    }

    fun setFirWindowType(window: FirWindowType) {
        viewModelScope.launch { dspPreferences.setFirWindowType(window) }
    }

    fun setDsdFirOrder(order: DsdFirOrder) {
        viewModelScope.launch { dspPreferences.setDsdFirOrder(order) }
    }

    fun setOutputBitFormat(format: OutputBitFormat) {
        viewModelScope.launch { dspPreferences.setOutputBitFormat(format) }
    }

    fun setStereoOutputMode(mode: StereoOutputMode) {
        viewModelScope.launch { dspPreferences.setStereoOutputMode(mode) }
    }

    fun setAudioBufferMode(mode: AudioBufferMode) {
        viewModelScope.launch { dspPreferences.setAudioBufferMode(mode) }
    }

    fun setSacdGainBoost(enabled: Boolean) {
        viewModelScope.launch { dspPreferences.setSacdGainBoost(enabled) }
    }

    fun setDsdDcBlocker(enabled: Boolean) {
        viewModelScope.launch { dspPreferences.setDsdDcBlocker(enabled) }
    }

    fun setDsdDeEmphasis(enabled: Boolean) {
        viewModelScope.launch { dspPreferences.setDsdDeEmphasis(enabled) }
    }

    fun setDsdPhaseInvert(enabled: Boolean) {
        viewModelScope.launch { dspPreferences.setDsdPhaseInvert(enabled) }
    }

    fun setPreampGainDb(db: Float) {
        viewModelScope.launch { dspPreferences.setPreampGainDb(db) }
    }

    fun setChannelBalance(balance: Float) {
        viewModelScope.launch { dspPreferences.setChannelBalance(balance) }
    }

    fun setSoftLimiter(enabled: Boolean) {
        viewModelScope.launch { dspPreferences.setSoftLimiter(enabled) }
    }

    fun setUsbExclusiveMode(enabled: Boolean) {
        viewModelScope.launch { dspPreferences.setUsbExclusiveMode(enabled) }
    }

    fun setAntiStutterBuffer(enabled: Boolean) {
        viewModelScope.launch { dspPreferences.setAntiStutterBuffer(enabled) }
    }

    fun setBackgroundThreadBoost(enabled: Boolean) {
        viewModelScope.launch { dspPreferences.setBackgroundThreadBoost(enabled) }
    }

    fun setAudioFocusMode(mode: AudioFocusMode) {
        viewModelScope.launch { dspPreferences.setAudioFocusMode(mode) }
    }

    fun setPlaybackQuality(quality: PlaybackQualityPreference) {
        viewModelScope.launch {
            dspPreferences.setPlaybackQuality(quality)
            val suffix = if (playerState.value.currentTrack != null) "，正在重新加载音源..." else "。"
            controls.update { it.copy(statusMessage = "播放音质已切换为「${quality.label}」$suffix") }
        }
    }

    fun setDesktopLyricsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            dspPreferences.setDesktopLyricsEnabled(enabled)
            controls.update {
                it.copy(
                    statusMessage = if (enabled) "已开启桌面歌词悬浮窗" else "已关闭桌面歌词",
                )
            }
        }
    }

    fun setDesktopLyricsLocked(locked: Boolean) {
        viewModelScope.launch {
            dspPreferences.setDesktopLyricsLocked(locked)
            controls.update {
                it.copy(
                    statusMessage = if (locked) {
                        "桌面歌词已锁定：仅显示纯字幕且不可点击移动"
                    } else {
                        "桌面歌词已解锁：可拖动位置或点击关闭"
                    },
                )
            }
        }
    }

    fun setDesktopLyricsColorArgb(argb: Int) {
        viewModelScope.launch {
            dspPreferences.setDesktopLyricsColorArgb(argb)
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val breakdown = libraryRepository.calculateCacheBreakdown(lyricsDao)
            _cacheBreakdown.value = breakdown
        }
    }

    fun clearSelectedAppCache(categories: Set<CacheCategory>) {
        if (categories.isEmpty()) return
        viewModelScope.launch {
            val freed = libraryRepository.clearSelectedCaches(categories, lyricsDao)
            val breakdown = libraryRepository.calculateCacheBreakdown(lyricsDao)
            _cacheBreakdown.value = breakdown
            val formatted = when {
                freed >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", freed / (1024.0 * 1024.0))
                freed >= 1024L -> String.format(Locale.US, "%.1f KB", freed / 1024.0)
                else -> "$freed B"
            }
            controls.update {
                it.copy(statusMessage = "已清理所选缓存（释放 $formatted），已下载的本地歌曲已保留。")
            }
        }
    }

    fun setEocoEqEnabled(enabled: Boolean) {
        viewModelScope.launch {
            dspPreferences.setEocoEqSettings(eocoEqSettings.value.copy(enabled = enabled))
        }
    }

    fun selectEocoEqPreset(preset: EocoEqPreset) {
        viewModelScope.launch {
            dspPreferences.setEocoEqSettings(
                eocoEqSettings.value.copy(
                    enabled = preset != EocoEqPreset.BYPASS || eocoEqSettings.value.enabled,
                    preset = preset,
                    bandGainsDb = preset.bandGainsDb,
                    preampDb = preset.preampDb,
                    bassBoost = preset.bassBoost,
                    clarityBoost = preset.clarityBoost,
                    spatialWidening = preset.spatialWidening,
                ),
            )
        }
    }

    fun setEocoEqBandGain(bandIndex: Int, gainDb: Float) {
        viewModelScope.launch {
            val current = eocoEqSettings.value
            val updatedBands = current.bandGainsDb.toMutableList()
            if (bandIndex in updatedBands.indices) {
                updatedBands[bandIndex] = gainDb.coerceIn(-12f, 12f)
            }
            dspPreferences.setEocoEqSettings(
                current.copy(
                    enabled = true,
                    preset = EocoEqPreset.CUSTOM,
                    bandGainsDb = updatedBands,
                ),
            )
        }
    }

    fun setEocoEqPreamp(preampDb: Float) {
        viewModelScope.launch {
            val current = eocoEqSettings.value
            dspPreferences.setEocoEqSettings(
                current.copy(
                    enabled = true,
                    preset = EocoEqPreset.CUSTOM,
                    preampDb = preampDb.coerceIn(-12f, 12f),
                ),
            )
        }
    }

    fun setEocoEqBassBoost(bass: Float) {
        viewModelScope.launch {
            val current = eocoEqSettings.value
            dspPreferences.setEocoEqSettings(
                current.copy(
                    enabled = true,
                    preset = EocoEqPreset.CUSTOM,
                    bassBoost = bass.coerceIn(0f, 1f),
                ),
            )
        }
    }

    fun setEocoEqClarityBoost(clarity: Float) {
        viewModelScope.launch {
            val current = eocoEqSettings.value
            dspPreferences.setEocoEqSettings(
                current.copy(
                    enabled = true,
                    preset = EocoEqPreset.CUSTOM,
                    clarityBoost = clarity.coerceIn(0f, 1f),
                ),
            )
        }
    }

    fun setEocoEqSpatialWidening(widening: Float) {
        viewModelScope.launch {
            val current = eocoEqSettings.value
            dspPreferences.setEocoEqSettings(
                current.copy(
                    enabled = true,
                    spatialWidening = widening.coerceIn(0f, 0.7f),
                ),
            )
        }
    }

    fun resetEocoEq() {
        viewModelScope.launch {
            dspPreferences.setEocoEqSettings(EocoEqSettings())
            controls.update { it.copy(statusMessage = "已恢复默认 EocoEQ 哈曼参考预设。") }
        }
    }

    fun resetDsdDefaults() {
        viewModelScope.launch {
            dspPreferences.setTargetSampleRate(TargetSampleRateSetting.AUTO)
            dspPreferences.setLpfCutoff(LpfCutoffSetting.CUTOFF_30K)
            dspPreferences.setFirWindowType(FirWindowType.BLACKMAN_HARRIS)
            dspPreferences.setDsdFirOrder(DsdFirOrder.STANDARD)
            dspPreferences.setSacdGainBoost(true)
            dspPreferences.setDsdDcBlocker(true)
            dspPreferences.setDsdDeEmphasis(false)
            dspPreferences.setDsdPhaseInvert(false)
            controls.update { it.copy(statusMessage = "已恢复默认 DSD 解码参数。") }
        }
    }

    fun resetDspDefaults() {
        viewModelScope.launch {
            dspPreferences.setTargetSampleRate(TargetSampleRateSetting.AUTO)
            dspPreferences.setLpfCutoff(LpfCutoffSetting.CUTOFF_30K)
            dspPreferences.setFirWindowType(FirWindowType.BLACKMAN_HARRIS)
            dspPreferences.setDsdFirOrder(DsdFirOrder.STANDARD)
            dspPreferences.setOutputBitFormat(OutputBitFormat.FLOAT_32)
            dspPreferences.setStereoOutputMode(StereoOutputMode.STEREO)
            dspPreferences.setAudioBufferMode(AudioBufferMode.LOW_LATENCY)
            dspPreferences.setSacdGainBoost(true)
            dspPreferences.setDsdDcBlocker(true)
            dspPreferences.setDsdDeEmphasis(false)
            dspPreferences.setDsdPhaseInvert(false)
            dspPreferences.setPreampGainDb(0.0f)
            dspPreferences.setChannelBalance(0.0f)
            dspPreferences.setSoftLimiter(false)
            dspPreferences.setUsbExclusiveMode(false)
            dspPreferences.setAntiStutterBuffer(true)
            dspPreferences.setBackgroundThreadBoost(true)
            dspPreferences.setAudioFocusMode(AudioFocusMode.NONE)
            controls.update { it.copy(statusMessage = "已恢复默认参考级音频参数。") }
        }
    }

    // ==================== 多平台流媒体、账号登录与首页/搜索 ====================

    fun setPlatformEnabled(platform: MusicPlatform, enabled: Boolean) {
        viewModelScope.launch {
            val current = dspPreferences.enabledPlatforms.first()
            val updated = if (enabled) {
                current + platform
            } else {
                if (current.size <= 1 && platform in current) {
                    controls.update { it.copy(statusMessage = "至少需保留 1 个启用音源。") }
                    return@launch
                }
                current - platform
            }
            if (updated == current) return@launch
            dspPreferences.setEnabledPlatforms(updated)

            val selectedSearch = _onlineSearchState.value.selectedPlatform
            if (selectedSearch !in updated) {
                val fallback = MusicPlatform.entries.firstOrNull { it in updated } ?: MusicPlatform.NETEASE
                _onlineSearchState.update {
                    it.copy(
                        selectedPlatform = fallback,
                        onlineResults = if (it.hasSearched) emptyList() else it.onlineResults,
                        hasSearched = false,
                    )
                }
            }
            refreshHomeFeed(
                platform = _homeFeedState.value.activeFeedPlatform?.takeIf { it in updated },
                advanceSeed = false,
                enabledOverride = updated,
            )
            refreshSearchDiscoverBoards(enabledOverride = updated)
        }
    }

    fun refreshHomeFeed(
        platform: MusicPlatform? = _homeFeedState.value.activeFeedPlatform,
        advanceSeed: Boolean = true,
        enabledOverride: Set<MusicPlatform>? = null,
    ) {
        if (advanceSeed) {
            homeRefreshSeed++
        }
        val seed = homeRefreshSeed
        homeFetchJob?.cancel()
        val job = viewModelScope.launch {
            val enabled = enabledOverride ?: dspPreferences.enabledPlatforms.first()
            val effectivePlatform = platform?.takeIf { it in enabled }
            _homeFeedState.update {
                it.copy(
                    isLoading = true,
                    activeFeedPlatform = effectivePlatform,
                    errorMessage = null,
                )
            }
            try {
                val feed = withTimeoutOrNull(18_000L) {
                    streamingRepository.fetchHomeFeed(
                        preferredPlatform = effectivePlatform,
                        refreshSeed = seed,
                        enabledPlatforms = enabled,
                    )
                }
                if (feed != null) {
                    _homeFeedState.value = feed
                } else {
                    _homeFeedState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = it.errorMessage ?: "加载超时，请稍后下拉重试",
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _homeFeedState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = it.errorMessage ?: "网络异常，请稍后下拉重试",
                    )
                }
            } finally {
                if (homeFetchJob === coroutineContext[Job]) {
                    _homeFeedState.update { cur -> if (cur.isLoading) cur.copy(isLoading = false) else cur }
                }
            }
        }
        homeFetchJob = job
    }

    fun selectLoginPlatform(
        platform: MusicPlatform,
        forceCleanRelogin: Boolean = false,
    ) {
        _activeLoginPlatform.value = platform
        _forceCleanAppleRelogin.value = if (platform == MusicPlatform.APPLE_MUSIC) {
            forceCleanRelogin || accountSessions.value[platform]?.isSessionExpired == true
        } else {
            false
        }
        if (platform == MusicPlatform.SODA) {
            _libresodaLoginState.update { it.copy(qrSession = null, statusMessage = null) }
        }
    }

    fun prepareAppleCleanRelogin(keepStorefront: String? = null) {
        playerEngine.resetAppleMusicWebSession(clearAuthData = false)
        viewModelScope.launch {
            streamingRepository.clearAppleAuthOnly(keepStorefront)
        }
    }

    fun dismissExpiredPlatformPrompt() {
        _expiredPlatformsPrompt.value = emptyList()
    }

    fun validateAllPlatformSessions(
        showPromptOnExpire: Boolean = true,
        showValidFeedback: Boolean = true,
    ) {
        viewModelScope.launch {
            val loggedIn = streamingRepository.accountSessions.first().values.filter { it.isLoggedIn }
            if (loggedIn.isEmpty()) {
                if (showValidFeedback) {
                    controls.update { it.copy(statusMessage = "当前暂无已绑定的音乐平台账号。") }
                }
                return@launch
            }
            val expired = streamingRepository.validateAllLoggedInSessions()
            if (expired.isNotEmpty() && showPromptOnExpire) {
                _expiredPlatformsPrompt.value = expired
            } else if (showValidFeedback && expired.isEmpty()) {
                controls.update { it.copy(statusMessage = "所有已绑定平台登录凭证均有效。") }
            }
        }
    }

    private fun autoSyncLoggedInPlatformLikes() {
        viewModelScope.launch {
            val sessions = streamingRepository.accountSessions.first()
            MusicPlatform.entries.forEach { platform ->
                val s = sessions[platform]
                if (s != null && s.isLoggedIn && !s.isSessionExpired) {
                    runCatching { streamingRepository.syncPlatformFavoritesAndLikes(platform) }
                    if (platform == MusicPlatform.NETEASE) {
                        loadNeteaseCloudTracks(notifyIfLoggedOut = false)
                    }
                }
            }
        }
    }

    fun refreshMinePlaylists() {
        if (_isRefreshingMine.value) return
        viewModelScope.launch {
            _isRefreshingMine.value = true
            try {
                val finished = withTimeoutOrNull(20_000L) {
                    val expired = streamingRepository.validateAllLoggedInSessions()
                    val sessions = streamingRepository.accountSessions.first()
                    var totalSynced = 0
                    var totalLikes = 0
                    var neteaseActive = false
                    MusicPlatform.entries.forEach { platform ->
                        val s = sessions[platform]
                        if (s != null && s.isLoggedIn && platform !in expired) {
                            if (platform == MusicPlatform.NETEASE) {
                                neteaseActive = true
                            }
                            runCatching { streamingRepository.syncPlatformFavoritesAndLikes(platform) }
                                .getOrNull()
                                ?.onSuccess { (plCount, likeCount) ->
                                    totalSynced += plCount
                                    totalLikes += likeCount
                                }
                        }
                    }
                    _syncedPlaylistTracksCache.value = emptyMap()
                    if (neteaseActive) {
                        loadNeteaseCloudTracks(notifyIfLoggedOut = false)
                    } else {
                        _neteaseCloudTracks.value = emptyList()
                    }
                    if (expired.isNotEmpty()) {
                        _expiredPlatformsPrompt.value = expired
                    } else {
                        val loggedCount = sessions.values.count { it.isLoggedIn }
                        controls.update {
                            it.copy(
                                statusMessage = if (loggedCount > 0) {
                                    "歌单已更新：同步 $totalSynced 个歌单、$totalLikes 首喜欢音乐。"
                                } else {
                                    "本地歌单列表已刷新。"
                                },
                            )
                        }
                    }
                    true
                }
                if (finished == null) {
                    controls.update { it.copy(statusMessage = "刷新超时，请检查网络后重试。") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (err: Throwable) {
                controls.update {
                    it.copy(statusMessage = "刷新歌单失败：${err.message ?: "请检查网络"}")
                }
            } finally {
                _isRefreshingMine.value = false
            }
        }
    }

    fun completeWebLogin(
        platform: MusicPlatform,
        cookiesOrToken: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {},
    ) {
        viewModelScope.launch {
            controls.update { it.copy(statusMessage = "正在验证 ${platform.displayName} 登录并同步自定义歌单...") }
            streamingRepository.completeWebLogin(platform, cookiesOrToken)
                .onSuccess { session ->
                    if (platform == MusicPlatform.APPLE_MUSIC) {
                        _forceCleanAppleRelogin.value = false
                        // Destroy stale playback WebView so next track starts fresh with synced cookies
                        playerEngine.resetAppleMusicWebSession(clearAuthData = false)
                    }
                    controls.update {
                        it.copy(
                            statusMessage = "已登录 ${session.displayName}，已同步 ${session.syncedFavoriteCount} 个平台歌单。",
                        )
                    }
                    onSuccess()
                }
                .onFailure { err ->
                    val message = err.message ?: "未获取到登录凭证"
                    controls.update {
                        it.copy(
                            statusMessage = "${platform.displayName} 登录同步提示：$message",
                        )
                    }
                    onError(message)
                }
        }
    }

    fun requestLibresodaQr(serverBaseUrl: String) {
        viewModelScope.launch {
            _libresodaLoginState.update {
                it.copy(
                    serverUrl = serverBaseUrl,
                    isLoadingQr = true,
                    statusMessage = "正在向 libresoda 请求登录二维码...",
                )
            }
            streamingRepository.requestLibresodaQrCode(serverBaseUrl)
                .onSuccess { qr ->
                    _libresodaLoginState.update {
                        it.copy(
                            qrSession = qr,
                            isLoadingQr = false,
                            statusMessage = "请使用汽水音乐 / 抖音 App 扫描下方二维码",
                        )
                    }
                }
                .onFailure { err ->
                    _libresodaLoginState.update {
                        it.copy(
                            qrSession = null,
                            isLoadingQr = false,
                            statusMessage = err.message ?: "无法请求二维码",
                        )
                    }
                }
        }
    }

    fun checkLibresodaQrAndLogin(onSuccessNavigateBack: () -> Unit) {
        val qr = _libresodaLoginState.value.qrSession ?: return
        viewModelScope.launch {
            _libresodaLoginState.update { it.copy(isPolling = true, statusMessage = "正在确认扫码结果...") }
            streamingRepository.checkLibresodaQrStatus(qr)
                .onSuccess { session ->
                    if (session != null) {
                        _libresodaLoginState.update {
                            it.copy(
                                isPolling = false,
                                statusMessage = "已成功登录 ${session.displayName}",
                            )
                        }
                        controls.update {
                            it.copy(statusMessage = "已登录汽水音乐：${session.displayName}")
                        }
                        onSuccessNavigateBack()
                    } else {
                        _libresodaLoginState.update {
                            it.copy(
                                isPolling = false,
                                statusMessage = "尚未在手机端确认扫码，请在汽水/抖音确认后再点一次检查",
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _libresodaLoginState.update {
                        it.copy(
                            isPolling = false,
                            statusMessage = err.message ?: "扫码确认失败",
                        )
                    }
                }
        }
    }

    fun syncPlatformFavorites(platform: MusicPlatform) {
        viewModelScope.launch {
            streamingRepository.syncPlatformFavoritesAndLikes(platform)
                .onSuccess { (plCount, likeCount) ->
                    controls.update {
                        it.copy(
                            statusMessage = if (likeCount > 0) {
                                "${platform.displayName} 已同步 $plCount 个歌单及 $likeCount 首喜欢音乐到「我喜欢的音乐」。"
                            } else {
                                "${platform.displayName} 已同步 $plCount 个自定义歌单。"
                            },
                        )
                    }
                }
                .onFailure { err ->
                    controls.update {
                        it.copy(statusMessage = "同步失败：${err.message ?: "请重新登录"}")
                    }
                }
        }
    }

    fun logoutPlatform(platform: MusicPlatform) {
        viewModelScope.launch {
            if (platform == MusicPlatform.APPLE_MUSIC) {
                playerEngine.resetAppleMusicWebSession(clearAuthData = true)
                _forceCleanAppleRelogin.value = false
            } else if (platform == MusicPlatform.NETEASE) {
                _neteaseCloudTracks.value = emptyList()
                _syncedPlaylistTracksCache.update { it - NETEASE_CLOUD_CARD_ID }
            }
            streamingRepository.logoutPlatform(platform)
            controls.update { it.copy(statusMessage = "已退出 ${platform.displayName} 账号。") }
        }
    }

    fun setAppleStorefront(storefront: String) {
        playerEngine.resetAppleMusicWebSession(clearAuthData = false)
        viewModelScope.launch {
            val updated = streamingRepository.updateAppleStorefront(storefront)
            controls.update {
                it.copy(statusMessage = "Apple Music 地区已切换为 ${updated.formatAppleStorefrontBadge()}。")
            }
        }
    }

    fun attachAppleWebHostContainer(container: android.view.ViewGroup?) {
        playerEngine.attachAppleWebHostContainer(container)
    }

    fun isTrackCurrentlyActive(track: DsfTrackEntity): Boolean {
        val state = playerState.value
        val cur = state.currentTrack ?: return false
        if (!state.errorMessage.isNullOrBlank()) return false
        if (cur.uriString == track.uriString) return true
        val p1 = cur.platformSource
        val id1 = cur.platformTrackId
        val p2 = track.platformSource
        val id2 = track.platformTrackId
        return !p1.isNullOrBlank() && p1 == p2 && !id1.isNullOrBlank() && id1 == id2
    }

    fun isOnlineTrackCurrentlyActive(item: OnlineTrackItem): Boolean {
        val state = playerState.value
        val cur = state.currentTrack ?: return false
        if (!state.errorMessage.isNullOrBlank()) return false
        if (cur.platformSource == item.platform.name && cur.platformTrackId == item.id) return true
        return cur.uriString == item.streamUrl || cur.uriString == item.platformUri
    }

    fun playOnlineTrack(item: OnlineTrackItem, queueList: List<OnlineTrackItem> = listOf(item)) {
        val list = if (queueList.isEmpty()) listOf(item) else queueList
        val entities = list.map { it.toPlayableTrackEntity() }
        val idx = list.indexOfFirst { it.id == item.id && it.platform == item.platform }.coerceAtLeast(0)
        playerEngine.playQueue(entities, idx)
    }

    fun addOnlineTrackToQueue(item: OnlineTrackItem) {
        playerEngine.addToQueue(item.toPlayableTrackEntity())
        controls.update { it.copy(statusMessage = "已将「${item.title}」加入播放队列。") }
    }

    fun bookmarkOnlineTrack(item: OnlineTrackItem) {
        viewModelScope.launch {
            val key = "${item.platform.name}:${item.id}"
            val exists = allPlatformFavorites.value.any { it.idKey == key }
            val nextLike = !exists
            if (exists) {
                streamingRepository.removePlatformFavorite(key)
            } else {
                streamingRepository.bookmarkTrackToPlatformFavorites(item)
            }
            val syncRes = streamingRepository.syncTrackLikeToPlatform(item, like = nextLike)
            val msg = when (syncRes.status) {
                PlatformLikeSyncStatus.SYNCED -> {
                    invalidateSyncedPlaylistsCacheForPlatform(item.platform)
                    syncRes.message
                }
                PlatformLikeSyncStatus.NOT_LOGGED_IN -> {
                    if (nextLike) {
                        "已红心收藏「${item.title}」（未登录${item.platform.displayName}，仅本地收藏）"
                    } else {
                        "已取消红心收藏「${item.title}」。"
                    }
                }
                PlatformLikeSyncStatus.FAILED -> syncRes.message
            }
            controls.update { it.copy(statusMessage = msg) }
        }
    }

    private fun invalidateSyncedPlaylistsCacheForPlatform(platform: MusicPlatform) {
        val syncedIds = favoritePlaylists.value
            .filter { it.isPlatformSynced && it.platform == platform }
            .map { it.id }
            .toSet()
        if (syncedIds.isNotEmpty()) {
            _syncedPlaylistTracksCache.update { cache ->
                cache.filterKeys { it !in syncedIds }
            }
        }
    }

    fun playPlaylistTracks(tracks: List<DsfTrackEntity>, startIndex: Int = 0) {
        if (tracks.isEmpty()) {
            controls.update { it.copy(statusMessage = "该歌单暂无歌曲，可先从曲库或首页添加。") }
            return
        }
        playerEngine.playQueue(tracks, startIndex.coerceIn(0, tracks.lastIndex))
    }

    fun createCustomPlaylist(title: String, description: String = "") {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return
        viewModelScope.launch {
            userPlaylistStore.createPlaylist(cleanTitle, description)
            controls.update { it.copy(statusMessage = "已创建歌单「$cleanTitle」。") }
        }
    }

    fun deleteCustomPlaylist(playlistId: String) {
        viewModelScope.launch {
            userPlaylistStore.deletePlaylist(playlistId)
            controls.update { it.copy(statusMessage = "已删除自建歌单。") }
        }
    }

    fun selectPlaylistForDetail(playlistId: String) {
        _activePlaylistId.value = playlistId
        if (playlistId == NETEASE_CLOUD_CARD_ID) {
            if (_neteaseCloudTracks.value.isEmpty()) {
                loadNeteaseCloudTracks(notifyIfLoggedOut = true)
            }
            return
        }
        val card = favoritePlaylists.value.firstOrNull { it.id == playlistId }
        if (card != null && card.isPlatformSynced && card.tracks.isEmpty()) {
            loadSyncedPlaylistTracks(card)
        }
    }

    fun loadNeteaseCloudTracks(notifyIfLoggedOut: Boolean = false) {
        viewModelScope.launch {
            val session = streamingRepository.accountSessions.first()[MusicPlatform.NETEASE]
            if (session == null || !session.isLoggedIn || session.isSessionExpired) {
                _neteaseCloudTracks.value = emptyList()
                if (notifyIfLoggedOut) {
                    controls.update { it.copy(statusMessage = "请先登录网易云音乐后查看云盘音乐。") }
                }
                return@launch
            }
            _loadingPlaylistId.value = NETEASE_CLOUD_CARD_ID
            val loaded = runCatching {
                streamingRepository.fetchNeteaseCloudTracks()
            }.getOrDefault(emptyList()).map { it.toPlayableTrackEntity() }
            _neteaseCloudTracks.value = loaded
            _syncedPlaylistTracksCache.update { it + (NETEASE_CLOUD_CARD_ID to loaded) }
            if (_loadingPlaylistId.value == NETEASE_CLOUD_CARD_ID) {
                _loadingPlaylistId.value = null
            }
        }
    }

    fun loadSyncedPlaylistTracks(card: FavoritePlaylistCard) {
        if (card.id == NETEASE_CLOUD_CARD_ID) {
            loadNeteaseCloudTracks(notifyIfLoggedOut = true)
            return
        }
        val platform = card.platform ?: return
        val remoteId = card.customPlaylistId ?: return
        viewModelScope.launch {
            _loadingPlaylistId.value = card.id
            val quick = PlatformQuickPlaylist(
                id = remoteId,
                title = card.title,
                subtitle = card.subtitle,
                coverUrl = card.coverUrl,
                trackCount = card.trackCount,
                platform = platform,
            )
            val loaded = runCatching {
                streamingRepository.fetchQuickPlaylistTracks(quick)
            }.getOrDefault(emptyList()).map { it.toPlayableTrackEntity() }
            _syncedPlaylistTracksCache.update { it + (card.id to loaded) }
            _loadingPlaylistId.value = null
        }
    }

    fun inspectTrack(track: DsfTrackEntity) {
        _inspectedTrack.value = track
    }

    fun addTrackToCustomPlaylist(playlistId: String, track: DsfTrackEntity) {
        viewModelScope.launch {
            val platform = track.platformSource?.let { runCatching { MusicPlatform.valueOf(it) }.getOrNull() }
            val trackId = track.platformTrackId
            val trackKey = if (platform != null && !trackId.isNullOrBlank() && !track.uriString.startsWith("file://")) {
                val key = "${platform.name}:$trackId"
                if (allPlatformFavorites.value.none { it.idKey == key }) {
                    streamingRepository.bookmarkTrackToPlatformFavorites(
                        OnlineTrackItem(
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
                        ),
                    )
                }
                key
            } else {
                track.uriString
            }
            userPlaylistStore.addTrackToPlaylist(playlistId, trackKey)
            controls.update { it.copy(statusMessage = "已将「${track.title}」加入歌单。") }
        }
    }

    fun removeTrackFromPlaylist(playlist: FavoritePlaylistCard, track: DsfTrackEntity) {
        viewModelScope.launch {
            if (playlist.isCustom && playlist.customPlaylistId != null) {
                val platform = track.platformSource?.let { runCatching { MusicPlatform.valueOf(it) }.getOrNull() }
                val key = if (platform != null && !track.platformTrackId.isNullOrBlank() && !track.uriString.startsWith("file://")) {
                    "${platform.name}:${track.platformTrackId}"
                } else {
                    track.uriString
                }
                userPlaylistStore.removeTrackFromPlaylist(playlist.customPlaylistId, key)
            } else {
                val platform = track.platformSource?.let { runCatching { MusicPlatform.valueOf(it) }.getOrNull() }
                if (platform != null && !track.platformTrackId.isNullOrBlank() && !track.uriString.startsWith("file://")) {
                    streamingRepository.removePlatformFavorite("${platform.name}:${track.platformTrackId}")
                } else {
                    libraryRepository.setFavorite(track.uriString, false)
                }
            }
        }
    }

    fun playHeartbeatMix() {
        val enabledNames = enabledPlatforms.value.map { it.name }.toSet()
        val platformFavs = allPlatformFavorites.value
            .filter { it.platformName in enabledNames }
            .map { it.toOnlineTrackItem().toPlayableTrackEntity() }
        val localFavs = libraryState.value.allTracks.filter { it.isFavorite }
        val recPool = _homeFeedState.value.recommendedTracks
            .filter { it.platform in enabledPlatforms.value }
            .map { it.toPlayableTrackEntity() }
        val combined = (platformFavs + localFavs + recPool.shuffled()).distinctBy { it.uriString }
        if (combined.isEmpty()) {
            refreshHomeFeed(null)
            controls.update { it.copy(statusMessage = "正在为你加载心动推荐曲库...") }
            return
        }
        playerEngine.playQueue(combined, 0)
    }

    fun playRoamingMix() {
        val enabled = enabledPlatforms.value
        val pool = (_homeFeedState.value.recommendedTracks + _homeFeedState.value.dailyTracks)
            .filter { it.platform in enabled }
            .distinctBy { "${it.platform.name}:${it.id}" }
            .shuffled()
            .map { it.toPlayableTrackEntity() }
        val fallbackLocal = libraryState.value.allTracks.shuffled()
        val finalQueue = (pool + fallbackLocal).distinctBy { it.uriString }
        if (finalQueue.isEmpty()) {
            refreshHomeFeed(null)
            return
        }
        playerEngine.playQueue(finalQueue, 0)
    }

    fun playFirstAvailableOrQueue(): Boolean {
        if (playerState.value.currentTrack != null) {
            playerEngine.togglePlayPause()
            return true
        }
        val enabled = enabledPlatforms.value
        val feedPool = (_homeFeedState.value.recommendedTracks + _homeFeedState.value.dailyTracks)
            .filter { it.platform in enabled }
            .distinctBy { "${it.platform.name}:${it.id}" }
            .map { it.toPlayableTrackEntity() }
        val localPool = libraryState.value.allTracks
        val combined = (localPool + feedPool).distinctBy { it.uriString }
        if (combined.isEmpty()) {
            refreshHomeFeed(null)
            controls.update { it.copy(statusMessage = "正在加载推荐曲目，请稍候点击播放") }
            return false
        }
        playerEngine.playQueue(combined, 0)
        return true
    }

    fun updateSearchQueryOnline(query: String) {
        if (query.isBlank()) {
            searchJob?.cancel()
            searchLoadMoreJob?.cancel()
        }
        _onlineSearchState.update {
            it.copy(
                query = query,
                hasSearched = if (query.isBlank()) false else it.hasSearched,
                onlineResults = if (query.isBlank()) emptyList() else it.onlineResults,
                isSearching = if (query.isBlank()) false else it.isSearching,
                currentPage = if (query.isBlank()) 1 else it.currentPage,
                isLoadingMore = if (query.isBlank()) false else it.isLoadingMore,
                hasMoreResults = if (query.isBlank()) true else it.hasMoreResults,
            )
        }
    }

    fun selectSearchPlatform(platform: MusicPlatform) {
        if (platform !in enabledPlatforms.value) return
        searchLoadMoreJob?.cancel()
        _onlineSearchState.update {
            it.copy(
                selectedPlatform = platform,
                currentPage = 1,
                isLoadingMore = false,
                hasMoreResults = true,
            )
        }
        val currentQuery = _onlineSearchState.value.query.trim()
        if (currentQuery.isNotBlank()) {
            executeUnifiedSearch(currentQuery)
        }
    }

    fun executeUnifiedSearch(query: String = _onlineSearchState.value.query) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return

        val currentState = _onlineSearchState.value
        val updatedRecent = (listOf(trimmed) + currentState.recentQueries.filterNot { it == trimmed }).take(10)

        searchJob?.cancel()
        searchLoadMoreJob?.cancel()
        val job = viewModelScope.launch {
            val enabled = dspPreferences.enabledPlatforms.first()
            val targetPlatform = if (currentState.selectedPlatform in enabled) {
                currentState.selectedPlatform
            } else {
                enabled.firstOrNull() ?: MusicPlatform.NETEASE
            }
            _onlineSearchState.update {
                it.copy(
                    query = trimmed,
                    selectedPlatform = targetPlatform,
                    recentQueries = updatedRecent,
                    isSearching = true,
                    hasSearched = true,
                    currentPage = 1,
                    isLoadingMore = false,
                    hasMoreResults = true,
                )
            }
            try {
                val online = withTimeoutOrNull(15_000L) {
                    streamingRepository.search(
                        query = trimmed,
                        platform = targetPlatform,
                        enabledPlatforms = enabled,
                        page = 1,
                        pageSize = SEARCH_PAGE_SIZE,
                    )
                } ?: emptyList()
                _onlineSearchState.update {
                    it.copy(
                        onlineResults = online,
                        isSearching = false,
                        hasSearched = true,
                        currentPage = 1,
                        isLoadingMore = false,
                        hasMoreResults = online.isNotEmpty(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _onlineSearchState.update {
                    it.copy(
                        isSearching = false,
                        hasSearched = true,
                        isLoadingMore = false,
                        hasMoreResults = false,
                    )
                }
            } finally {
                if (searchJob === coroutineContext[Job]) {
                    _onlineSearchState.update { cur -> if (cur.isSearching) cur.copy(isSearching = false) else cur }
                }
            }
        }
        searchJob = job
    }

    fun loadMoreSearchResults() {
        val state = _onlineSearchState.value
        val trimmed = state.query.trim()
        if (
            trimmed.isBlank() ||
            !state.hasSearched ||
            state.isSearching ||
            state.isLoadingMore ||
            !state.hasMoreResults
        ) {
            return
        }
        val nextPage = state.currentPage + 1
        val targetPlatform = state.selectedPlatform

        searchLoadMoreJob?.cancel()
        searchLoadMoreJob = viewModelScope.launch {
            _onlineSearchState.update { it.copy(isLoadingMore = true) }
            val enabled = dspPreferences.enabledPlatforms.first()
            val nextBatch = streamingRepository.search(
                query = trimmed,
                platform = targetPlatform,
                enabledPlatforms = enabled,
                page = nextPage,
                pageSize = SEARCH_PAGE_SIZE,
            )
            _onlineSearchState.update { current ->
                if (current.query.trim() != trimmed || current.selectedPlatform != targetPlatform) {
                    return@update current
                }
                val existingKeys = current.onlineResults.mapTo(HashSet()) { "${it.platform.name}:${it.id}" }
                val newlyAdded = nextBatch.filter { existingKeys.add("${it.platform.name}:${it.id}") }
                current.copy(
                    onlineResults = current.onlineResults + newlyAdded,
                    currentPage = nextPage,
                    isLoadingMore = false,
                    hasMoreResults = newlyAdded.isNotEmpty(),
                )
            }
        }
    }

    fun clearRecentSearchQueries() {
        _onlineSearchState.update { it.copy(recentQueries = emptyList()) }
    }

    fun refreshSearchDiscoverBoards(enabledOverride: Set<MusicPlatform>? = null) {
        discoverFetchJob?.cancel()
        val job = viewModelScope.launch {
            val enabled = enabledOverride ?: dspPreferences.enabledPlatforms.first()
            _searchDiscoverState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val boards = withTimeoutOrNull(18_000L) {
                    streamingRepository.fetchSearchDiscoverBoards(enabled)
                }
                if (boards != null) {
                    _searchDiscoverState.value = boards
                } else {
                    _searchDiscoverState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = it.errorMessage ?: "榜单加载超时，请下拉重试",
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _searchDiscoverState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = it.errorMessage ?: "榜单加载异常，请下拉重试",
                    )
                }
            } finally {
                if (discoverFetchJob === coroutineContext[Job]) {
                    _searchDiscoverState.update { cur -> if (cur.isLoading) cur.copy(isLoading = false) else cur }
                }
            }
        }
        discoverFetchJob = job
    }

    fun openRadarPlaylist(card: HomePlaylistCard) {
        _activeOnlinePlaylist.value = OnlinePlaylistViewState(
            id = card.id,
            title = card.title.replace("\n", " "),
            subtitle = card.subtitle,
            coverUrl = card.coverUrl,
            badge = card.platform.shortName,
            platform = card.platform,
            tracks = card.tracks,
            isLoading = false,
        )
    }

    fun openChartBoard(chart: ChartGridItem) {
        viewModelScope.launch {
            _activeOnlinePlaylist.value = OnlinePlaylistViewState(
                id = chart.id,
                title = chart.title,
                subtitle = chart.subtitle,
                coverUrl = chart.coverUrl,
                badge = chart.badge,
                platform = chart.platform,
                tracks = emptyList(),
                isLoading = true,
            )
            val tracks = runCatching {
                streamingRepository.fetchNeteasePlaylistTracks(chart.playlistId, 40)
            }.getOrDefault(emptyList())
            _activeOnlinePlaylist.update { cur ->
                if (cur?.id == chart.id) cur.copy(tracks = tracks, isLoading = false) else cur
            }
        }
    }

    fun openPlatformQuickPlaylists(platform: MusicPlatform) {
        viewModelScope.launch {
            _selectedQuickPlatform.value = platform
            _isLoadingPlatformPlaylists.value = true
            _platformQuickPlaylists.value = runCatching {
                streamingRepository.fetchPlatformQuickPlaylists(platform)
            }.getOrDefault(emptyList())
            _isLoadingPlatformPlaylists.value = false
        }
    }

    fun openQuickPlaylistDetail(playlist: PlatformQuickPlaylist) {
        viewModelScope.launch {
            _activeOnlinePlaylist.value = OnlinePlaylistViewState(
                id = playlist.id,
                title = playlist.title,
                subtitle = playlist.subtitle,
                coverUrl = playlist.coverUrl,
                badge = playlist.platform.displayName,
                platform = playlist.platform,
                tracks = playlist.tracks,
                isLoading = playlist.tracks.isEmpty(),
            )
            if (playlist.tracks.isEmpty()) {
                val loaded = runCatching {
                    streamingRepository.fetchQuickPlaylistTracks(playlist)
                }.getOrDefault(emptyList())
                _activeOnlinePlaylist.update { cur ->
                    if (cur?.id == playlist.id) {
                        cur.copy(
                            coverUrl = cur.coverUrl ?: loaded.firstNotNullOfOrNull { it.coverUrl },
                            tracks = loaded,
                            isLoading = false,
                        )
                    } else {
                        cur
                    }
                }
            }
        }
    }

    fun checkAppUpdates() = appUpdateManager.checkForUpdates()

    fun startGithubAppUpdate() = appUpdateManager.startGithubUpdate()

    fun cancelAppUpdateDownload() = appUpdateManager.cancelDownload()

    fun retryAppInstall() = appUpdateManager.retryInstallNow()

    fun openUnknownSourceInstallSettings() = appUpdateManager.openUnknownSourceSettings()

    fun refreshAppInstallPermissionAndResume() = appUpdateManager.refreshInstallPermissionAndResumePending()

    companion object {
        const val LOCAL_MUSIC_CARD_ID = "local_music_all"
        const val NETEASE_CLOUD_CARD_ID = StreamingPlatformRepository.NETEASE_CLOUD_PLAYLIST_ID
        const val LIKED_MUSIC_CARD_ID = "fav_all_liked"
        private const val SEARCH_PAGE_SIZE = 30

        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return PureDsfViewModel(
                        libraryRepository = container.libraryRepository,
                        lyricsDao = container.lyricsDao,
                        dspPreferences = container.dspPreferences,
                        lyricsRepository = container.lyricsRepository,
                        streamingRepository = container.streamingRepository,
                        userPlaylistStore = container.userPlaylistStore,
                        playerEngine = container.playerEngine,
                        appUpdateManager = container.appUpdateManager,
                    ) as T
                }
            }
    }
}
