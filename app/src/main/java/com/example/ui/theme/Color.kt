package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// KinoX Primary HTML Palette (Obsidian + Acid Lime)
val ObsidianBg = Color(0xFF0A0A0A)
val SurfaceCarbon = Color(0xFF151618)
val SurfaceCard = Color(0xFF121316)
val SurfaceElevated = Color(0xFF151618)
val SurfacePill = Color(0xFF151618)
val SurfaceHover = Color(0xFF1D1F22)
val SurfaceBorder = Color(0xFF222428)
val SurfaceDivider = Color(0xFF16181B)

// Primary Accent (Acid Lime #C7FF2E) & supporting inks
val AcidLime = Color(0xFFC7FF2E)
val KinoXOrange = Color(0xFFFF4518)
val KinoXOrangeSoft = Color(0x38FF4518)
val KinoXOrangeLight = Color(0xFFFF6B4A)
val KinoXOrangeText = Color(0xFFFF8B6C)
val HwBadgeFill = Color(0x33FFFFFF)
val HwBadgeBorder = Color(0x40FFFFFF)

// Status / Accent Tokens from HTML Me Dashboard & Screenshots
val SignalCoral = Color(0xFFFF3E5E)
val VaultViolet = Color(0xFF8B5CFF)
val ContinueGreen = Color(0xFF3BE268)
val TutorialsBlue = Color(0xFF2E8BFF)

// Typography Inks
val InkPrimary = Color(0xFFF7F7F1)
val InkSecondary = Color(0xFF6F7780)
val InkSilver = Color(0xFFC9D0D6)
val InkMuted = Color(0xFF6F7780)
val InkOnAccent = Color(0xFF0A0A0A)

fun onAccentColor(accent: Color): Color =
    if (accent.luminance() > 0.45f) Color(0xFF0A0A0A) else Color(0xFFFFFFFF)

// Curated HTML folder tab gradient pair (primary, secondary)
val FolderGradientPairs: List<Pair<Color, Color>> = listOf(
    Color(0xFFC9D0D6) to Color(0xFF8B949E)
)

// Backwards-compatible swatch list
val FolderPalette: List<Color> = FolderGradientPairs.map { it.first }

enum class ThemeMode(val label: String) {
    ADAPTIVE("Adaptive (System)"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class AccentPreset(val label: String, val color: Color) {
    INDIGO("Indigo", Color(0xFF6366F1)),
    ACID_LIME("Acid Lime", Color(0xFFC7FF2E)),
    ORANGE("Orange", Color(0xFFFF4518)),
    ELECTRIC_BLUE("Electric Blue", Color(0xFF2E8BFF)),
    CYAN("Cyan", Color(0xFF06B6D4)),
    VIOLET("Violet", Color(0xFF8B5CFF)),
    ROSE("Rose", Color(0xFFFF3E5E)),
    EMERALD("Emerald", Color(0xFF10B981)),
    MINT("Mint", Color(0xFF2DD4BF)),
    SKY_BLUE("Sky Blue", Color(0xFF38BDF8)),
    AMETHYST("Amethyst", Color(0xFFA855F7)),
    MAGENTA("Magenta", Color(0xFFEC4899)),
    CRIMSON("Crimson", Color(0xFFEF4444)),
    CORAL("Coral", Color(0xFFFF6B6B)),
    AMBER("Amber", Color(0xFFF59E0B)),
    GOLD("Gold", Color(0xFFEAB308)),
    SUNSET("Sunset", Color(0xFFFB923C)),
    SILVER("Silver", Color(0xFFC9D0D6))
}
