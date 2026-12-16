package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DsfTrackEntity
import com.example.player.PlayerUiState
import com.example.ui.AlbumGroup
import com.example.ui.LibraryFilter
import com.example.ui.LibraryUiState
import com.example.ui.LibraryViewMode
import com.example.ui.components.AppIcons
import com.example.ui.components.DsdRateBadge
import com.example.ui.components.DsfArtwork
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoTimeStyle

@Composable
fun LibraryScreen(
    libraryState: LibraryUiState,
    playerState: PlayerUiState,
    onSearchChange: (String) -> Unit,
    onSelectFilter: (LibraryFilter) -> Unit,
    onSelectViewMode: (LibraryViewMode) -> Unit,
    onImportFiles: () -> Unit,
    onImportFolder: () -> Unit,
    onPlayTrack: (DsfTrackEntity) -> Unit,
    onPlayAlbum: (AlbumGroup) -> Unit,
    onAddToQueue: (DsfTrackEntity) -> Unit,
    onToggleFavorite: (DsfTrackEntity) -> Unit,
    onInspectTrack: (DsfTrackEntity) -> Unit,
    onRemoveTrack: (DsfTrackEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            LibraryHeroHeader(
                trackCount = libraryState.allTracks.size,
                isImporting = libraryState.isImporting,
                onImportFiles = onImportFiles,
                onImportFolder = onImportFolder,
            )
        }

        if (libraryState.allTracks.isEmpty()) {
            item {
                EmptyLibraryCard(
                    onImportFiles = onImportFiles,
                    onImportFolder = onImportFolder,
                )
            }
        } else {
            item {
                OutlinedTextField(
                    value = libraryState.searchQuery,
                    onValueChange = onSearchChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_search_input"),
                    placeholder = { Text(stringResource(R.string.search_placeholder), maxLines = 1) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = BlushPink,
                        )
                    },
                    trailingIcon = {
                        if (libraryState.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchChange("") },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "清除搜索")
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

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LibraryFilter.entries.forEach { filter ->
                            val selected = libraryState.activeFilter == filter
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectFilter(filter) },
                                label = { Text(filter.label) },
                                modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BlushPink.copy(alpha = 0.24f),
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

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = libraryState.viewMode == LibraryViewMode.TRACKS,
                            onClick = { onSelectViewMode(LibraryViewMode.TRACKS) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = BlushPink.copy(alpha = 0.22f),
                                activeContentColor = BlushPink,
                            ),
                            icon = { Icon(AppIcons.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.testTag("view_mode_tracks"),
                        ) {
                            Text("单曲 (${libraryState.filteredTracks.size})")
                        }
                        SegmentedButton(
                            selected = libraryState.viewMode == LibraryViewMode.ALBUMS,
                            onClick = { onSelectViewMode(LibraryViewMode.ALBUMS) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = BlushPink.copy(alpha = 0.22f),
                                activeContentColor = BlushPink,
                            ),
                            icon = { Icon(AppIcons.Album, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.testTag("view_mode_albums"),
                        ) {
                            Text("专辑 (${libraryState.albumGroups.size})")
                        }
                    }
                }
            }

            if (libraryState.filteredTracks.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = BlushPink,
                                modifier = Modifier.size(32.dp),
                            )
                            Text("未找到匹配的音频曲目", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "请尝试清空搜索关键词或切换音频格式筛选。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else if (libraryState.viewMode == LibraryViewMode.TRACKS) {
                items(
                    items = libraryState.filteredTracks,
                    key = { it.uriString },
                ) { track ->
                    val isCurrent = playerState.currentTrack?.uriString == track.uriString
                    TrackListItem(
                        track = track,
                        isCurrentTrack = isCurrent,
                        isPlaying = isCurrent && playerState.isPlaying,
                        onClick = { onPlayTrack(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onToggleFavorite = { onToggleFavorite(track) },
                        onInspect = { onInspectTrack(track) },
                        onRemove = { onRemoveTrack(track) },
                    )
                }
            } else {
                items(
                    items = libraryState.albumGroups,
                    key = { it.albumName },
                ) { album ->
                    AlbumGroupCard(
                        album = album,
                        onPlayAlbum = { onPlayAlbum(album) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryHeroHeader(
    trackCount: Int,
    isImporting: Boolean,
    onImportFiles: () -> Unit,
    onImportFolder: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.35f)),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_library_hero),
                contentDescription = stringResource(R.string.cd_hero_banner),
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(22.dp)),
                contentScale = ContentScale.Crop,
                alpha = 0.85f,
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.58f),
                                BlushPink.copy(alpha = 0.20f),
                            ),
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "本地音乐",
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            text = if (trackCount == 0) {
                                "支持 MP3 / FLAC / WAV / AAC / OGG / DSF / DFF 与已下载曲目"
                            } else {
                                "已收录 $trackCount 首本地及已下载音频"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isImporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = BlushPink,
                            strokeWidth = 2.5.dp,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onImportFiles,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("import_files_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BlushPink,
                            contentColor = Color(0xFF3E101D),
                        ),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_import_files), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onImportFolder,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("import_folder_button"),
                        border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = BlushPink),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(AppIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_import_folder), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryCard(
    onImportFiles: () -> Unit,
    onImportFolder: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(BlushPink.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = AppIcons.AudioFile,
                    contentDescription = null,
                    tint = BlushPink,
                    modifier = Modifier.size(34.dp),
                )
            }
            Text(
                text = stringResource(R.string.empty_library_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = "可导入本机音频文件，或在搜索/首页点击下载按钮将线上歌曲保存至本地音乐。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onImportFiles,
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                    border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BlushPink),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(stringResource(R.string.action_import_files), maxLines = 1)
                }
                OutlinedButton(
                    onClick = onImportFolder,
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                    border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BlushPink),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(stringResource(R.string.action_import_folder), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun TrackListItem(
    track: DsfTrackEntity,
    isCurrentTrack: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleFavorite: () -> Unit,
    onInspect: () -> Unit,
    onRemove: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("track_card_${track.fileName}")
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (isCurrentTrack) {
            BlushPink.copy(alpha = 0.13f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = if (isCurrentTrack) 1.2.dp else 1.dp,
            color = if (isCurrentTrack) BlushPink.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DsfArtwork(
                artworkPath = track.artworkPath,
                modifier = Modifier.size(54.dp),
                cornerRadius = 12.dp,
                highlightBorder = isCurrentTrack,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isCurrentTrack) BlushPink else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${track.artist} • ${track.album}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DsdRateBadge(label = track.dsdRateLabel, isSignalActive = isPlaying)
                    Text(
                        text = formatDurationMs(track.durationMs),
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = track.channelLabel,
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("favorite_button_${track.fileName}"),
            ) {
                Icon(
                    imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = stringResource(R.string.action_favorite),
                    tint = if (track.isFavorite) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("track_menu_${track.fileName}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "曲目操作",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_add_to_queue)) },
                        leadingIcon = { Icon(AppIcons.PlaylistAdd, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onAddToQueue()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_track_info)) },
                        leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onInspect()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_remove_track)) },
                        leadingIcon = { Icon(AppIcons.DeleteOutline, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onRemove()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumGroupCard(
    album: AlbumGroup,
    onPlayAlbum: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlayAlbum),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DsfArtwork(
                artworkPath = album.artworkPath,
                modifier = Modifier.size(64.dp),
                cornerRadius = 14.dp,
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.albumName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = album.artistName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DsdRateBadge(label = album.dsdBadge)
                    Text(
                        text = "${album.tracks.size} 首曲目",
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(
                onClick = onPlayAlbum,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(BlushPink),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = stringResource(R.string.action_play),
                    tint = Color(0xFF3E101D),
                )
            }
        }
    }
}
