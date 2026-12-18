package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.dsf.DsdFirOrder
import com.example.dsf.DspSettings
import com.example.dsf.FirWindowType
import com.example.dsf.LpfCutoffSetting
import com.example.dsf.TargetSampleRateSetting
import com.example.player.PlayerUiState
import com.example.ui.components.AppIcons
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.SignalTeal

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DsdSettingsScreen(
    dspSettings: DspSettings,
    playerState: PlayerUiState,
    onSelectSampleRate: (TargetSampleRateSetting) -> Unit,
    onSelectLpfCutoff: (LpfCutoffSetting) -> Unit,
    onSelectFirWindow: (FirWindowType) -> Unit,
    onSelectFirOrder: (DsdFirOrder) -> Unit,
    onToggleSacdGain: (Boolean) -> Unit,
    onToggleDcBlocker: (Boolean) -> Unit,
    onToggleDeEmphasis: (Boolean) -> Unit,
    onTogglePhaseInvert: (Boolean) -> Unit,
    onResetDsdDefaults: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val currentTrack = playerState.currentTrack
    val isDsdPlaying = currentTrack?.isDsd == true
    val isNonDsdPlaying = currentTrack != null && !currentTrack.isDsd
    val dsdBadge = when {
        isDsdPlaying -> "DSD 生效中"
        isNonDsdPlaying -> "非 DSD · 已旁路"
        else -> "仅对 DSD 生效"
    }
    val dsdBadgeColor = when {
        isDsdPlaying -> BlushPink
        isNonDsdPlaying -> SignalTeal
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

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
                            .testTag("dsd_settings_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Text(
                        text = "DSD 解码设置",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                actions = {
                    TextButton(
                        onClick = onResetDsdDefaults,
                        shape = RectangleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dsd_settings_reset_button"),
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
                .testTag("dsd_settings_screen_content"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "解码作用域",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Surface(
                    shape = RectangleShape,
                    color = dsdBadgeColor.copy(alpha = 0.14f),
                    modifier = Modifier.testTag("dsd_settings_scope_badge"),
                ) {
                    Text(
                        text = dsdBadge,
                        style = MonoBadgeStyle,
                        color = dsdBadgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 1. DSD 目标采样率（直接展开）
            DsdChipGroupSection(
                title = "DSD 目标采样率",
                sectionTag = "dsd_target_sample_rate_section",
            ) {
                TargetSampleRateSetting.entries.forEach { setting ->
                    val selected = dspSettings.targetSampleRate == setting
                    DsdOptionChip(
                        label = setting.label,
                        selected = selected,
                        onClick = { onSelectSampleRate(setting) },
                        testTag = "dsd_sample_rate_${setting.name.lowercase()}",
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 2. 超声波 FIR 截止频率（直接展开）
            DsdChipGroupSection(
                title = "超声波 FIR 截止频率",
                sectionTag = "dsd_lpf_cutoff_section",
            ) {
                LpfCutoffSetting.entries.forEach { cutoff ->
                    val selected = dspSettings.lpfCutoff == cutoff
                    DsdOptionChip(
                        label = cutoff.label,
                        selected = selected,
                        onClick = { onSelectLpfCutoff(cutoff) },
                        testTag = "dsd_lpf_${cutoff.name.lowercase()}",
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 3. FIR 窗函数（直接展开）
            DsdChipGroupSection(
                title = "FIR 窗函数",
                sectionTag = "dsd_fir_window_section",
            ) {
                FirWindowType.entries.forEach { win ->
                    val selected = dspSettings.firWindowType == win
                    DsdOptionChip(
                        label = win.label,
                        selected = selected,
                        onClick = { onSelectFirWindow(win) },
                        testTag = "dsd_fir_window_${win.name.lowercase()}",
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 4. FIR 滤波阶数（扩展 DSD 功能）
            DsdChipGroupSection(
                title = "FIR 滤波阶数",
                sectionTag = "dsd_fir_order_section",
            ) {
                DsdFirOrder.entries.forEach { order ->
                    val selected = dspSettings.dsdFirOrder == order
                    DsdOptionChip(
                        label = order.label,
                        selected = selected,
                        onClick = { onSelectFirOrder(order) },
                        testTag = "dsd_fir_order_${order.name.lowercase()}",
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 5. +6 dB SACD 电平补偿
            DsdSwitchRow(
                title = "+6 dB SACD 电平补偿",
                checked = dspSettings.sacdGainBoost6Db,
                onCheckedChange = onToggleSacdGain,
                testTag = "dsd_sacd_gain_switch",
            )
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 6. DSD 直流偏置消除（扩展 DSD 功能）
            DsdSwitchRow(
                title = "DSD 直流偏置消除",
                checked = dspSettings.dsdDcBlockerEnabled,
                onCheckedChange = onToggleDcBlocker,
                testTag = "dsd_dc_blocker_switch",
            )
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 7. DSD 50/15µs 去加重（扩展 DSD 功能）
            DsdSwitchRow(
                title = "DSD 50/15µs 去加重",
                checked = dspSettings.dsdDeEmphasisEnabled,
                onCheckedChange = onToggleDeEmphasis,
                testTag = "dsd_de_emphasis_switch",
            )
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 8. DSD 绝对相位反转（扩展 DSD 功能）
            DsdSwitchRow(
                title = "DSD 绝对相位反转",
                checked = dspSettings.dsdPhaseInvert,
                onCheckedChange = onTogglePhaseInvert,
                testTag = "dsd_phase_invert_switch",
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DsdChipGroupSection(
    title: String,
    sectionTag: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(sectionTag),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun DsdOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = RectangleShape,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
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
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag),
    )
}

@Composable
private fun DsdSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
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
            modifier = Modifier.testTag(testTag),
        )
    }
}
