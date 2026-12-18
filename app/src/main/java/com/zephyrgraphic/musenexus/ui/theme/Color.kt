package com.zephyrgraphic.musenexus.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Obsidian Command-Center palette (v2.1 Dark-First Premium).
 * High-contrast dark surfaces with hairline borders, warm Terracotta/Amber brand
 * accents, and semantic Emerald / Amber / Rose live status tokens.
 */
val ObsidianBackground = Color(0xFF0D0F14)
val ObsidianSurface = Color(0xFF141821)
val ObsidianSurfaceVariant = Color(0xFF1C212E)
val ObsidianSurfaceHigh = Color(0xFF232938)
val ObsidianOutline = Color(0xFF2E3648)
val ObsidianOnSurface = Color(0xFFF1F4F9)
val ObsidianOnSurfaceMuted = Color(0xFF9AA4B8)

val BrandAccentDark = Color(0xFFF97352)
val BrandOnAccentDark = Color(0xFF1F0904)
val BrandContainerDark = Color(0xFF3A1D16)
val BrandOnContainerDark = Color(0xFFFFD6CA)

val SecondaryAccentDark = Color(0xFF60A5FA)
val SecondaryContainerDark = Color(0xFF1A2842)
val SecondaryOnContainerDark = Color(0xFFD6E6FF)

val TertiaryAccentDark = Color(0xFFF59E0B)
val TertiaryContainerDark = Color(0xFF38270D)
val TertiaryOnContainerDark = Color(0xFFFFE4B5)

// Clean Light counterpart (when user explicitly selects Light mode)
val ClayPrimary = Color(0xFFB84324)
val ClayPrimaryContainer = Color(0xFFFFDBD0)
val ClayOnPrimaryContainer = Color(0xFF3C0C00)
val ClaySecondary = Color(0xFF2563EB)
val ClaySecondaryContainer = Color(0xFFDBEAFE)
val ClayTertiary = Color(0xFFB45309)
val ClayBackground = Color(0xFFF7F8FA)
val ClaySurface = Color(0xFFFFFFFF)
val ClaySurfaceVariant = Color(0xFFEDF0F5)
val ClayOutline = Color(0xFFD4DBE6)

// Live semantic status tokens
val StatusEmerald = Color(0xFF22C55E)
val StatusAmber = Color(0xFFF59E0B)
val StatusRose = Color(0xFFF43F5E)
val StatusSlate = Color(0xFF64748B)
val CodeBlockBackground = Color(0xFF090B10)
val CodeBlockBorder = Color(0xFF262D3D)

/** Deterministic per-account avatar colors (vibrant on Obsidian dark). */
val AccountAvatarColors = listOf(
    Color(0xFFE05A3A), Color(0xFF3B82F6), Color(0xFF10B981),
    Color(0xFF8B5CF6), Color(0xFFD97706), Color(0xFF06B6D4),
    Color(0xFFEC4899), Color(0xFF65A30D)
)

fun accountColorFor(name: String): Color {
    val idx = (name.lowercase().hashCode().mod(AccountAvatarColors.size) + AccountAvatarColors.size) %
        AccountAvatarColors.size
    return AccountAvatarColors[idx]
}
