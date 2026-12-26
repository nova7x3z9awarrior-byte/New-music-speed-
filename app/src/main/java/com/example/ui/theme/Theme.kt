package com.example.ui.theme

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.data.AppAccentTheme

val LocalAppAccent = staticCompositionLocalOf { AppAccentColors() }

fun accentColorsForTheme(theme: AppAccentTheme): AppAccentColors {
    val primary = if (theme == AppAccentTheme.CRIMSON_NEON) {
        AccentAppleRed
    } else {
        Color(theme.accentArgb)
    }
    val hover = if (theme == AppAccentTheme.CRIMSON_NEON) {
        AccentAppleRedHover
    } else {
        Color(theme.accentHoverArgb)
    }
    val onPrimary = if (primary.luminance() > 0.42f) {
        Color(0xFF040304)
    } else {
        Color(0xFFFDFBFE)
    }
    return AppAccentColors(
        primary = primary,
        hover = hover,
        tint = primary.copy(alpha = 0.16f),
        row = primary.copy(alpha = 0.08f),
        border = primary.copy(alpha = 0.40f),
        onPrimary = onPrimary
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicSpeedTheme(
    accentTheme: AppAccentTheme = AppAccentTheme.CRIMSON_NEON,
    content: @Composable () -> Unit
) {
    val accentColors = remember(accentTheme) { accentColorsForTheme(accentTheme) }
    val colorScheme = remember(accentColors) {
        darkColorScheme(
            primary = accentColors.primary,
            onPrimary = accentColors.onPrimary,
            secondary = accentColors.hover,
            onSecondary = accentColors.onPrimary,
            background = BgMain,
            onBackground = TextPrimary,
            surface = SurfaceSheet,
            onSurface = TextPrimary,
            surfaceVariant = SurfaceIcon,
            onSurfaceVariant = TextMuted,
            outline = DividerColor,
            outlineVariant = BorderSubtle
        )
    }

    CompositionLocalProvider(
        LocalAppAccent provides accentColors,
        LocalRippleConfiguration provides null
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}
