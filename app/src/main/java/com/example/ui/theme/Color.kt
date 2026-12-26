package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Open UI Apple Music OLED dark depth hierarchy
val BgOuter = Color(0xFF040304)
val BgMain = Color(0xFF040304)
val BgBar = Color(0xFF141114)
val SplashBg = Color(0xFF040304)

val SurfaceIcon = Color(0xFF1C191C)
val SurfaceHover = Color(0xFF2B262A)
val SurfaceElevated = Color(0xFF231F23)
val SurfaceArtInactive = Color(0xFF252024)
val SurfaceSheet = Color(0xFF1B171B)
val SurfaceMenu = Color(0xFF231F23)
val SurfaceDrawer = Color(0xFF100D10)
val SurfaceDrawerItem = Color(0xFF1C191C)
val SurfaceInput = Color(0xFF1C191C)
val SurfaceToast = Color(0xFF2B262A)
val MiniPlayerSurface = Color(0xFF1E1A1E)
val TabBarSurface = Color(0xFF0C090C)

// Subtle translucent hairlines (zero strokes/borders on containers)
val DividerColor = Color(0x1AFDFBFE)
val DividerSubtle = Color(0x14FDFBFE)
val BorderSubtle = Color(0x14FDFBFE)
val BorderSheet = Color(0x1AFDFBFE)
val BorderDrawer = Color(0x14FDFBFE)
val ToastBorder = Color(0x1FFDFBFE)
val ErrorToastBg = Color(0xFF31101D)
val ErrorToastBorder = Color(0xFFFB334B)
val ErrorToastText = Color(0xFFFFB5C0)
val DragHandleColor = Color(0x4DFDFBFE)
val BackdropColor = Color(0xFF040304)

val TrackBg = Color(0x38FDFBFE)
val MiniTrackBg = Color(0x26FDFBFE)
val CenterTick = Color(0x73FDFBFE)
val ReverbSwitchBorder = Color(0xFF39343A)
val SwitchTrackOff = Color(0xFF39343A)

// Signature Open UI Apple Music rose-crimson palette
val AccentAppleRed = Color(0xFFFB334B)
val AccentAppleRedHover = Color(0xFFFB516A)
val AccentOrange = AccentAppleRed
val AccentOrangeHover = AccentAppleRedHover
val AccentOrangeTint = Color(0x29FB4159)
val AccentOrangeRow = Color(0x14FB4159)
val AccentOrangeBorder = Color(0x66FB4159)

val TextPrimary = Color(0xFFFDFBFE)
val TextSecondary = Color(0xFFEBE7ED)
val TextLightGray = Color(0x99EBE7ED)
val TextMuted = Color(0xFF938B94)
val TextSubtle = Color(0xFFB3ABB4)
val TextDim = Color(0xFF665F68)
val ActiveSubtextOnAccent = Color(0xCCFDFBFE)

@Immutable
data class AppAccentColors(
    val primary: Color = AccentAppleRed,
    val hover: Color = AccentAppleRedHover,
    val tint: Color = AccentOrangeTint,
    val row: Color = AccentOrangeRow,
    val border: Color = AccentOrangeBorder,
    val onPrimary: Color = Color.White
)
