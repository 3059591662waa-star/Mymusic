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
import androidx.core.graphics.ColorUtils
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
    customBgColorArgb: Int?,
    hasBackgroundImage: Boolean,
): ColorScheme {
    val bgBase: Color
    val surfaceBase: Color
    val containerBase: Color
    val containerHighBase: Color
    val lowestBase: Color
    val onSurface: Color
    val onSurfaceMuted: Color
    val outline: Color
    val outlineSubtle: Color
    val isDarkCustomBg: Boolean

    if (customBgColorArgb != null) {
        val opaqueArgb = customBgColorArgb or 0xFF000000.toInt()
        isDarkCustomBg = ColorUtils.calculateLuminance(opaqueArgb) < 0.42
        bgBase = Color(opaqueArgb)
        surfaceBase = bgBase
        if (isDarkCustomBg) {
            containerBase = Color(ColorUtils.blendARGB(opaqueArgb, android.graphics.Color.WHITE, 0.08f))
            containerHighBase = Color(ColorUtils.blendARGB(opaqueArgb, android.graphics.Color.WHITE, 0.14f))
            lowestBase = Color(ColorUtils.blendARGB(opaqueArgb, android.graphics.Color.BLACK, 0.10f))
            onSurface = Color(0xFFF8F1F4)
            onSurfaceMuted = Color(0xFFD0C2C8)
            outline = Color(0xFF6B5A62)
            outlineSubtle = Color(0xFF473A40)
        } else {
            containerBase = Color(ColorUtils.blendARGB(opaqueArgb, android.graphics.Color.BLACK, 0.05f))
            containerHighBase = Color(ColorUtils.blendARGB(opaqueArgb, android.graphics.Color.BLACK, 0.09f))
            lowestBase = Color(ColorUtils.blendARGB(opaqueArgb, android.graphics.Color.WHITE, 0.35f))
            onSurface = Color(0xFF1C1B1F)
            onSurfaceMuted = Color(0xFF5E5E66)
            outline = Color(0xFFC4C6CE)
            outlineSubtle = Color(0xFFE1E3EA)
        }
    } else {
        isDarkCustomBg = false
        bgBase = Color(preset.bgHex)
        surfaceBase = Color(preset.surfaceHex)
        containerBase = Color(preset.containerHex)
        containerHighBase = Color(preset.containerHighHex)
        lowestBase = Color.White
        onSurface = if (preset.isBlushTint) LightBlushOnSurface else Color(0xFF1C1B1F)
        onSurfaceMuted = if (preset.isBlushTint) LightBlushOnSurfaceMuted else Color(0xFF5E5E66)
        outline = if (preset.isBlushTint) LightBlushOutline else Color(0xFFC4C6CE)
        outlineSubtle = if (preset.isBlushTint) LightBlushOutlineSubtle else Color(0xFFE1E3EA)
    }

    return lightColorScheme(
        primary = if (isDarkCustomBg) BlushPink else BlushPinkDeep,
        onPrimary = if (isDarkCustomBg) Color(0xFF3E101D) else Color.White,
        primaryContainer = BlushPink,
        onPrimaryContainer = Color(0xFF3E101D),
        secondary = if (isDarkCustomBg) BlushRose else Color(0xFF9E425D),
        onSecondary = if (isDarkCustomBg) Color(0xFF3A0F20) else Color.White,
        secondaryContainer = Color(0xFFFFD9E3),
        onSecondaryContainer = Color(0xFF3E101D),
        tertiary = if (isDarkCustomBg) SignalTeal else SignalTealDeep,
        onTertiary = if (isDarkCustomBg) Color(0xFF003731) else Color.White,
        tertiaryContainer = Color(0xFFC2F5EC),
        onTertiaryContainer = Color(0xFF00201C),
        background = if (hasBackgroundImage) Color.Transparent else bgBase,
        onBackground = onSurface,
        surface = if (hasBackgroundImage) surfaceBase.copy(alpha = 0.84f) else surfaceBase,
        onSurface = onSurface,
        surfaceVariant = if (hasBackgroundImage) containerBase.copy(alpha = 0.82f) else containerBase,
        onSurfaceVariant = onSurfaceMuted,
        surfaceContainerLowest = if (hasBackgroundImage) bgBase.copy(alpha = 0.72f) else lowestBase,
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
    lightBackgroundCustomColorArgb: Int? = null,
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
        else -> buildLightColorScheme(
            preset = lightBackgroundPreset,
            customBgColorArgb = lightBackgroundCustomColorArgb,
            hasBackgroundImage = hasLightBackgroundImage,
        )
    }

    val isCustomDarkBg = !darkTheme &&
        lightBackgroundCustomColorArgb != null &&
        ColorUtils.calculateLuminance(lightBackgroundCustomColorArgb or 0xFF000000.toInt()) < 0.42

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            val useDarkBarIcons = !darkTheme && !forceDarkSystemBars && !isCustomDarkBg
            controller.isAppearanceLightStatusBars = useDarkBarIcons
            controller.isAppearanceLightNavigationBars = !darkTheme && !isCustomDarkBg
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

