package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.LightBackgroundPreset

private val SharpRectangularShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(0.dp),
    large = RoundedCornerShape(0.dp),
    extraLarge = RoundedCornerShape(0.dp),
)

private val DarkColorScheme = darkColorScheme(
    primary = BlushPink,
    onPrimary = Color(0xFF3E101D),
    primaryContainer = Color(0xFF4F2230),
    onPrimaryContainer = BlushPinkSoft,
    secondary = BlushRose,
    onSecondary = Color(0xFF3A0F20),
    secondaryContainer = Color(0xFF3A232D),
    onSecondaryContainer = Color(0xFFFFD6E2),
    tertiary = SignalTeal,
    onTertiary = Color(0xFF003731),
    tertiaryContainer = Color(0xFF133A35),
    onTertiaryContainer = Color(0xFFA7F7EB),
    background = ObsidianBg,
    onBackground = ObsidianOnSurface,
    surface = ObsidianSurface,
    onSurface = ObsidianOnSurface,
    surfaceVariant = ObsidianContainer,
    onSurfaceVariant = ObsidianOnSurfaceMuted,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianContainer,
    surfaceContainerHigh = ObsidianContainerHigh,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle,
)

private fun buildLightColorScheme(
    preset: LightBackgroundPreset,
    hasBackgroundImage: Boolean,
): ColorScheme {
    val bgBase = Color(preset.bgHex)
    val surfaceBase = Color(preset.surfaceHex)
    val containerBase = Color(preset.containerHex)
    val containerHighBase = Color(preset.containerHighHex)

    val onSurface = if (preset.isBlushTint) LightBlushOnSurface else Color(0xFF1C1B1F)
    val onSurfaceMuted = if (preset.isBlushTint) LightBlushOnSurfaceMuted else Color(0xFF5E5E66)
    val outline = if (preset.isBlushTint) LightBlushOutline else Color(0xFFC4C6CE)
    val outlineSubtle = if (preset.isBlushTint) LightBlushOutlineSubtle else Color(0xFFE1E3EA)

    return lightColorScheme(
        primary = BlushPinkDeep,
        onPrimary = Color.White,
        primaryContainer = BlushPink,
        onPrimaryContainer = Color(0xFF3E101D),
        secondary = Color(0xFF9E425D),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFD9E3),
        onSecondaryContainer = Color(0xFF3E101D),
        tertiary = SignalTealDeep,
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFC2F5EC),
        onTertiaryContainer = Color(0xFF00201C),
        background = if (hasBackgroundImage) Color.Transparent else bgBase,
        onBackground = onSurface,
        surface = if (hasBackgroundImage) surfaceBase.copy(alpha = 0.84f) else surfaceBase,
        onSurface = onSurface,
        surfaceVariant = if (hasBackgroundImage) containerBase.copy(alpha = 0.82f) else containerBase,
        onSurfaceVariant = onSurfaceMuted,
        surfaceContainerLowest = if (hasBackgroundImage) bgBase.copy(alpha = 0.72f) else Color.White,
        surfaceContainerLow = if (hasBackgroundImage) bgBase.copy(alpha = 0.78f) else bgBase,
        surfaceContainer = if (hasBackgroundImage) containerBase.copy(alpha = 0.82f) else containerBase,
        surfaceContainerHigh = if (hasBackgroundImage) containerHighBase.copy(alpha = 0.86f) else containerHighBase,
        outline = outline,
        outlineVariant = outlineSubtle,
    )
}

@Composable
fun PureDsfTheme(
    darkTheme: Boolean = true,
    lightBackgroundPreset: LightBackgroundPreset = LightBackgroundPreset.PURE_WHITE,
    hasLightBackgroundImage: Boolean = false,
    forceDarkSystemBars: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> buildLightColorScheme(lightBackgroundPreset, hasLightBackgroundImage)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            val useLightBarIcons = !darkTheme && !forceDarkSystemBars
            controller.isAppearanceLightStatusBars = useLightBarIcons
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val currentDensity = LocalDensity.current
    val scaledDensity = Density(
        density = currentDensity.density * 0.825f,
        fontScale = currentDensity.fontScale,
    )

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = SharpRectangularShapes,
            content = content,
        )
    }
}

