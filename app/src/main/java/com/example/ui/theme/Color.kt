package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Apple Music OLED dark depth hierarchy
val BgOuter = Color(0xFF000000)
val BgMain = Color(0xFF000000)
val BgBar = Color(0xFF141416)
val SplashBg = Color(0xFF000000)

val SurfaceIcon = Color(0xFF1C1C1E)
val SurfaceHover = Color(0xFF2C2C2E)
val SurfaceElevated = Color(0xFF242426)
val SurfaceArtInactive = Color(0xFF262629)
val SurfaceSheet = Color(0xFF1C1C1E)
val SurfaceMenu = Color(0xFF242426)
val SurfaceDrawer = Color(0xFF111113)
val SurfaceDrawerItem = Color(0xFF1C1C1E)
val SurfaceInput = Color(0xFF1C1C1E)
val SurfaceToast = Color(0xFF2C2C2E)
val MiniPlayerSurface = Color(0xFF1F1F23)
val TabBarSurface = Color(0xFF0D0D0F)

// Subtle translucent hairlines (zero strokes/borders on containers)
val DividerColor = Color(0x1AFFFFFF)
val DividerSubtle = Color(0x14FFFFFF)
val BorderSubtle = Color(0x14FFFFFF)
val BorderSheet = Color(0x1AFFFFFF)
val BorderDrawer = Color(0x14FFFFFF)
val ToastBorder = Color(0x1FFFFFFF)
val ErrorToastBg = Color(0xFF3A161C)
val ErrorToastBorder = Color(0xFFFA243C)
val ErrorToastText = Color(0xFFFFB4BC)
val DragHandleColor = Color(0x4DFFFFFF)
val BackdropColor = Color(0xFF000000)

val TrackBg = Color(0x38FFFFFF)
val MiniTrackBg = Color(0x26FFFFFF)
val CenterTick = Color(0x73FFFFFF)
val ReverbSwitchBorder = Color(0xFF39393D)
val SwitchTrackOff = Color(0xFF39393D)

// Signature Apple Music rose-crimson default accent
val AccentAppleRed = Color(0xFFFA243C)
val AccentAppleRedHover = Color(0xFFFF4760)
val AccentOrange = AccentAppleRed
val AccentOrangeHover = AccentAppleRedHover
val AccentOrangeTint = Color(0x29FA243C)
val AccentOrangeRow = Color(0x14FA243C)
val AccentOrangeBorder = Color(0x66FA243C)

val TextPrimary = Color(0xFFFFFFFF)
val TextSecondary = Color(0xFFEBEBF5)
val TextLightGray = Color(0x99EBEBF5)
val TextMuted = Color(0xFF8E8E93)
val TextSubtle = Color(0xFFAEAEB2)
val TextDim = Color(0xFF636366)
val ActiveSubtextOnAccent = Color(0xCCFFFFFF)

@Immutable
data class AppAccentColors(
    val primary: Color = AccentAppleRed,
    val hover: Color = AccentAppleRedHover,
    val tint: Color = AccentOrangeTint,
    val row: Color = AccentOrangeRow,
    val border: Color = AccentOrangeBorder,
    val onPrimary: Color = Color.White
)
