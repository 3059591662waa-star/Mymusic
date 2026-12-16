package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.dsf.AudioBufferMode
import com.example.dsf.DspSettings
import com.example.dsf.FirWindowType
import com.example.dsf.LpfCutoffSetting
import com.example.dsf.OutputBitFormat
import com.example.dsf.StereoOutputMode
import com.example.dsf.TargetSampleRateSetting
import com.example.player.PlayerUiState
import com.example.ui.LibraryUiState
import com.example.ui.components.AppIcons
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalTeal
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    libraryState: LibraryUiState,
    dspSettings: DspSettings,
    playerState: PlayerUiState,
    onSelectSampleRate: (TargetSampleRateSetting) -> Unit,
    onSelectLpfCutoff: (LpfCutoffSetting) -> Unit,
    onSelectFirWindow: (FirWindowType) -> Unit,
    onSelectOutputBitFormat: (OutputBitFormat) -> Unit,
    onSelectStereoMode: (StereoOutputMode) -> Unit,
    onSelectBufferMode: (AudioBufferMode) -> Unit,
    onToggleSacdGain: (Boolean) -> Unit,
    onChangePreampGain: (Float) -> Unit,
    onChangeChannelBalance: (Float) -> Unit,
    onToggleSoftLimiter: (Boolean) -> Unit,
    onToggleUsbExclusive: (Boolean) -> Unit,
    onToggleAntiStutter: (Boolean) -> Unit,
    onToggleBackgroundBoost: (Boolean) -> Unit,
    onRefreshOutputDevices: () -> Unit,
    onResetDspDefaults: () -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showAdvancedAudio by remember { mutableStateOf(false) }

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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. 音频设置卡片（已移除突兀外边框，保持与整体 UI 统一）
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(AppIcons.Tune, contentDescription = null, tint = BlushPink, modifier = Modifier.size(20.dp))
                            Text(
                                text = "音频设置",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        TextButton(
                            onClick = onResetDspDefaults,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("settings_reset_dsp"),
                        ) {
                            Icon(AppIcons.RestartAlt, contentDescription = null, tint = BlushPink, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("恢复默认", color = BlushPink, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    // 输出设备状态条
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(AppIcons.Speaker, contentDescription = null, tint = SignalTeal, modifier = Modifier.size(18.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = playerState.outputDeviceSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val outInfo = if (playerState.outputPcmSampleRateHz > 0) {
                                    String.format(
                                        Locale.US,
                                        "实时输出 %.1f kHz · %s",
                                        playerState.outputPcmSampleRateHz / 1000.0,
                                        if (playerState.outputBitFormat == OutputBitFormat.FLOAT_32) "32-bit 浮点" else "16-bit TPDF",
                                    )
                                } else {
                                    "待机中 · 支持 DSD / FLAC / WAV / MP3 实时 DSP"
                                }
                                Text(
                                    text = outInfo,
                                    style = MonoTimeStyle,
                                    color = BlushPink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = {
                                    hasUsbAudioDevice = checkUsbAudioConnected(context)
                                    onRefreshOutputDevices()
                                },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = "刷新输出设备", tint = BlushPink, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    Text("目标采样率", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TargetSampleRateSetting.entries.forEach { setting ->
                            val selected = dspSettings.targetSampleRate == setting
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectSampleRate(setting) },
                                label = { Text(setting.label, style = MaterialTheme.typography.labelMedium) },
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
                            )
                        }
                    }

                    Text("声场模式", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StereoOutputMode.entries.forEach { mode ->
                            val selected = dspSettings.stereoMode == mode
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectStereoMode(mode) },
                                label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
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
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    CompactSwitchRow(
                        title = "32-bit 浮点高精度输出",
                        subtitle = "关闭则启用 16-bit TPDF 三角概率抖动量化",
                        checked = dspSettings.outputBitFormat == OutputBitFormat.FLOAT_32,
                        onCheckedChange = { float32 ->
                            onSelectOutputBitFormat(if (float32) OutputBitFormat.FLOAT_32 else OutputBitFormat.PCM_16_TPDF)
                        },
                    )
                    CompactSwitchRow(
                        title = "+6 dB SACD 电平补偿",
                        subtitle = "对齐 DSD 与 PCM 标准响度差异",
                        checked = dspSettings.sacdGainBoost6Db,
                        onCheckedChange = onToggleSacdGain,
                    )
                    CompactSwitchRow(
                        title = "模拟软削波限幅保护",
                        subtitle = "默认关闭；仅播放高增益 DSD 出现爆音时建议开启",
                        checked = dspSettings.softLimiterEnabled,
                        onCheckedChange = onToggleSoftLimiter,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("前置数字增益", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            text = String.format(Locale.US, "%+.1f dB", dspSettings.preampGainDb),
                            style = MonoTimeStyle,
                            color = BlushPink,
                        )
                    }
                    Slider(
                        value = dspSettings.preampGainDb,
                        onValueChange = { raw -> onChangePreampGain((raw * 2f).roundToInt() / 2f) },
                        valueRange = -6.0f..6.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = BlushPink,
                            activeTrackColor = BlushPink,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("左右声道平衡", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        val pct = (dspSettings.channelBalance * 100f).roundToInt()
                        val balText = when {
                            pct < -2 -> "偏左 ${-pct}%"
                            pct > 2 -> "偏右 ${pct}%"
                            else -> "居中 (0%)"
                        }
                        Text(text = balText, style = MonoTimeStyle, color = BlushPink)
                    }
                    Slider(
                        value = dspSettings.channelBalance,
                        onValueChange = { raw -> onChangeChannelBalance(if (abs(raw) < 0.06f) 0f else raw) },
                        valueRange = -1.0f..1.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = BlushPink,
                            activeTrackColor = BlushPink,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAdvancedAudio = !showAdvancedAudio }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "高级 DSD 滤波窗与缓冲策略",
                            style = MaterialTheme.typography.labelLarge,
                            color = BlushPink,
                        )
                        Icon(
                            imageVector = if (showAdvancedAudio) AppIcons.ExpandLess else AppIcons.ExpandMore,
                            contentDescription = null,
                            tint = BlushPink,
                        )
                    }

                    AnimatedVisibility(visible = showAdvancedAudio) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("超声波 FIR 截止频率", style = MaterialTheme.typography.labelMedium)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                LpfCutoffSetting.entries.forEach { cutoff ->
                                    val selected = dspSettings.lpfCutoff == cutoff
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectLpfCutoff(cutoff) },
                                        label = { Text(cutoff.label, style = MaterialTheme.typography.labelSmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = BlushPink.copy(alpha = 0.22f),
                                            selectedLabelColor = BlushPink,
                                        ),
                                    )
                                }
                            }

                            Text("FIR 窗函数", style = MaterialTheme.typography.labelMedium)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FirWindowType.entries.forEach { win ->
                                    val selected = dspSettings.firWindowType == win
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectFirWindow(win) },
                                        label = { Text(win.label, style = MaterialTheme.typography.labelSmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = BlushPink.copy(alpha = 0.22f),
                                            selectedLabelColor = BlushPink,
                                        ),
                                    )
                                }
                            }

                            Text("音频缓冲策略", style = MaterialTheme.typography.labelMedium)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                AudioBufferMode.entries.forEach { mode ->
                                    val selected = dspSettings.bufferMode == mode
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectBufferMode(mode) },
                                        label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = BlushPink.copy(alpha = 0.22f),
                                            selectedLabelColor = BlushPink,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. USB DAC 独占 & 后台防卡顿保护卡片
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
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
                            text = "硬件直通与后台防卡顿保护",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    CompactSwitchRow(
                        title = "USB DAC 独占直通模式",
                        subtitle = if (hasUsbAudioDevice) {
                            "已检测到 USB DAC 外接设备，开启后音频流将直连硬件输出"
                        } else {
                            "接入 USB-C 声卡 / 小尾巴后自动将音轨独占路由至 DAC"
                        },
                        checked = dspSettings.usbExclusiveMode,
                        onCheckedChange = onToggleUsbExclusive,
                        testTag = "settings_usb_exclusive_switch",
                    )

                    CompactSwitchRow(
                        title = "后台大缓冲抗抖动保护",
                        subtitle = "息屏或切换应用时自动扩大 AudioTrack 硬件环形缓冲（最高 6x）",
                        checked = dspSettings.antiStutterBufferEnabled,
                        onCheckedChange = onToggleAntiStutter,
                        testTag = "settings_anti_stutter_switch",
                    )

                    CompactSwitchRow(
                        title = "实时解码线程提权与唤醒锁",
                        subtitle = "为解码线程开启 THREAD_PRIORITY_AUDIO 并保持 CPU / Wi-Fi 唤醒",
                        checked = dspSettings.backgroundThreadBoost,
                        onCheckedChange = onToggleBackgroundBoost,
                        testTag = "settings_background_boost_switch",
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // 忽略电池优化状态与一键跳转系统电池策略页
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
                                text = "忽略后台高耗电限制（防杀后台）",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = if (isIgnoringBatteryOpt) {
                                    "当前状态：已允许「无限制」后台运行"
                                } else {
                                    "当前状态：受系统省电限制，点击前往设置为「无限制」"
                                },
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

        // 3. 主题设置
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (libraryState.useDarkTheme) AppIcons.DarkMode else AppIcons.LightMode,
                            contentDescription = null,
                            tint = BlushPink,
                        )
                        Column {
                            Text(
                                text = "暗黑粉黛主题",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = if (libraryState.useDarkTheme) "暗夜曜石紫风格" else "浅粉晨曦风格",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = libraryState.useDarkTheme,
                        onCheckedChange = onToggleDarkTheme,
                        colors = SwitchDefaults.colors(checkedTrackColor = BlushPink),
                        modifier = Modifier.testTag("settings_theme_switch"),
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactSwitchRow(
    title: String,
    subtitle: String,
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
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
