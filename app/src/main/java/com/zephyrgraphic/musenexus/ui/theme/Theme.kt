package com.zephyrgraphic.musenexus.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val ObsidianDarkScheme = darkColorScheme(
    primary = BrandAccentDark,
    onPrimary = BrandOnAccentDark,
    primaryContainer = BrandContainerDark,
    onPrimaryContainer = BrandOnContainerDark,
    secondary = SecondaryAccentDark,
    onSecondary = Color(0xFF061933),
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = SecondaryOnContainerDark,
    tertiary = TertiaryAccentDark,
    onTertiary = Color(0xFF241600),
    tertiaryContainer = TertiaryContainerDark,
    onTertiaryContainer = TertiaryOnContainerDark,
    background = ObsidianBackground,
    onBackground = ObsidianOnSurface,
    surface = ObsidianSurface,
    onSurface = ObsidianOnSurface,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = ObsidianOnSurfaceMuted,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceVariant,
    surfaceContainerHighest = ObsidianSurfaceHigh,
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF232937),
    error = StatusRose,
    onError = Color.White,
    errorContainer = Color(0xFF3E1520),
    onErrorContainer = Color(0xFFFFD9E0)
)

private val CrispLightScheme = lightColorScheme(
    primary = ClayPrimary,
    onPrimary = Color.White,
    primaryContainer = ClayPrimaryContainer,
    onPrimaryContainer = ClayOnPrimaryContainer,
    secondary = ClaySecondary,
    secondaryContainer = ClaySecondaryContainer,
    tertiary = ClayTertiary,
    background = ClayBackground,
    surface = ClaySurface,
    surfaceVariant = ClaySurfaceVariant,
    outline = ClayOutline
)

@Composable
fun MuseNexusTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> ObsidianDarkScheme
        else -> CrispLightScheme
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
