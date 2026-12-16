package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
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
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = 24.dp,
        ),
        verticalArrangement = Arrangement.Top,
    ) {
        if (playerState.queue.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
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
                    }
                }
            }
        } else {
            itemsIndexed(
                items = playerState.queue,
                key = { idx, item -> "${idx}_${item.uriString}" },
            ) { index, track ->
                val isCurrent = index == playerState.currentIndex
                val rowBgColor by animateColorAsState(
                    targetValue = if (isCurrent) BlushPink.copy(alpha = 0.08f) else Color.Transparent,
                    animationSpec = tween(200),
                    label = "queue_row_bg",
                )
                val titleColor by animateColorAsState(
                    targetValue = if (isCurrent) BlushPink else MaterialTheme.colorScheme.onSurface,
                    animationSpec = tween(200),
                    label = "queue_title_color",
                )
                Column(modifier = Modifier.animateItem()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("queue_item_$index")
                            .background(rowBgColor)
                            .clickable { onPlayIndex(index) }
                            .padding(horizontal = 4.dp, vertical = 10.dp),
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
                            cornerRadius = 0.dp,
                            highlightBorder = isCurrent,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                color = titleColor,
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
                    if (index < playerState.queue.lastIndex) {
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
