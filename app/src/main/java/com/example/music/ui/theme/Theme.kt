package com.example.music.ui.theme

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.example.music.audio.DspEngineController
import com.example.music.data.AppAccentTheme
import com.example.ui.theme.NexaTheme

val LocalAppAccent = staticCompositionLocalOf { AppAccentColors() }

fun accentColorsForTheme(theme: AppAccentTheme): AppAccentColors {
    val primary = if (theme == AppAccentTheme.CRIMSON_NEON) {
        AccentAppleRed
    } else {
        Color(theme.accentArgb)
    }
    val onPrimary = if (primary.luminance() > 0.42f) {
        Color(0xFF040304)
    } else {
        Color(0xFFFDFBFE)
    }
    return AppAccentColors(
        primary = primary,
        hover = primary.copy(alpha = 0.88f),
        tint = primary.copy(alpha = 0.16f),
        row = primary.copy(alpha = 0.08f),
        border = primary.copy(alpha = 0.40f),
        onPrimary = onPrimary
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicSpeedTheme(
    hostAccent: Color? = null,
    content: @Composable () -> Unit
) {
    val palette = NexaTheme.colors
    val primary = hostAccent ?: palette.accent
    syncMusicColorsFromNexa(palette, primary)
    SideEffect {
        syncMusicColorsFromNexa(palette, primary)
        DspEngineController.updatePlaceholderTheme(
            isDark = palette.isDark,
            accentArgb = primary.toArgb(),
            surfaceHoverArgb = palette.surfaceHover.toArgb(),
            cardBgArgb = palette.cardBg.toArgb(),
            lightPillArgb = palette.pillBg.toArgb(),
            surfaceElevatedArgb = palette.surfaceElevated.toArgb()
        )
    }

    val onPrimary = remember(primary) {
        if (primary.luminance() > 0.42f) Color(0xFF0A0A0A) else Color(0xFFFDFBFE)
    }
    val accentColors = remember(primary, onPrimary) {
        AppAccentColors(
            primary = primary,
            hover = primary.copy(alpha = 0.88f),
            tint = primary.copy(alpha = 0.16f),
            row = primary.copy(alpha = 0.08f),
            border = primary.copy(alpha = 0.40f),
            onPrimary = onPrimary
        )
    }
    val colorScheme = remember(palette, accentColors) {
        if (palette.isDark) {
            darkColorScheme(
                primary = accentColors.primary,
                onPrimary = accentColors.onPrimary,
                secondary = accentColors.hover,
                onSecondary = accentColors.onPrimary,
                background = palette.bgPlain,
                onBackground = palette.inkPrimary,
                surface = palette.surfaceElevated,
                onSurface = palette.inkPrimary,
                surfaceVariant = palette.pillBg,
                onSurfaceVariant = palette.inkSecondary,
                outline = palette.lineSubtle,
                outlineVariant = palette.borderPopover
            )
        } else {
            lightColorScheme(
                primary = accentColors.primary,
                onPrimary = accentColors.onPrimary,
                secondary = accentColors.hover,
                onSecondary = accentColors.onPrimary,
                background = palette.bgPlain,
                onBackground = palette.inkPrimary,
                surface = palette.surfaceElevated,
                onSurface = palette.inkPrimary,
                surfaceVariant = palette.pillBg,
                onSurfaceVariant = palette.inkSecondary,
                outline = palette.lineSubtle,
                outlineVariant = palette.borderPopover
            )
        }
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
