package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.LightBackgroundPreset
import com.example.dsf.AudioFocusMode
import com.example.dsf.DspSettings
import com.example.dsf.EocoEqSettings
import com.example.dsf.OutputBitFormat
import com.example.ui.LibraryUiState
import com.example.ui.components.AppIcons
import com.example.ui.theme.BlushPink
import com.example.ui.theme.SignalTeal
import java.io.File
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    libraryState: LibraryUiState,
    dspSettings: DspSettings,
    eocoEqSettings: EocoEqSettings = EocoEqSettings(),
    onOpenEocoEq: () -> Unit = {},
    onOpenAudioSettings: () -> Unit = {},
    desktopLyricsEnabled: Boolean = false,
    onToggleDesktopLyrics: (Boolean) -> Unit = {},
    desktopLyricsLocked: Boolean = false,
    onToggleDesktopLyricsLocked: (Boolean) -> Unit = {},
    cacheSizeBytes: Long = 0L,
    onRefreshCacheSize: () -> Unit = {},
    onClearAppCache: () -> Unit = {},
    onToggleUsbExclusive: (Boolean) -> Unit,
    onToggleAntiStutter: (Boolean) -> Unit,
    onToggleBackgroundBoost: (Boolean) -> Unit,
    onSelectAudioFocusMode: (AudioFocusMode) -> Unit = {},
    onToggleDarkTheme: (Boolean) -> Unit,
    lightBackgroundPreset: LightBackgroundPreset = LightBackgroundPreset.PURE_WHITE,
    lightBackgroundImagePath: String? = null,
    onSelectLightBackgroundPreset: (LightBackgroundPreset) -> Unit = {},
    onPickLightBackgroundImage: () -> Unit = {},
    onClearLightBackgroundImage: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isIgnoringBatteryOpt by remember {
        mutableStateOf(checkIgnoringBatteryOptimizations(context))
    }
    var hasUsbAudioDevice by remember {
        mutableStateOf(checkUsbAudioConnected(context))
    }
    var hasOverlayPermission by remember {
        mutableStateOf(checkCanDrawOverlays(context))
    }

    LaunchedEffect(Unit) {
        onRefreshCacheSize()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isIgnoringBatteryOpt = checkIgnoringBatteryOptimizations(context)
                hasUsbAudioDevice = checkUsbAudioConnected(context)
                hasOverlayPermission = checkCanDrawOverlays(context)
                onRefreshCacheSize()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. 均衡器（跳转二级界面 EocoEQ）
        item {
            Surface(
                onClick = onOpenEocoEq,
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_eoco_eq_entry"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val eqActive = !eocoEqSettings.isEffectivelyBypassed()
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(
                                    if (eqActive) {
                                        BlushPink.copy(alpha = 0.18f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    RectangleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = AppIcons.Equalizer,
                                contentDescription = null,
                                tint = if (eqActive) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "均衡器",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = when {
                                    eqActive -> "EocoEQ · ${eocoEqSettings.preset.label}"
                                    eocoEqSettings.enabled -> "EocoEQ · 全 0 真旁路"
                                    else -> "EocoEQ · 已旁路"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (eqActive) BlushPink else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "进入均衡器",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 2. 音频设置（跳转二级界面，和 EocoEQ 一样）
        item {
            Surface(
                onClick = onOpenAudioSettings,
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_audio_entry"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(
                                    BlushPink.copy(alpha = 0.14f),
                                    RectangleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = AppIcons.Tune,
                                contentDescription = null,
                                tint = BlushPink,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "音频设置",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            val bitSummary = if (dspSettings.outputBitFormat == OutputBitFormat.FLOAT_32) "32-bit 浮点" else "16-bit TPDF"
                            Text(
                                text = "$bitSummary · ${dspSettings.stereoMode.label} · ${dspSettings.bufferMode.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "进入音频设置",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 3. 硬件与后台（包含 AudioManager 焦点管理）
        item {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(AppIcons.Usb, contentDescription = null, tint = SignalTeal, modifier = Modifier.size(20.dp))
                        Text(
                            text = "硬件与后台",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    CompactSwitchRow(
                        title = "USB DAC 独占直通",
                        subtitle = if (hasUsbAudioDevice) "已连接 USB DAC 设备" else "连接 USB DAC 时自动独占路由",
                        checked = dspSettings.usbExclusiveMode,
                        onCheckedChange = onToggleUsbExclusive,
                        testTag = "settings_usb_exclusive_switch",
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "系统音频焦点 (AudioFocus)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = dspSettings.audioFocusMode.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AudioFocusMode.entries.forEach { mode ->
                                val selected = dspSettings.audioFocusMode == mode
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectAudioFocusMode(mode) },
                                    shape = RectangleShape,
                                    label = {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = BlushPink.copy(alpha = 0.22f),
                                        selectedLabelColor = BlushPink,
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        selectedBorderColor = BlushPink,
                                        borderColor = MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    modifier = Modifier.testTag("settings_audio_focus_${mode.name.lowercase()}"),
                                )
                            }
                        }
                    }

                    CompactSwitchRow(
                        title = "后台抗抖动缓冲",
                        subtitle = "息屏或后台切换时扩大音频缓冲",
                        checked = dspSettings.antiStutterBufferEnabled,
                        onCheckedChange = onToggleAntiStutter,
                        testTag = "settings_anti_stutter_switch",
                    )

                    CompactSwitchRow(
                        title = "解码线程与唤醒锁",
                        subtitle = "提升音频线程优先级并保持 CPU 唤醒",
                        checked = dspSettings.backgroundThreadBoost,
                        onCheckedChange = onToggleBackgroundBoost,
                        testTag = "settings_background_boost_switch",
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { openBatteryOptimizationSettings(context) }
                            .padding(vertical = 4.dp)
                            .testTag("settings_battery_optimization_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "忽略电池优化",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = if (isIgnoringBatteryOpt) "已开启" else "未开启 · 点击前往系统设置",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isIgnoringBatteryOpt) SignalTeal else BlushPink,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "前往系统电池优化设置",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 4. 桌面歌词
        item {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(AppIcons.Lyrics, contentDescription = null, tint = BlushPink, modifier = Modifier.size(20.dp))
                        Text(
                            text = "桌面歌词",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    CompactSwitchRow(
                        title = "桌面歌词悬浮窗",
                        subtitle = if (!hasOverlayPermission) "未授权悬浮窗权限" else null,
                        checked = desktopLyricsEnabled,
                        onCheckedChange = { enable ->
                            if (enable && !hasOverlayPermission) {
                                openOverlayPermissionSettings(context)
                            }
                            onToggleDesktopLyrics(enable)
                        },
                        testTag = "settings_desktop_lyrics_switch",
                    )

                    CompactSwitchRow(
                        title = "锁定桌面歌词",
                        checked = desktopLyricsLocked,
                        onCheckedChange = onToggleDesktopLyricsLocked,
                        testTag = "settings_desktop_lyrics_lock_switch",
                    )
                }
            }
        }

        // 5. 外观设置
        item {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (libraryState.useDarkTheme) AppIcons.DarkMode else AppIcons.LightMode,
                            contentDescription = null,
                            tint = BlushPink,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "外观设置",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "深色主题",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Switch(
                            checked = libraryState.useDarkTheme,
                            onCheckedChange = onToggleDarkTheme,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF3E101D),
                                checkedTrackColor = BlushPink,
                            ),
                            modifier = Modifier.testTag("settings_theme_switch"),
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text(
                        text = "白色背景（全局）",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LightBackgroundPreset.entries.forEach { preset ->
                            val selected = lightBackgroundPreset == preset && lightBackgroundImagePath.isNullOrBlank()
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (!lightBackgroundImagePath.isNullOrBlank()) {
                                        onClearLightBackgroundImage()
                                    }
                                    onSelectLightBackgroundPreset(preset)
                                    if (libraryState.useDarkTheme) {
                                        onToggleDarkTheme(false)
                                    }
                                },
                                shape = RectangleShape,
                                leadingIcon = {
                                    Surface(
                                        modifier = Modifier.size(14.dp),
                                        shape = RectangleShape,
                                        color = Color(preset.bgHex),
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) BlushPink else MaterialTheme.colorScheme.outline,
                                        ),
                                    ) {}
                                },
                                label = { Text(preset.label, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BlushPink.copy(alpha = 0.22f),
                                    selectedLabelColor = BlushPink,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    selectedBorderColor = BlushPink,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier.testTag("settings_light_bg_${preset.name.lowercase()}"),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val hasBgImage = !lightBackgroundImagePath.isNullOrBlank() && File(lightBackgroundImagePath).exists()
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "自定义背景图",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = if (hasBgImage) "已启用自定义背景" else "从相册选取图片",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (hasBgImage) {
                                TextButton(
                                    onClick = onClearLightBackgroundImage,
                                    shape = RectangleShape,
                                    modifier = Modifier.testTag("settings_clear_light_bg_image"),
                                ) {
                                    Text("移除", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            TextButton(
                                onClick = onPickLightBackgroundImage,
                                shape = RectangleShape,
                                modifier = Modifier.testTag("settings_pick_light_bg_image"),
                            ) {
                                Text(
                                    text = if (hasBgImage) "更换" else "选择图片",
                                    color = BlushPink,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. 缓存管理
        item {
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(AppIcons.DeleteSweep, contentDescription = null, tint = BlushPink, modifier = Modifier.size(20.dp))
                        Text(
                            text = "缓存管理",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onClearAppCache)
                            .padding(vertical = 4.dp)
                            .testTag("settings_clear_cache_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = "清除应用缓存",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = formatCacheSize(cacheSizeBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            onClick = onClearAppCache,
                            shape = RectangleShape,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("settings_clear_cache_button"),
                        ) {
                            Text("清理", color = BlushPink, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF3E101D),
                checkedTrackColor = BlushPink,
            ),
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier,
        )
    }
}

private fun checkIgnoringBatteryOptimizations(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
}

private fun checkUsbAudioConnected(context: Context): Boolean {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
    return runCatching {
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { dev ->
            dev.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                dev.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
    }.getOrDefault(false)
}

private fun openBatteryOptimizationSettings(context: Context) {
    val openedOptList = runCatching {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.isSuccess
    if (!openedOptList) {
        runCatching {
            val details = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(details)
        }
    }
}

private fun checkCanDrawOverlays(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
    } else {
        true
    }
}

private fun openOverlayPermissionSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
    runCatching {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

private fun formatCacheSize(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
