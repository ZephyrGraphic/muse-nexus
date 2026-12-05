package com.zephyrgraphic.musenexus.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Brand palette (Material 3 tokens) used when dynamic color is off or
 * unavailable. Warm "clay" primary inspired by Muse's brand color,
 * with calm neutrals so long chat sessions stay easy on the eyes.
 */
val ClayPrimary = Color(0xFF9A3F26)
val ClayPrimaryDark = Color(0xFFFFB59D)
val ClaySecondary = Color(0xFF77574C)
val ClaySecondaryDark = Color(0xFFE7BDB0)
val ClayTertiary = Color(0xFF5F6135)
val ClayTertiaryDark = Color(0xFFC4C98A)
val ClayBackground = Color(0xFFFFF8F5)
val ClaySurface = Color(0xFFFFF8F5)
val ClayBackgroundDark = Color(0xFF1A120E)
val ClaySurfaceDark = Color(0xFF241A16)

/** Deterministic per-account avatar colors (dashboard identity cue). */
val AccountAvatarColors = listOf(
    Color(0xFF9A3F26), Color(0xFF5F6135), Color(0xFF3E6257),
    Color(0xFF6A5A9E), Color(0xFF8A6D1F), Color(0xFF33658A),
    Color(0xFF94456B), Color(0xFF4C6B2F)
)

fun accountColorFor(name: String): Color {
    val idx = (name.lowercase().hashCode().mod(AccountAvatarColors.size) + AccountAvatarColors.size) %
        AccountAvatarColors.size
    return AccountAvatarColors[idx]
}
