package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.HomeFeedUiState
import com.example.data.HomePlaylistCard
import com.example.data.OnlineTrackItem
import com.example.ui.components.AppIcons
import com.example.ui.components.DsfArtwork
import com.example.ui.theme.BlushPink
import com.example.ui.theme.SignalTeal

@Composable
fun HomeScreen(
    homeFeedState: HomeFeedUiState,
    bookmarkedIds: Set<String>,
    downloadedKeys: Set<String>,
    downloadingIds: Set<String>,
    onOpenSearch: () -> Unit,
    onRefreshFeed: () -> Unit,
    onOpenRadarPlaylist: (HomePlaylistCard) -> Unit,
    onPlayTrack: (OnlineTrackItem, List<OnlineTrackItem>) -> Unit,
    onToggleBookmark: (OnlineTrackItem) -> Unit,
    onDownloadTrack: (OnlineTrackItem) -> Unit,
    onPlayRoaming: () -> Unit,
    onPlayHeartbeat: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // 顶部栏：已移除左上角三条杠菜单，居中「推荐」，右侧搜索入口
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "推荐",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(50))
                            .background(BlushPink),
                    )
                }

                IconButton(
                    onClick = onOpenSearch,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .minimumInteractiveComponentSize()
                        .testTag("home_search_shortcut"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "搜索全网与本地音乐",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }

        // 三大特色推荐大卡：每日推荐、漫游、心动模式
        item {
            val dailyCover = homeFeedState.dailyTracks.firstOrNull()?.coverUrl
            val roamCover = homeFeedState.recommendedTracks.getOrNull(1)?.coverUrl
                ?: homeFeedState.dailyTracks.getOrNull(1)?.coverUrl
            val heartCover = homeFeedState.recommendedTracks.getOrNull(2)?.coverUrl
                ?: homeFeedState.radarPlaylists.firstOrNull()?.coverUrl

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    HeroModeCard(
                        title = "每日推荐",
                        subtitle = "今日限定好歌推荐",
                        coverUrl = dailyCover,
                        tintGradient = listOf(Color(0x33141118), Color(0xCC1A121C)),
                        testTag = "hero_daily_recommend",
                        onClick = {
                            val list = homeFeedState.dailyTracks.ifEmpty { homeFeedState.recommendedTracks }
                            val first = list.firstOrNull()
                            if (first != null) {
                                onPlayTrack(first, list)
                            } else {
                                onRefreshFeed()
                            }
                        },
                    )
                }
                item {
                    HeroModeCard(
                        title = "漫游",
                        subtitle = "多样频道无限畅听",
                        coverUrl = roamCover,
                        tintGradient = listOf(Color(0x443B323A), Color(0xCC292329)),
                        testTag = "hero_roaming",
                        onClick = onPlayRoaming,
                    )
                }
                item {
                    HeroModeCard(
                        title = "心动模式",
                        subtitle = "红心歌曲和相似推荐",
                        coverUrl = heartCover,
                        tintGradient = listOf(Color(0x444A1822), Color(0xD6320F17)),
                        testTag = "hero_heartbeat",
                        onClick = onPlayHeartbeat,
                    )
                }
            }
        }

        if (homeFeedState.isLoading && homeFeedState.radarPlaylists.isEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = BlushPink,
                        strokeWidth = 2.5.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "正在同步精选歌单与每日推荐...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (!homeFeedState.errorMessage.isNullOrBlank() && homeFeedState.recommendedTracks.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = homeFeedState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onRefreshFeed) {
                            Text("重试", color = BlushPink)
                        }
                    }
                }
            }
        }

        // 我的雷达歌单（刷新即可换一批歌单与歌曲，点击打开全屏二级页面）
        if (homeFeedState.radarPlaylists.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "我的雷达歌单",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        IconButton(
                            onClick = onRefreshFeed,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("home_refresh_radar"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "换一批推荐歌单",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(homeFeedState.radarPlaylists, key = { it.id }) { card ->
                            RadarPlaylistCardItem(
                                card = card,
                                onClick = { onOpenRadarPlaylist(card) },
                                onQuickPlay = {
                                    val first = card.tracks.firstOrNull()
                                    if (first != null) {
                                        onPlayTrack(first, card.tracks)
                                    } else {
                                        onOpenRadarPlaylist(card)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        // 根据你喜爱的歌曲推荐（3行一列横向分页列表 + 刷新换一批 + 播放 + 下载）
        if (homeFeedState.recommendedTracks.isNotEmpty()) {
            item {
                val trackColumns = remember(homeFeedState.recommendedTracks) {
                    homeFeedState.recommendedTracks.chunked(3)
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "根据你喜爱的歌曲推荐",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(
                                onClick = onRefreshFeed,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("home_refresh_recommended"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "换一批推荐歌曲",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Surface(
                                onClick = {
                                    val first = homeFeedState.recommendedTracks.firstOrNull()
                                    if (first != null) onPlayTrack(first, homeFeedState.recommendedTracks)
                                },
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.testTag("home_play_recommended_all"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = BlushPink,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "播放",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(trackColumns) { colTracks ->
                            Column(
                                modifier = Modifier.width(316.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                colTracks.forEach { track ->
                                    val key = "${track.platform.name}:${track.id}"
                                    RecommendedStackedTrackRow(
                                        track = track,
                                        isBookmarked = key in bookmarkedIds,
                                        isDownloaded = key in downloadedKeys,
                                        isDownloading = key in downloadingIds,
                                        onPlay = { onPlayTrack(track, homeFeedState.recommendedTracks) },
                                        onBookmark = { onToggleBookmark(track) },
                                        onDownload = { onDownloadTrack(track) },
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

@Composable
private fun HeroModeCard(
    title: String,
    subtitle: String,
    coverUrl: String?,
    tintGradient: List<Color>,
    testTag: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .width(148.dp)
            .height(202.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = title,
                placeholder = painterResource(id = R.drawable.img_library_hero),
                error = painterResource(id = R.drawable.img_library_hero),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.img_library_hero),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(tintGradient)),
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.86f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = "播放$title",
                tint = Color.White,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun RadarPlaylistCardItem(
    card: HomePlaylistCard,
    onClick: () -> Unit,
    onQuickPlay: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(146.dp)
            .clickable(onClick = onClick)
            .testTag("radar_card_${card.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(146.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            if (!card.coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = card.coverUrl,
                    contentDescription = card.title,
                    placeholder = painterResource(id = R.drawable.img_sacd_default_cover),
                    error = painterResource(id = R.drawable.img_sacd_default_cover),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.img_sacd_default_cover),
                    contentDescription = card.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x55000000), Color.Transparent, Color(0xBD0E0B0F)),
                        ),
                    ),
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Headphones,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = card.playCountLabel,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = card.title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 20.sp,
                )
                IconButton(
                    onClick = onQuickPlay,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "播放雷达歌单",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        Text(
            text = card.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun RecommendedStackedTrackRow(
    track: OnlineTrackItem,
    isBookmarked: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    onPlay: () -> Unit,
    onBookmark: () -> Unit,
    onDownload: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onPlay)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DsfArtwork(
            artworkPath = track.coverUrl,
            modifier = Modifier.size(54.dp),
            cornerRadius = 10.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = track.platform.accentColor.copy(alpha = 0.2f),
                ) {
                    Text(
                        text = track.platform.shortName,
                        style = MaterialTheme.typography.labelSmall,
                        color = BlushPink,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(
            onClick = onBookmark,
            modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
            Icon(
                imageVector = if (isBookmarked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = "收藏歌曲",
                tint = if (isBookmarked) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(
            onClick = onDownload,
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
                    contentDescription = "已下载至本地音乐",
                    tint = SignalTeal,
                    modifier = Modifier.size(18.dp),
                )
                else -> Icon(
                    imageVector = AppIcons.Download,
                    contentDescription = "下载至本地音乐",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
