package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.CacheBreakdown
import com.example.data.CacheCategory
import com.example.data.LightBackgroundPreset
import com.example.dsf.AudioFocusMode
import com.example.dsf.DspSettings
import com.example.ui.components.AppIcons
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalTeal
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FoldedSettingsSubScaffold(
    title: String,
    backTestTag: String,
    onBack: () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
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
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag(backTestTag),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        content = content,
    )
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun CleanSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    statusBadge: String? = null,
    statusBadgeColor: Color = SignalTeal,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            if (!statusBadge.isNullOrBlank()) {
                Text(
                    text = statusBadge,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusBadgeColor,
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
            modifier = Modifier.testTag(testTag),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HardwareSettingsScreen(
    dspSettings: DspSettings,
    onToggleUsbExclusive: (Boolean) -> Unit,
    onSelectAudioFocusMode: (AudioFocusMode) -> Unit,
    onToggleAntiStutter: (Boolean) -> Unit,
    onToggleBackgroundBoost: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isIgnoringBatteryOpt by remember {
        mutableStateOf(checkIgnoringBatteryOptimizations(context))
    }
    var hasUsbAudioDevice by remember {
        mutableStateOf(checkUsbAudioConnected(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isIgnoringBatteryOpt = checkIgnoringBatteryOptimizations(context)
                hasUsbAudioDevice = checkUsbAudioConnected(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    FoldedSettingsSubScaffold(
        title = "硬件与后台",
        backTestTag = "hardware_settings_back_button",
        onBack = onBack,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            CleanSwitchRow(
                title = "USB DAC 独占直通",
                checked = dspSettings.usbExclusiveMode,
                onCheckedChange = onToggleUsbExclusive,
                testTag = "settings_usb_exclusive_switch",
                statusBadge = if (hasUsbAudioDevice) "已连接" else null,
            )
            SectionDivider()

            var showAudioFocusOptions by remember { mutableStateOf(false) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { showAudioFocusOptions = !showAudioFocusOptions }
                        .testTag("settings_audio_focus_header"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "系统音频焦点 (AudioFocus)",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = dspSettings.audioFocusMode.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = BlushPink,
                        )
                        Icon(
                            imageVector = if (showAudioFocusOptions) AppIcons.ExpandLess else AppIcons.ExpandMore,
                            contentDescription = null,
                            tint = BlushPink,
                        )
                    }
                }
                AnimatedVisibility(
                    visible = showAudioFocusOptions,
                    enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) +
                        fadeIn(tween(180, easing = FastOutSlowInEasing)),
                    exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) +
                        fadeOut(tween(140, easing = FastOutSlowInEasing)),
                ) {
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
            }
            SectionDivider()

            CleanSwitchRow(
                title = "后台抗抖动缓冲",
                checked = dspSettings.antiStutterBufferEnabled,
                onCheckedChange = onToggleAntiStutter,
                testTag = "settings_anti_stutter_switch",
            )
            SectionDivider()

            CleanSwitchRow(
                title = "解码线程与唤醒锁",
                checked = dspSettings.backgroundThreadBoost,
                onCheckedChange = onToggleBackgroundBoost,
                testTag = "settings_background_boost_switch",
            )
            SectionDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .clickable { openBatteryOptimizationSettings(context) }
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .testTag("settings_battery_optimization_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "忽略电池优化",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (isIgnoringBatteryOpt) "已开启" else "未开启",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isIgnoringBatteryOpt) SignalTeal else BlushPink,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "前往系统电池优化设置",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private data class LyricColorPreset(
    val name: String,
    val argb: Int,
)

private val LYRIC_COLOR_PRESETS = listOf(
    LyricColorPreset("樱粉", 0xFFFFB6C1.toInt()),
    LyricColorPreset("纯白", 0xFFFFFFFF.toInt()),
    LyricColorPreset("青瓷", 0xFF2EE6D6.toInt()),
    LyricColorPreset("晴空", 0xFF64B5F6.toInt()),
    LyricColorPreset("琥珀", 0xFFFFD54F.toInt()),
    LyricColorPreset("珊瑚", 0xFFFF8A65.toInt()),
    LyricColorPreset("浅紫", 0xFFCE93D8.toInt()),
    LyricColorPreset("薄荷", 0xFF81C784.toInt()),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopLyricsSettingsScreen(
    desktopLyricsEnabled: Boolean,
    desktopLyricsLocked: Boolean,
    desktopLyricsColorArgb: Int,
    onToggleDesktopLyrics: (Boolean) -> Unit,
    onToggleDesktopLyricsLocked: (Boolean) -> Unit,
    onSelectDesktopLyricsColor: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasOverlayPermission by remember {
        mutableStateOf(checkCanDrawOverlays(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = checkCanDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var red by remember(desktopLyricsColorArgb) {
        mutableIntStateOf(AndroidColor.red(desktopLyricsColorArgb))
    }
    var green by remember(desktopLyricsColorArgb) {
        mutableIntStateOf(AndroidColor.green(desktopLyricsColorArgb))
    }
    var blue by remember(desktopLyricsColorArgb) {
        mutableIntStateOf(AndroidColor.blue(desktopLyricsColorArgb))
    }
    val hexText = remember(red, green, blue) {
        String.format(Locale.US, "#%02X%02X%02X", red, green, blue)
    }
    var hexInput by remember(hexText) { mutableStateOf(hexText) }
    var hexError by remember { mutableStateOf(false) }
    val previewColor = Color(red = red, green = green, blue = blue, alpha = 255)

    FoldedSettingsSubScaffold(
        title = "桌面歌词",
        backTestTag = "desktop_lyrics_settings_back_button",
        onBack = onBack,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1B1420))
                    .padding(horizontal = 20.dp, vertical = 20.dp)
                    .testTag("desktop_lyrics_color_preview"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "The wind passes through the silent night",
                    color = previewColor,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "此刻风穿过无声的夜",
                    color = previewColor,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
            SectionDivider()

            CleanSwitchRow(
                title = "桌面歌词悬浮窗",
                checked = desktopLyricsEnabled,
                onCheckedChange = { enable ->
                    if (enable && !hasOverlayPermission) {
                        openOverlayPermissionSettings(context)
                    }
                    onToggleDesktopLyrics(enable)
                },
                testTag = "settings_desktop_lyrics_switch",
                statusBadge = if (!hasOverlayPermission) "未授权" else null,
                statusBadgeColor = BlushPink,
            )
            SectionDivider()

            CleanSwitchRow(
                title = "锁定桌面歌词",
                checked = desktopLyricsLocked,
                onCheckedChange = onToggleDesktopLyricsLocked,
                testTag = "settings_desktop_lyrics_lock_switch",
            )
            SectionDivider()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .testTag("settings_desktop_lyrics_color_section"),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "自定义歌词颜色",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(16.dp),
                            shape = RectangleShape,
                            color = previewColor,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {}
                        Text(
                            text = hexText,
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LYRIC_COLOR_PRESETS.forEach { preset ->
                        val isSelected = (desktopLyricsColorArgb and 0x00FFFFFF) == (preset.argb and 0x00FFFFFF)
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectDesktopLyricsColor(preset.argb) },
                            shape = RectangleShape,
                            leadingIcon = {
                                Surface(
                                    modifier = Modifier.size(14.dp),
                                    shape = RectangleShape,
                                    color = Color(preset.argb),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) BlushPink else MaterialTheme.colorScheme.outline,
                                    ),
                                ) {}
                            },
                            label = {
                                Text(preset.name, style = MaterialTheme.typography.labelMedium)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BlushPink.copy(alpha = 0.22f),
                                selectedLabelColor = BlushPink,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                selectedBorderColor = BlushPink,
                                borderColor = MaterialTheme.colorScheme.outlineVariant,
                            ),
                            modifier = Modifier.testTag("desktop_lyrics_color_preset_${preset.name}"),
                        )
                    }
                }

                RgbColorSliderRow(
                    label = "R",
                    value = red,
                    tint = Color(0xFFE57373),
                    onValueChange = { r ->
                        red = r
                        onSelectDesktopLyricsColor(Color(r, green, blue).toArgb())
                    },
                )
                RgbColorSliderRow(
                    label = "G",
                    value = green,
                    tint = Color(0xFF81C784),
                    onValueChange = { g ->
                        green = g
                        onSelectDesktopLyricsColor(Color(red, g, blue).toArgb())
                    },
                )
                RgbColorSliderRow(
                    label = "B",
                    value = blue,
                    tint = Color(0xFF64B5F6),
                    onValueChange = { b ->
                        blue = b
                        onSelectDesktopLyricsColor(Color(red, green, b).toArgb())
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { raw ->
                            hexInput = raw.uppercase(Locale.US).take(7)
                            hexError = false
                        },
                        singleLine = true,
                        isError = hexError,
                        shape = RectangleShape,
                        label = { Text("HEX 颜色值") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("desktop_lyrics_hex_input"),
                    )
                    OutlinedButton(
                        onClick = {
                            val normalized = hexInput.trim().let {
                                if (it.startsWith("#")) it else "#$it"
                            }
                            val parsed = runCatching { AndroidColor.parseColor(normalized) }.getOrNull()
                            if (parsed != null && normalized.length == 7) {
                                val opaque = parsed or 0xFF000000.toInt()
                                red = AndroidColor.red(opaque)
                                green = AndroidColor.green(opaque)
                                blue = AndroidColor.blue(opaque)
                                hexError = false
                                onSelectDesktopLyricsColor(opaque)
                            } else {
                                hexError = true
                            }
                        },
                        shape = RectangleShape,
                        border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("desktop_lyrics_hex_apply"),
                    ) {
                        Text("应用", color = BlushPink)
                    }
                }
            }
        }
    }
}

@Composable
private fun RgbColorSliderRow(
    label: String,
    value: Int,
    tint: Color,
    onValueChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            style = MonoTimeStyle.copy(fontWeight = FontWeight.Bold),
            color = tint,
            modifier = Modifier.width(18.dp),
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = tint,
                activeTrackColor = tint,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value.toString().padStart(3, ' '),
            style = MonoTimeStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(34.dp),
            textAlign = TextAlign.End,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceSettingsScreen(
    useDarkTheme: Boolean,
    lightBackgroundPreset: LightBackgroundPreset,
    lightBackgroundCustomColorArgb: Int?,
    lightBackgroundImagePath: String?,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSelectLightBackgroundPreset: (LightBackgroundPreset) -> Unit,
    onSelectLightBackgroundCustomColor: (Int?) -> Unit,
    onPickLightBackgroundImage: () -> Unit,
    onClearLightBackgroundImage: () -> Unit,
    onBack: () -> Unit,
) {
    val activeBaseArgb = lightBackgroundCustomColorArgb ?: lightBackgroundPreset.bgHex.toInt()
    var red by remember(activeBaseArgb) {
        mutableIntStateOf(AndroidColor.red(activeBaseArgb))
    }
    var green by remember(activeBaseArgb) {
        mutableIntStateOf(AndroidColor.green(activeBaseArgb))
    }
    var blue by remember(activeBaseArgb) {
        mutableIntStateOf(AndroidColor.blue(activeBaseArgb))
    }
    val hexText = remember(red, green, blue) {
        String.format(Locale.US, "#%02X%02X%02X", red, green, blue)
    }
    var hexInput by remember(hexText) { mutableStateOf(hexText) }
    var hexError by remember { mutableStateOf(false) }
    val previewColor = Color(red = red, green = green, blue = blue, alpha = 255)

    fun applyCustomBackgroundColor(opaqueArgb: Int) {
        if (!lightBackgroundImagePath.isNullOrBlank()) {
            onClearLightBackgroundImage()
        }
        onSelectLightBackgroundCustomColor(opaqueArgb)
        if (useDarkTheme) {
            onToggleDarkTheme(false)
        }
    }

    FoldedSettingsSubScaffold(
        title = "外观设置",
        backTestTag = "appearance_settings_back_button",
        onBack = onBack,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            CleanSwitchRow(
                title = "深色主题",
                checked = useDarkTheme,
                onCheckedChange = onToggleDarkTheme,
                testTag = "settings_theme_switch",
            )
            SectionDivider()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "浅色背景预设",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LightBackgroundPreset.entries.forEach { preset ->
                        val selected = lightBackgroundPreset == preset &&
                            lightBackgroundCustomColorArgb == null &&
                            lightBackgroundImagePath.isNullOrBlank()
                        FilterChip(
                            selected = selected,
                            onClick = {
                                if (!lightBackgroundImagePath.isNullOrBlank()) {
                                    onClearLightBackgroundImage()
                                }
                                onSelectLightBackgroundCustomColor(null)
                                onSelectLightBackgroundPreset(preset)
                                if (useDarkTheme) {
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
            }
            SectionDivider()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .testTag("appearance_bg_color_section"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "自定义背景颜色",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(16.dp),
                            shape = RectangleShape,
                            color = previewColor,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {}
                        Text(
                            text = hexText,
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (lightBackgroundCustomColorArgb != null) {
                            TextButton(
                                onClick = { onSelectLightBackgroundCustomColor(null) },
                                shape = RectangleShape,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("appearance_bg_color_reset"),
                            ) {
                                Text("还原", color = BlushPink, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                RgbColorSliderRow(
                    label = "R",
                    value = red,
                    tint = Color(0xFFE57373),
                    onValueChange = { r ->
                        red = r
                        applyCustomBackgroundColor(Color(r, green, blue).toArgb())
                    },
                )
                RgbColorSliderRow(
                    label = "G",
                    value = green,
                    tint = Color(0xFF81C784),
                    onValueChange = { g ->
                        green = g
                        applyCustomBackgroundColor(Color(red, g, blue).toArgb())
                    },
                )
                RgbColorSliderRow(
                    label = "B",
                    value = blue,
                    tint = Color(0xFF64B5F6),
                    onValueChange = { b ->
                        blue = b
                        applyCustomBackgroundColor(Color(red, green, b).toArgb())
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { raw ->
                            hexInput = raw.uppercase(Locale.US).take(7)
                            hexError = false
                        },
                        singleLine = true,
                        isError = hexError,
                        shape = RectangleShape,
                        label = { Text("HEX 颜色值") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("appearance_bg_hex_input"),
                    )
                    OutlinedButton(
                        onClick = {
                            val normalized = hexInput.trim().let {
                                if (it.startsWith("#")) it else "#$it"
                            }
                            val parsed = runCatching { AndroidColor.parseColor(normalized) }.getOrNull()
                            if (parsed != null && normalized.length == 7) {
                                val opaque = parsed or 0xFF000000.toInt()
                                red = AndroidColor.red(opaque)
                                green = AndroidColor.green(opaque)
                                blue = AndroidColor.blue(opaque)
                                hexError = false
                                applyCustomBackgroundColor(opaque)
                            } else {
                                hexError = true
                            }
                        },
                        shape = RectangleShape,
                        border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("appearance_bg_hex_apply"),
                    ) {
                        Text("应用", color = BlushPink)
                    }
                }
            }
            SectionDivider()

            val hasBgImage = !lightBackgroundImagePath.isNullOrBlank() && File(lightBackgroundImagePath).exists()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "自定义背景图",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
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

@Composable
fun CacheSettingsScreen(
    cacheBreakdown: CacheBreakdown,
    onRefreshCacheSize: () -> Unit,
    onClearSelectedCache: (Set<CacheCategory>) -> Unit,
    onBack: () -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedCategories by remember {
        mutableStateOf(CacheCategory.entries.toSet())
    }

    LaunchedEffect(Unit) {
        onRefreshCacheSize()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshCacheSize()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val allSelected = selectedCategories.size == CacheCategory.entries.size
    val selectedBytes = remember(cacheBreakdown, selectedCategories) {
        selectedCategories.sumOf { cacheBreakdown.bytesFor(it) }
    }

    FoldedSettingsSubScaffold(
        title = "缓存管理",
        backTestTag = "cache_settings_back_button",
        onBack = onBack,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "当前总缓存",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = formatCacheSize(cacheBreakdown.totalBytes),
                        style = MonoTimeStyle.copy(fontWeight = FontWeight.SemiBold),
                        color = BlushPink,
                    )
                    TextButton(
                        onClick = {
                            selectedCategories = if (allSelected) {
                                emptySet()
                            } else {
                                CacheCategory.entries.toSet()
                            }
                        },
                        shape = RectangleShape,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("cache_toggle_select_all"),
                    ) {
                        Text(
                            text = if (allSelected) "取消全选" else "全选",
                            color = BlushPink,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
            SectionDivider()

            CacheCategory.entries.forEach { category ->
                val checked = category in selectedCategories
                val bytes = cacheBreakdown.bytesFor(category)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable {
                            selectedCategories = if (checked) {
                                selectedCategories - category
                            } else {
                                selectedCategories + category
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("cache_category_${category.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedCategories = if (isChecked) {
                                    selectedCategories + category
                                } else {
                                    selectedCategories - category
                                }
                            },
                            colors = CheckboxDefaults.colors(
                                checkedColor = BlushPink,
                                checkmarkColor = Color(0xFF3E101D),
                            ),
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                        Text(
                            text = category.label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Text(
                        text = formatCacheSize(bytes),
                        style = MonoTimeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
                SectionDivider()
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = { onClearSelectedCache(selectedCategories) },
                enabled = selectedCategories.isNotEmpty(),
                shape = RectangleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BlushPink,
                    contentColor = Color(0xFF3E101D),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(48.dp)
                    .testTag("cache_clear_selected_button"),
            ) {
                Text(
                    text = if (selectedCategories.isEmpty()) {
                        "请选择要清理的缓存内容"
                    } else {
                        "清理已选缓存 (${formatCacheSize(selectedBytes)})"
                    },
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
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
