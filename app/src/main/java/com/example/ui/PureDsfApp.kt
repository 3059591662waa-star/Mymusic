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
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import android.widget.FrameLayout
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.example.data.VipSwitchPromptState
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
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AppearanceSettingsScreen
import com.example.ui.screens.AudioSettingsScreen
import com.example.ui.screens.CacheSettingsScreen
import com.example.ui.screens.CreatePlaylistScreen
import com.example.ui.screens.DesktopLyricsSettingsScreen
import com.example.ui.screens.DsdSettingsScreen
import com.example.ui.screens.EocoEqScreen
import com.example.ui.screens.HardwareSettingsScreen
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
const val ROUTE_DSD_SETTINGS = "dsd_settings"
const val ROUTE_HARDWARE_SETTINGS = "hardware_settings"
const val ROUTE_DESKTOP_LYRICS_SETTINGS = "desktop_lyrics_settings"
const val ROUTE_APPEARANCE_SETTINGS = "appearance_settings"
const val ROUTE_CACHE_SETTINGS = "cache_settings"
const val ROUTE_ABOUT = "about"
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
    ROUTE_DSD_SETTINGS,
    ROUTE_HARDWARE_SETTINGS,
    ROUTE_DESKTOP_LYRICS_SETTINGS,
    ROUTE_APPEARANCE_SETTINGS,
    ROUTE_CACHE_SETTINGS,
    ROUTE_ABOUT,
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
    ROUTE_DSD_SETTINGS,
    ROUTE_HARDWARE_SETTINGS,
    ROUTE_DESKTOP_LYRICS_SETTINGS,
    ROUTE_APPEARANCE_SETTINGS,
    ROUTE_CACHE_SETTINGS,
    ROUTE_ABOUT,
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
    val testTag: String,
)

private val NAV_ITEMS = listOf(
    NavDestinationItem(
        route = ROUTE_HOME,
        labelRes = R.string.nav_home,
        testTag = "nav_home",
    ),
    NavDestinationItem(
        route = ROUTE_SEARCH,
        labelRes = R.string.nav_search,
        testTag = "nav_search",
    ),
    NavDestinationItem(
        route = ROUTE_MINE,
        labelRes = R.string.nav_mine,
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
    val desktopLyricsColorArgb by viewModel.desktopLyricsColorArgb.collectAsStateWithLifecycle()
    val cacheBreakdown by viewModel.cacheBreakdown.collectAsStateWithLifecycle()
    val expiredPlatformsPrompt by viewModel.expiredPlatformsPrompt.collectAsStateWithLifecycle()
    val forceCleanAppleRelogin by viewModel.forceCleanAppleRelogin.collectAsStateWithLifecycle()
    val isRefreshingMine by viewModel.isRefreshingMine.collectAsStateWithLifecycle()
    val lightBackgroundPreset by viewModel.lightBackgroundPreset.collectAsStateWithLifecycle()
    val lightBackgroundCustomColorArgb by viewModel.lightBackgroundCustomColorArgb.collectAsStateWithLifecycle()
    val lightBackgroundImagePath by viewModel.lightBackgroundImagePath.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val hasCustomLightBackdrop = !libraryState.useDarkTheme &&
        !lightBackgroundImagePath.isNullOrBlank() &&
        File(lightBackgroundImagePath!!).exists()
    val resolvedLightBgColor = lightBackgroundCustomColorArgb?.let {
        Color(it or 0xFF000000.toInt())
    } ?: Color(lightBackgroundPreset.bgHex)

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
        lightBackgroundCustomColorArgb = lightBackgroundCustomColorArgb,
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
                        resolvedLightBgColor
                    },
                ),
        ) {
            // Hardware-accelerated window-attached 1dp host container for Apple Music DRM WebView playback
            AndroidView(
                modifier = Modifier
                    .size(1.dp)
                    .alpha(0f),
                factory = { ctx ->
                    FrameLayout(ctx).also { viewModel.attachAppleWebHostContainer(it) }
                },
                onRelease = {
                    viewModel.attachAppleWebHostContainer(null)
                },
            )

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
                        .background(resolvedLightBgColor.copy(alpha = 0.25f)),
                )
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 728.dp

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!useRail) {
                            val bottomDockColor = MaterialTheme.colorScheme.surfaceContainer
                            Surface(
                                color = bottomDockColor,
                                shape = RectangleShape,
                                tonalElevation = 0.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    AnimatedVisibility(
                                        visible = showMiniPlayer,
                                        enter = expandVertically(
                                            animationSpec = tween(260, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
                                            expandFrom = Alignment.Bottom,
                                        ) + fadeIn(tween(200, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))),
                                        exit = shrinkVertically(
                                            animationSpec = tween(200, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
                                            shrinkTowards = Alignment.Bottom,
                                        ) + fadeOut(tween(150, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))),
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
                                            containerColor = bottomDockColor,
                                        )
                                    }
                                    AnimatedVisibility(
                                        visible = !isFullScreenRoute,
                                        enter = expandVertically(
                                            animationSpec = tween(260, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
                                            expandFrom = Alignment.Bottom,
                                        ) + fadeIn(tween(200, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))),
                                        exit = shrinkVertically(
                                            animationSpec = tween(200, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
                                            shrinkTowards = Alignment.Bottom,
                                        ) + fadeOut(tween(150, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceEvenly,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            NAV_ITEMS.forEach { item ->
                                                val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true ||
                                                    (item.route == ROUTE_MINE && currentRoute in SECONDARY_MINE_ROUTES)
                                                val itemColor by animateColorAsState(
                                                    targetValue = if (selected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                                    },
                                                    animationSpec = tween(180),
                                                    label = "bottom_tab_color",
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .defaultMinSize(minHeight = 72.dp)
                                                        .minimumInteractiveComponentSize()
                                                        .semantics { this.selected = selected }
                                                        .clickable(
                                                            interactionSource = remember { MutableInteractionSource() },
                                                            indication = null,
                                                            role = Role.Tab,
                                                            onClick = { navigateTopLevel(item.route) },
                                                        )
                                                        .padding(top = 14.dp, bottom = 20.dp)
                                                        .testTag(item.testTag),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = stringResource(item.labelRes),
                                                        style = MaterialTheme.typography.headlineSmall.copy(
                                                            fontSize = 18.sp,
                                                            lineHeight = 24.sp,
                                                        ),
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        color = itemColor,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    AnimatedVisibility(
                                        visible = showMiniPlayer || !isFullScreenRoute,
                                        enter = expandVertically(
                                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                                            expandFrom = Alignment.Bottom,
                                        ),
                                        exit = shrinkVertically(
                                            animationSpec = tween(180, easing = FastOutSlowInEasing),
                                            shrinkTowards = Alignment.Bottom,
                                        ),
                                    ) {
                                        Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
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
                                    targetValue = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                    },
                                    animationSpec = tween(180),
                                    label = "rail_tab_color",
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 64.dp)
                                        .minimumInteractiveComponentSize()
                                        .semantics { this.selected = selected }
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Tab,
                                            onClick = { navigateTopLevel(item.route) },
                                        )
                                        .padding(vertical = 12.dp)
                                        .testTag(item.testTag),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(item.labelRes),
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontSize = 18.sp,
                                            lineHeight = 24.sp,
                                        ),
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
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
                                    val decel = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                                    val from = initialState.destination.route
                                    val to = targetState.destination.route
                                    when {
                                        from in TOP_LEVEL_ROUTES && to in TOP_LEVEL_ROUTES ->
                                            fadeIn(tween(220, easing = decel)) +
                                                scaleIn(tween(240, easing = decel), initialScale = 0.98f)
                                        to == ROUTE_NOW_PLAYING ->
                                            slideInVertically(tween(340, easing = decel)) { it / 2 } +
                                                fadeIn(tween(260, easing = decel))
                                        else ->
                                            slideInHorizontally(tween(280, easing = decel)) { it / 5 } +
                                                fadeIn(tween(220, easing = decel))
                                    }
                                },
                                exitTransition = {
                                    val decel = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                                    val from = initialState.destination.route
                                    val to = targetState.destination.route
                                    when {
                                        from in TOP_LEVEL_ROUTES && to in TOP_LEVEL_ROUTES ->
                                            fadeOut(tween(150, easing = decel)) +
                                                scaleOut(tween(180, easing = decel), targetScale = 0.99f)
                                        to == ROUTE_NOW_PLAYING ->
                                            fadeOut(tween(240, easing = decel)) +
                                                scaleOut(tween(280, easing = decel), targetScale = 0.95f)
                                        else ->
                                            slideOutHorizontally(tween(240, easing = decel)) { -it / 8 } +
                                                fadeOut(tween(180, easing = decel))
                                    }
                                },
                                popEnterTransition = {
                                    val decel = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                                    val from = initialState.destination.route
                                    val to = targetState.destination.route
                                    when {
                                        from in TOP_LEVEL_ROUTES && to in TOP_LEVEL_ROUTES ->
                                            fadeIn(tween(200, easing = decel))
                                        from == ROUTE_NOW_PLAYING ->
                                            fadeIn(tween(260, easing = decel)) +
                                                scaleIn(tween(300, easing = decel), initialScale = 0.95f)
                                        else ->
                                            slideInHorizontally(tween(260, easing = decel)) { -it / 8 } +
                                                fadeIn(tween(220, easing = decel))
                                    }
                                },
                                popExitTransition = {
                                    val decel = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                                    val from = initialState.destination.route
                                    val to = targetState.destination.route
                                    when {
                                        from in TOP_LEVEL_ROUTES && to in TOP_LEVEL_ROUTES ->
                                            fadeOut(tween(150, easing = decel))
                                        from == ROUTE_NOW_PLAYING ->
                                            slideOutVertically(tween(300, easing = decel)) { it / 2 } +
                                                fadeOut(tween(240, easing = decel))
                                        else ->
                                            slideOutHorizontally(tween(260, easing = decel)) { it / 5 } +
                                                fadeOut(tween(200, easing = decel))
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
                                            if (viewModel.isOnlineTrackCurrentlyActive(track)) {
                                                openNowPlaying()
                                            } else {
                                                ensureNotificationPermission()
                                                viewModel.playOnlineTrack(track, queue)
                                                openNowPlaying()
                                            }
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
                                            if (viewModel.isOnlineTrackCurrentlyActive(item)) {
                                                openNowPlaying()
                                            } else {
                                                ensureNotificationPermission()
                                                viewModel.playOnlineTrack(item, queue)
                                                openNowPlaying()
                                            }
                                        },
                                        onAddOnlineToQueue = viewModel::addOnlineTrackToQueue,
                                        onToggleOnlineBookmark = viewModel::bookmarkOnlineTrack,
                                        onDownloadOnlineTrack = viewModel::downloadOnlineTrack,
                                        onLoadMore = viewModel::loadMoreSearchResults,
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
                                            val target = tracks.getOrNull(startIdx)
                                            if (target != null && viewModel.isTrackCurrentlyActive(target)) {
                                                openNowPlaying()
                                            } else {
                                                ensureNotificationPermission()
                                                viewModel.playPlaylistTracks(tracks, startIdx)
                                                if (tracks.isNotEmpty()) {
                                                    openNowPlaying()
                                                }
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
                                                onChangeAppleStorefront = viewModel::setAppleStorefront,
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
                                        initialAppleStorefront = accountSessions[MusicPlatform.APPLE_MUSIC]?.effectiveStorefront() ?: "cn",
                                        forceCleanRelogin = forceCleanAppleRelogin,
                                        onCleanAppleAuthState = { storefront ->
                                            viewModel.prepareAppleCleanRelogin(storefront)
                                        },
                                        onRegionChanged = { storefront ->
                                            viewModel.setAppleStorefront(storefront)
                                        },
                                        onCompleteAppleWithResult = { payload, onSuccess, onError ->
                                            viewModel.completeWebLogin(
                                                platform = MusicPlatform.APPLE_MUSIC,
                                                cookiesOrToken = payload,
                                                onSuccess = {
                                                    onSuccess()
                                                    navController.popBackStack()
                                                },
                                                onError = onError,
                                            )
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
                                            if (viewModel.isOnlineTrackCurrentlyActive(track)) {
                                                openNowPlaying()
                                            } else {
                                                ensureNotificationPermission()
                                                viewModel.playOnlineTrack(track, queue)
                                                openNowPlaying()
                                            }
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
                                            val target = tracks.getOrNull(startIdx)
                                            if (target != null && viewModel.isTrackCurrentlyActive(target)) {
                                                openNowPlaying()
                                            } else {
                                                ensureNotificationPermission()
                                                viewModel.playPlaylistTracks(tracks, startIdx)
                                                if (tracks.isNotEmpty()) {
                                                    openNowPlaying()
                                                }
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
                                                onOpenEocoEq = { navController.navigate(ROUTE_EQUALIZER) },
                                                onOpenAudioSettings = { navController.navigate(ROUTE_AUDIO_SETTINGS) },
                                                onOpenHardwareSettings = { navController.navigate(ROUTE_HARDWARE_SETTINGS) },
                                                onOpenDesktopLyricsSettings = { navController.navigate(ROUTE_DESKTOP_LYRICS_SETTINGS) },
                                                onOpenAppearanceSettings = { navController.navigate(ROUTE_APPEARANCE_SETTINGS) },
                                                onOpenCacheSettings = { navController.navigate(ROUTE_CACHE_SETTINGS) },
                                                onOpenAbout = { navController.navigate(ROUTE_ABOUT) },
                                            )
                                        }
                                    }
                                }

                                composable(ROUTE_HARDWARE_SETTINGS) {
                                    HardwareSettingsScreen(
                                        dspSettings = dspSettings,
                                        onToggleUsbExclusive = viewModel::setUsbExclusiveMode,
                                        onSelectAudioFocusMode = viewModel::setAudioFocusMode,
                                        onToggleAntiStutter = viewModel::setAntiStutterBuffer,
                                        onToggleBackgroundBoost = viewModel::setBackgroundThreadBoost,
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_DESKTOP_LYRICS_SETTINGS) {
                                    DesktopLyricsSettingsScreen(
                                        desktopLyricsEnabled = desktopLyricsEnabled,
                                        desktopLyricsLocked = desktopLyricsLocked,
                                        desktopLyricsColorArgb = desktopLyricsColorArgb,
                                        onToggleDesktopLyrics = viewModel::setDesktopLyricsEnabled,
                                        onToggleDesktopLyricsLocked = viewModel::setDesktopLyricsLocked,
                                        onSelectDesktopLyricsColor = viewModel::setDesktopLyricsColorArgb,
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_APPEARANCE_SETTINGS) {
                                    AppearanceSettingsScreen(
                                        useDarkTheme = libraryState.useDarkTheme,
                                        lightBackgroundPreset = lightBackgroundPreset,
                                        lightBackgroundCustomColorArgb = lightBackgroundCustomColorArgb,
                                        lightBackgroundImagePath = lightBackgroundImagePath,
                                        onToggleDarkTheme = viewModel::setDarkTheme,
                                        onSelectLightBackgroundPreset = viewModel::setLightBackgroundPreset,
                                        onSelectLightBackgroundCustomColor = viewModel::setLightBackgroundCustomColorArgb,
                                        onPickLightBackgroundImage = {
                                            lightBgPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                            )
                                        },
                                        onClearLightBackgroundImage = { viewModel.setLightBackgroundImage(null) },
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_CACHE_SETTINGS) {
                                    CacheSettingsScreen(
                                        cacheBreakdown = cacheBreakdown,
                                        onRefreshCacheSize = viewModel::refreshCacheSize,
                                        onClearSelectedCache = viewModel::clearSelectedAppCache,
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_ABOUT) {
                                    AboutScreen(
                                        updateState = appUpdateState,
                                        onCheckUpdates = viewModel::checkAppUpdates,
                                        onStartGithubUpdate = viewModel::startGithubAppUpdate,
                                        onCancelDownload = viewModel::cancelAppUpdateDownload,
                                        onRetryInstall = viewModel::retryAppInstall,
                                        onOpenUnknownSourceSettings = viewModel::openUnknownSourceInstallSettings,
                                        onResumeRefreshPermission = viewModel::refreshAppInstallPermissionAndResume,
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_AUDIO_SETTINGS) {
                                    AudioSettingsScreen(
                                        dspSettings = dspSettings,
                                        playerState = effectivePlayerState,
                                        onSelectOutputBitFormat = viewModel::setOutputBitFormat,
                                        onSelectStereoMode = viewModel::setStereoOutputMode,
                                        onSelectBufferMode = viewModel::setAudioBufferMode,
                                        onChangePreampGain = viewModel::setPreampGainDb,
                                        onChangeChannelBalance = viewModel::setChannelBalance,
                                        onToggleSoftLimiter = viewModel::setSoftLimiter,
                                        onOpenDsdSettings = { navController.navigate(ROUTE_DSD_SETTINGS) },
                                        onRefreshOutputDevices = viewModel::refreshOutputDevices,
                                        onResetDspDefaults = viewModel::resetDspDefaults,
                                        onBack = { navController.popBackStack() },
                                    )
                                }

                                composable(ROUTE_DSD_SETTINGS) {
                                    DsdSettingsScreen(
                                        dspSettings = dspSettings,
                                        playerState = effectivePlayerState,
                                        onSelectSampleRate = viewModel::setTargetSampleRate,
                                        onSelectLpfCutoff = viewModel::setLpfCutoff,
                                        onSelectFirWindow = viewModel::setFirWindowType,
                                        onSelectFirOrder = viewModel::setDsdFirOrder,
                                        onToggleSacdGain = viewModel::setSacdGainBoost,
                                        onToggleDcBlocker = viewModel::setDsdDcBlocker,
                                        onToggleDeEmphasis = viewModel::setDsdDeEmphasis,
                                        onTogglePhaseInvert = viewModel::setDsdPhaseInvert,
                                        onResetDsdDefaults = viewModel::resetDsdDefaults,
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
                                                    if (viewModel.isTrackCurrentlyActive(track)) {
                                                        openNowPlaying()
                                                    } else {
                                                        ensureNotificationPermission()
                                                        viewModel.playTrackFromList(track, libraryState.filteredTracks)
                                                        openNowPlaying()
                                                    }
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
                                                    if (overlay == NowPlayingOverlayType.QUEUE) {
                                                        if (effectivePlayerState.queue.isNotEmpty()) {
                                                            TextButton(
                                                                onClick = viewModel::clearQueue,
                                                                shape = RectangleShape,
                                                                modifier = Modifier
                                                                    .minimumInteractiveComponentSize()
                                                                    .testTag("queue_overlay_clear_button"),
                                                            ) {
                                                                Text("清除", color = BlushPink)
                                                            }
                                                        }
                                                    } else {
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
                                                }

                                                when (overlay) {
                                                    NowPlayingOverlayType.QUEUE -> {
                                                        QueueScreen(
                                                            playerState = effectivePlayerState,
                                                            onPlayIndex = { idx ->
                                                                val target = effectivePlayerState.queue.getOrNull(idx)
                                                                if (target != null && viewModel.isTrackCurrentlyActive(target)) {
                                                                    activeOverlay = null
                                                                } else {
                                                                    ensureNotificationPermission()
                                                                    viewModel.playQueueIndex(idx)
                                                                }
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
                                                            onPrepareAudioShare = { t ->
                                                                viewModel.prepareAudioForShare(context, t)
                                                            },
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
                                enter = expandVertically(
                                    animationSpec = tween(260, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
                                    expandFrom = Alignment.Top,
                                ) + fadeIn(tween(200, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))),
                                exit = shrinkVertically(
                                    animationSpec = tween(200, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
                                    shrinkTowards = Alignment.Top,
                                ) + fadeOut(tween(150, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))),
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
                                viewModel.selectLoginPlatform(
                                    platform = primaryExpired,
                                    forceCleanRelogin = primaryExpired == MusicPlatform.APPLE_MUSIC,
                                )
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

            effectivePlayerState.vipSwitchPrompt?.let { prompt ->
                VipSwitchPromptDialog(
                    prompt = prompt,
                    onSelectCandidate = viewModel::selectVipSwitchCandidate,
                    onConfirm = viewModel::confirmVipSwitch,
                    onCancel = viewModel::cancelVipSwitch,
                )
            }

            var dismissedUpdateVersion by rememberSaveable { mutableStateOf<String?>(null) }
            val newerRelease = appUpdateState.newerRelease
            if (newerRelease != null && dismissedUpdateVersion != newerRelease.versionName) {
                AppUpdatePromptDialog(
                    currentVersion = appUpdateState.currentVersionName,
                    remoteRelease = newerRelease,
                    downloadState = appUpdateState.downloadState,
                    onConfirmUpdate = { viewModel.startGithubAppUpdate() },
                    onRetryInstall = { viewModel.retryAppInstall() },
                    onOpenUnknownSourceSettings = { viewModel.openUnknownSourceInstallSettings() },
                    onDismiss = {
                        dismissedUpdateVersion = newerRelease.versionName
                    },
                )
            }
        }
        }
    }
}

@Composable
internal fun AppUpdatePromptDialog(
    currentVersion: String,
    remoteRelease: com.example.update.RemoteApkRelease,
    downloadState: com.example.update.UpdateDownloadState,
    onConfirmUpdate: () -> Unit,
    onRetryInstall: () -> Unit,
    onOpenUnknownSourceSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RectangleShape,
        modifier = Modifier.testTag("app_update_prompt_dialog"),
        title = {
            Text(
                text = "发现新版本 v${remoteRelease.versionName}",
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "当前版本：v$currentVersion  →  最新版本：v${remoteRelease.versionName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = BlushPink,
                )
                if (!remoteRelease.releaseNotes.isNullOrBlank()) {
                    Surface(
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(10.dp)
                                .testTag("app_update_release_notes_scroll"),
                        ) {
                            Text(
                                text = remoteRelease.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    Text(
                        text = "检测到 GitHub 发布了新版本安装包，是否立即下载并更新？",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when (downloadState) {
                    is com.example.update.UpdateDownloadState.Resolving -> {
                        Text("正在解析下载地址...", style = MaterialTheme.typography.labelSmall, color = BlushPink)
                    }
                    is com.example.update.UpdateDownloadState.Downloading -> {
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { (downloadState.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = BlushPink,
                        )
                        Text(
                            text = "正在下载更新：${downloadState.progressPercent}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is com.example.update.UpdateDownloadState.AwaitingUnknownSourcePermission -> {
                        Text(
                            text = "已下载完成，请允许安装未知应用后继续安装。",
                            style = MaterialTheme.typography.labelSmall,
                            color = BlushPink,
                        )
                    }
                    is com.example.update.UpdateDownloadState.ReadyToInstall -> {
                        Text(
                            text = "安装包已就绪，点击「立即安装」完成更新。",
                            style = MaterialTheme.typography.labelSmall,
                            color = BlushPink,
                        )
                    }
                    is com.example.update.UpdateDownloadState.Failed -> {
                        Text(
                            text = "更新失败：${downloadState.message}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    else -> Unit
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("app_update_dismiss_button"),
            ) {
                Text("稍后提醒")
            }
        },
        confirmButton = {
            when (downloadState) {
                is com.example.update.UpdateDownloadState.Downloading,
                is com.example.update.UpdateDownloadState.Resolving,
                -> {
                    Button(
                        onClick = {},
                        enabled = false,
                        shape = RectangleShape,
                    ) {
                        Text("下载中...")
                    }
                }
                is com.example.update.UpdateDownloadState.AwaitingUnknownSourcePermission -> {
                    Button(
                        onClick = onOpenUnknownSourceSettings,
                        shape = RectangleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BlushPink,
                            contentColor = Color(0xFF3E101D),
                        ),
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Text("去授权安装")
                    }
                }
                is com.example.update.UpdateDownloadState.ReadyToInstall -> {
                    Button(
                        onClick = onRetryInstall,
                        shape = RectangleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BlushPink,
                            contentColor = Color(0xFF3E101D),
                        ),
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Text("立即安装")
                    }
                }
                else -> {
                    Button(
                        onClick = onConfirmUpdate,
                        shape = RectangleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BlushPink,
                            contentColor = Color(0xFF3E101D),
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("app_update_confirm_button"),
                    ) {
                        Text("立即更新")
                    }
                }
            }
        },
    )
}

@Composable
internal fun VipSwitchPromptDialog(
    prompt: VipSwitchPromptState,
    onSelectCandidate: (Int) -> Unit,
    onConfirm: (Int) -> Unit,
    onCancel: (Boolean) -> Unit,
) {
    val goldAccent = Color(0xFFD49B38)
    Dialog(
        onDismissRequest = { onCancel(false) },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .testTag("vip_switch_prompt_dialog"),
            shape = RectangleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "发现会员可播音源",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        shape = RectangleShape,
                        color = BlushPink.copy(alpha = 0.16f),
                        modifier = Modifier.testTag("vip_switch_countdown"),
                    ) {
                        Text(
                            text = "${prompt.secondsRemaining}秒后自动切换",
                            style = MonoBadgeStyle,
                            color = BlushPink,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                Text(
                    text = prompt.reasonText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 296.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    prompt.candidates.forEachIndexed { index, candidate ->
                        val isSelected = index == prompt.selectedIndex
                        val subtitleText = listOf(candidate.track.artist, candidate.track.album)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                        Surface(
                            onClick = { onSelectCandidate(index) },
                            shape = RectangleShape,
                            color = if (isSelected) {
                                BlushPink.copy(alpha = 0.12f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) {
                                    BlushPink
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .semantics { selected = isSelected }
                                .testTag("vip_switch_candidate_$index"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AsyncImage(
                                    model = candidate.track.coverUrl?.takeIf { it.isNotBlank() }
                                        ?: R.drawable.img_sacd_default_cover,
                                    contentDescription = "歌曲封面：${candidate.track.title}",
                                    placeholder = painterResource(R.drawable.img_sacd_default_cover),
                                    error = painterResource(R.drawable.img_sacd_default_cover),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(54.dp)
                                        .background(MaterialTheme.colorScheme.surfaceContainer),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = candidate.track.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isSelected) BlushPink else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (subtitleText.isNotBlank()) {
                                        Text(
                                            text = subtitleText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        PlatformBrandIcon(
                                            platform = candidate.track.platform,
                                            size = 16.dp,
                                        )
                                        Surface(
                                            shape = RectangleShape,
                                            color = goldAccent.copy(alpha = 0.16f),
                                        ) {
                                            Text(
                                                text = candidate.vipBadgeText,
                                                style = MonoBadgeStyle,
                                                color = goldAccent,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                            )
                                        }
                                        if (candidate.qualityLabel.isNotBlank()) {
                                            Text(
                                                text = candidate.qualityLabel,
                                                style = MonoBadgeStyle,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { onCancel(false) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vip_switch_cancel_button"),
                    ) {
                        Text("取消")
                    }
                    if (prompt.fallbackTrialStream != null) {
                        Spacer(modifier = Modifier.width(4.dp))
                        TextButton(
                            onClick = { onCancel(true) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("vip_switch_trial_button"),
                        ) {
                            Text("继续试听")
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = { onConfirm(prompt.selectedIndex) },
                        shape = RectangleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BlushPink,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("vip_switch_confirm_button"),
                    ) {
                        Text("立即切换")
                    }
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
                .statusBarsPadding()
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
