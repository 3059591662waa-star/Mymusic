package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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

    var showPresets by remember { mutableStateOf(false) }
    var showBands by remember { mutableStateOf(false) }
    var showAcousticEffects by remember { mutableStateOf(false) }
    var showStereoMode by remember { mutableStateOf(false) }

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
                    Text(
                        text = "均衡器",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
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
                .verticalScroll(rememberScrollState()),
        ) {
            // 1. 频响曲线
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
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
                            text = "频响曲线",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    TextButton(
                        onClick = onResetEocoEq,
                        shape = RectangleShape,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("eoco_eq_reset_button"),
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
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 2. 调音预设（折叠）
            CollapsibleEqSection(
                title = "调音预设",
                summary = if (eocoEqSettings.enabled) eocoEqSettings.preset.label else "已旁路",
                expanded = showPresets,
                onToggle = { showPresets = !showPresets },
                headerTestTag = "eoco_eq_presets_header",
            ) {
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
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 3. 10 段均衡调节（折叠）
            val activeBandCount = eocoEqSettings.bandGainsDb.count { abs(it) >= 0.1f }
            CollapsibleEqSection(
                title = "10 段均衡调节",
                summary = if (activeBandCount > 0) "已调 $activeBandCount 段" else "平直",
                expanded = showBands,
                onToggle = { showBands = !showBands },
                headerTestTag = "eoco_eq_bands_header",
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 4. 声学与声场增强（折叠）
            val spatialPct = ((eocoEqSettings.spatialWidening / 0.7f) * 100f).roundToInt().coerceIn(0, 100)
            val acousticSummary = if (
                abs(eocoEqSettings.preampDb) < 0.1f &&
                eocoEqSettings.bassBoost < 0.01f &&
                eocoEqSettings.clarityBoost < 0.01f &&
                spatialPct == 0
            ) {
                "默认"
            } else {
                "已调整"
            }
            CollapsibleEqSection(
                title = "声学与声场",
                summary = acousticSummary,
                expanded = showAcousticEffects,
                onToggle = { showAcousticEffects = !showAcousticEffects },
                headerTestTag = "eoco_eq_acoustic_header",
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EqSliderRow(
                        label = "前置增益",
                        valueText = String.format(Locale.US, "%+.1f dB", eocoEqSettings.preampDb),
                        value = eocoEqSettings.preampDb,
                        valueRange = -12f..12f,
                        accent = BlushPink,
                        enabled = eocoEqSettings.enabled,
                        onValueChange = { onChangePreamp((it * 2f).roundToInt() / 2f) },
                        testTag = "eoco_eq_preamp_slider",
                    )

                    EqSliderRow(
                        label = "低频下潜",
                        valueText = "${(eocoEqSettings.bassBoost * 100f).roundToInt()}%",
                        value = eocoEqSettings.bassBoost,
                        valueRange = 0f..1f,
                        accent = BlushPink,
                        enabled = eocoEqSettings.enabled,
                        onValueChange = onChangeBassBoost,
                        testTag = "eoco_eq_bass_slider",
                    )

                    EqSliderRow(
                        label = "高频空气感",
                        valueText = "${(eocoEqSettings.clarityBoost * 100f).roundToInt()}%",
                        value = eocoEqSettings.clarityBoost,
                        valueRange = 0f..1f,
                        accent = SignalTeal,
                        enabled = eocoEqSettings.enabled,
                        onValueChange = onChangeClarityBoost,
                        testTag = "eoco_eq_clarity_slider",
                    )

                    EqSliderRow(
                        label = "3D 空间声场",
                        valueText = "$spatialPct%",
                        value = eocoEqSettings.spatialWidening.coerceIn(0f, 0.7f),
                        valueRange = 0f..0.7f,
                        accent = SignalTeal,
                        enabled = eocoEqSettings.enabled,
                        onValueChange = onChangeSpatialWidening,
                        testTag = "eoco_eq_spatial_slider",
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            // 5. 声道声场模式（折叠）
            CollapsibleEqSection(
                title = "声场模式",
                summary = dspSettings.stereoMode.label,
                expanded = showStereoMode,
                onToggle = { showStereoMode = !showStereoMode },
                headerTestTag = "eoco_eq_stereo_header",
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
        }
    }
}

@Composable
private fun CollapsibleEqSection(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    headerTestTag: String,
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
                    color = BlushPink,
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
