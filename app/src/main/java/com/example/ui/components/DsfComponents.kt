package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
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
    cornerRadius: Dp = 14.dp,
    highlightBorder: Boolean = false,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val borderColor = if (highlightBorder) BlushPink else MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = modifier
            .clip(shape)
            .border(
                width = if (highlightBorder) 1.5.dp else 1.dp,
                color = borderColor,
                shape = shape,
            )
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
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
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else if (file != null) {
            AsyncImage(
                model = file,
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
    val containerColor = if (isSignalActive) {
        BlushPink.copy(alpha = 0.22f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val textColor = if (isSignalActive) {
        BlushPink
    } else {
        MaterialTheme.colorScheme.tertiary
    }
    val borderColor = if (isSignalActive) {
        BlushPink.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
    }

    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(6.dp),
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
fun LiveWaveformVisualizer(
    levels: List<Float>,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val primaryColor = BlushPink
    val secondaryColor = SignalTeal
    val mutedColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(modifier = modifier) {
        val count = levels.size.coerceAtLeast(1)
        val totalWidth = size.width
        val totalHeight = size.height
        val slotWidth = totalWidth / count
        val barWidth = (slotWidth * 0.56f).coerceAtLeast(3.dp.toPx())
        val centerY = totalHeight / 2f

        for (i in 0 until count) {
            val rawLevel = if (isPlaying) levels[i].coerceIn(0.06f, 1f) else 0.08f
            val barHeight = (rawLevel * totalHeight * 0.88f).coerceAtLeast(4.dp.toPx())
            val x = i * slotWidth + (slotWidth - barWidth) / 2f
            val y = centerY - barHeight / 2f

            val brush = if (isPlaying) {
                Brush.verticalGradient(
                    colors = listOf(primaryColor, secondaryColor.copy(alpha = 0.85f), primaryColor),
                    startY = y,
                    endY = y + barHeight,
                )
            } else {
                Brush.verticalGradient(colors = listOf(mutedColor, mutedColor))
            }

            drawRoundRect(
                brush = brush,
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

@Composable
fun StereoVuMeter(
    peakDbLeft: Float,
    peakDbRight: Float,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VuChannelRow(channel = "L", db = peakDbLeft)
        VuChannelRow(channel = "R", db = peakDbRight)
    }
}

@Composable
private fun VuChannelRow(channel: String, db: Float) {
    val normalized = ((db + 60f) / 60f).coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = normalized,
        animationSpec = tween(durationMillis = 70),
        label = "vu_$channel",
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = channel,
            style = MonoBadgeStyle,
            color = BlushPink,
            modifier = Modifier.width(14.dp),
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            val segments = 24
            val gap = 2.dp.toPx()
            val segW = (size.width - gap * (segments - 1)) / segments
            val activeSegs = (animated * segments).toInt()
            for (i in 0 until segments) {
                val color = when {
                    i >= activeSegs -> Color.Transparent
                    i >= segments - 3 -> Color(0xFFFF5A79)
                    i >= segments - 7 -> SignalTeal
                    else -> BlushPink
                }
                if (color != Color.Transparent) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(i * (segW + gap), 0f),
                        size = Size(segW, size.height),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    )
                }
            }
        }
        Text(
            text = if (db <= -59f) "-∞ dB" else String.format(Locale.US, "%+.0f dB", db),
            style = MonoTimeStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(56.dp),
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
) {
    val track = playerState.currentTrack ?: return
    val progress = if (playerState.durationMs > 0L) {
        (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("mini_player_bar")
            .clickable(onClick = onExpand),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.45f)),
        tonalElevation = 6.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = BlushPink,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DsfArtwork(
                    artworkPath = track.artworkPath,
                    modifier = Modifier.size(46.dp),
                    cornerRadius = 10.dp,
                    highlightBorder = playerState.isPlaying,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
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
                        DsdRateBadge(
                            label = track.dsdRateLabel,
                            isSignalActive = playerState.isPlaying,
                        )
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(BlushPink)
                        .testTag("mini_player_play_pause"),
                ) {
                    Icon(
                        imageVector = if (playerState.isPlaying) AppIcons.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(
                            if (playerState.isPlaying) R.string.action_pause else R.string.action_play,
                        ),
                        tint = Color(0xFF3E101D),
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mini_player_next"),
                ) {
                    Icon(
                        imageVector = AppIcons.SkipNext,
                        contentDescription = stringResource(R.string.action_next),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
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

    val platformDisplayName = track.platformSource?.let { src ->
        runCatching { com.example.data.MusicPlatform.valueOf(src).displayName }.getOrNull()
    }
    val effectiveSampleRate = if (actualSampleRateHz > 0) actualSampleRateHz else track.samplingFrequencyHz
    val effectiveBitrate = if (actualBitrateBps > 0) actualBitrateBps else track.bitrateBps
    val effectiveMime = actualMime?.ifBlank { null } ?: track.mimeType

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
                        text = when {
                            track.isDsd -> "DSD 容器二进制参数"
                            platformDisplayName != null -> "${platformDisplayName} 音频流参数"
                            else -> "音频格式与解码参数"
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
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
