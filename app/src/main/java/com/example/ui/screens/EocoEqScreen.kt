package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.dsf.DspSettings
import com.example.dsf.EOCO_EQ_BAND_LABELS
import com.example.dsf.EOCO_EQ_CENTER_FREQS_HZ
import com.example.dsf.EocoEqPreset
import com.example.dsf.EocoEqProcessor
import com.example.dsf.EocoEqSettings
import com.example.dsf.StereoOutputMode
import com.example.ui.components.AppIcons
import com.example.ui.theme.BlushPink
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.SignalTeal
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EocoEqScreen(
    eocoEqSettings: EocoEqSettings,
    dspSettings: DspSettings,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (EocoEqPreset) -> Unit,
    onChangeBandGain: (Int, Float) -> Unit,
    onChangePreamp: (Float) -> Unit,
    onChangeBassBoost: (Float) -> Unit,
    onChangeClarityBoost: (Float) -> Unit,
    onChangeSpatialWidening: (Float) -> Unit,
    onSelectStereoMode: (StereoOutputMode) -> Unit,
    onResetEocoEq: () -> Unit,
    onBack: () -> Unit,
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
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "EocoEQ 均衡器",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = when {
                                !eocoEqSettings.enabled -> "已关闭 · 原声直通"
                                eocoEqSettings.isEffectivelyBypassed() -> "全 0 参数 · 原声真旁路直通"
                                else -> "${eocoEqSettings.preset.label} · 10 段参量曲线 (低 Q 平滑)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    Switch(
                        checked = eocoEqSettings.enabled,
                        onCheckedChange = onToggleEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF3E101D),
                            checkedTrackColor = BlushPink,
                        ),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .testTag("eoco_eq_master_switch"),
                    )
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
            // 1. EocoEQ 实时频响曲线卡片
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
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
                            Icon(
                                imageVector = AppIcons.GraphicEq,
                                contentDescription = null,
                                tint = BlushPink,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "EocoEQ 频响曲线",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        TextButton(
                            onClick = onResetEocoEq,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("eoco_eq_reset_button"),
                        ) {
                            Icon(
                                imageVector = AppIcons.RestartAlt,
                                contentDescription = null,
                                tint = BlushPink,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("重置曲线", color = BlushPink, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    EocoFrequencyResponseGraph(
                        settings = eocoEqSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(132.dp)
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                RectangleShape,
                            ),
                    )
                }
            }

            // 2. EocoEQ 预设卡片
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "EocoEQ 调音预设",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        EocoEqPreset.entries.forEach { preset ->
                            val selected = eocoEqSettings.enabled && eocoEqSettings.preset == preset
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectPreset(preset) },
                                shape = RectangleShape,
                                label = { Text(preset.label, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier.testTag("eoco_eq_preset_${preset.name.lowercase()}"),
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

            // 3. EocoEQ 10 段均衡器调节
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "10 段均衡调节 (-12 dB ~ +12 dB)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    EOCO_EQ_BAND_LABELS.forEachIndexed { index, freqLabel ->
                        val gain = eocoEqSettings.bandGainsDb.getOrElse(index) { 0f }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = freqLabel,
                                style = MonoTimeStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(44.dp),
                            )
                            Slider(
                                value = gain,
                                onValueChange = { raw ->
                                    val snapped = (raw * 2f).roundToInt() / 2f
                                    onChangeBandGain(index, snapped)
                                },
                                valueRange = -12f..12f,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("eoco_eq_band_slider_$index"),
                                colors = SliderDefaults.colors(
                                    thumbColor = if (eocoEqSettings.enabled) BlushPink else MaterialTheme.colorScheme.outline,
                                    activeTrackColor = if (eocoEqSettings.enabled) BlushPink else MaterialTheme.colorScheme.outline,
                                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ),
                            )
                            Text(
                                text = String.format(Locale.US, "%+.1f", gain),
                                style = MonoTimeStyle,
                                color = if (eocoEqSettings.enabled && abs(gain) >= 0.1f) {
                                    BlushPink
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.width(42.dp),
                            )
                        }
                    }
                }
            }

            // 4. EocoEQ 声学增强与声场
            Surface(
                shape = RectangleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "EocoEQ 声学与声场",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )

                    EqSliderRow(
                        label = "EocoEQ 前置增益",
                        valueText = String.format(Locale.US, "%+.1f dB", eocoEqSettings.preampDb),
                        value = eocoEqSettings.preampDb,
                        valueRange = -12f..12f,
                        accent = BlushPink,
                        enabled = eocoEqSettings.enabled,
                        onValueChange = { onChangePreamp((it * 2f).roundToInt() / 2f) },
                        testTag = "eoco_eq_preamp_slider",
                    )

                    EqSliderRow(
                        label = "低频下潜 (Bass)",
                        valueText = "${(eocoEqSettings.bassBoost * 100f).roundToInt()}%",
                        value = eocoEqSettings.bassBoost,
                        valueRange = 0f..1f,
                        accent = BlushPink,
                        enabled = eocoEqSettings.enabled,
                        onValueChange = onChangeBassBoost,
                        testTag = "eoco_eq_bass_slider",
                    )

                    EqSliderRow(
                        label = "高频空气感 (Clarity)",
                        valueText = "${(eocoEqSettings.clarityBoost * 100f).roundToInt()}%",
                        value = eocoEqSettings.clarityBoost,
                        valueRange = 0f..1f,
                        accent = SignalTeal,
                        enabled = eocoEqSettings.enabled,
                        onValueChange = onChangeClarityBoost,
                        testTag = "eoco_eq_clarity_slider",
                    )

                    val spatialPct = ((eocoEqSettings.spatialWidening / 0.7f) * 100f).roundToInt().coerceIn(0, 100)
                    EqSliderRow(
                        label = "3D 空间声场延展",
                        valueText = "$spatialPct%",
                        value = eocoEqSettings.spatialWidening.coerceIn(0f, 0.7f),
                        valueRange = 0f..0.7f,
                        accent = SignalTeal,
                        enabled = eocoEqSettings.enabled,
                        onValueChange = onChangeSpatialWidening,
                        testTag = "eoco_eq_spatial_slider",
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text(
                        text = "声道声场模式",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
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
            }
        }
    }
}

@Composable
private fun EqSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accent: Color,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    testTag: String,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = valueText,
                style = MonoTimeStyle,
                color = if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.testTag(testTag),
            colors = SliderDefaults.colors(
                thumbColor = if (enabled) accent else MaterialTheme.colorScheme.outline,
                activeTrackColor = if (enabled) accent else MaterialTheme.colorScheme.outline,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
        )
    }
}

@Composable
private fun EocoFrequencyResponseGraph(
    settings: EocoEqSettings,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val zeroLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
    val curveColor = if (settings.enabled) BlushPink else MaterialTheme.colorScheme.outline
    val dotColor = if (settings.enabled) SignalTeal else MaterialTheme.colorScheme.outline

    Box(modifier = modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val midY = h / 2f
            val dbRange = 14f

            // Horizontal reference lines (+6 dB, 0 dB, -6 dB)
            drawLine(
                color = gridColor,
                start = Offset(0f, h * 0.25f),
                end = Offset(w, h * 0.25f),
                strokeWidth = 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
            )
            drawLine(
                color = zeroLineColor,
                start = Offset(0f, midY),
                end = Offset(w, midY),
                strokeWidth = 1.5f,
            )
            drawLine(
                color = gridColor,
                start = Offset(0f, h * 0.75f),
                end = Offset(w, h * 0.75f),
                strokeWidth = 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
            )

            // Frequency curve across log scale 20Hz..20kHz
            val minLog = ln(20.0)
            val maxLog = ln(20_000.0)
            val steps = 72
            val curvePath = Path()
            val fillPath = Path()

            for (step in 0..steps) {
                val frac = step.toFloat() / steps
                val freq = kotlin.math.exp(minLog + frac * (maxLog - minLog))
                val db = EocoEqProcessor.evaluateCurveDb(settings, freq)
                val x = frac * w
                val y = (midY - (db / dbRange) * (h * 0.44f)).coerceIn(4f, h - 4f)
                if (step == 0) {
                    curvePath.moveTo(x, y)
                    fillPath.moveTo(x, midY)
                    fillPath.lineTo(x, y)
                } else {
                    curvePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(w, midY)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(curveColor.copy(alpha = 0.28f), curveColor.copy(alpha = 0.04f)),
                ),
            )
            drawPath(
                path = curvePath,
                color = curveColor,
                style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )

            // 10-band nodes
            EOCO_EQ_CENTER_FREQS_HZ.forEachIndexed { idx, freqHz ->
                val frac = ((ln(freqHz.toDouble()) - minLog) / (maxLog - minLog)).toFloat()
                val x = frac * w
                val gain = if (settings.enabled) settings.bandGainsDb.getOrElse(idx) { 0f } else 0f
                val y = (midY - (gain / dbRange) * (h * 0.44f)).coerceIn(4f, h - 4f)
                drawCircle(
                    color = dotColor,
                    radius = 5f,
                    center = Offset(x, y),
                )
            }
        }
    }
}
