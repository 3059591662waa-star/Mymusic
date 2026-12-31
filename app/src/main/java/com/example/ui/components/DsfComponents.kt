package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.DsfTrackEntity
import com.example.dsf.OutputBitFormat
import com.example.player.PlayerUiState
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalTeal
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

fun formatFileSize(bytes: Long): String {
    return when {
        bytes >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

@Composable
fun DsfArtwork(
    artworkPath: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 0.dp,
    highlightBorder: Boolean = false,
) {
    val shape = if (cornerRadius <= 0.dp) RectangleShape else RoundedCornerShape(cornerRadius)
    val borderColor = if (highlightBorder) BlushPink else MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = modifier
            .clip(shape)
            .then(
                if (highlightBorder || cornerRadius > 0.dp) {
                    Modifier.border(
                        width = if (highlightBorder) 1.5.dp else 1.dp,
                        color = borderColor,
                        shape = shape,
                    )
                } else {
                    Modifier
                },
            )
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        val isRemoteUrl = !artworkPath.isNullOrBlank() &&
            (artworkPath.startsWith("http://", ignoreCase = true) || artworkPath.startsWith("https://", ignoreCase = true))
        val file = if (!isRemoteUrl) artworkPath?.let { File(it) }?.takeIf { it.exists() } else null
        val context = LocalContext.current
        if (isRemoteUrl) {
            val imageModel = remember(context, artworkPath) {
                ImageRequest.Builder(context)
                    .data(artworkPath)
                    .crossfade(220)
                    .build()
            }
            AsyncImage(
                model = imageModel,
                contentDescription = stringResource(R.string.cd_album_art),
                placeholder = painterResource(id = R.drawable.img_sacd_default_cover),
                error = painterResource(id = R.drawable.img_sacd_default_cover),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else if (file != null) {
            val imageModel = remember(context, file.path) {
                ImageRequest.Builder(context)
                    .data(file)
                    .crossfade(200)
                    .build()
            }
            AsyncImage(
                model = imageModel,
                contentDescription = stringResource(R.string.cd_album_art),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.img_sacd_default_cover),
                contentDescription = stringResource(R.string.cd_album_art),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
fun DsdRateBadge(
    label: String,
    modifier: Modifier = Modifier,
    isSignalActive: Boolean = false,
) {
    val containerColor by animateColorAsState(
        targetValue = if (isSignalActive) BlushPink.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = tween(200),
        label = "badge_bg",
    )
    val textColor by animateColorAsState(
        targetValue = if (isSignalActive) BlushPink else MaterialTheme.colorScheme.tertiary,
        animationSpec = tween(200),
        label = "badge_text",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSignalActive) BlushPink.copy(alpha = 0.65f) else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f),
        animationSpec = tween(200),
        label = "badge_border",
    )

    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RectangleShape,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Text(
            text = label,
            style = MonoBadgeStyle,
            color = textColor,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun MiniPlayerBar(
    playerState: PlayerUiState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
) {
    val track = playerState.currentTrack
    val progress = if (track != null && playerState.durationMs > 0L) {
        (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(220),
        label = "mini_player_progress",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("mini_player_bar")
            .clickable(onClick = onExpand),
        shape = RectangleShape,
        color = containerColor,
        tonalElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DsfArtwork(
                    artworkPath = track?.artworkPath,
                    modifier = Modifier.size(42.dp),
                    cornerRadius = 0.dp,
                    highlightBorder = false,
                )
                Spacer(modifier = Modifier.width(12.dp))
                AnimatedContent(
                    targetState = track,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 4 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 4 })
                    },
                    contentKey = { it?.uriString ?: "empty" },
                    label = "mini_player_track_info",
                    modifier = Modifier.weight(1f),
                ) { displayTrack ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = displayTrack?.title ?: "未在播放",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (displayTrack != null) {
                                DsdRateBadge(
                                    label = displayTrack.dsdRateLabel,
                                    isSignalActive = false,
                                )
                            }
                            Text(
                                text = displayTrack?.artist ?: "点击选择歌曲播放",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mini_player_play_pause"),
                ) {
                    Icon(
                        imageVector = if (track != null && playerState.isPlaying) AppIcons.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(
                            if (track != null && playerState.isPlaying) R.string.action_pause else R.string.action_play,
                        ),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(
                    onClick = onSkipNext,
                    enabled = track != null,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mini_player_next"),
                ) {
                    Icon(
                        imageVector = AppIcons.SkipNext,
                        contentDescription = stringResource(R.string.action_next),
                        tint = if (track != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        },
                    )
                }
            }
        }
    }
}

fun dsfHeaderInspectorTitle(track: DsfTrackEntity): String {
    val platformDisplayName = track.platformSource?.let { src ->
        runCatching { com.example.data.MusicPlatform.valueOf(src).displayName }.getOrNull()
    }
    return when {
        track.isDsd -> "DSD 容器二进制参数"
        platformDisplayName != null -> "${platformDisplayName} 音频流参数"
        else -> "音频格式与解码参数"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DsfHeaderInspectorScreen(
    track: DsfTrackEntity,
    outputPcmHz: Int,
    outputBitFormat: OutputBitFormat,
    streamQualityLabel: String? = null,
    actualBitrateBps: Int = 0,
    actualSampleRateHz: Int = 0,
    actualMime: String? = null,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Text(
                        text = dsfHeaderInspectorTitle(track),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        DsfHeaderInspectorContent(
            track = track,
            outputPcmHz = outputPcmHz,
            outputBitFormat = outputBitFormat,
            streamQualityLabel = streamQualityLabel,
            actualBitrateBps = actualBitrateBps,
            actualSampleRateHz = actualSampleRateHz,
            actualMime = actualMime,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 12.dp),
        )
    }
}

@Composable
fun DsfHeaderInspectorContent(
    track: DsfTrackEntity,
    outputPcmHz: Int,
    outputBitFormat: OutputBitFormat,
    streamQualityLabel: String? = null,
    actualBitrateBps: Int = 0,
    actualSampleRateHz: Int = 0,
    actualMime: String? = null,
    modifier: Modifier = Modifier,
) {
    val platformDisplayName = track.platformSource?.let { src ->
        runCatching { com.example.data.MusicPlatform.valueOf(src).displayName }.getOrNull()
    }
    val effectiveSampleRate = if (actualSampleRateHz > 0) actualSampleRateHz else track.samplingFrequencyHz
    val effectiveBitrate = if (actualBitrateBps > 0) actualBitrateBps else track.bitrateBps
    val effectiveMime = actualMime?.ifBlank { null } ?: track.mimeType

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = track.fileName,
            style = MonoTimeStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (track.isDsd) {
            val containerName = if (track.containerFormat == "DFF") "Philips DSDIFF (.dff)" else "Sony DSF (.dsf)"
            TelemetryRow("封装标准", "$containerName (${track.dsdRateLabel})")
            TelemetryRow(
                "DSD 采样时钟",
                String.format(Locale.US, "%,d Hz (%.4f MHz)", track.samplingFrequencyHz, track.samplingFrequencyHz / 1_000_000.0),
            )
            TelemetryRow("位流编码顺序", if (track.bitsPerSample == 1) "1-bit LSB 优先" else "8-bit MSB 优先")
            TelemetryRow("声道布局", "${track.channelCount} 声道 (${track.channelLabel})")
            TelemetryRow(
                "块/交织结构",
                if (track.blockSizePerChannel > 1) "${track.blockSizePerChannel} 字节 / 声道" else "字节交替直通 (1 字节)",
            )
            TelemetryRow("总采样点数", String.format(Locale.US, "%,d / 声道", track.sampleCountPerChannel))
            TelemetryRow("音频数据块", "${formatFileSize(track.dataByteSize)} (偏移 0x${track.dataOffset.toString(16).uppercase()})")
            TelemetryRow("文件总大小", formatFileSize(track.fileSizeBytes))
            TelemetryRow("内嵌标签版本", track.id3Version ?: "无 ID3 标签 (使用文件名)")
        } else {
            if (platformDisplayName != null) {
                TelemetryRow("所属音乐平台", platformDisplayName)
            }
            if (!streamQualityLabel.isNullOrBlank()) {
                TelemetryRow("实测平台音质", streamQualityLabel)
            }
            TelemetryRow("音频封装", "${track.containerFormat} (${track.dsdRateLabel})")
            TelemetryRow(
                "原始采样率",
                String.format(Locale.US, "%,d Hz (%.1f kHz)", effectiveSampleRate, effectiveSampleRate / 1000.0),
            )
            TelemetryRow(
                "音频比特率",
                when {
                    effectiveBitrate > 0 -> "${effectiveBitrate / 1000} kbps"
                    track.containerFormat in com.example.dsf.AudioFormatSupport.LOSSLESS_CONTAINERS -> "无损 / 变码率"
                    else -> "平台动态码率流"
                },
            )
            TelemetryRow("声道布局", "${track.channelCount} 声道 (${track.channelLabel})")
            TelemetryRow("位深 / 采样精度", "${track.bitsPerSample}-bit")
            TelemetryRow("MIME 编码", effectiveMime ?: "audio/*")
            if (track.fileSizeBytes > 0L) {
                TelemetryRow("文件总大小", formatFileSize(track.fileSizeBytes))
            }
        }
        if (outputPcmHz > 0) {
            val bitLabel = if (outputBitFormat == OutputBitFormat.FLOAT_32) "32-bit 浮点" else "16-bit TPDF"
            TelemetryRow(
                "当前解码输出",
                String.format(Locale.US, "%.1f kHz • %s", outputPcmHz / 1000.0, bitLabel),
            )
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MonoTimeStyle,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 统一的下拉刷新容器：
 * 1. 仅在用户主动下拉手势触发时显示顶部刷新圈，避免与按钮搜索或首次加载的页面内加载圈重复出现；
 * 2. 内置完成状态监听与兜底超时自动收起，防止网络异常/取消协程导致刷新圈卡死。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SafePullToRefreshBox(
    isLoading: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    maxRefreshDurationMs: Long = 15_000L,
    content: @Composable BoxScope.(isPullRefreshing: Boolean) -> Unit,
) {
    val pullState = rememberPullToRefreshState()
    var isUserPulling by remember { mutableStateOf(false) }
    var sawLoadingStart by remember { mutableStateOf(false) }

    LaunchedEffect(isUserPulling, isLoading) {
        if (!isUserPulling) {
            sawLoadingStart = false
            return@LaunchedEffect
        }
        if (isLoading) {
            sawLoadingStart = true
        } else if (sawLoadingStart) {
            isUserPulling = false
            sawLoadingStart = false
            runCatching { pullState.animateToHidden() }
        } else {
            delay(220L)
            if (isUserPulling && !isLoading) {
                isUserPulling = false
                runCatching { pullState.animateToHidden() }
            }
        }
    }

    LaunchedEffect(isUserPulling) {
        if (isUserPulling) {
            delay(maxRefreshDurationMs)
            if (isUserPulling) {
                isUserPulling = false
                sawLoadingStart = false
                runCatching { pullState.animateToHidden() }
            }
        }
    }

    PullToRefreshBox(
        isRefreshing = isUserPulling,
        onRefresh = {
            isUserPulling = true
            sawLoadingStart = isLoading
            onRefresh()
        },
        state = pullState,
        modifier = modifier,
        content = { content(isUserPulling) },
    )
}

