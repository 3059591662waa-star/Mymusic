package com.example.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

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

private val LightColorScheme = lightColorScheme(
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
    background = LightBlushBg,
    onBackground = LightBlushOnSurface,
    surface = LightBlushSurface,
    onSurface = LightBlushOnSurface,
    surfaceVariant = LightBlushContainer,
    onSurfaceVariant = LightBlushOnSurfaceMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = LightBlushBg,
    surfaceContainer = LightBlushContainer,
    surfaceContainerHigh = LightBlushContainerHigh,
    outline = LightBlushOutline,
    outlineVariant = LightBlushOutlineSubtle,
)

@Composable
fun PureDsfTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}
