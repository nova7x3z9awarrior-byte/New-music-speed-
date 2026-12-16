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
import com.example.data.AppAccentTheme

val LocalAppAccent = staticCompositionLocalOf { AppAccentColors() }

fun accentColorsForTheme(theme: AppAccentTheme): AppAccentColors {
    val primary = Color(theme.accentArgb)
    val hover = Color(theme.accentHoverArgb)
    return AppAccentColors(
        primary = primary,
        hover = hover,
        tint = primary.copy(alpha = 0.14f),
        row = primary.copy(alpha = 0.06f),
        border = primary.copy(alpha = 0.40f)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicSpeedTheme(
    accentTheme: AppAccentTheme = AppAccentTheme.SOLID_ORANGE,
    content: @Composable () -> Unit
) {
    val accentColors = remember(accentTheme) { accentColorsForTheme(accentTheme) }
    val colorScheme = remember(accentColors) {
        darkColorScheme(
            primary = accentColors.primary,
            onPrimary = BgMain,
            secondary = accentColors.hover,
            onSecondary = BgMain,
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
