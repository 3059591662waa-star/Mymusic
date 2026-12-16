package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ChartGridItem
import com.example.data.DsfTrackEntity
import com.example.data.MusicPlatform
import com.example.data.OnlineTrackItem
import com.example.data.SearchDiscoverState
import com.example.ui.OnlineSearchUiState
import com.example.ui.components.AppIcons
import com.example.ui.components.DsdRateBadge
import com.example.ui.components.DsfArtwork
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.BlushPink
import com.example.ui.theme.SignalTeal

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    searchState: OnlineSearchUiState,
    discoverState: SearchDiscoverState,
    bookmarkedIds: Set<String>,
    downloadedKeys: Set<String>,
    downloadingIds: Set<String>,
    onQueryChange: (String) -> Unit,
    onExecuteSearch: (String) -> Unit,
    onSelectPlatform: (MusicPlatform?, Boolean) -> Unit,
    onClearRecent: () -> Unit,
    onRefreshDiscover: () -> Unit,
    onOpenChartBoard: (ChartGridItem) -> Unit,
    onPlayOnlineTrack: (OnlineTrackItem, List<OnlineTrackItem>) -> Unit,
    onAddOnlineToQueue: (OnlineTrackItem) -> Unit,
    onToggleOnlineBookmark: (OnlineTrackItem) -> Unit,
    onDownloadOnlineTrack: (OnlineTrackItem) -> Unit,
    onPlayLocalTrack: (DsfTrackEntity, List<DsfTrackEntity>) -> Unit,
    onAddLocalToQueue: (DsfTrackEntity) -> Unit,
) {
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // 固定单行搜索框：避免占位符过长或输入换行导致外框变形
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = searchState.query,
                onValueChange = { next ->
                    onQueryChange(next.replace('\n', ' '))
                },
                placeholder = {
                    Text(
                        text = "搜索歌曲、歌手或专辑",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = BlushPink)
                },
                trailingIcon = {
                    if (searchState.query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "清除搜索内容")
                        }
                    }
                },
                singleLine = true,
                maxLines = 1,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        onExecuteSearch(searchState.query)
                    },
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BlushPink,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("search_query_input"),
            )

            Button(
                onClick = {
                    focusManager.clearFocus()
                    onExecuteSearch(searchState.query)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = BlushPink,
                    contentColor = Color(0xFF3E101D),
                ),
                shape = RoundedCornerShape(24.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .height(50.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("execute_search_button"),
            ) {
                Text("搜索", fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }

        // 按音乐平台筛选搜索结果
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val allSelected = !searchState.localOnly && searchState.selectedPlatform == null
            FilterChip(
                selected = allSelected,
                onClick = { onSelectPlatform(null, false) },
                label = { Text("全平台", maxLines = 1) },
                modifier = Modifier.testTag("search_filter_all"),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = BlushPink.copy(alpha = 0.22f),
                    selectedLabelColor = BlushPink,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = allSelected,
                    selectedBorderColor = BlushPink,
                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )

            FilterChip(
                selected = searchState.localOnly,
                onClick = { onSelectPlatform(null, true) },
                label = { Text("本地音乐", maxLines = 1) },
                modifier = Modifier.testTag("search_filter_local"),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = BlushPink.copy(alpha = 0.22f),
                    selectedLabelColor = BlushPink,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = searchState.localOnly,
                    selectedBorderColor = BlushPink,
                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )

            MusicPlatform.entries.forEach { platform ->
                val selected = !searchState.localOnly && searchState.selectedPlatform == platform
                FilterChip(
                    selected = selected,
                    onClick = { onSelectPlatform(platform, false) },
                    label = { Text(platform.shortName, maxLines = 1) },
                    modifier = Modifier.testTag("search_filter_${platform.name.lowercase()}"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = platform.accentColor.copy(alpha = 0.22f),
                        selectedLabelColor = BlushPink,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        selectedBorderColor = BlushPink,
                        borderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (searchState.isSearching) {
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
                        val scopeLabel = searchState.selectedPlatform?.displayName ?: "全网与本地曲库"
                        Text(
                            text = "正在检索 $scopeLabel...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (!searchState.hasSearched && searchState.query.isBlank()) {
                if (searchState.recentQueries.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "最近搜索",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                IconButton(
                                    onClick = onClearRecent,
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.DeleteSweep,
                                        contentDescription = "清空搜索历史",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                searchState.recentQueries.forEach { recent ->
                                    Surface(
                                        onClick = {
                                            onQueryChange(recent)
                                            onExecuteSearch(recent)
                                        },
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                    ) {
                                        Text(
                                            text = recent,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (discoverState.isLoading && discoverState.globalCharts.isEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = BlushPink,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "正在获取全球榜单与语种精选...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (!discoverState.errorMessage.isNullOrBlank() && discoverState.globalCharts.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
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
                                    text = discoverState.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = onRefreshDiscover) {
                                    Text("刷新", color = BlushPink)
                                }
                            }
                        }
                    }
                }

                if (discoverState.globalCharts.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.PublicGlobe,
                                    contentDescription = null,
                                    tint = BlushPink,
                                    modifier = Modifier.size(19.dp),
                                )
                                Text(
                                    text = "全球国家热榜 · TopHit / Billboard",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            IconButton(
                                onClick = onRefreshDiscover,
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "刷新榜单",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    val globalRows = discoverState.globalCharts.chunked(3)
                    items(globalRows) { rowItems ->
                        ChartSquareGridRow(
                            items = rowItems,
                            onSelectItem = onOpenChartBoard,
                        )
                    }
                }

                if (discoverState.languageGenres.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Language,
                                contentDescription = null,
                                tint = BlushPink,
                                modifier = Modifier.size(19.dp),
                            )
                            Text(
                                text = "语种与曲风精选方格",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    val langRows = discoverState.languageGenres.chunked(3)
                    items(langRows) { rowItems ->
                        ChartSquareGridRow(
                            items = rowItems,
                            onSelectItem = onOpenChartBoard,
                        )
                    }
                }
            }

            // 本地音乐匹配结果（全平台或仅本地音乐时显示）
            if ((searchState.localOnly || searchState.selectedPlatform == null) && searchState.localResults.isNotEmpty()) {
                item {
                    Text(
                        text = "本地音乐 (${searchState.localResults.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = BlushPink,
                    )
                }
                items(searchState.localResults, key = { "local_${it.uriString}" }) { track ->
                    Surface(
                        onClick = { onPlayLocalTrack(track, searchState.localResults) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            DsfArtwork(
                                artworkPath = track.artworkPath,
                                modifier = Modifier.size(50.dp),
                                cornerRadius = 10.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${track.artist} · ${formatDurationMs(track.durationMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            DsdRateBadge(label = track.dsdRateLabel, isSignalActive = track.isDsd)
                            IconButton(
                                onClick = { onAddLocalToQueue(track) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    imageVector = AppIcons.PlaylistAdd,
                                    contentDescription = "加入队列",
                                )
                            }
                        }
                    }
                }
            }

            // 在线平台结果（未限定仅本地时展示）
            if (!searchState.localOnly && searchState.onlineResults.isNotEmpty()) {
                item {
                    val headerText = if (searchState.selectedPlatform != null) {
                        "${searchState.selectedPlatform.displayName} 结果 (${searchState.onlineResults.size})"
                    } else {
                        "全网流媒体结果 (${searchState.onlineResults.size})"
                    }
                    Text(
                        text = headerText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                items(searchState.onlineResults, key = { "online_${it.platform.name}_${it.id}" }) { item ->
                    val key = "${item.platform.name}:${item.id}"
                    val isBookmarked = key in bookmarkedIds
                    val isDownloaded = key in downloadedKeys
                    val isDownloading = key in downloadingIds
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onPlayOnlineTrack(item, searchState.onlineResults) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DsfArtwork(
                                artworkPath = item.coverUrl,
                                modifier = Modifier.size(52.dp),
                                cornerRadius = 10.dp,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = item.title,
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
                                        color = item.platform.accentColor.copy(alpha = 0.22f),
                                    ) {
                                        Text(
                                            text = item.platform.shortName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = BlushPink,
                                            fontSize = 10.sp,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                        )
                                    }
                                    Text(
                                        text = "${item.artist} · ${item.album}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onToggleOnlineBookmark(item) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = "收藏歌曲",
                                    tint = if (isBookmarked) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            IconButton(
                                onClick = { onDownloadOnlineTrack(item) },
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
                                        modifier = Modifier.size(19.dp),
                                    )
                                    else -> Icon(
                                        imageVector = AppIcons.Download,
                                        contentDescription = "下载歌曲",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onAddOnlineToQueue(item) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    imageVector = AppIcons.PlaylistAdd,
                                    contentDescription = "加入播放队列",
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                }
            } else if (searchState.hasSearched && !searchState.isSearching &&
                (searchState.localOnly && searchState.localResults.isEmpty() ||
                    !searchState.localOnly && searchState.onlineResults.isEmpty() && searchState.localResults.isEmpty())
            ) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "当前筛选下未找到相关曲目，可切换音乐平台或更换关键词重试。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartSquareGridRow(
    items: List<ChartGridItem>,
    onSelectItem: (ChartGridItem) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items.forEach { chart ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelectItem(chart) }
                    .testTag("chart_grid_${chart.id}"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    if (!chart.coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = chart.coverUrl,
                            contentDescription = chart.title,
                            placeholder = painterResource(id = R.drawable.img_sacd_default_cover),
                            error = painterResource(id = R.drawable.img_sacd_default_cover),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.img_sacd_default_cover),
                            contentDescription = chart.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0x33000000), Color.Transparent, Color(0xBB0E0B0F)),
                                ),
                            ),
                    )

                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp),
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xAA16121A),
                        border = BorderStroke(0.5.dp, BlushPink.copy(alpha = 0.6f)),
                    ) {
                        Text(
                            text = chart.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = BlushPink,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }

                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(18.dp),
                    )
                }

                Text(
                    text = chart.title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp,
                )
            }
        }
        repeat(3 - items.size) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}
