package com.example.ui.screens

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.DsfTrackEntity
import com.example.data.LrcParser
import com.example.data.LyricsUiState
import com.example.data.RepeatMode
import com.example.player.PlayerUiState
import com.example.ui.components.AppIcons
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalTeal
import java.io.File
import java.util.Locale
import kotlin.math.abs

@Composable
fun NowPlayingScreen(
    playerState: PlayerUiState,
    lyricsState: LyricsUiState,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (DsfTrackEntity) -> Unit,
    onInspectTrack: (DsfTrackEntity) -> Unit,
    onOpenQualitySelector: () -> Unit,
    onOpenQueue: () -> Unit,
    onDownloadTrack: (DsfTrackEntity) -> Unit,
    onRefreshLyrics: () -> Unit,
    onOpenLyricsSearch: () -> Unit,
    onOpenShareScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showLyricsPane by remember { mutableStateOf(false) }

    BackHandler {
        if (showLyricsPane) {
            showLyricsPane = false
        } else {
            onDismiss()
        }
    }

    val track = playerState.currentTrack
    if (track == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF1A151B)),
            contentAlignment = Alignment.Center,
        ) {
            Text("暂无播放曲目", color = Color.White)
        }
        return
    }

    val deepBackdropColor = Color(0xFF1F1F23)

    val topScrimAlpha by animateFloatAsState(
        targetValue = if (showLyricsPane) 0.54f else 0.27f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "np_top_scrim",
    )
    val midScrimAlpha by animateFloatAsState(
        targetValue = if (showLyricsPane) 0.62f else 0.18f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "np_mid_scrim",
    )
    val bottomScrimAlpha by animateFloatAsState(
        targetValue = if (showLyricsPane) 0.72f else 0.54f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "np_bottom_scrim",
    )

    val backdropBlurEffect = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderEffect.createBlurEffect(
                90f,
                90f,
                Shader.TileMode.CLAMP,
            ).asComposeRenderEffect()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(deepBackdropColor),
    ) {
        // 1. 全屏底层氛围背景（单层模糊，缓存 RenderEffect 避免逐帧重建）
        ArtworkImageLayer(
            artworkPath = track.artworkPath,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (backdropBlurEffect != null) {
                        Modifier.graphicsLayer {
                            renderEffect = backdropBlurEffect
                        }
                    } else {
                        Modifier.blur(32.dp)
                    },
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF141418).copy(alpha = topScrimAlpha),
                            Color(0xFF141418).copy(alpha = midScrimAlpha),
                            Color(0xFF141418).copy(alpha = bottomScrimAlpha),
                        ),
                    ),
                ),
        )

        // 2. 前景内容层
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            // 顶部导航条
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        if (showLyricsPane) showLyricsPane = false else onDismiss()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("now_playing_collapse"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.action_back),
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showLyricsPane,
                        enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            slideInVertically(tween(220, easing = FastOutSlowInEasing)) { -it / 4 },
                        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)),
                    ) {
                        Column(
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { showLyricsPane = false },
                            ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 17.sp,
                                ),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = track.artist,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                AnimatedContent(
                    targetState = showLyricsPane,
                    transitionSpec = {
                        (fadeIn(tween(200, easing = FastOutSlowInEasing)) togetherWith
                            fadeOut(tween(180, easing = FastOutSlowInEasing)))
                            .using(SizeTransform(clip = false))
                    },
                    label = "now_playing_top_actions",
                ) { isLyrics ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isLyrics) {
                            IconButton(
                                onClick = onOpenLyricsSearch,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("lyrics_edit_query_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "手动修改搜词",
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                            IconButton(
                                onClick = onRefreshLyrics,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("lyrics_refresh_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "重新联网匹配歌词",
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            IconButton(
                                onClick = onOpenShareScreen,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("now_playing_share_lyrics"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = "分享歌曲",
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onOpenShareScreen,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("now_playing_share"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = "分享歌曲",
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            IconButton(
                                onClick = { onInspectTrack(track) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("now_playing_info"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Info,
                                    contentDescription = stringResource(R.string.action_track_info),
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(23.dp),
                                )
                            }
                        }
                    }
                }
            }

            // 中央可切换区
            AnimatedContent(
                targetState = showLyricsPane,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                transitionSpec = {
                    ((fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 0.97f, animationSpec = tween(260, easing = FastOutSlowInEasing)))
                        .togetherWith(
                            fadeOut(tween(180)) +
                                scaleOut(targetScale = 0.97f, animationSpec = tween(180)),
                        ))
                        .using(SizeTransform(clip = false))
                },
                label = "cover_lyrics_switch",
            ) { isLyrics ->
                if (!isLyrics) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("cover_tap_for_lyrics")
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { showLyricsPane = true },
                            ),
                    ) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val coverSize = minOf(maxWidth, maxHeight).coerceAtLeast(96.dp)
                            Surface(
                                modifier = Modifier
                                    .size(coverSize)
                                    .testTag("now_playing_cover_card"),
                                shape = RectangleShape,
                                color = Color.Transparent,
                                shadowElevation = 0.dp,
                                border = null,
                            ) {
                                ArtworkImageLayer(
                                    artworkPath = track.artworkPath,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .padding(bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp,
                                ),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { onInspectTrack(track) },
                            ) {
                                Text(
                                    text = track.artist,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Normal,
                                    ),
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                } else {
                    CenteredImmersiveLyricsView(
                        lyricsState = lyricsState,
                        positionMs = playerState.positionMs,
                        onSeekTo = onSeekTo,
                        onToggleBackToCover = { showLyricsPane = false },
                        onOpenManualSearch = onOpenLyricsSearch,
                        onRefreshLyrics = onRefreshLyrics,
                    )
                }
            }

            // 3. 底部固定控制区
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
            ) {
                var isDragging by remember { mutableStateOf(false) }
                var dragFraction by remember { mutableFloatStateOf(0f) }
                val currentFraction = if (playerState.durationMs > 0L) {
                    (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val sliderValue = if (isDragging) dragFraction else currentFraction
                val displayedMs = if (isDragging) {
                    (dragFraction * playerState.durationMs).toLong()
                } else {
                    playerState.positionMs
                }

                Slider(
                    value = sliderValue,
                    onValueChange = {
                        isDragging = true
                        dragFraction = it
                    },
                    onValueChangeFinished = {
                        isDragging = false
                        onSeekTo((dragFraction * playerState.durationMs).toLong())
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = BlushPink,
                        inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .testTag("now_playing_seek_slider"),
                )

                // 专用单行时间行：左右两端独立排布，绝不会被音质徽标挤变形
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatDurationMs(displayedMs),
                        style = MonoTimeStyle.copy(fontSize = 11.sp),
                        color = Color.White.copy(alpha = 0.68f),
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = formatDurationMs(playerState.durationMs),
                        style = MonoTimeStyle.copy(fontSize = 11.sp),
                        color = Color.White.copy(alpha = 0.68f),
                        maxLines = 1,
                        softWrap = false,
                    )
                }

                // 独立音质切换徽标行（点击跳转全屏音质切换页面）
                val authenticQualityText = remember(
                    track,
                    playerState.activeStreamQualityLabel,
                    playerState.outputPcmSampleRateHz,
                    playerState.actualSourceSampleRateHz,
                    playerState.actualSourceBitrateBps,
                    playerState.isBuffering,
                ) {
                    buildAuthenticQualityDisplay(track, playerState)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        onClick = onOpenQualitySelector,
                        shape = RectangleShape,
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(0.5.dp, BlushPink.copy(alpha = 0.4f)),
                        modifier = Modifier.testTag("now_playing_quality_badge"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.HighQuality,
                                contentDescription = null,
                                tint = BlushPink,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = authenticQualityText,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = BlushPink.copy(alpha = 0.95f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "切换播放音质",
                                tint = BlushPink.copy(alpha = 0.85f),
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 主播放控制图标（上一首、播放/暂停、下一首）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                ) {
                    IconButton(
                        onClick = onSkipPrevious,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(52.dp)
                            .testTag("now_playing_previous"),
                    ) {
                        Icon(
                            imageVector = AppIcons.SkipPrevious,
                            contentDescription = stringResource(R.string.action_previous),
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(34.dp),
                        )
                    }

                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(68.dp)
                            .testTag("now_playing_play_pause"),
                    ) {
                        Icon(
                            imageVector = if (playerState.isPlaying) AppIcons.Pause else Icons.Filled.PlayArrow,
                            contentDescription = stringResource(
                                if (playerState.isPlaying) R.string.action_pause else R.string.action_play,
                            ),
                            tint = Color.White,
                            modifier = Modifier.size(48.dp),
                        )
                    }

                    IconButton(
                        onClick = onSkipNext,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(52.dp)
                            .testTag("now_playing_next"),
                    ) {
                        Icon(
                            imageVector = AppIcons.SkipNext,
                            contentDescription = stringResource(R.string.action_next),
                            tint = Color.White.copy(alpha = 0.92f),
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 底部功能图标栏（喜欢、循环、下载、播放列表）
                val isLocalTrack = track.uriString.startsWith("file://") || track.uriString.startsWith("content://")
                val favTint by animateColorAsState(
                    targetValue = if (track.isFavorite) BlushPink else Color.White.copy(alpha = 0.72f),
                    animationSpec = tween(200),
                    label = "np_fav_tint",
                )
                val repeatTint by animateColorAsState(
                    targetValue = if (playerState.repeatMode != RepeatMode.OFF) BlushPink else Color.White.copy(alpha = 0.72f),
                    animationSpec = tween(200),
                    label = "np_repeat_tint",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = { onToggleFavorite(track) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("now_playing_favorite"),
                    ) {
                        Icon(
                            imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = stringResource(R.string.action_favorite),
                            tint = favTint,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    IconButton(
                        onClick = onCycleRepeat,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("now_playing_repeat"),
                    ) {
                        val icon = if (playerState.repeatMode == RepeatMode.ONE) {
                            AppIcons.RepeatOne
                        } else {
                            AppIcons.Repeat
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = stringResource(R.string.action_repeat),
                            tint = repeatTint,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    IconButton(
                        onClick = { onDownloadTrack(track) },
                        enabled = !isDownloading,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("now_playing_download_button"),
                    ) {
                        when {
                            isDownloading -> CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = BlushPink,
                            )
                            isLocalTrack || isDownloaded -> Icon(
                                imageVector = AppIcons.DownloadDone,
                                contentDescription = "已保存至本地音乐",
                                tint = SignalTeal,
                                modifier = Modifier.size(22.dp),
                            )
                            else -> Icon(
                                imageVector = AppIcons.Download,
                                contentDescription = "下载歌曲至本地音乐",
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    IconButton(
                        onClick = onOpenQueue,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("now_playing_queue_button"),
                    ) {
                        Icon(
                            imageVector = AppIcons.QueueMusic,
                            contentDescription = "播放列表",
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtworkImageLayer(
    artworkPath: String?,
    contentScale: ContentScale = ContentScale.Crop,
    modifier: Modifier = Modifier,
) {
    val isRemoteUrl = !artworkPath.isNullOrBlank() &&
        (artworkPath.startsWith("http://", ignoreCase = true) || artworkPath.startsWith("https://", ignoreCase = true))
    val file = if (!isRemoteUrl) artworkPath?.let { File(it) }?.takeIf { it.exists() } else null
    if (isRemoteUrl) {
        AsyncImage(
            model = artworkPath,
            contentDescription = stringResource(R.string.cd_album_art),
            placeholder = painterResource(id = R.drawable.img_sacd_default_cover),
            error = painterResource(id = R.drawable.img_sacd_default_cover),
            modifier = modifier,
            contentScale = contentScale,
        )
    } else if (file != null) {
        AsyncImage(
            model = file,
            contentDescription = stringResource(R.string.cd_album_art),
            modifier = modifier,
            contentScale = contentScale,
        )
    } else {
        Image(
            painter = painterResource(id = R.drawable.img_sacd_default_cover),
            contentDescription = stringResource(R.string.cd_album_art),
            modifier = modifier,
            contentScale = contentScale,
        )
    }
}

@Composable
private fun CenteredImmersiveLyricsView(
    lyricsState: LyricsUiState,
    positionMs: Long,
    onSeekTo: (Long) -> Unit,
    onToggleBackToCover: () -> Unit,
    onOpenManualSearch: () -> Unit,
    onRefreshLyrics: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleBackToCover,
            ),
        contentAlignment = Alignment.Center,
    ) {
        when (lyricsState) {
            LyricsUiState.Idle,
            LyricsUiState.Loading,
            -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(color = BlushPink)
                    Text(
                        text = "正在联网匹配同步歌词…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }

            is LyricsUiState.Loaded -> {
                when {
                    lyricsState.isInstrumental -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Text(
                                text = "纯音乐",
                                style = MaterialTheme.typography.headlineSmall,
                                color = BlushPink,
                            )
                            Text(
                                text = "此歌曲为没有填词的纯音乐，请您欣赏",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.68f),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    lyricsState.syncedLines.isNotEmpty() -> {
                        val listState = rememberLazyListState()
                        val activeIndex = remember(lyricsState.syncedLines, positionMs) {
                            LrcParser.findActiveLineIndex(lyricsState.syncedLines, positionMs)
                        }
                        var hasInitializedScroll by remember(lyricsState.syncedLines) {
                            mutableStateOf(false)
                        }
                        LaunchedEffect(activeIndex, lyricsState.syncedLines) {
                            if (activeIndex >= 0) {
                                val target = (activeIndex - 3).coerceAtLeast(0)
                                if (!hasInitializedScroll) {
                                    listState.scrollToItem(target)
                                    hasInitializedScroll = true
                                } else {
                                    listState.animateScrollToItem(target)
                                }
                            }
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            itemsIndexed(
                                items = lyricsState.syncedLines,
                                key = { index, line -> "${index}_${line.timeMs}" },
                            ) { index, line ->
                                val distance = if (activeIndex >= 0) abs(index - activeIndex) else index
                                val targetAlpha = when {
                                    index == activeIndex -> 1.0f
                                    distance == 1 -> 0.62f
                                    distance == 2 -> 0.42f
                                    distance == 3 -> 0.26f
                                    else -> 0.16f
                                }
                                val animatedAlpha by animateFloatAsState(
                                    targetValue = targetAlpha,
                                    animationSpec = tween(220),
                                    label = "lyric_line_alpha",
                                )
                                val isActive = index == activeIndex
                                val lyricFontSize = if (isActive) 20.sp else 17.sp
                                val lyricLineHeight = if (isActive) 28.sp else 24.sp
                                val lyricFontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                                val unifiedColor = Color.White.copy(alpha = animatedAlpha)

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(RectangleShape)
                                        .clickable { onSeekTo(line.timeMs) }
                                        .padding(vertical = 6.dp, horizontal = 8.dp)
                                        .testTag("lyric_item_$index"),
                                ) {
                                    Text(
                                        text = line.text,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontSize = lyricFontSize,
                                            lineHeight = lyricLineHeight,
                                            fontWeight = lyricFontWeight,
                                        ),
                                        color = unifiedColor,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (!line.translation.isNullOrBlank()) {
                                        Text(
                                            text = line.translation,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontSize = lyricFontSize,
                                                lineHeight = lyricLineHeight,
                                                fontWeight = lyricFontWeight,
                                            ),
                                            color = unifiedColor,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    !lyricsState.plainText.isNullOrBlank() -> {
                        val plainPairs = remember(lyricsState.plainText) {
                            LrcParser.parsePlainBilingual(lyricsState.plainText)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 28.dp, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            val plainStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 17.sp,
                                lineHeight = 25.sp,
                            )
                            val plainColor = Color.White.copy(alpha = 0.85f)
                            plainPairs.forEach { (orig, trans) ->
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = orig,
                                        style = plainStyle,
                                        color = plainColor,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (!trans.isNullOrBlank()) {
                                        Text(
                                            text = trans,
                                            style = plainStyle,
                                            color = plainColor,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            is LyricsUiState.NotFound -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(28.dp),
                ) {
                    Text(
                        text = "暂无匹配歌词",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                    )
                    Button(
                        onClick = onOpenManualSearch,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BlushPink,
                            contentColor = Color(0xFF3E101D),
                        ),
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("手动搜索歌词")
                    }
                }
            }

            is LyricsUiState.Error -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(28.dp),
                ) {
                    Text(
                        text = "歌词匹配失败",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                    )
                    Text(
                        text = lyricsState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.68f),
                        textAlign = TextAlign.Center,
                    )
                    OutlinedButton(
                        onClick = onRefreshLyrics,
                        border = BorderStroke(1.dp, BlushPink),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = BlushPink),
                    ) {
                        Text("重新联网匹配")
                    }
                }
            }
        }
    }
}

internal fun buildAuthenticQualityDisplay(
    track: DsfTrackEntity,
    playerState: PlayerUiState,
): String {
    val sampleHz = when {
        playerState.actualSourceSampleRateHz > 0 -> playerState.actualSourceSampleRateHz
        playerState.outputPcmSampleRateHz > 0 -> playerState.outputPcmSampleRateHz
        else -> track.samplingFrequencyHz
    }
    val sampleStr = if (track.isDsd) {
        String.format(Locale.US, "%.4fMHz", track.samplingFrequencyHz / 1_000_000.0)
    } else if (sampleHz > 0) {
        String.format(Locale.US, "%.1fkHz", sampleHz / 1000.0)
    } else {
        "44.1kHz"
    }

    val platform = track.platformSource?.let {
        runCatching { com.example.data.MusicPlatform.valueOf(it) }.getOrNull()
    }
    if (platform != null) {
        val activeLabel = playerState.activeStreamQualityLabel?.takeIf { it.isNotBlank() }
        if (activeLabel != null) {
            return "$activeLabel · $sampleStr"
        }
        if (playerState.isBuffering) {
            return "${platform.displayName} · 缓冲中"
        }
        val br = if (playerState.actualSourceBitrateBps > 0) playerState.actualSourceBitrateBps else track.bitrateBps
        return if (br > 0) {
            "${platform.displayName} · ${br / 1000}kbps · $sampleStr"
        } else {
            "${platform.displayName} · $sampleStr"
        }
    }

    return when {
        track.isDsd -> "${track.dsdRateLabel} 超清母带 · $sampleStr"
        track.containerFormat in com.example.dsf.AudioFormatSupport.LOSSLESS_CONTAINERS ->
            "${track.dsdRateLabel} 无损 · $sampleStr"
        track.bitrateBps > 0 ->
            "${track.containerFormat} ${track.bitrateBps / 1000}kbps · $sampleStr"
        else -> "${track.dsdRateLabel} · $sampleStr"
    }
}
