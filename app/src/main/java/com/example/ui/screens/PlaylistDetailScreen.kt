package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DsfTrackEntity
import com.example.data.FavoritePlaylistCard
import com.example.ui.PureDsfViewModel
import com.example.ui.components.AppIcons
import com.example.ui.components.DsdRateBadge
import com.example.ui.components.DsfArtwork
import com.example.ui.components.PlatformBrandIcon
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalTeal
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlist: FavoritePlaylistCard?,
    isLoadingTracks: Boolean,
    currentTrackUri: String?,
    isPlaying: Boolean,
    downloadedKeys: Set<String>,
    downloadingIds: Set<String>,
    trackDownloadKey: (DsfTrackEntity) -> String,
    onPlayPlaylist: (List<DsfTrackEntity>, Int) -> Unit,
    onOpenTrackPicker: (String) -> Unit,
    onDownloadTrack: (DsfTrackEntity) -> Unit,
    onRemoveTrackFromPlaylist: (FavoritePlaylistCard, DsfTrackEntity) -> Unit,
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
                        text = playlist?.title ?: "歌单详情",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        if (playlist == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "未找到该歌单",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }

        val canRemoveTrack = playlist.isCustom || playlist.id == PureDsfViewModel.LIKED_MUSIC_CARD_ID

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.28f)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(BlushPink.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    !playlist.coverUrl.isNullOrBlank() -> {
                                        DsfArtwork(
                                            artworkPath = playlist.coverUrl,
                                            modifier = Modifier.fillMaxSize(),
                                            cornerRadius = 16.dp,
                                        )
                                    }
                                    playlist.platform != null -> {
                                        PlatformBrandIcon(platform = playlist.platform, size = 44.dp)
                                    }
                                    playlist.id == PureDsfViewModel.LIKED_MUSIC_CARD_ID -> {
                                        Icon(
                                            imageVector = Icons.Filled.Favorite,
                                            contentDescription = null,
                                            tint = BlushPink,
                                            modifier = Modifier.size(32.dp),
                                        )
                                    }
                                    else -> {
                                        Icon(
                                            imageVector = AppIcons.MusicNote,
                                            contentDescription = null,
                                            tint = BlushPink,
                                            modifier = Modifier.size(32.dp),
                                        )
                                    }
                                }
                            }

                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = playlist.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (playlist.platform != null) {
                                        PlatformBrandIcon(platform = playlist.platform, size = 20.dp)
                                    }
                                }
                                Text(
                                    text = playlist.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = { onPlayPlaylist(playlist.tracks, 0) },
                                enabled = playlist.tracks.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BlushPink,
                                    contentColor = Color(0xFF3E101D),
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("playlist_detail_play_all"),
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("全部播放 (${playlist.tracks.size})")
                            }

                            if (playlist.isCustom && playlist.customPlaylistId != null) {
                                OutlinedButton(
                                    onClick = { onOpenTrackPicker(playlist.customPlaylistId) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("playlist_detail_add_track"),
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, tint = BlushPink, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("添加歌曲", color = BlushPink)
                                }
                            }
                        }
                    }
                }
            }

            if (isLoadingTracks && playlist.tracks.isEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(color = BlushPink, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("正在从音乐平台加载歌单曲目...")
                    }
                }
            } else if (playlist.tracks.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.MusicNote,
                                contentDescription = null,
                                tint = BlushPink,
                                modifier = Modifier.size(36.dp),
                            )
                            Text(
                                text = "该歌单暂无歌曲",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "可在首页、搜索点击红心收藏，或在播放详情页将歌曲添加到此歌单。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(playlist.tracks, key = { idx, t -> "${t.uriString}_$idx" }) { index, track ->
                    val isCurrent = currentTrackUri == track.uriString
                    val dlKey = trackDownloadKey(track)
                    val isLocalFile = track.uriString.startsWith("file://") || track.uriString.startsWith("content://")
                    val isDownloaded = isLocalFile || dlKey in downloadedKeys
                    val isDownloading = dlKey in downloadingIds

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("playlist_detail_track_$index")
                            .clickable { onPlayPlaylist(playlist.tracks, index) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isCurrent) {
                            BlushPink.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = BorderStroke(
                            width = if (isCurrent) 1.2.dp else 1.dp,
                            color = if (isCurrent) BlushPink.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (isCurrent) {
                                Icon(
                                    imageVector = AppIcons.GraphicEq,
                                    contentDescription = "正在播放",
                                    tint = BlushPink,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Text(
                                    text = String.format(Locale.US, "%02d", index + 1),
                                    style = MonoTimeStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(22.dp),
                                )
                            }
                            DsfArtwork(
                                artworkPath = track.artworkPath,
                                modifier = Modifier.size(48.dp),
                                cornerRadius = 10.dp,
                                highlightBorder = isCurrent,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isCurrent) BlushPink else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    DsdRateBadge(label = track.dsdRateLabel, isSignalActive = isCurrent && isPlaying)
                                    Text(
                                        text = "${track.artist} · ${formatDurationMs(track.durationMs)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (!isLocalFile) {
                                IconButton(
                                    onClick = { onDownloadTrack(track) },
                                    enabled = !isDownloading,
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    when {
                                        isDownloading -> CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = BlushPink,
                                        )
                                        isDownloaded -> Icon(
                                            imageVector = AppIcons.DownloadDone,
                                            contentDescription = "已下载",
                                            tint = SignalTeal,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        else -> Icon(
                                            imageVector = AppIcons.Download,
                                            contentDescription = "下载歌曲",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            if (canRemoveTrack) {
                                IconButton(
                                    onClick = { onRemoveTrackFromPlaylist(playlist, track) },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.DeleteOutline,
                                        contentDescription = "移出歌单",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
