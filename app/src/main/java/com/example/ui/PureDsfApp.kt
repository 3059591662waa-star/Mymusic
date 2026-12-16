package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.ui.components.AudioQualityScreen
import com.example.ui.components.DsfHeaderInspectorScreen
import com.example.ui.components.EqualizerScreen
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.PlatformLoginScreen
import com.example.ui.screens.AddTrackToPlaylistScreen
import com.example.ui.screens.CreatePlaylistScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.LyricsSearchScreen
import com.example.ui.screens.MineScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.OnlinePlaylistScreen
import com.example.ui.screens.PlatformQuickPlaylistsScreen
import com.example.ui.screens.PlatformsScreen
import com.example.ui.screens.PlaylistDetailScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShareTrackScreen
import com.example.ui.screens.TrackPickerScreen
import com.example.ui.screens.buildAuthenticQualityDisplay
import com.example.ui.theme.BlushPink
import com.example.ui.theme.PureDsfTheme

const val ROUTE_HOME = "home"
const val ROUTE_SEARCH = "search"
const val ROUTE_MINE = "mine"
const val ROUTE_PLATFORMS = "platforms"
const val ROUTE_PLATFORM_PLAYLISTS = "platform_playlists"
const val ROUTE_PLATFORM_LOGIN = "platform_login"
const val ROUTE_LIBRARY = "library"
const val ROUTE_QUEUE = "queue"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_PLAYLIST_DETAIL = "playlist_detail"
const val ROUTE_ONLINE_PLAYLIST = "online_playlist"
const val ROUTE_CREATE_PLAYLIST = "create_playlist"
const val ROUTE_TRACK_PICKER = "track_picker"
const val ROUTE_ADD_TO_PLAYLIST = "add_to_playlist"
const val ROUTE_HEADER_INSPECTOR = "header_inspector"
const val ROUTE_EQUALIZER = "equalizer"
const val ROUTE_AUDIO_QUALITY = "audio_quality"
const val ROUTE_LYRICS_SEARCH = "lyrics_search"
const val ROUTE_SHARE_TRACK = "share_track"
const val ROUTE_NOW_PLAYING = "now_playing"

private val SECONDARY_MINE_ROUTES = setOf(
    ROUTE_SETTINGS,
    ROUTE_PLATFORMS,
    ROUTE_PLATFORM_PLAYLISTS,
    ROUTE_LIBRARY,
    ROUTE_QUEUE,
    ROUTE_PLAYLIST_DETAIL,
    ROUTE_CREATE_PLAYLIST,
    ROUTE_TRACK_PICKER,
)

private val FULL_SCREEN_ROUTES = setOf(
    ROUTE_NOW_PLAYING,
    ROUTE_PLATFORM_LOGIN,
    ROUTE_PLATFORM_PLAYLISTS,
    ROUTE_ONLINE_PLAYLIST,
    ROUTE_PLAYLIST_DETAIL,
    ROUTE_CREATE_PLAYLIST,
    ROUTE_TRACK_PICKER,
    ROUTE_ADD_TO_PLAYLIST,
    ROUTE_HEADER_INSPECTOR,
    ROUTE_EQUALIZER,
    ROUTE_AUDIO_QUALITY,
    ROUTE_LYRICS_SEARCH,
    ROUTE_SHARE_TRACK,
)

private data class NavDestinationItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val NAV_ITEMS = listOf(
    NavDestinationItem(
        route = ROUTE_HOME,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_home",
    ),
    NavDestinationItem(
        route = ROUTE_SEARCH,
        labelRes = R.string.nav_search,
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search,
        testTag = "nav_search",
    ),
    NavDestinationItem(
        route = ROUTE_MINE,
        labelRes = R.string.nav_mine,
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
        testTag = "nav_mine",
    ),
)

@Composable
fun PureDsfApp(viewModel: PureDsfViewModel) {
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val dspSettings by viewModel.dspSettings.collectAsStateWithLifecycle()
    val equalizerSettings by viewModel.equalizerSettings.collectAsStateWithLifecycle()
    val playbackQuality by viewModel.playbackQuality.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val lyricsCandidates by viewModel.lyricsSearchCandidates.collectAsStateWithLifecycle()
    val isSearchingCandidates by viewModel.isSearchingLyricsCandidates.collectAsStateWithLifecycle()
    val homeFeedState by viewModel.homeFeedState.collectAsStateWithLifecycle()
    val onlineSearchState by viewModel.onlineSearchState.collectAsStateWithLifecycle()
    val accountSessions by viewModel.accountSessions.collectAsStateWithLifecycle()
    val allPlatformFavorites by viewModel.allPlatformFavorites.collectAsStateWithLifecycle()
    val favoritePlaylists by viewModel.favoritePlaylists.collectAsStateWithLifecycle()
    val customPlaylists by viewModel.customPlaylists.collectAsStateWithLifecycle()
    val searchDiscoverState by viewModel.searchDiscoverState.collectAsStateWithLifecycle()
    val activeOnlinePlaylist by viewModel.activeOnlinePlaylist.collectAsStateWithLifecycle()
    val selectedQuickPlatform by viewModel.selectedQuickPlatform.collectAsStateWithLifecycle()
    val platformQuickPlaylists by viewModel.platformQuickPlaylists.collectAsStateWithLifecycle()
    val isLoadingPlatformPlaylists by viewModel.isLoadingPlatformPlaylists.collectAsStateWithLifecycle()
    val downloadedKeys by viewModel.downloadedTrackKeys.collectAsStateWithLifecycle()
    val downloadingIds by viewModel.downloadingTrackIds.collectAsStateWithLifecycle()
    val activeLoginPlatform by viewModel.activeLoginPlatform.collectAsStateWithLifecycle()
    val qishuiLoginState by viewModel.qishuiLoginState.collectAsStateWithLifecycle()
    val activePlaylistId by viewModel.activePlaylistId.collectAsStateWithLifecycle()
    val loadingPlaylistId by viewModel.loadingPlaylistId.collectAsStateWithLifecycle()
    val trackPendingAddToPlaylist by viewModel.trackPendingAddToPlaylist.collectAsStateWithLifecycle()
    val inspectedTrack by viewModel.inspectedTrack.collectAsStateWithLifecycle()

    val bookmarkedIds = remember(allPlatformFavorites) {
        allPlatformFavorites.map { it.idKey }.toSet()
    }
    val availablePlaylistTracks = remember(allPlatformFavorites, libraryState.allTracks) {
        val onlineFavTracks = allPlatformFavorites.map {
            it.toOnlineTrackItem().toPlayableTrackEntity().copy(isFavorite = true)
        }
        (onlineFavTracks + libraryState.allTracks).distinctBy { it.uriString }
    }
    val effectivePlayerState = remember(playerState, bookmarkedIds) {
        val cur = playerState.currentTrack
        if (cur != null && cur.platformSource != null && !cur.platformTrackId.isNullOrBlank()) {
            val isFav = "${cur.platformSource}:${cur.platformTrackId}" in bookmarkedIds
            if (cur.isFavorite != isFav) {
                playerState.copy(currentTrack = cur.copy(isFavorite = isFav))
            } else {
                playerState
            }
        } else {
            playerState
        }
    }

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var requestedNotificationPermission by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* 即使未授予通知权限，音频仍可正常播放 */ },
    )

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                viewModel.importFiles(uris)
            }
        },
    )

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { treeUri ->
            treeUri?.let { viewModel.importFolder(it) }
        },
    )

    fun ensureNotificationPermission() {
        if (!requestedNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestedNotificationPermission = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(libraryState.statusMessage) {
        val msg = libraryState.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(playerState.errorMessage) {
        val err = playerState.errorMessage
        if (!err.isNullOrBlank()) {
            snackbarHostState.showSnackbar(err)
        }
    }

    PureDsfTheme(darkTheme = libraryState.useDarkTheme, dynamicColor = false) {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = backStackEntry?.destination
        val currentRoute = currentDestination?.route
        val isFullScreenRoute = currentRoute in FULL_SCREEN_ROUTES

        fun navigateTopLevel(route: String) {
            if (route == ROUTE_HOME) {
                val popped = navController.popBackStack(ROUTE_HOME, inclusive = false)
                if (!popped) {
                    navController.navigate(ROUTE_HOME) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                }
                return
            }
            if (currentRoute == route) return
            navController.navigate(route) {
                popUpTo(ROUTE_HOME) {
                    inclusive = false
                }
                launchSingleTop = true
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = if (isFullScreenRoute) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail && !isFullScreenRoute) {
                        Column {
                            if (playerState.currentTrack != null) {
                                MiniPlayerBar(
                                    playerState = playerState,
                                    onExpand = {
                                        navController.navigate(ROUTE_NOW_PLAYING) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onTogglePlayPause = {
                                        ensureNotificationPermission()
                                        viewModel.togglePlayPause()
                                    },
                                    onSkipNext = viewModel::skipNext,
                                )
                            }
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                windowInsets = WindowInsets.navigationBars,
                            ) {
                                NAV_ITEMS.forEach { item ->
                                    val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true ||
                                        (item.route == ROUTE_MINE && currentRoute in SECONDARY_MINE_ROUTES)
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTopLevel(item.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = stringResource(item.labelRes),
                                            )
                                        },
                                        label = { Text(stringResource(item.labelRes)) },
                                        modifier = Modifier.testTag(item.testTag),
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = Color(0xFF3E101D),
                                            selectedTextColor = BlushPink,
                                            indicatorColor = BlushPink,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useRail && !isFullScreenRoute) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxHeight(),
                        ) {
                            NAV_ITEMS.forEach { item ->
                                val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true ||
                                    (item.route == ROUTE_MINE && currentRoute in SECONDARY_MINE_ROUTES)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = stringResource(item.labelRes),
                                        )
                                    },
                                    label = { Text(stringResource(item.labelRes)) },
                                    modifier = Modifier.testTag(item.testTag),
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = Color(0xFF3E101D),
                                        selectedTextColor = BlushPink,
                                        indicatorColor = BlushPink,
                                    ),
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            NavHost(
                                navController = navController,
                                startDestination = ROUTE_HOME,
                                modifier = Modifier.weight(1f),
                            ) {
                                composable(ROUTE_HOME) {
                                    HomeScreen(
                                        homeFeedState = homeFeedState,
                                        bookmarkedIds = bookmarkedIds,
                                        downloadedKeys = downloadedKeys,
                                        downloadingIds = downloadingIds,
                                        onOpenSearch = { navigateTopLevel(ROUTE_SEARCH) },
                                        onRefreshFeed = { viewModel.refreshHomeFeed() },
                                        onOpenRadarPlaylist = { card ->
                                            viewModel.openRadarPlaylist(card)
                                            navController.navigate(ROUTE_ONLINE_PLAYLIST)
                                        },
                                        onPlayTrack = { track, queue ->
                                            ensureNotificationPermission()
                                            viewModel.playOnlineTrack(track, queue)
                                        },
                                        onToggleBookmark = viewModel::bookmarkOnlineTrack,
                                        onDownloadTrack = viewModel::downloadOnlineTrack,
                                        onPlayRoaming = {
                                            ensureNotificationPermission()
                                            viewModel.playRoamingMix()
                                        },
                                        onPlayHeartbeat = {
                                            ensureNotificationPermission()
                                            viewModel.playHeartbeatMix()
                                        },
                                    )
                                }

                                composable(ROUTE_SEARCH) {
                                    SearchScreen(
                                        searchState = onlineSearchState,
                                        discoverState = searchDiscoverState,
                                        bookmarkedIds = bookmarkedIds,
                                        downloadedKeys = downloadedKeys,
                                        downloadingIds = downloadingIds,
                                        onQueryChange = viewModel::updateSearchQueryOnline,
                                        onExecuteSearch = viewModel::executeUnifiedSearch,
                                        onSelectPlatform = viewModel::selectSearchPlatform,
                                        onClearRecent = viewModel::clearRecentSearchQueries,
                                        onRefreshDiscover = viewModel::refreshSearchDiscoverBoards,
                                        onOpenChartBoard = { chart ->
                                            viewModel.openChartBoard(chart)
                                            navController.navigate(ROUTE_ONLINE_PLAYLIST)
                                        },
                                        onPlayOnlineTrack = { item, queue ->
                                            ensureNotificationPermission()
                                            viewModel.playOnlineTrack(item, queue)
                                        },
                                        onAddOnlineToQueue = viewModel::addOnlineTrackToQueue,
                                        onToggleOnlineBookmark = viewModel::bookmarkOnlineTrack,
                                        onDownloadOnlineTrack = viewModel::downloadOnlineTrack,
                                        onPlayLocalTrack = { track, list ->
                                            ensureNotificationPermission()
                                            viewModel.playTrackFromList(track, list)
                                        },
                                        onAddLocalToQueue = viewModel::addToQueue,
                                    )
                                }

                                composable(ROUTE_MINE) {
                                    MineScreen(
                                        accountSessions = accountSessions,
                                        favoritePlaylists = favoritePlaylists,
                                        onOpenSettings = { navController.navigate(ROUTE_SETTINGS) },
                                        onOpenPlatforms = { navController.navigate(ROUTE_PLATFORMS) },
                                        onOpenLocalMusic = { navController.navigate(ROUTE_LIBRARY) },
                                        onOpenCreatePlaylist = { navController.navigate(ROUTE_CREATE_PLAYLIST) },
                                        onOpenPlaylistDetail = { pl ->
                                            viewModel.selectPlaylistForDetail(pl.id)
                                            navController.navigate(ROUTE_PLAYLIST_DETAIL)
                                        },
                                        onPlayPlaylist = { tracks, startIdx ->
                                            ensureNotificationPermission()
                                            viewModel.playPlaylistTracks(tracks, startIdx)
                                        },
                                        onDeletePlaylist = viewModel::deleteCustomPlaylist,
                                    )
                                }

                                composable(ROUTE_PLATFORMS) {
                                    BackHandler { navController.popBackStack() }
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        SubScreenTopBar(
                                            title = "我的音乐平台",
                                            onBack = { navController.popBackStack() },
                                        )
                                        Box(modifier = Modifier.weight(1f)) {
                                            PlatformsScreen(
                                                accountSessions = accountSessions,
                                                onLoginPlatform = { platform ->
                                                    viewModel.selectLoginPlatform(platform)
                                                    navController.navigate(ROUTE_PLATFORM_LOGIN)
                                                },
                                                onSyncPlatform = viewModel::syncPlatformFavorites,
                                                onLogoutPlatform = viewModel::logoutPlatform,
                                                onOpenPlatformPlaylists = { platform ->
                                                    viewModel.openPlatformQuickPlaylists(platform)
                                                    navController.navigate(ROUTE_PLATFORM_PLAYLISTS)
                                                },
                                            )
                                        }
                                    }
                                }

                                composable(ROUTE_PLATFORM_LOGIN) {
                                    PlatformLoginScreen(
                                        platform = activeLoginPlatform,
                                        qishuiLoginState = qishuiLoginState,
                                        onRequestQishuiQr = viewModel::requestQishuiQr,
                                        onCheckQishuiQr = {
                                            viewModel.checkQishuiQrAndLogin {
                                                navController.popBackStack()
                                            }
                                        },
                                        onBack = { navController.popBackStack() },
                                        onCompleteWithCookies = { platform, cookies ->
                                            viewModel.completeWebLogin(platform, cookies)
                                            navController.popBackStack()
                                        },
                                    )
                                }

                                composable(ROUTE_PLATFORM_PLAYLISTS) {
                                    PlatformQuickPlaylistsScreen(
                                        platform = selectedQuickPlatform,
                                        playlists = platformQuickPlaylists,
                                        isLoading = isLoadingPlatformPlaylists,
                                        onSelectPlaylist = { pl ->
                                            viewModel.openQuickPlaylistDetail(pl)
                                            navController.navigate(ROUTE_ONLINE_PLAYLIST)
                                        },
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_ONLINE_PLAYLIST) {
                                    OnlinePlaylistScreen(
                                        playlistState = activeOnlinePlaylist,
                                        bookmarkedIds = bookmarkedIds,
                                        downloadedKeys = downloadedKeys,
                                        downloadingIds = downloadingIds,
                                        onPlayTrack = { track, queue ->
                                            ensureNotificationPermission()
                                            viewModel.playOnlineTrack(track, queue)
                                        },
                                        onAddToQueue = viewModel::addOnlineTrackToQueue,
                                        onToggleBookmark = viewModel::bookmarkOnlineTrack,
                                        onDownloadTrack = viewModel::downloadOnlineTrack,
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_PLAYLIST_DETAIL) {
                                    val currentPlaylist = remember(favoritePlaylists, activePlaylistId) {
                                        favoritePlaylists.firstOrNull { it.id == activePlaylistId }
                                    }
                                    PlaylistDetailScreen(
                                        playlist = currentPlaylist,
                                        isLoadingTracks = currentPlaylist != null && loadingPlaylistId == currentPlaylist.id,
                                        currentTrackUri = playerState.currentTrack?.uriString,
                                        isPlaying = playerState.isPlaying,
                                        downloadedKeys = downloadedKeys,
                                        downloadingIds = downloadingIds,
                                        trackDownloadKey = viewModel::trackDownloadKey,
                                        onPlayPlaylist = { tracks, startIdx ->
                                            ensureNotificationPermission()
                                            viewModel.playPlaylistTracks(tracks, startIdx)
                                        },
                                        onOpenTrackPicker = { plId ->
                                            viewModel.selectPlaylistForDetail(plId)
                                            navController.navigate(ROUTE_TRACK_PICKER)
                                        },
                                        onDownloadTrack = viewModel::downloadTrack,
                                        onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_CREATE_PLAYLIST) {
                                    CreatePlaylistScreen(
                                        onConfirm = { title, desc ->
                                            viewModel.createCustomPlaylist(title, desc)
                                            navController.popBackStack()
                                        },
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_TRACK_PICKER) {
                                    val targetId = activePlaylistId
                                    TrackPickerScreen(
                                        availableTracks = availablePlaylistTracks,
                                        onPickTrack = { track ->
                                            if (!targetId.isNullOrBlank()) {
                                                viewModel.addTrackToCustomPlaylist(targetId, track)
                                            }
                                        },
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_ADD_TO_PLAYLIST) {
                                    AddTrackToPlaylistScreen(
                                        track = trackPendingAddToPlaylist ?: playerState.currentTrack,
                                        customPlaylists = customPlaylists,
                                        onSelectPlaylist = { playlistId, track ->
                                            viewModel.addTrackToCustomPlaylist(playlistId, track)
                                            viewModel.clearPendingAddToPlaylist()
                                            navController.popBackStack()
                                        },
                                        onCreatePlaylist = { name ->
                                            viewModel.createCustomPlaylist(name)
                                        },
                                        onBack = {
                                            viewModel.clearPendingAddToPlaylist()
                                            navController.popBackStack()
                                        },
                                    )
                                }

                                composable(ROUTE_SETTINGS) {
                                    BackHandler { navController.popBackStack() }
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        SubScreenTopBar(
                                            title = "设置",
                                            onBack = { navController.popBackStack() },
                                        )
                                        Box(modifier = Modifier.weight(1f)) {
                                            SettingsScreen(
                                                libraryState = libraryState,
                                                dspSettings = dspSettings,
                                                playerState = playerState,
                                                onSelectSampleRate = viewModel::setTargetSampleRate,
                                                onSelectLpfCutoff = viewModel::setLpfCutoff,
                                                onSelectFirWindow = viewModel::setFirWindowType,
                                                onSelectOutputBitFormat = viewModel::setOutputBitFormat,
                                                onSelectStereoMode = viewModel::setStereoOutputMode,
                                                onSelectBufferMode = viewModel::setAudioBufferMode,
                                                onToggleSacdGain = viewModel::setSacdGainBoost,
                                                onChangePreampGain = viewModel::setPreampGainDb,
                                                onChangeChannelBalance = viewModel::setChannelBalance,
                                                onToggleSoftLimiter = viewModel::setSoftLimiter,
                                                onToggleUsbExclusive = viewModel::setUsbExclusiveMode,
                                                onToggleAntiStutter = viewModel::setAntiStutterBuffer,
                                                onToggleBackgroundBoost = viewModel::setBackgroundThreadBoost,
                                                onRefreshOutputDevices = viewModel::refreshOutputDevices,
                                                onResetDspDefaults = viewModel::resetDspDefaults,
                                                onToggleDarkTheme = viewModel::setDarkTheme,
                                            )
                                        }
                                    }
                                }

                                composable(ROUTE_LIBRARY) {
                                    BackHandler { navController.popBackStack() }
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        SubScreenTopBar(
                                            title = "本地音乐",
                                            onBack = { navController.popBackStack() },
                                        )
                                        Box(modifier = Modifier.weight(1f)) {
                                            LibraryScreen(
                                                libraryState = libraryState,
                                                playerState = playerState,
                                                onSearchChange = viewModel::updateSearchQuery,
                                                onSelectFilter = viewModel::selectFilter,
                                                onSelectViewMode = viewModel::setViewMode,
                                                onImportFiles = {
                                                    filePickerLauncher.launch(arrayOf("*/*"))
                                                },
                                                onImportFolder = {
                                                    folderPickerLauncher.launch(null)
                                                },
                                                onPlayTrack = { track ->
                                                    ensureNotificationPermission()
                                                    viewModel.playTrackFromList(track, libraryState.filteredTracks)
                                                },
                                                onPlayAlbum = { album ->
                                                    ensureNotificationPermission()
                                                    viewModel.playAlbum(album)
                                                },
                                                onAddToQueue = viewModel::addToQueue,
                                                onToggleFavorite = viewModel::toggleFavorite,
                                                onInspectTrack = { track ->
                                                    viewModel.inspectTrack(track)
                                                    navController.navigate(ROUTE_HEADER_INSPECTOR)
                                                },
                                                onRemoveTrack = viewModel::removeTrack,
                                            )
                                        }
                                    }
                                }

                                composable(ROUTE_QUEUE) {
                                    BackHandler { navController.popBackStack() }
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        SubScreenTopBar(
                                            title = "播放队列",
                                            onBack = { navController.popBackStack() },
                                        )
                                        Box(modifier = Modifier.weight(1f)) {
                                            QueueScreen(
                                                playerState = playerState,
                                                onPlayIndex = { idx ->
                                                    ensureNotificationPermission()
                                                    viewModel.playQueueIndex(idx)
                                                },
                                                onRemoveIndex = viewModel::removeQueueIndex,
                                                onClearQueue = viewModel::clearQueue,
                                            )
                                        }
                                    }
                                }

                                composable(ROUTE_NOW_PLAYING) {
                                    val curTrack = effectivePlayerState.currentTrack
                                    val curKey = curTrack?.let { viewModel.trackDownloadKey(it) }
                                    val isCurDownloaded = curKey != null && curKey in downloadedKeys
                                    val isCurDownloading = curKey != null && curKey in downloadingIds

                                    NowPlayingScreen(
                                        playerState = effectivePlayerState,
                                        lyricsState = lyricsState,
                                        isDownloaded = isCurDownloaded,
                                        isDownloading = isCurDownloading,
                                        onDismiss = { navController.popBackStack() },
                                        onTogglePlayPause = {
                                            ensureNotificationPermission()
                                            viewModel.togglePlayPause()
                                        },
                                        onSeekTo = viewModel::seekTo,
                                        onSkipNext = viewModel::skipNext,
                                        onSkipPrevious = viewModel::skipPrevious,
                                        onToggleShuffle = viewModel::toggleShuffle,
                                        onCycleRepeat = viewModel::cycleRepeatMode,
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onInspectTrack = { track ->
                                            viewModel.inspectTrack(track)
                                            navController.navigate(ROUTE_HEADER_INSPECTOR)
                                        },
                                        onOpenEqualizer = { navController.navigate(ROUTE_EQUALIZER) },
                                        onOpenQualitySelector = { navController.navigate(ROUTE_AUDIO_QUALITY) },
                                        onOpenQueue = { navController.navigate(ROUTE_QUEUE) },
                                        onDownloadTrack = viewModel::downloadTrack,
                                        onRefreshLyrics = { viewModel.matchLyricsForCurrentTrack(forceRefresh = true) },
                                        onOpenLyricsSearch = { navController.navigate(ROUTE_LYRICS_SEARCH) },
                                        onOpenShareScreen = { navController.navigate(ROUTE_SHARE_TRACK) },
                                        onAddToPlaylist = { track ->
                                            viewModel.prepareTrackAddToPlaylist(track)
                                            navController.navigate(ROUTE_ADD_TO_PLAYLIST)
                                        },
                                    )
                                }

                                composable(ROUTE_EQUALIZER) {
                                    EqualizerScreen(
                                        equalizerSettings = equalizerSettings,
                                        dspSettings = dspSettings,
                                        onToggleEnabled = viewModel::setEqualizerEnabled,
                                        onSelectPreset = viewModel::selectEqualizerPreset,
                                        onChangeBandGain = viewModel::setEqualizerBandGain,
                                        onChangeSpatialWidening = viewModel::setEqualizerSpatialWidening,
                                        onSelectStereoMode = viewModel::setStereoOutputMode,
                                        onResetEqualizer = viewModel::resetEqualizer,
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_AUDIO_QUALITY) {
                                    val track = effectivePlayerState.currentTrack ?: inspectedTrack
                                    if (track == null) {
                                        LaunchedEffect(Unit) { navController.popBackStack() }
                                    } else {
                                        AudioQualityScreen(
                                            track = track,
                                            playerState = effectivePlayerState,
                                            currentQualityDisplay = buildAuthenticQualityDisplay(track, effectivePlayerState),
                                            selectedQuality = playbackQuality,
                                            dspSettings = dspSettings,
                                            onSelectQuality = viewModel::setPlaybackQuality,
                                            onSelectOutputBitFormat = viewModel::setOutputBitFormat,
                                            onInspectTrack = { inspected ->
                                                viewModel.inspectTrack(inspected)
                                                navController.navigate(ROUTE_HEADER_INSPECTOR)
                                            },
                                            onBack = { navController.popBackStack() },
                                        )
                                    }
                                }

                                composable(ROUTE_HEADER_INSPECTOR) {
                                    val track = inspectedTrack ?: effectivePlayerState.currentTrack
                                    if (track == null) {
                                        LaunchedEffect(Unit) { navController.popBackStack() }
                                    } else {
                                        val isCurrent = effectivePlayerState.currentTrack?.uriString == track.uriString
                                        DsfHeaderInspectorScreen(
                                            track = track,
                                            outputPcmHz = if (isCurrent) effectivePlayerState.outputPcmSampleRateHz else 0,
                                            outputBitFormat = effectivePlayerState.outputBitFormat,
                                            streamQualityLabel = if (isCurrent) effectivePlayerState.activeStreamQualityLabel else null,
                                            actualBitrateBps = if (isCurrent) effectivePlayerState.actualSourceBitrateBps else 0,
                                            actualSampleRateHz = if (isCurrent) effectivePlayerState.actualSourceSampleRateHz else 0,
                                            actualMime = if (isCurrent) effectivePlayerState.actualSourceMime else null,
                                            onBack = { navController.popBackStack() },
                                        )
                                    }
                                }

                                composable(ROUTE_LYRICS_SEARCH) {
                                    val cur = effectivePlayerState.currentTrack
                                    LyricsSearchScreen(
                                        initialTitle = cur?.title.orEmpty(),
                                        initialArtist = cur?.artist.orEmpty(),
                                        candidates = lyricsCandidates,
                                        isSearching = isSearchingCandidates,
                                        onSearchCandidates = viewModel::searchLyricsCandidates,
                                        onDirectMatch = { title, artist ->
                                            viewModel.matchLyricsWithCustomQuery(title, artist)
                                            navController.popBackStack()
                                        },
                                        onSelectCandidate = { cand ->
                                            viewModel.applyLyricsCandidate(cand)
                                            navController.popBackStack()
                                        },
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_SHARE_TRACK) {
                                    val cur = effectivePlayerState.currentTrack
                                    val qualityLabel = if (cur != null) {
                                        buildAuthenticQualityDisplay(cur, effectivePlayerState)
                                    } else {
                                        "Hi-Res Audio"
                                    }
                                    ShareTrackScreen(
                                        track = cur,
                                        qualityLabel = qualityLabel,
                                        lyricsState = lyricsState,
                                        positionMs = effectivePlayerState.positionMs,
                                        onBack = { navController.popBackStack() },
                                    )
                                }
                            }

                            if (useRail && !isFullScreenRoute && playerState.currentTrack != null) {
                                MiniPlayerBar(
                                    playerState = playerState,
                                    onExpand = {
                                        navController.navigate(ROUTE_NOW_PLAYING) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onTogglePlayPause = {
                                        ensureNotificationPermission()
                                        viewModel.togglePlayPause()
                                    },
                                    onSkipNext = viewModel::skipNext,
                                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubScreenTopBar(
    title: String,
    onBack: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("subscreen_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
