package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.dsf.AudioBufferMode
import com.example.dsf.DspSettings
import com.example.dsf.OutputBitFormat
import com.example.dsf.StereoOutputMode
import com.example.player.PlayerUiState
import com.example.ui.components.AppIcons
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalTeal
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class NumericEditTarget {
    PREAMP,
    BALANCE,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AudioSettingsScreen(
    dspSettings: DspSettings,
    playerState: PlayerUiState,
    onSelectOutputBitFormat: (OutputBitFormat) -> Unit,
    onSelectStereoMode: (StereoOutputMode) -> Unit,
    onSelectBufferMode: (AudioBufferMode) -> Unit,
    onChangePreampGain: (Float) -> Unit,
    onChangeChannelBalance: (Float) -> Unit,
    onToggleSoftLimiter: (Boolean) -> Unit,
    onOpenDsdSettings: () -> Unit,
    onRefreshOutputDevices: () -> Unit,
    onResetDspDefaults: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    var showStereoMode by remember { mutableStateOf(false) }
    var showBufferMode by remember { mutableStateOf(false) }
    var activeNumericTarget by remember { mutableStateOf<NumericEditTarget?>(null) }
    var numericInputText by remember { mutableStateOf("") }
    var numericInputError by remember { mutableStateOf(false) }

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
                    Text(
                        text = "音频设置",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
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
                .verticalScroll(rememberScrollState()),
        ) {
            val currentTrack = playerState.currentTrack
            val isNonDsdPlaying = currentTrack != null && !currentTrack.isDsd
            val isDsdPlaying = currentTrack?.isDsd == true

            // 输出设备实时状态
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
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
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (playerState.outputPcmSampleRateHz > 0) {
                        val bitLabel = if (playerState.outputBitFormat == OutputBitFormat.FLOAT_32) "32-bit 浮点" else "16-bit TPDF"
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.1f kHz · %s",
                                playerState.outputPcmSampleRateHz / 1000.0,
                                bitLabel,
                            ),
                            style = MonoTimeStyle,
                            color = BlushPink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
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
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 声场模式（折叠）
            CollapsibleAudioOptionSection(
                title = "声场模式",
                summary = dspSettings.stereoMode.label,
                expanded = showStereoMode,
                onToggle = { showStereoMode = !showStereoMode },
                headerTestTag = "audio_stereo_mode_header",
            ) {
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
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 音频缓冲策略（折叠）
            CollapsibleAudioOptionSection(
                title = "音频缓冲策略",
                summary = dspSettings.bufferMode.label,
                expanded = showBufferMode,
                onToggle = { showBufferMode = !showBufferMode },
                headerTestTag = "audio_buffer_mode_header",
            ) {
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
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 32-bit 浮点高精度输出
            AudioSwitchRow(
                title = "32-bit 浮点高精度输出",
                checked = dspSettings.outputBitFormat == OutputBitFormat.FLOAT_32,
                onCheckedChange = { float32 ->
                    onSelectOutputBitFormat(
                        if (float32) OutputBitFormat.FLOAT_32 else OutputBitFormat.PCM_16_TPDF,
                    )
                },
            )
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 温和峰值限幅保护
            AudioSwitchRow(
                title = "温和峰值限幅保护",
                checked = dspSettings.softLimiterEnabled,
                onCheckedChange = onToggleSoftLimiter,
            )
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 前置数字增益（纯数字调节）
            PureNumericStepperRow(
                title = "前置数字增益",
                valueText = String.format(Locale.US, "%+.1f dB", dspSettings.preampGainDb),
                canDecrease = dspSettings.preampGainDb > -6.0f + 0.01f,
                canIncrease = dspSettings.preampGainDb < 6.0f - 0.01f,
                onDecrease = {
                    val next = (((dspSettings.preampGainDb - 0.5f) * 2f).roundToInt() / 2f).coerceIn(-6.0f, 6.0f)
                    onChangePreampGain(next)
                },
                onIncrease = {
                    val next = (((dspSettings.preampGainDb + 0.5f) * 2f).roundToInt() / 2f).coerceIn(-6.0f, 6.0f)
                    onChangePreampGain(next)
                },
                onClickValue = {
                    numericInputText = String.format(Locale.US, "%.1f", dspSettings.preampGainDb)
                    numericInputError = false
                    activeNumericTarget = NumericEditTarget.PREAMP
                },
                decreaseTag = "audio_preamp_decrease",
                valueTag = "audio_preamp_numeric_value",
                increaseTag = "audio_preamp_increase",
            )
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 左右声道平衡（纯数字调节）
            val balancePct = (dspSettings.channelBalance * 100f).roundToInt().coerceIn(-100, 100)
            val balanceText = when {
                balancePct < 0 -> "偏左 ${-balancePct}%"
                balancePct > 0 -> "偏右 $balancePct%"
                else -> "居中 (0%)"
            }
            PureNumericStepperRow(
                title = "左右声道平衡",
                valueText = balanceText,
                canDecrease = balancePct > -100,
                canIncrease = balancePct < 100,
                onDecrease = {
                    val nextPct = (balancePct - 5).coerceIn(-100, 100)
                    onChangeChannelBalance(if (abs(nextPct) < 2) 0f else nextPct / 100f)
                },
                onIncrease = {
                    val nextPct = (balancePct + 5).coerceIn(-100, 100)
                    onChangeChannelBalance(if (abs(nextPct) < 2) 0f else nextPct / 100f)
                },
                onClickValue = {
                    numericInputText = balancePct.toString()
                    numericInputError = false
                    activeNumericTarget = NumericEditTarget.BALANCE
                },
                decreaseTag = "audio_balance_decrease",
                valueTag = "audio_balance_numeric_value",
                increaseTag = "audio_balance_increase",
            )
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 跳转二级 DSD 设置
            val dsdBadge = when {
                isDsdPlaying -> "DSD 生效中"
                isNonDsdPlaying -> "非 DSD · 已旁路"
                else -> dspSettings.targetSampleRate.label
            }
            val dsdBadgeColor = when {
                isDsdPlaying -> BlushPink
                isNonDsdPlaying -> SignalTeal
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .clickable(onClick = onOpenDsdSettings)
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .testTag("audio_open_dsd_settings"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "DSD 解码设置",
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
                        text = dsdBadge,
                        style = MaterialTheme.typography.labelMedium,
                        color = dsdBadgeColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "进入 DSD 解码设置",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    activeNumericTarget?.let { target ->
        val title = when (target) {
            NumericEditTarget.PREAMP -> "输入前置数字增益 (dB)"
            NumericEditTarget.BALANCE -> "输入左右声道平衡 (-100 ~ +100%)"
        }
        val hintLabel = when (target) {
            NumericEditTarget.PREAMP -> "范围 -6.0 ~ +6.0 dB"
            NumericEditTarget.BALANCE -> "负数偏左，正数偏右，0 居中"
        }
        AlertDialog(
            onDismissRequest = { activeNumericTarget = null },
            shape = RectangleShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                OutlinedTextField(
                    value = numericInputText,
                    onValueChange = {
                        numericInputText = it
                        numericInputError = false
                    },
                    singleLine = true,
                    isError = numericInputError,
                    shape = RectangleShape,
                    label = { Text(hintLabel) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("audio_numeric_dialog_input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = numericInputText.trim().toFloatOrNull()
                        if (parsed == null || parsed.isNaN()) {
                            numericInputError = true
                        } else {
                            when (target) {
                                NumericEditTarget.PREAMP -> {
                                    val clamped = parsed.coerceIn(-6.0f, 6.0f)
                                    val rounded = (clamped * 10f).roundToInt() / 10f
                                    onChangePreampGain(rounded)
                                }
                                NumericEditTarget.BALANCE -> {
                                    val clamped = parsed.coerceIn(-100f, 100f)
                                    onChangeChannelBalance(if (abs(clamped) < 1f) 0f else clamped / 100f)
                                }
                            }
                            activeNumericTarget = null
                        }
                    },
                    shape = RectangleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlushPink,
                        contentColor = Color(0xFF3E101D),
                    ),
                    modifier = Modifier.testTag("audio_numeric_dialog_confirm"),
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { activeNumericTarget = null },
                    shape = RectangleShape,
                ) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun CollapsibleAudioOptionSection(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    headerTestTag: String,
    summaryColor: Color = BlushPink,
    content: @Composable () -> Unit,
) {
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
                .clickable(onClick = onToggle)
                .testTag(headerTestTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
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
                    text = summary,
                    style = MaterialTheme.typography.labelMedium,
                    color = summaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = null,
                    tint = BlushPink,
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) +
                fadeIn(tween(180, easing = FastOutSlowInEasing)),
            exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) +
                fadeOut(tween(140, easing = FastOutSlowInEasing)),
        ) {
            content()
        }
    }
}

@Composable
private fun PureNumericStepperRow(
    title: String,
    valueText: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onClickValue: () -> Unit,
    decreaseTag: String,
    valueTag: String,
    increaseTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                onClick = onDecrease,
                enabled = canDecrease,
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag(decreaseTag),
            ) {
                Text(
                    text = "-",
                    style = MonoTimeStyle.copy(fontWeight = FontWeight.Bold),
                    color = if (canDecrease) BlushPink else MaterialTheme.colorScheme.outline,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }

            Surface(
                onClick = onClickValue,
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, BlushPink.copy(alpha = 0.4f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 88.dp, minHeight = 48.dp)
                    .testTag(valueTag),
            ) {
                Text(
                    text = valueText,
                    style = MonoTimeStyle.copy(fontWeight = FontWeight.SemiBold),
                    color = BlushPink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                )
            }

            Surface(
                onClick = onIncrease,
                enabled = canIncrease,
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag(increaseTag),
            ) {
                Text(
                    text = "+",
                    style = MonoTimeStyle.copy(fontWeight = FontWeight.Bold),
                    color = if (canIncrease) BlushPink else MaterialTheme.colorScheme.outline,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun AudioSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        )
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
