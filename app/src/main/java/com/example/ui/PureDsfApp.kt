package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import java.io.File
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.DsfTrackEntity
import com.example.data.MusicPlatform
import com.example.data.downloadQualityOptionsForPlatform
import com.example.dsf.PlaybackQualityPreference
import com.example.ui.components.AppIcons
import com.example.ui.components.AudioQualityScreen
import com.example.ui.components.DsfHeaderInspectorContent
import com.example.ui.components.DsfHeaderInspectorScreen
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.PlatformBrandIcon
import com.example.ui.components.PlatformLoginScreen
import com.example.ui.components.dsfHeaderInspectorTitle
import androidx.compose.ui.graphics.RectangleShape
import com.example.ui.screens.AudioSettingsScreen
import com.example.ui.screens.CreatePlaylistScreen
import com.example.ui.screens.EocoEqScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.LyricsSearchContent
import com.example.ui.screens.MineScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.OnlinePlaylistScreen
import com.example.ui.screens.PlatformQuickPlaylistsScreen
import com.example.ui.screens.PlatformsScreen
import com.example.ui.screens.PlaylistDetailScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShareTrackContent
import com.example.ui.screens.TrackPickerScreen
import com.example.ui.screens.buildAuthenticQualityDisplay
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.PureDsfTheme

const val ROUTE_HOME = "home"
const val ROUTE_SEARCH = "search"
const val ROUTE_MINE = "mine"
const val ROUTE_PLATFORMS = "platforms"
const val ROUTE_PLATFORM_PLAYLISTS = "platform_playlists"
const val ROUTE_PLATFORM_LOGIN = "platform_login"
const val ROUTE_LIBRARY = "library"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_PLAYLIST_DETAIL = "playlist_detail"
const val ROUTE_ONLINE_PLAYLIST = "online_playlist"
const val ROUTE_CREATE_PLAYLIST = "create_playlist"
const val ROUTE_TRACK_PICKER = "track_picker"
const val ROUTE_HEADER_INSPECTOR = "header_inspector"
const val ROUTE_EQUALIZER = "equalizer"
const val ROUTE_AUDIO_SETTINGS = "audio_settings"
const val ROUTE_AUDIO_QUALITY = "audio_quality"
const val ROUTE_NOW_PLAYING = "now_playing"

private val TOP_LEVEL_ROUTES = setOf(
    ROUTE_HOME,
    ROUTE_SEARCH,
    ROUTE_MINE,
)

private val SECONDARY_MINE_ROUTES = setOf(
    ROUTE_SETTINGS,
    ROUTE_AUDIO_SETTINGS,
    ROUTE_PLATFORMS,
    ROUTE_PLATFORM_PLAYLISTS,
    ROUTE_LIBRARY,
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
    ROUTE_HEADER_INSPECTOR,
    ROUTE_EQUALIZER,
    ROUTE_AUDIO_SETTINGS,
    ROUTE_AUDIO_QUALITY,
)

private val MINI_PLAYER_VISIBLE_ROUTES = setOf(
    ROUTE_HOME,
    ROUTE_SEARCH,
    ROUTE_MINE,
    ROUTE_SETTINGS,
    ROUTE_PLATFORMS,
    ROUTE_PLATFORM_PLAYLISTS,
    ROUTE_ONLINE_PLAYLIST,
    ROUTE_PLAYLIST_DETAIL,
    ROUTE_LIBRARY,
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

private enum class NowPlayingOverlayType {
    QUEUE,
    INSPECT,
    LYRICS_SEARCH,
    SHARE,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PureDsfApp(viewModel: PureDsfViewModel) {
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val dspSettings by viewModel.dspSettings.collectAsStateWithLifecycle()
    val eocoEqSettings by viewModel.eocoEqSettings.collectAsStateWithLifecycle()
    val playbackQuality by viewModel.playbackQuality.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val lyricsCandidates by viewModel.lyricsSearchCandidates.collectAsStateWithLifecycle()
    val isSearchingCandidates by viewModel.isSearchingLyricsCandidates.collectAsStateWithLifecycle()
    val homeFeedState by viewModel.homeFeedState.collectAsStateWithLifecycle()
    val onlineSearchState by viewModel.onlineSearchState.collectAsStateWithLifecycle()
    val accountSessions by viewModel.accountSessions.collectAsStateWithLifecycle()
    val enabledPlatforms by viewModel.enabledPlatforms.collectAsStateWithLifecycle()
    val allPlatformFavorites by viewModel.allPlatformFavorites.collectAsStateWithLifecycle()
    val favoritePlaylists by viewModel.favoritePlaylists.collectAsStateWithLifecycle()
    val searchDiscoverState by viewModel.searchDiscoverState.collectAsStateWithLifecycle()
    val activeOnlinePlaylist by viewModel.activeOnlinePlaylist.collectAsStateWithLifecycle()
    val selectedQuickPlatform by viewModel.selectedQuickPlatform.collectAsStateWithLifecycle()
    val platformQuickPlaylists by viewModel.platformQuickPlaylists.collectAsStateWithLifecycle()
    val isLoadingPlatformPlaylists by viewModel.isLoadingPlatformPlaylists.collectAsStateWithLifecycle()
    val downloadedKeys by viewModel.downloadedTrackKeys.collectAsStateWithLifecycle()
    val downloadingIds by viewModel.downloadingTrackIds.collectAsStateWithLifecycle()
    val pendingDownloadTrack by viewModel.pendingDownloadTrack.collectAsStateWithLifecycle()
    val activeLoginPlatform by viewModel.activeLoginPlatform.collectAsStateWithLifecycle()
    val libresodaLoginState by viewModel.libresodaLoginState.collectAsStateWithLifecycle()
    val activePlaylistId by viewModel.activePlaylistId.collectAsStateWithLifecycle()
    val loadingPlaylistId by viewModel.loadingPlaylistId.collectAsStateWithLifecycle()
    val inspectedTrack by viewModel.inspectedTrack.collectAsStateWithLifecycle()
    val desktopLyricsEnabled by viewModel.desktopLyricsEnabled.collectAsStateWithLifecycle()
    val desktopLyricsLocked by viewModel.desktopLyricsLocked.collectAsStateWithLifecycle()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()
    val expiredPlatformsPrompt by viewModel.expiredPlatformsPrompt.collectAsStateWithLifecycle()
    val isRefreshingMine by viewModel.isRefreshingMine.collectAsStateWithLifecycle()
    val lightBackgroundPreset by viewModel.lightBackgroundPreset.collectAsStateWithLifecycle()
    val lightBackgroundImagePath by viewModel.lightBackgroundImagePath.collectAsStateWithLifecycle()
    val hasCustomLightBackdrop = !libraryState.useDarkTheme &&
        !lightBackgroundImagePath.isNullOrBlank() &&
        File(lightBackgroundImagePath!!).exists()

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

    val lightBgPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.setLightBackgroundImage(uri)
            }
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

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = currentDestination?.route
    val isFullScreenRoute = currentRoute in FULL_SCREEN_ROUTES
    val showMiniPlayer = currentRoute in MINI_PLAYER_VISIBLE_ROUTES

    PureDsfTheme(
        darkTheme = libraryState.useDarkTheme,
        lightBackgroundPreset = lightBackgroundPreset,
        hasLightBackgroundImage = hasCustomLightBackdrop,
        forceDarkSystemBars = currentRoute == ROUTE_NOW_PLAYING,
        dynamicColor = false,
    ) {
        fun openNowPlaying() {
            navController.navigate(ROUTE_NOW_PLAYING) {
                launchSingleTop = true
            }
        }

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

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (libraryState.useDarkTheme) {
                        MaterialTheme.colorScheme.background
                    } else {
                        Color(lightBackgroundPreset.bgHex)
                    },
                ),
        ) {
            if (hasCustomLightBackdrop) {
                AsyncImage(
                    model = File(lightBackgroundImagePath!!),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(lightBackgroundPreset.bgHex).copy(alpha = 0.25f)),
                )
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 728.dp

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = if (isFullScreenRoute) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!useRail && (!isFullScreenRoute || showMiniPlayer)) {
                            Column {
                                AnimatedVisibility(
                                    visible = showMiniPlayer,
                                    enter = slideInVertically(tween(220)) { it } + fadeIn(tween(200)),
                                    exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(160)),
                                ) {
                                    MiniPlayerBar(
                                        playerState = effectivePlayerState,
                                        onExpand = {
                                            if (effectivePlayerState.currentTrack != null) {
                                                openNowPlaying()
                                            } else {
                                                ensureNotificationPermission()
                                                if (viewModel.playFirstAvailableOrQueue()) {
                                                    openNowPlaying()
                                                }
                                            }
                                        },
                                        onTogglePlayPause = {
                                            ensureNotificationPermission()
                                            if (effectivePlayerState.currentTrack != null) {
                                                viewModel.togglePlayPause()
                                            } else {
                                                viewModel.playFirstAvailableOrQueue()
                                            }
                                        },
                                        onSkipNext = viewModel::skipNext,
                                        modifier = if (isFullScreenRoute) Modifier.navigationBarsPadding() else Modifier,
                                    )
                                }
                                AnimatedVisibility(
                                    visible = !isFullScreenRoute,
                                    enter = fadeIn(tween(180)),
                                    exit = fadeOut(tween(140)),
                                ) {
                                    NavigationBar(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        windowInsets = WindowInsets.navigationBars,
                                    ) {
                                        NAV_ITEMS.forEach { item ->
                                            val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true ||
                                                (item.route == ROUTE_MINE && currentRoute in SECONDARY_MINE_ROUTES)
                                            val itemColor by animateColorAsState(
                                                targetValue = if (selected) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                                                animationSpec = tween(180),
                                                label = "bottom_tab_color",
                                            )
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .defaultMinSize(minHeight = 64.dp)
                                                    .minimumInteractiveComponentSize()
                                                    .semantics { this.selected = selected }
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null,
                                                        role = Role.Tab,
                                                        onClick = { navigateTopLevel(item.route) },
                                                    )
                                                    .padding(vertical = 8.dp)
                                                    .testTag(item.testTag),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center,
                                            ) {
                                                Icon(
                                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                    contentDescription = stringResource(item.labelRes),
                                                    tint = itemColor,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                                Spacer(modifier = Modifier.height(3.dp))
                                                Text(
                                                    text = stringResource(item.labelRes),
                                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = itemColor,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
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
                                val itemColor by animateColorAsState(
                                    targetValue = if (selected) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                                    animationSpec = tween(180),
                                    label = "rail_tab_color",
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 56.dp)
                                        .minimumInteractiveComponentSize()
                                        .semantics { this.selected = selected }
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Tab,
                                            onClick = { navigateTopLevel(item.route) },
                                        )
                                        .padding(vertical = 8.dp)
                                        .testTag(item.testTag),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes),
                                        tint = itemColor,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = stringResource(item.labelRes),
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = itemColor,
                                        maxLines = 1,
                                    )
                                }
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
                                enterTransition = {
                                    val from = initialState.destination.route
                                    val to = targetState.destination.route
                                    when {
                                        from in TOP_LEVEL_ROUTES && to in TOP_LEVEL_ROUTES ->
                                            fadeIn(tween(150))
                                        to == ROUTE_NOW_PLAYING ->
                                            slideInVertically(
                                                spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMediumLow,
                                                ),
                                            ) { it } + fadeIn(tween(220))
                                        else ->
                                            slideInHorizontally(
                                                spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMediumLow,
                                                ),
                                            ) { it } + fadeIn(tween(200))
                                    }
                                },
                                exitTransition = {
                                    val from = initialState.destination.route
                                    val to = targetState.destination.route
                                    when {
                                        from in TOP_LEVEL_ROUTES && to in TOP_LEVEL_ROUTES ->
                                            fadeOut(tween(120))
                                        to == ROUTE_NOW_PLAYING ->
                                            fadeOut(tween(180))
                                        else ->
                                            slideOutHorizontally(tween(220)) { -it / 5 } + fadeOut(tween(180))
                                    }
                                },
                                popEnterTransition = {
                                    val from = initialState.destination.route
                                    val to = targetState.destination.route
                                    when {
                                        from in TOP_LEVEL_ROUTES && to in TOP_LEVEL_ROUTES ->
                                            fadeIn(tween(150))
                                        from == ROUTE_NOW_PLAYING ->
                                            fadeIn(tween(200))
                                        else ->
                                            slideInHorizontally(tween(240)) { -it / 5 } + fadeIn(tween(200))
                                    }
                                },
                                popExitTransition = {
                                    val from = initialState.destination.route
                                    val to = targetState.destination.route
                                    when {
                                        from in TOP_LEVEL_ROUTES && to in TOP_LEVEL_ROUTES ->
                                            fadeOut(tween(120))
                                        from == ROUTE_NOW_PLAYING ->
                                            slideOutVertically(
                                                spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMediumLow,
                                                ),
                                            ) { it } + fadeOut(tween(200))
                                        else ->
                                            slideOutHorizontally(tween(240)) { it } + fadeOut(tween(180))
                                    }
                                },
                            ) {
                                composable(ROUTE_HOME) {
                                    HomeScreen(
                                        homeFeedState = homeFeedState,
                                        bookmarkedIds = bookmarkedIds,
                                        downloadedKeys = downloadedKeys,
                                        downloadingIds = downloadingIds,
                                        onRefreshFeed = { viewModel.refreshHomeFeed() },
                                        onOpenRadarPlaylist = { card ->
                                            viewModel.openRadarPlaylist(card)
                                            navController.navigate(ROUTE_ONLINE_PLAYLIST)
                                        },
                                        onPlayTrack = { track, queue ->
                                            ensureNotificationPermission()
                                            viewModel.playOnlineTrack(track, queue)
                                            openNowPlaying()
                                        },
                                        onToggleBookmark = viewModel::bookmarkOnlineTrack,
                                        onDownloadTrack = viewModel::downloadOnlineTrack,
                                        onPlayRoaming = {
                                            ensureNotificationPermission()
                                            viewModel.playRoamingMix()
                                            if (viewModel.playerState.value.currentTrack != null) {
                                                openNowPlaying()
                                            }
                                        },
                                        onPlayHeartbeat = {
                                            ensureNotificationPermission()
                                            viewModel.playHeartbeatMix()
                                            if (viewModel.playerState.value.currentTrack != null) {
                                                openNowPlaying()
                                            }
                                        },
                                    )
                                }

                                composable(ROUTE_SEARCH) {
                                    SearchScreen(
                                        searchState = onlineSearchState,
                                        discoverState = searchDiscoverState,
                                        enabledPlatforms = enabledPlatforms,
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
                                        onOpenQuickPlaylist = { pl ->
                                            viewModel.openQuickPlaylistDetail(pl)
                                            navController.navigate(ROUTE_ONLINE_PLAYLIST)
                                        },
                                        onPlayOnlineTrack = { item, queue ->
                                            ensureNotificationPermission()
                                            viewModel.playOnlineTrack(item, queue)
                                            openNowPlaying()
                                        },
                                        onAddOnlineToQueue = viewModel::addOnlineTrackToQueue,
                                        onToggleOnlineBookmark = viewModel::bookmarkOnlineTrack,
                                        onDownloadOnlineTrack = viewModel::downloadOnlineTrack,
                                    )
                                }

                                composable(ROUTE_MINE) {
                                    MineScreen(
                                        accountSessions = accountSessions,
                                        favoritePlaylists = favoritePlaylists,
                                        isRefreshing = isRefreshingMine,
                                        onRefreshPlaylists = viewModel::refreshMinePlaylists,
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
                                            if (tracks.isNotEmpty()) {
                                                openNowPlaying()
                                            }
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
                                                enabledPlatforms = enabledPlatforms,
                                                onTogglePlatformEnabled = viewModel::setPlatformEnabled,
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
                                                onCheckSessionsValidity = {
                                                    viewModel.validateAllPlatformSessions(
                                                        showPromptOnExpire = true,
                                                        showValidFeedback = true,
                                                    )
                                                },
                                            )
                                        }
                                    }
                                }

                                composable(ROUTE_PLATFORM_LOGIN) {
                                    PlatformLoginScreen(
                                        platform = activeLoginPlatform,
                                        libresodaLoginState = libresodaLoginState,
                                        onRequestLibresodaQr = viewModel::requestLibresodaQr,
                                        onCheckLibresodaQr = {
                                            viewModel.checkLibresodaQrAndLogin {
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
                                            openNowPlaying()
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
                                            if (tracks.isNotEmpty()) {
                                                openNowPlaying()
                                            }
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
                                                eocoEqSettings = eocoEqSettings,
                                                onOpenEocoEq = { navController.navigate(ROUTE_EQUALIZER) },
                                                onOpenAudioSettings = { navController.navigate(ROUTE_AUDIO_SETTINGS) },
                                                desktopLyricsEnabled = desktopLyricsEnabled,
                                                onToggleDesktopLyrics = viewModel::setDesktopLyricsEnabled,
                                                desktopLyricsLocked = desktopLyricsLocked,
                                                onToggleDesktopLyricsLocked = viewModel::setDesktopLyricsLocked,
                                                cacheSizeBytes = cacheSizeBytes,
                                                onRefreshCacheSize = viewModel::refreshCacheSize,
                                                onClearAppCache = viewModel::clearAppCache,
                                                onToggleUsbExclusive = viewModel::setUsbExclusiveMode,
                                                onToggleAntiStutter = viewModel::setAntiStutterBuffer,
                                                onToggleBackgroundBoost = viewModel::setBackgroundThreadBoost,
                                                onSelectAudioFocusMode = viewModel::setAudioFocusMode,
                                                onToggleDarkTheme = viewModel::setDarkTheme,
                                                lightBackgroundPreset = lightBackgroundPreset,
                                                lightBackgroundImagePath = lightBackgroundImagePath,
                                                onSelectLightBackgroundPreset = viewModel::setLightBackgroundPreset,
                                                onPickLightBackgroundImage = {
                                                    lightBgPickerLauncher.launch(
                                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                                    )
                                                },
                                                onClearLightBackgroundImage = { viewModel.setLightBackgroundImage(null) },
                                            )
                                        }
                                    }
                                }

                                composable(ROUTE_AUDIO_SETTINGS) {
                                    AudioSettingsScreen(
                                        dspSettings = dspSettings,
                                        playerState = effectivePlayerState,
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
                                        onRefreshOutputDevices = viewModel::refreshOutputDevices,
                                        onResetDspDefaults = viewModel::resetDspDefaults,
                                        onBack = { navController.popBackStack() },
                                    )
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
                                                    openNowPlaying()
                                                },
                                                onPlayAlbum = { album ->
                                                    ensureNotificationPermission()
                                                    viewModel.playAlbum(album)
                                                    if (album.tracks.isNotEmpty()) {
                                                        openNowPlaying()
                                                    }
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

                                composable(ROUTE_NOW_PLAYING) {
                                    val curTrack = effectivePlayerState.currentTrack
                                    val curKey = curTrack?.let { viewModel.trackDownloadKey(it) }
                                    val isCurDownloaded = curKey != null && curKey in downloadedKeys
                                    val isCurDownloading = curKey != null && curKey in downloadingIds
                                    var activeOverlay by remember { mutableStateOf<NowPlayingOverlayType?>(null) }
                                    var overlayInspectTrack by remember { mutableStateOf<DsfTrackEntity?>(null) }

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
                                        onCycleRepeat = viewModel::cycleRepeatMode,
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onInspectTrack = { track ->
                                            viewModel.inspectTrack(track)
                                            overlayInspectTrack = track
                                            activeOverlay = NowPlayingOverlayType.INSPECT
                                        },
                                        onOpenQualitySelector = { navController.navigate(ROUTE_AUDIO_QUALITY) },
                                        onOpenQueue = { activeOverlay = NowPlayingOverlayType.QUEUE },
                                        onDownloadTrack = viewModel::downloadTrack,
                                        onRefreshLyrics = { viewModel.matchLyricsForCurrentTrack(forceRefresh = true) },
                                        onOpenLyricsSearch = { activeOverlay = NowPlayingOverlayType.LYRICS_SEARCH },
                                        onOpenShareScreen = { activeOverlay = NowPlayingOverlayType.SHARE },
                                    )

                                    activeOverlay?.let { overlay ->
                                        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                                        val inspectTarget = overlayInspectTrack ?: curTrack
                                        val overlayTitle = when (overlay) {
                                            NowPlayingOverlayType.QUEUE -> "播放队列 (${effectivePlayerState.queue.size})"
                                            NowPlayingOverlayType.INSPECT -> inspectTarget?.let { dsfHeaderInspectorTitle(it) } ?: "音频参数"
                                            NowPlayingOverlayType.LYRICS_SEARCH -> "手动搜索联网歌词"
                                            NowPlayingOverlayType.SHARE -> "分享歌曲"
                                        }
                                        ModalBottomSheet(
                                            onDismissRequest = { activeOverlay = null },
                                            sheetState = sheetState,
                                            shape = RectangleShape,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = 20.dp),
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 20.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Text(
                                                        text = overlayTitle,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.weight(1f),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    if (overlay == NowPlayingOverlayType.QUEUE && effectivePlayerState.queue.isNotEmpty()) {
                                                        TextButton(
                                                            onClick = viewModel::clearQueue,
                                                            modifier = Modifier.testTag("queue_overlay_clear_button"),
                                                        ) {
                                                            Text("清空", color = BlushPink)
                                                        }
                                                    }
                                                    IconButton(
                                                        onClick = { activeOverlay = null },
                                                        modifier = Modifier
                                                            .minimumInteractiveComponentSize()
                                                            .testTag("now_playing_overlay_close"),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Close,
                                                            contentDescription = "关闭悬浮窗",
                                                        )
                                                    }
                                                }

                                                when (overlay) {
                                                    NowPlayingOverlayType.QUEUE -> {
                                                        QueueScreen(
                                                            playerState = effectivePlayerState,
                                                            onPlayIndex = { idx ->
                                                                ensureNotificationPermission()
                                                                viewModel.playQueueIndex(idx)
                                                            },
                                                            onRemoveIndex = viewModel::removeQueueIndex,
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .heightIn(min = 240.dp, max = 480.dp),
                                                        )
                                                    }

                                                    NowPlayingOverlayType.INSPECT -> {
                                                        if (inspectTarget != null) {
                                                            val isCurrent = effectivePlayerState.currentTrack?.uriString == inspectTarget.uriString
                                                            DsfHeaderInspectorContent(
                                                                track = inspectTarget,
                                                                outputPcmHz = if (isCurrent) effectivePlayerState.outputPcmSampleRateHz else 0,
                                                                outputBitFormat = effectivePlayerState.outputBitFormat,
                                                                streamQualityLabel = if (isCurrent) effectivePlayerState.activeStreamQualityLabel else null,
                                                                actualBitrateBps = if (isCurrent) effectivePlayerState.actualSourceBitrateBps else 0,
                                                                actualSampleRateHz = if (isCurrent) effectivePlayerState.actualSourceSampleRateHz else 0,
                                                                actualMime = if (isCurrent) effectivePlayerState.actualSourceMime else null,
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .heightIn(max = 500.dp)
                                                                    .padding(horizontal = 20.dp, vertical = 8.dp),
                                                            )
                                                        }
                                                    }

                                                    NowPlayingOverlayType.LYRICS_SEARCH -> {
                                                        var searchTitle by remember(curTrack?.uriString) {
                                                            mutableStateOf(curTrack?.title.orEmpty())
                                                        }
                                                        var searchArtist by remember(curTrack?.uriString) {
                                                            mutableStateOf(curTrack?.artist.orEmpty())
                                                        }
                                                        LyricsSearchContent(
                                                            title = searchTitle,
                                                            onTitleChange = { searchTitle = it },
                                                            artist = searchArtist,
                                                            onArtistChange = { searchArtist = it },
                                                            candidates = lyricsCandidates,
                                                            isSearching = isSearchingCandidates,
                                                            onSearchCandidates = {
                                                                viewModel.searchLyricsCandidates(searchTitle, searchArtist)
                                                            },
                                                            onSelectCandidate = { cand ->
                                                                viewModel.applyLyricsCandidate(cand)
                                                                activeOverlay = null
                                                            },
                                                            showInlineApplyButton = true,
                                                            onDirectMatch = {
                                                                viewModel.matchLyricsWithCustomQuery(searchTitle, searchArtist)
                                                                activeOverlay = null
                                                            },
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = 20.dp, vertical = 8.dp),
                                                        )
                                                    }

                                                    NowPlayingOverlayType.SHARE -> {
                                                        val qualityLabel = if (curTrack != null) {
                                                            buildAuthenticQualityDisplay(curTrack, effectivePlayerState)
                                                        } else {
                                                            "Hi-Res Audio"
                                                        }
                                                        ShareTrackContent(
                                                            track = curTrack,
                                                            qualityLabel = qualityLabel,
                                                            lyricsState = lyricsState,
                                                            positionMs = effectivePlayerState.positionMs,
                                                            onClose = { activeOverlay = null },
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .heightIn(max = 500.dp)
                                                                .verticalScroll(rememberScrollState())
                                                                .padding(horizontal = 20.dp, vertical = 8.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                composable(ROUTE_EQUALIZER) {
                                    EocoEqScreen(
                                        eocoEqSettings = eocoEqSettings,
                                        dspSettings = dspSettings,
                                        onToggleEnabled = viewModel::setEocoEqEnabled,
                                        onSelectPreset = viewModel::selectEocoEqPreset,
                                        onChangeBandGain = viewModel::setEocoEqBandGain,
                                        onChangePreamp = viewModel::setEocoEqPreamp,
                                        onChangeBassBoost = viewModel::setEocoEqBassBoost,
                                        onChangeClarityBoost = viewModel::setEocoEqClarityBoost,
                                        onChangeSpatialWidening = viewModel::setEocoEqSpatialWidening,
                                        onSelectStereoMode = viewModel::setStereoOutputMode,
                                        onResetEocoEq = viewModel::resetEocoEq,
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
                            }

                            AnimatedVisibility(
                                visible = useRail && showMiniPlayer,
                                enter = slideInVertically(tween(220)) { it } + fadeIn(tween(200)),
                                exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(160)),
                            ) {
                                MiniPlayerBar(
                                    playerState = effectivePlayerState,
                                    onExpand = {
                                        if (effectivePlayerState.currentTrack != null) {
                                            openNowPlaying()
                                        } else {
                                            ensureNotificationPermission()
                                            if (viewModel.playFirstAvailableOrQueue()) {
                                                openNowPlaying()
                                            }
                                        }
                                    },
                                    onTogglePlayPause = {
                                        ensureNotificationPermission()
                                        if (effectivePlayerState.currentTrack != null) {
                                            viewModel.togglePlayPause()
                                        } else {
                                            viewModel.playFirstAvailableOrQueue()
                                        }
                                    },
                                    onSkipNext = viewModel::skipNext,
                                    modifier = if (isFullScreenRoute) {
                                        Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                                    } else {
                                        Modifier
                                    },
                                )
                            }
                        }
                    }
                }
            }

            pendingDownloadTrack?.let { downloadTarget ->
                DownloadQualityPickerSheet(
                    track = downloadTarget,
                    defaultQuality = playbackQuality,
                    onSelectQuality = { quality ->
                        viewModel.confirmDownloadTrack(downloadTarget, quality)
                    },
                    onDismiss = viewModel::dismissDownloadQualityPicker,
                )
            }

            if (expiredPlatformsPrompt.isNotEmpty()) {
                val names = expiredPlatformsPrompt.joinToString("、") { it.displayName }
                val primaryExpired = expiredPlatformsPrompt.first()
                AlertDialog(
                    onDismissRequest = viewModel::dismissExpiredPlatformPrompt,
                    title = { Text("平台登录已失效", fontWeight = FontWeight.Bold) },
                    text = {
                        Text(
                            text = "$names 登录已失效，是否重新登录？",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                viewModel.dismissExpiredPlatformPrompt()
                                viewModel.selectLoginPlatform(primaryExpired)
                                navController.navigate(ROUTE_PLATFORM_LOGIN) {
                                    launchSingleTop = true
                                }
                            },
                            modifier = Modifier.testTag("expired_relogin_confirm_button"),
                        ) {
                            Text("重新登录")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = viewModel::dismissExpiredPlatformPrompt,
                            modifier = Modifier.testTag("expired_relogin_dismiss_button"),
                        ) {
                            Text("稍后")
                        }
                    },
                )
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadQualityPickerSheet(
    track: DsfTrackEntity,
    defaultQuality: PlaybackQualityPreference,
    onSelectQuality: (PlaybackQualityPreference) -> Unit,
    onDismiss: () -> Unit,
) {
    val platform = remember(track.platformSource) {
        track.platformSource?.let { name -> runCatching { MusicPlatform.valueOf(name) }.getOrNull() }
    }
    val options = remember(platform) { downloadQualityOptionsForPlatform(platform) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RectangleShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (platform != null) {
                    PlatformBrandIcon(platform = platform, size = 28.dp)
                } else {
                    Icon(
                        imageVector = AppIcons.Download,
                        contentDescription = null,
                        tint = BlushPink,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "选择下载音质",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${track.title} · ${track.artist}" + (platform?.let { "（${it.displayName}）" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            options.forEach { option ->
                val isRecommended = option.preference == defaultQuality
                Surface(
                    onClick = { onSelectQuality(option.preference) },
                    shape = RectangleShape,
                    color = if (isRecommended) {
                        BlushPink.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    border = BorderStroke(
                        width = if (isRecommended) 1.2.dp else 1.dp,
                        color = if (isRecommended) BlushPink.copy(alpha = 0.72f) else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("download_quality_option_${option.preference.name.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isRecommended) BlushPink else MaterialTheme.colorScheme.onSurface,
                                )
                                Surface(
                                    shape = RectangleShape,
                                    color = if (isRecommended) BlushPink.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Text(
                                        text = option.badge,
                                        style = MonoBadgeStyle,
                                        color = if (isRecommended) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = option.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = AppIcons.Download,
                            contentDescription = "下载 ${option.title}",
                            tint = if (isRecommended) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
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
