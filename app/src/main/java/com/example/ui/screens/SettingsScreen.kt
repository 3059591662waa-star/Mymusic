package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class SettingsEntryItem(
    val title: String,
    val contentDescription: String,
    val testTag: String,
    val onClick: () -> Unit,
)

@Composable
fun SettingsScreen(
    onOpenEocoEq: () -> Unit = {},
    onOpenAudioSettings: () -> Unit = {},
    onOpenHardwareSettings: () -> Unit = {},
    onOpenDesktopLyricsSettings: () -> Unit = {},
    onOpenAppearanceSettings: () -> Unit = {},
    onOpenCacheSettings: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
) {
    val entries = listOf(
        SettingsEntryItem("均衡器", "进入均衡器", "settings_eoco_eq_entry", onOpenEocoEq),
        SettingsEntryItem("音频设置", "进入音频设置", "settings_audio_entry", onOpenAudioSettings),
        SettingsEntryItem("硬件与后台", "进入硬件与后台", "settings_hardware_entry", onOpenHardwareSettings),
        SettingsEntryItem("桌面歌词", "进入桌面歌词", "settings_desktop_lyrics_entry", onOpenDesktopLyricsSettings),
        SettingsEntryItem("外观设置", "进入外观设置", "settings_appearance_entry", onOpenAppearanceSettings),
        SettingsEntryItem("缓存管理", "进入缓存管理", "settings_cache_entry", onOpenCacheSettings),
        SettingsEntryItem("关于我的音乐", "进入关于页面", "settings_about_entry", onOpenAbout),
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("settings_lazy_list"),
        contentPadding = PaddingValues(vertical = 8.dp),
    ) {
        itemsIndexed(entries, key = { _, item -> item.testTag }) { index, item ->
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 60.dp)
                        .clickable(onClick = item.onClick)
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                        .testTag(item.testTag),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = item.contentDescription,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (index < entries.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }
}
