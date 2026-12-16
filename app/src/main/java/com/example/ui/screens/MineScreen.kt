package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DsfTrackEntity
import com.example.data.FavoritePlaylistCard
import com.example.data.MusicPlatform
import com.example.data.PlatformAccountSession
import com.example.ui.PureDsfViewModel
import com.example.ui.components.AppIcons
import com.example.ui.components.DsfArtwork
import com.example.ui.components.PlatformBrandIcon
import com.example.ui.theme.BlushPink

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MineScreen(
    accountSessions: Map<MusicPlatform, PlatformAccountSession>,
    favoritePlaylists: List<FavoritePlaylistCard>,
    playlistSearchQuery: String = "",
    onPlaylistSearchChange: (String) -> Unit = {},
    isRefreshing: Boolean = false,
    onRefreshPlaylists: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenPlatforms: () -> Unit,
    onOpenLocalMusic: () -> Unit,
    onOpenCreatePlaylist: () -> Unit,
    onOpenPlaylistDetail: (FavoritePlaylistCard) -> Unit,
    onPlayPlaylist: (List<DsfTrackEntity>, Int) -> Unit,
    onDeletePlaylist: (String) -> Unit,
) {
    val loggedInSessions = remember(accountSessions) {
        MusicPlatform.entries.mapNotNull { accountSessions[it]?.takeIf { s -> s.isLoggedIn } }
    }
    val firstSyncedAvatarSession = remember(loggedInSessions) {
        loggedInSessions.firstOrNull { !it.avatarUrl.isNullOrBlank() } ?: loggedInSessions.firstOrNull()
    }
    val filteredPlaylists = remember(favoritePlaylists, playlistSearchQuery) {
        val q = playlistSearchQuery.trim().lowercase()
        if (q.isEmpty()) {
            favoritePlaylists
        } else {
            favoritePlaylists.filter { playlist ->
                playlist.title.lowercase().contains(q) ||
                    playlist.subtitle.lowercase().contains(q) ||
                    (playlist.platform?.displayName?.lowercase()?.contains(q) == true) ||
                    (playlist.platform?.shortName?.lowercase()?.contains(q) == true) ||
                    playlist.tracks.any { track ->
                        track.title.lowercase().contains(q) ||
                            track.artist.lowercase().contains(q) ||
                            track.album.lowercase().contains(q)
                    }
            }
        }
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefreshPlaylists,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
        // 顶部栏：「我的」 + 右上角紧凑「设置」按钮
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "我的",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mine_open_settings"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "打开设置",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }

        // 「我的音乐平台」聚合入口卡片
        item {
            Surface(
                onClick = onOpenPlatforms,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("mine_open_platforms"),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = null,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    BlushPink.copy(alpha = 0.10f),
                                    Color.Transparent,
                                ),
                            ),
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, BlushPink.copy(alpha = 0.65f), CircleShape),
                        ) {
                            SyncedUserAvatar(
                                avatarUrl = firstSyncedAvatarSession?.avatarUrl,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "我的音乐平台",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (loggedInSessions.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = BlushPink.copy(alpha = 0.18f),
                                    ) {
                                        Text(
                                            text = "${loggedInSessions.size}/${MusicPlatform.entries.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = BlushPink,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            Text(
                                text = firstSyncedAvatarSession?.displayName ?: "未登录",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "进入我的音乐平台",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 「收藏的歌单」标题栏 + 新建歌单入口（跳转独立二级页面）
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "收藏的歌单",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (playlistSearchQuery.isBlank()) {
                            "${favoritePlaylists.size} 个歌单"
                        } else {
                            "匹配 ${filteredPlaylists.size} / ${favoritePlaylists.size} 个歌单"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onOpenCreatePlaylist,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("mine_create_playlist"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        tint = BlushPink,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("新建歌单", color = BlushPink, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // 我的歌单搜索框（与本地音乐搜索框保持一致样式）
        item {
            OutlinedTextField(
                value = playlistSearchQuery,
                onValueChange = { next -> onPlaylistSearchChange(next.replace('\n', ' ')) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("mine_playlist_search_input"),
                placeholder = { Text("搜索歌单标题、平台或歌曲…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = BlushPink,
                    )
                },
                trailingIcon = {
                    if (playlistSearchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onPlaylistSearchChange("") },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "清除歌单搜索")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BlushPink,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        }

        if (filteredPlaylists.isEmpty() && playlistSearchQuery.isNotBlank()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "未找到匹配的歌单",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            // 收藏的歌单列表（首项为「本地音乐」，其后为「我喜欢的音乐」、自建歌单与平台同步歌单）
            items(filteredPlaylists, key = { it.id }) { playlist ->
                val isLocalCard = playlist.id == PureDsfViewModel.LOCAL_MUSIC_CARD_ID
                FavoritePlaylistRowCard(
                    playlist = playlist,
                    onClick = {
                        if (isLocalCard) {
                            onOpenLocalMusic()
                        } else {
                            onOpenPlaylistDetail(playlist)
                        }
                    },
                    onPlayAll = { onPlayPlaylist(playlist.tracks, 0) },
                    onDelete = if (playlist.isCustom && playlist.customPlaylistId != null) {
                        { onDeletePlaylist(playlist.customPlaylistId) }
                    } else {
                        null
                    },
                )
            }
        }
    }
    }
}

@Composable
private fun FavoritePlaylistRowCard(
    playlist: FavoritePlaylistCard,
    onClick: () -> Unit,
    onPlayAll: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val isLocalCard = playlist.id == PureDsfViewModel.LOCAL_MUSIC_CARD_ID
    val isLikedCard = playlist.id == PureDsfViewModel.LIKED_MUSIC_CARD_ID

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("playlist_card_${playlist.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (isLikedCard || isLocalCard) BlushPink.copy(alpha = 0.32f) else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(BlushPink.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    !playlist.coverUrl.isNullOrBlank() -> {
                        DsfArtwork(
                            artworkPath = playlist.coverUrl,
                            modifier = Modifier.fillMaxSize(),
                            cornerRadius = 12.dp,
                        )
                    }
                    playlist.platform != null -> {
                        PlatformBrandIcon(platform = playlist.platform, size = 38.dp)
                    }
                    isLocalCard -> {
                        Icon(
                            imageVector = AppIcons.LibraryMusic,
                            contentDescription = null,
                            tint = BlushPink,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    isLikedCard -> {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = BlushPink,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = AppIcons.MusicNote,
                            contentDescription = null,
                            tint = BlushPink,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = playlist.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (playlist.isPlatformSynced && playlist.platform != null) {
                        PlatformBrandIcon(platform = playlist.platform, size = 16.dp)
                    }
                }
                val subText = if (playlist.isPlatformSynced && playlist.platform != null) {
                    "${playlist.trackCount} 首 · ${playlist.platform.shortName}"
                } else {
                    "${playlist.trackCount} 首"
                }
                Text(
                    text = subText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (playlist.tracks.isNotEmpty()) {
                IconButton(
                    onClick = onPlayAll,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "播放歌单",
                        tint = BlushPink,
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "查看详情",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = AppIcons.DeleteOutline,
                        contentDescription = "删除歌单",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
