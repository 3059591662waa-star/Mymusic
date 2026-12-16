package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.player.PlayerUiState
import com.example.ui.components.AppIcons
import com.example.ui.components.DsdRateBadge
import com.example.ui.components.DsfArtwork
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoTimeStyle

@Composable
fun QueueScreen(
    playerState: PlayerUiState,
    onPlayIndex: (Int) -> Unit,
    onRemoveIndex: (Int) -> Unit,
    onClearQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "当前播放队列",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = "${playerState.queue.size} 首曲目 • ${playerState.repeatMode.labelZh}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (playerState.queue.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onClearQueue,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("clear_queue_button"),
                        border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.6f)),
                    ) {
                        Icon(
                            imageVector = AppIcons.DeleteSweep,
                            contentDescription = null,
                            tint = BlushPink,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_clear_queue), color = BlushPink)
                    }
                }
            }
        }

        if (playerState.queue.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.QueueMusic,
                            contentDescription = null,
                            tint = BlushPink,
                            modifier = Modifier.size(44.dp),
                        )
                        Text(
                            text = stringResource(R.string.empty_queue_title),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = stringResource(R.string.empty_queue_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = playerState.queue,
                key = { idx, item -> "${idx}_${item.uriString}" },
            ) { index, track ->
                val isCurrent = index == playerState.currentIndex
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("queue_item_$index")
                        .clickable { onPlayIndex(index) },
                    shape = RoundedCornerShape(16.dp),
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
                    ) {
                        if (isCurrent) {
                            Icon(
                                imageVector = AppIcons.GraphicEq,
                                contentDescription = "正在播放",
                                tint = BlushPink,
                                modifier = Modifier.size(22.dp),
                            )
                        } else {
                            Text(
                                text = String.format(java.util.Locale.US, "%02d", index + 1),
                                style = MonoTimeStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(24.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        DsfArtwork(
                            artworkPath = track.artworkPath,
                            modifier = Modifier.size(48.dp),
                            cornerRadius = 10.dp,
                            highlightBorder = isCurrent,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                color = if (isCurrent) BlushPink else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DsdRateBadge(label = track.dsdRateLabel, isSignalActive = isCurrent && playerState.isPlaying)
                                Text(
                                    text = formatDurationMs(track.durationMs),
                                    style = MonoTimeStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(
                            onClick = { onRemoveIndex(index) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("remove_queue_$index"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "从队列移除",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
