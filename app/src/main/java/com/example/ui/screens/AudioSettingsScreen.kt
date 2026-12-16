package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.dsf.AudioBufferMode
import com.example.dsf.DspSettings
import com.example.dsf.FirWindowType
import com.example.dsf.LpfCutoffSetting
import com.example.dsf.OutputBitFormat
import com.example.dsf.StereoOutputMode
import com.example.dsf.TargetSampleRateSetting
import com.example.player.PlayerUiState
import com.example.ui.components.AppIcons
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalTeal
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AudioSettingsScreen(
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
    onRefreshOutputDevices: () -> Unit,
    onResetDspDefaults: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    var showAdvancedAudio by remember { mutableStateOf(false) }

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
                            .testTag("audio_settings_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "音频设置",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "DSD / PCM 解码与输出管线",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = onResetDspDefaults,
                        shape = RectangleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_reset_dsp"),
                    ) {
                        Icon(
                            AppIcons.RestartAlt,
                            contentDescription = null,
                            tint = BlushPink,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("恢复默认", color = BlushPink, style = MaterialTheme.typography.labelMedium)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val currentTrack = playerState.currentTrack
            val isNonDsdPlaying = currentTrack != null && !currentTrack.isDsd
            val isDsdPlaying = currentTrack?.isDsd == true

            // 输出设备实时状态
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        AppIcons.Speaker,
                        contentDescription = null,
                        tint = SignalTeal,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = playerState.outputDeviceSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val outInfo = if (playerState.outputPcmSampleRateHz > 0) {
                            val bitLabel = if (playerState.outputBitFormat == OutputBitFormat.FLOAT_32) "32-bit 浮点" else "16-bit TPDF"
                            val pathLabel = when {
                                isDsdPlaying -> "DSD 解码生效"
                                isNonDsdPlaying -> "非 DSD · DSD 项已旁路"
                                else -> "DSP 管线已对齐"
                            }
                            String.format(
                                Locale.US,
                                "实时输出 %.1f kHz · %s · %s",
                                playerState.outputPcmSampleRateHz / 1000.0,
                                bitLabel,
                                pathLabel,
                            )
                        } else {
                            "待机中 · 采样率全程同步，DSD 设置仅对 DSF/DFF 生效"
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
                        onClick = onRefreshOutputDevices,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "刷新输出设备",
                            tint = BlushPink,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // 通用音频输出设置（对所有音频格式生效）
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
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "通用音频输出",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "对本地与在线全部音频格式生效",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                                shape = RectangleShape,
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

                    Text("音频缓冲策略", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AudioBufferMode.entries.forEach { mode ->
                            val selected = dspSettings.bufferMode == mode
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectBufferMode(mode) },
                                shape = RectangleShape,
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

                    AudioSwitchRow(
                        title = "32-bit 浮点高精度输出",
                        subtitle = "关闭则启用 16-bit TPDF 抖动量化",
                        checked = dspSettings.outputBitFormat == OutputBitFormat.FLOAT_32,
                        onCheckedChange = { float32 ->
                            onSelectOutputBitFormat(
                                if (float32) OutputBitFormat.FLOAT_32 else OutputBitFormat.PCM_16_TPDF,
                            )
                        },
                    )
                    AudioSwitchRow(
                        title = "温和峰值限幅保护",
                        subtitle = "阈值内 1:1 原声无损直通，仅对过载瞬态峰值平滑衰减",
                        checked = dspSettings.softLimiterEnabled,
                        onCheckedChange = onToggleSoftLimiter,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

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
                }
            }

            // DSD 专用解码设置（仅对 DSD 音频生效）
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.testTag("audio_settings_dsd_section"),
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
                        Text(
                            text = "DSD 专用解码设置",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        val statusBadge = when {
                            isDsdPlaying -> "DSD 生效中"
                            isNonDsdPlaying -> "非 DSD · 已旁路"
                            else -> "仅对 DSD 生效"
                        }
                        val badgeColor = when {
                            isDsdPlaying -> BlushPink
                            isNonDsdPlaying -> SignalTeal
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            shape = RectangleShape,
                            color = badgeColor.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = statusBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }

                    Text(
                        text = "仅对 DSF / DFF 等 1-Bit DSD 音频生效，不对 FLAC / MP3 / WAV / 在线流媒体生效",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Text("DSD 目标采样率", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TargetSampleRateSetting.entries.forEach { setting ->
                            val selected = dspSettings.targetSampleRate == setting
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectSampleRate(setting) },
                                shape = RectangleShape,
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

                    AudioSwitchRow(
                        title = "+6 dB SACD 电平补偿",
                        subtitle = "仅用于补偿 DSD 6 dB 调制电平，不影响非 DSD 音频",
                        checked = dspSettings.sacdGainBoost6Db,
                        onCheckedChange = onToggleSacdGain,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAdvancedAudio = !showAdvancedAudio }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "DSD 超声波 FIR 滤波与窗函数",
                            style = MaterialTheme.typography.labelLarge,
                            color = BlushPink,
                            fontWeight = FontWeight.SemiBold,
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
                                        shape = RectangleShape,
                                        label = { Text(cutoff.label, style = MaterialTheme.typography.labelSmall) },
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
                                        shape = RectangleShape,
                                        label = { Text(win.label, style = MaterialTheme.typography.labelSmall) },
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
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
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
        )
    }
}
