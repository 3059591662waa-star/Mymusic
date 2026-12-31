package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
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
import com.example.data.MusicPlatform
import com.example.data.OnlineTrackItem
import com.example.data.PlatformQuickPlaylist
import com.example.data.SearchDiscoverState
import com.example.ui.OnlineSearchUiState
import com.example.ui.components.AppIcons
import com.example.ui.components.DsfArtwork
import com.example.ui.components.PlatformBrandIcon
import com.example.ui.components.SafePullToRefreshBox
import com.example.ui.theme.BlushPink
import com.example.ui.theme.SignalTeal
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    searchState: OnlineSearchUiState,
    discoverState: SearchDiscoverState,
    enabledPlatforms: Set<MusicPlatform> = MusicPlatform.DEFAULT_ENABLED_PLATFORMS,
    bookmarkedIds: Set<String>,
    downloadedKeys: Set<String>,
    downloadingIds: Set<String>,
    onQueryChange: (String) -> Unit,
    onExecuteSearch: (String) -> Unit,
    onSelectPlatform: (MusicPlatform) -> Unit,
    onClearRecent: () -> Unit,
    onRefreshDiscover: () -> Unit,
    onOpenChartBoard: (ChartGridItem) -> Unit,
    onOpenQuickPlaylist: (PlatformQuickPlaylist) -> Unit = {},
    onPlayOnlineTrack: (OnlineTrackItem, List<OnlineTrackItem>) -> Unit,
    onAddOnlineToQueue: (OnlineTrackItem) -> Unit,
    onToggleOnlineBookmark: (OnlineTrackItem) -> Unit,
    onDownloadOnlineTrack: (OnlineTrackItem) -> Unit,
    onLoadMore: () -> Unit = {},
) {
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    val isSearchActive = searchState.hasSearched && searchState.query.isNotBlank()

    LaunchedEffect(
        listState,
        searchState.onlineResults.size,
        searchState.hasMoreResults,
        searchState.isSearching,
        searchState.isLoadingMore,
        searchState.hasSearched,
    ) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { lastVisible ->
                val totalCount = listState.layoutInfo.totalItemsCount
                if (
                    searchState.hasSearched &&
                    !searchState.isSearching &&
                    !searchState.isLoadingMore &&
                    searchState.hasMoreResults &&
                    searchState.onlineResults.isNotEmpty() &&
                    totalCount > 0 &&
                    lastVisible >= totalCount - 5
                ) {
                    onLoadMore()
                }
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        // 固定单行搜索框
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
                shape = RoundedCornerShape(16.dp),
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
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier
                    .height(50.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("execute_search_button"),
            ) {
                Text("搜索", fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }

        // 平台快捷切换横幅
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val availablePlatforms = MusicPlatform.entries.filter { it in enabledPlatforms }
                availablePlatforms.forEach { platform ->
                    val selected = searchState.selectedPlatform == platform
                    val chipContainerColor by animateColorAsState(
                        targetValue = if (selected) platform.accentColor.copy(alpha = 0.22f) else Color.Transparent,
                        animationSpec = tween(180),
                        label = "search_platform_bg",
                    )
                    val chipBorderColor by animateColorAsState(
                        targetValue = if (selected) platform.accentColor.copy(alpha = 0.72f) else Color.Transparent,
                        animationSpec = tween(180),
                        label = "search_platform_border",
                    )
                    val chipTextColor by animateColorAsState(
                        targetValue = if (selected) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(180),
                        label = "search_platform_text",
                    )
                    Surface(
                        onClick = { onSelectPlatform(platform) },
                        shape = RoundedCornerShape(10.dp),
                        color = chipContainerColor,
                        border = if (selected) BorderStroke(1.dp, chipBorderColor) else null,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("search_filter_${platform.name.lowercase()}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PlatformBrandIcon(platform = platform, size = 16.dp)
                            Text(
                                text = platform.shortName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = chipTextColor,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        SafePullToRefreshBox(
            isLoading = if (isSearchActive) searchState.isSearching else discoverState.isLoading,
            onRefresh = {
                if (isSearchActive) {
                    onExecuteSearch(searchState.query)
                } else {
                    onRefreshDiscover()
                }
            },
            modifier = Modifier.weight(1f),
        ) { isPullRefreshing ->
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Top,
            ) {
                item(key = "search_inline_loading") {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = searchState.isSearching && !isPullRefreshing,
                        enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(180)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 24.dp, bottom = 36.dp),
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
                                text = "搜索中...",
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
                                    modifier = Modifier.padding(bottom = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    searchState.recentQueries.forEach { recent ->
                                        Surface(
                                            onClick = {
                                                onQueryChange(recent)
                                                onExecuteSearch(recent)
                                            },
                                            shape = RoundedCornerShape(12.dp),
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

                    val availablePlatforms = MusicPlatform.entries.filter { it in enabledPlatforms }
                    val selectedPlatform = if (searchState.selectedPlatform in enabledPlatforms) {
                        searchState.selectedPlatform
                    } else {
                        availablePlatforms.firstOrNull() ?: MusicPlatform.NETEASE
                    }
                    val showNeteaseGrids = selectedPlatform == MusicPlatform.NETEASE && MusicPlatform.NETEASE in enabledPlatforms
                    val visibleGlobalCharts = if (showNeteaseGrids) discoverState.globalCharts else emptyList()
                    val visibleLanguageGenres = if (showNeteaseGrids) discoverState.languageGenres else emptyList()
                    val visiblePlatformCharts = discoverState.platformCharts.filter {
                        it.platform == selectedPlatform && it.platform in enabledPlatforms
                    }

                    val hasVisibleDiscoverContent = visibleGlobalCharts.isNotEmpty() ||
                        visibleLanguageGenres.isNotEmpty() ||
                        visiblePlatformCharts.isNotEmpty()

                    if (discoverState.isLoading && !hasVisibleDiscoverContent && !isPullRefreshing) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 28.dp, bottom = 40.dp),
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
                                    text = "加载中...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else if (!hasVisibleDiscoverContent && !discoverState.isLoading) {
                        item {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp),
                                shape = RectangleShape,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Text(
                                    text = discoverState.errorMessage
                                        ?: "暂无${selectedPlatform.displayName}榜单数据，下拉页面即可刷新",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(14.dp),
                                )
                            }
                        }
                    }

                    if (visibleGlobalCharts.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp),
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
                                    text = "全球热榜",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        val globalRows = visibleGlobalCharts.chunked(3)
                        items(
                            items = globalRows,
                            key = { rowItems -> "g_${rowItems.joinToString("|") { it.id }}" },
                        ) { rowItems ->
                            Box(
                                modifier = Modifier
                                    .animateItem()
                                    .padding(bottom = 12.dp),
                            ) {
                                ChartSquareGridRow(
                                    items = rowItems,
                                    onSelectItem = onOpenChartBoard,
                                )
                            }
                        }
                    }

                    if (visibleLanguageGenres.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, bottom = 10.dp),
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
                                    text = "语种精选",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        val langRows = visibleLanguageGenres.chunked(3)
                        items(
                            items = langRows,
                            key = { rowItems -> "l_${rowItems.joinToString("|") { it.id }}" },
                        ) { rowItems ->
                            Box(
                                modifier = Modifier
                                    .animateItem()
                                    .padding(bottom = 12.dp),
                            ) {
                                ChartSquareGridRow(
                                    items = rowItems,
                                    onSelectItem = onOpenChartBoard,
                                )
                            }
                        }
                    }

                    if (visiblePlatformCharts.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.MusicNote,
                                    contentDescription = null,
                                    tint = BlushPink,
                                    modifier = Modifier.size(19.dp),
                                )
                                Text(
                                    text = "${selectedPlatform.displayName} 榜单",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        // 所有音乐平台榜单统一采用网易云三列方形封面网格排版
                        val platformRows = visiblePlatformCharts.chunked(3)
                        items(
                            items = platformRows,
                            key = { rowBoards -> "p_${rowBoards.joinToString("|") { "${it.platform.name}:${it.id}" }}" },
                        ) { rowBoards ->
                            Box(
                                modifier = Modifier
                                    .animateItem()
                                    .padding(bottom = 12.dp),
                            ) {
                                PlatformChartSquareGridRow(
                                    boards = rowBoards,
                                    onSelectBoard = onOpenQuickPlaylist,
                                )
                            }
                        }
                    }
                }

                // 在线平台结果
                if (searchState.onlineResults.isNotEmpty()) {
                    itemsIndexed(
                        searchState.onlineResults,
                        key = { idx, it -> "online_${it.platform.name}_${it.id}_$idx" },
                    ) { index, item ->
                        val key = "${item.platform.name}:${item.id}"
                        val isBookmarked = key in bookmarkedIds
                        val isDownloaded = key in downloadedKeys
                        val isDownloading = key in downloadingIds
                        Column(modifier = Modifier.animateItem()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlayOnlineTrack(item, searchState.onlineResults) }
                                    .padding(horizontal = 4.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DsfArtwork(
                                    artworkPath = item.coverUrl,
                                    modifier = Modifier.size(52.dp),
                                    cornerRadius = 0.dp,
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
                                            shape = RectangleShape,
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
                            if (index < searchState.onlineResults.lastIndex) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                    item(key = "search_load_more_footer") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                searchState.isLoadingMore -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = BlushPink,
                                            strokeWidth = 2.dp,
                                        )
                                        Text(
                                            text = "正在加载更多...",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                searchState.hasMoreResults -> {
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(onClick = onLoadMore)
                                            .padding(horizontal = 20.dp, vertical = 10.dp)
                                            .testTag("search_load_more_button"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "加载更多",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = BlushPink,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                                else -> {
                                    Text(
                                        text = "已加载全部 ${searchState.onlineResults.size} 首结果",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                } else if (searchState.hasSearched && !searchState.isSearching && searchState.onlineResults.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "未找到相关曲目",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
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
            ChartSquareGridTile(
                title = chart.title,
                badge = chart.badge,
                coverUrl = chart.coverUrl,
                testTag = "chart_grid_${chart.id}",
                onClick = { onSelectItem(chart) },
                modifier = Modifier.weight(1f),
            )
        }
        repeat(3 - items.size) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun PlatformChartSquareGridRow(
    boards: List<PlatformQuickPlaylist>,
    onSelectBoard: (PlatformQuickPlaylist) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        boards.forEach { board ->
            val cleanTitle = board.title
                .removePrefix("${board.platform.displayName} · ")
                .removePrefix("${board.platform.shortName} · ")
            val badgeLabel = when {
                board.tracks.isNotEmpty() -> "${board.tracks.size}首"
                board.trackCount > 0 -> "${board.trackCount}首"
                else -> "精选"
            }
            ChartSquareGridTile(
                title = cleanTitle,
                badge = badgeLabel,
                coverUrl = board.coverUrl ?: board.tracks.firstNotNullOfOrNull { it.coverUrl },
                testTag = "platform_chart_${board.id}",
                onClick = { onSelectBoard(board) },
                modifier = Modifier.weight(1f),
            )
        }
        repeat(3 - boards.size) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ChartSquareGridTile(
    title: String,
    badge: String,
    coverUrl: String?,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RectangleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = title,
                    placeholder = painterResource(id = R.drawable.img_sacd_default_cover),
                    error = painterResource(id = R.drawable.img_sacd_default_cover),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.img_sacd_default_cover),
                    contentDescription = title,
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
                shape = RectangleShape,
                color = Color(0xAA16121A),
                border = BorderStroke(0.5.dp, BlushPink.copy(alpha = 0.6f)),
            ) {
                Text(
                    text = badge,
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
            text = title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp,
        )
    }
}
