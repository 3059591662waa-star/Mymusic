package com.example.ui.screens

import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.rememberCoroutineScope
import com.example.share.PreparedTrackShare
import com.example.share.TrackShareHelper
import kotlinx.coroutines.launch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DsfTrackEntity
import com.example.data.LrcParser
import com.example.data.LyricsUiState
import com.example.data.MusicPlatform
import com.example.data.OnlineLyricsCandidate
import com.example.data.OnlineTrackItem
import com.example.data.PlatformQuickPlaylist
import com.example.ui.OnlinePlaylistViewState
import com.example.ui.components.AppIcons
import com.example.ui.components.DsfArtwork
import com.example.ui.components.PlatformBrandIcon
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalTeal
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlinePlaylistScreen(
    playlistState: OnlinePlaylistViewState?,
    bookmarkedIds: Set<String>,
    downloadedKeys: Set<String>,
    downloadingIds: Set<String>,
    onPlayTrack: (OnlineTrackItem, List<OnlineTrackItem>) -> Unit,
    onAddToQueue: (OnlineTrackItem) -> Unit,
    onToggleBookmark: (OnlineTrackItem) -> Unit,
    onDownloadTrack: (OnlineTrackItem) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    Scaffold(
        contentWindowInsets = WindowInsets.statusBars,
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
                        text = playlistState?.title ?: "精选歌单",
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
        if (playlistState == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text("暂无歌单内容", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Top,
        ) {
            item {
                Surface(
                    shape = RectangleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        DsfArtwork(
                            artworkPath = playlistState.coverUrl,
                            modifier = Modifier.size(68.dp),
                            cornerRadius = 0.dp,
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = playlistState.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                playlistState.platform?.let {
                                    PlatformBrandIcon(platform = it, size = 18.dp)
                                }
                            }
                            val countSuffix = if (playlistState.tracks.isNotEmpty()) " · ${playlistState.tracks.size} 首" else ""
                            Text(
                                text = "${playlistState.badge}$countSuffix",
                                style = MaterialTheme.typography.bodySmall,
                                color = BlushPink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (playlistState.tracks.isNotEmpty()) {
                            Button(
                                onClick = {
                                    onPlayTrack(playlistState.tracks.first(), playlistState.tracks)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BlushPink,
                                    contentColor = Color(0xFF3E101D),
                                ),
                                shape = RectangleShape,
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("全部播放")
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (playlistState.isLoading && playlistState.tracks.isEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(color = BlushPink, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("正在加载榜单曲目...")
                    }
                }
            } else if (playlistState.tracks.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("暂未获取到曲目，请稍后重试", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                itemsIndexed(
                    playlistState.tracks,
                    key = { idx, t -> "${t.platform.name}:${t.id}_$idx" },
                ) { index, track ->
                    val key = "${track.platform.name}:${track.id}"
                    val isBookmarked = key in bookmarkedIds
                    val isDownloaded = key in downloadedKeys
                    val isDownloading = key in downloadingIds

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPlayTrack(track, playlistState.tracks) }
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = String.format(Locale.US, "%02d", index + 1),
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(24.dp),
                        )
                        DsfArtwork(
                            artworkPath = track.coverUrl,
                            modifier = Modifier.size(46.dp),
                            cornerRadius = 0.dp,
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${track.artist} · ${track.album}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { onToggleBookmark(track) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "红心收藏",
                                tint = if (isBookmarked) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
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
                        IconButton(
                            onClick = { onAddToQueue(track) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                imageVector = AppIcons.PlaylistAdd,
                                contentDescription = "加入队列",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (index < playlistState.tracks.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlatformQuickPlaylistsScreen(
    platform: MusicPlatform?,
    playlists: List<PlatformQuickPlaylist>,
    isLoading: Boolean,
    onSelectPlaylist: (PlatformQuickPlaylist) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    Scaffold(
        contentWindowInsets = WindowInsets.statusBars,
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        platform?.let { PlatformBrandIcon(platform = it, size = 24.dp) }
                        Text(
                            text = "${platform?.displayName ?: "平台"} 精选歌单",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        if (isLoading && playlists.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = BlushPink, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("正在拉取平台歌单...")
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(playlists, key = { "${it.platform.name}_${it.id}" }) { pl ->
                    Surface(
                        onClick = { onSelectPlaylist(pl) },
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            DsfArtwork(
                                artworkPath = pl.coverUrl,
                                modifier = Modifier.size(56.dp),
                                cornerRadius = 0.dp,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = pl.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${pl.trackCount} 首",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "进入歌单",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatePlaylistScreen(
    onConfirm: (String, String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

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
                        text = "新建收藏歌单",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Button(
                    onClick = {
                        onConfirm(title.trim(), description.trim())
                    },
                    enabled = title.trim().isNotEmpty(),
                    shape = RectangleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlushPink,
                        contentColor = Color(0xFF3E101D),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .height(50.dp)
                        .testTag("create_playlist_confirm"),
                ) {
                    Text("创建歌单", fontWeight = FontWeight.Bold)
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("歌单名称") },
                placeholder = { Text("例如：深夜独听 / Hi-Res 精选") },
                singleLine = true,
                shape = RectangleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_playlist_title_input"),
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("歌单简介（选填）") },
                singleLine = false,
                minLines = 2,
                maxLines = 4,
                shape = RectangleShape,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackPickerScreen(
    availableTracks: List<DsfTrackEntity>,
    onPickTrack: (DsfTrackEntity) -> Unit,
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
                        text = "选择要加入歌单的歌曲",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        if (availableTracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "暂无可选歌曲",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.Top,
            ) {
                itemsIndexed(availableTracks, key = { idx, it -> "${it.uriString}_$idx" }) { index, track ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPickTrack(track) }
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DsfArtwork(
                            artworkPath = track.artworkPath,
                            modifier = Modifier.size(44.dp),
                            cornerRadius = 0.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = track.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(Icons.Filled.Add, contentDescription = "添加", tint = BlushPink)
                    }
                    if (index < availableTracks.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LyricsSearchContent(
    title: String,
    onTitleChange: (String) -> Unit,
    artist: String,
    onArtistChange: (String) -> Unit,
    candidates: List<OnlineLyricsCandidate>,
    isSearching: Boolean,
    onSearchCandidates: () -> Unit,
    onSelectCandidate: (OnlineLyricsCandidate) -> Unit,
    showInlineApplyButton: Boolean = true,
    onDirectMatch: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            label = { Text("歌曲名称") },
            singleLine = true,
            shape = RectangleShape,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = artist,
            onValueChange = onArtistChange,
            label = { Text("艺术家 / 歌手 (选填)") },
            singleLine = true,
            shape = RectangleShape,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = onSearchCandidates,
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize(),
            shape = RectangleShape,
            border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.7f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = BlushPink),
        ) {
            if (isSearching) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = BlushPink)
                Spacer(Modifier.width(8.dp))
            } else {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text("检索候选歌词列表")
        }

        if (candidates.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LazyColumn(
                modifier = if (showInlineApplyButton) {
                    Modifier.heightIn(max = 220.dp)
                } else {
                    Modifier.weight(1f)
                },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(candidates.take(20)) { cand ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectCandidate(cand) },
                        shape = RectangleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = cand.trackName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val lyricModeBadge = when {
                                cand.hasBilingualTranslation && !cand.syncedLyrics.isNullOrBlank() -> "逐行双语 LRC"
                                !cand.syncedLyrics.isNullOrBlank() -> "逐行 LRC"
                                else -> "纯文本"
                            }
                            Text(
                                text = "${cand.artistName} · [${cand.sourceName}] $lyricModeBadge",
                                style = MonoBadgeStyle,
                                color = BlushPink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (showInlineApplyButton) {
            Button(
                onClick = onDirectMatch,
                enabled = title.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BlushPink,
                    contentColor = Color(0xFF3E101D),
                ),
                shape = RectangleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text("自动联网匹配并应用", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun ShareTrackContent(
    track: DsfTrackEntity?,
    qualityLabel: String,
    lyricsState: LyricsUiState,
    positionMs: Long,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onPrepareAudioShare: (suspend (DsfTrackEntity) -> Result<PreparedTrackShare>)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isPreparingAudio by remember { mutableStateOf(false) }
    var shareStatusText by remember { mutableStateOf<String?>(null) }

    if (track == null) {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            Text("暂无可分享的歌曲", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val activeLyricExcerpt = remember(lyricsState, positionMs) {
        if (lyricsState is LyricsUiState.Loaded && lyricsState.syncedLines.isNotEmpty()) {
            val idx = LrcParser.findActiveLineIndex(lyricsState.syncedLines, positionMs)
            lyricsState.syncedLines.getOrNull(idx.coerceAtLeast(0))?.let { line ->
                if (!line.translation.isNullOrBlank()) "${line.text}\n${line.translation}" else line.text
            }
        } else {
            null
        }
    }
    val shareText = remember(track, qualityLabel, activeLyricExcerpt) {
        buildShareLinkText(track, qualityLabel, activeLyricExcerpt)
    }

    fun startShareIntent(intent: Intent, targetPackage: String?, appDisplayName: String) {
        if (targetPackage != null) {
            val directIntent = Intent(intent).setPackage(targetPackage)
            val launched = runCatching { context.startActivity(directIntent) }.isSuccess
            if (!launched) {
                Toast.makeText(context, "未检测到${appDisplayName}，已打开系统分享面板", Toast.LENGTH_SHORT).show()
                runCatching {
                    context.startActivity(Intent.createChooser(intent, "分享「${track.title}」"))
                }
            }
        } else {
            runCatching {
                context.startActivity(Intent.createChooser(intent, "分享「${track.title}」"))
            }
        }
    }

    fun copyShareTextNow() {
        runCatching {
            val cm = context.getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("music_share", shareText))
        }
    }

    fun launchShare(targetPackage: String?, appDisplayName: String) {
        if (isPreparingAudio) return
        // Copy immediately so text is available even during preparation
        copyShareTextNow()
        val fallbackTextIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "分享歌曲：${track.title}")
            putExtra(Intent.EXTRA_TEXT, shareText)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val preparer = onPrepareAudioShare
        if (preparer == null) {
            Toast.makeText(context, "已复制分享文案到剪贴板", Toast.LENGTH_SHORT).show()
            startShareIntent(fallbackTextIntent, targetPackage, appDisplayName)
            return
        }
        scope.launch {
            isPreparingAudio = true
            shareStatusText = if (track.uriString.startsWith("file://") || track.uriString.startsWith("content://")) {
                "正在准备本地音频文件（文案已复制到剪贴板）..."
            } else {
                "正在下载完整音频文件（文案已复制到剪贴板）..."
            }
            val result = preparer(track)
            isPreparingAudio = false
            // Refresh clipboard right before leaving the app so WeChat gets the latest clip item
            copyShareTextNow()
            result.onSuccess { prepared ->
                val note = prepared.noticeMessage?.takeIf { it.isNotBlank() }?.let { "（$it）" }.orEmpty()
                shareStatusText = "已准备：${prepared.fileName}$note · 文案已复制到剪贴板"
                Toast.makeText(context, "分享文案已复制，发送音频后可直接粘贴", Toast.LENGTH_SHORT).show()
                val audioIntent = TrackShareHelper.buildShareAudioIntent(
                    audioUri = prepared.contentUri,
                    mimeType = prepared.mimeType,
                    subject = "分享歌曲：${track.title}",
                    shareText = shareText,
                )
                TrackShareHelper.markPendingDeleteAfterShare(prepared.localCacheFile)
                startShareIntent(audioIntent, targetPackage, appDisplayName)
            }.onFailure { err ->
                val reason = err.message ?: "无法下载完整音频文件"
                shareStatusText = "$reason（文案已复制到剪贴板）"
                Toast.makeText(context, "$reason，已复制文案并改为分享文字", Toast.LENGTH_LONG).show()
                startShareIntent(fallbackTextIntent, targetPackage, appDisplayName)
            }
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Surface(
            shape = RectangleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.25f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DsfArtwork(
                    artworkPath = track.artworkPath,
                    modifier = Modifier.size(64.dp),
                    cornerRadius = 0.dp,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${track.artist} · ${track.album}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = qualityLabel,
                        style = MonoBadgeStyle,
                        color = BlushPink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Surface(
            shape = RectangleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = shareText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "分享时将自动复制文案到剪贴板并附带纯净文件名音频，分享返回后自动删除临时文件。",
                    style = MaterialTheme.typography.labelSmall,
                    color = BlushPink.copy(alpha = 0.9f),
                )
            }
        }

        if (isPreparingAudio) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = BlushPink,
                )
                Text(
                    text = shareStatusText ?: "正在准备音频文件...",
                    style = MaterialTheme.typography.bodySmall,
                    color = BlushPink,
                )
            }
        } else if (!shareStatusText.isNullOrBlank()) {
            Text(
                text = shareStatusText!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ShareTargetItem(
                label = "微信",
                icon = AppIcons.ChatBubbleOutline,
                tint = Color(0xFF07C160),
                testTag = "share_wechat",
                onClick = { launchShare("com.tencent.mm", "微信") },
            )
            ShareTargetItem(
                label = "QQ",
                icon = AppIcons.Forum,
                tint = Color(0xFF12B7F5),
                testTag = "share_qq",
                onClick = { launchShare("com.tencent.mobileqq", "QQ") },
            )
            ShareTargetItem(
                label = "微博",
                icon = AppIcons.PublicGlobe,
                tint = Color(0xFFE6162D),
                testTag = "share_weibo",
                onClick = { launchShare("com.sina.weibo", "新浪微博") },
            )
            ShareTargetItem(
                label = "复制文案",
                icon = AppIcons.ContentCopy,
                tint = BlushPink,
                testTag = "share_copy",
                onClick = {
                    copyShareTextNow()
                    Toast.makeText(context, "已复制歌曲与链接分享文案", Toast.LENGTH_SHORT).show()
                    onClose()
                },
            )
            ShareTargetItem(
                label = "更多应用",
                icon = Icons.Filled.Share,
                tint = MaterialTheme.colorScheme.onSurface,
                testTag = "share_system",
                onClick = { launchShare(null, "更多社交软件") },
            )
        }
    }
}

private fun buildShareLinkText(
    track: DsfTrackEntity,
    qualityLabel: String,
    lyricsExcerpt: String?,
): String {
    val platform = track.platformSource?.let {
        runCatching { MusicPlatform.valueOf(it) }.getOrNull()
    }
    val trackId = track.platformTrackId.orEmpty()
    val url = when {
        platform == MusicPlatform.NETEASE && trackId.isNotBlank() ->
            "https://music.163.com/#/song?id=$trackId"
        platform == MusicPlatform.QQ_MUSIC && trackId.isNotBlank() ->
            "https://y.qq.com/n/ryqq/songDetail/$trackId"
        platform == MusicPlatform.APPLE_MUSIC && trackId.isNotBlank() ->
            "https://music.apple.com/cn/song/$trackId"
        platform == MusicPlatform.KUGOU && trackId.isNotBlank() ->
            "https://www.kugou.com/mixsong/$trackId.html"
        platform == MusicPlatform.SODA && trackId.isNotBlank() ->
            "https://music.douyin.com/qishui/share/track?track_id=$trackId"
        else -> ""
    }
    val sb = StringBuilder()
    sb.append("我在「我的音乐」正在收听：${track.title} - ${track.artist}")
    if (track.album.isNotBlank()) {
        sb.append("\n专辑：${track.album}")
    }
    sb.append("\n音质：$qualityLabel")
    if (!lyricsExcerpt.isNullOrBlank()) {
        sb.append("\n「$lyricsExcerpt」")
    }
    if (url.isNotBlank()) {
        sb.append("\n收听链接：$url")
    }
    return sb.toString()
}

@Composable
private fun ShareTargetItem(
    label: String,
    icon: ImageVector,
    tint: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .testTag(testTag),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RectangleShape)
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
