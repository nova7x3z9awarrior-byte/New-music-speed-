package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

val BgOuter = Color(0xFF0A0B0D)
val BgMain = Color(0xFF111317)
val BgBar = Color(0xFF0C0E11)
val SplashBg = Color(0xFF131419)

val SurfaceIcon = Color(0xFF1B1E24)
val SurfaceHover = Color(0xFF242830)
val SurfaceArtInactive = Color(0xFF262B34)
val SurfaceSheet = Color(0xFF16191F)
val SurfaceMenu = Color(0xFF1B1E24)
val SurfaceDrawer = Color(0xFF14171C)
val SurfaceDrawerItem = Color(0xFF1F232B)
val SurfaceInput = Color(0xFF1B1E24)
val SurfaceToast = Color(0xFF1D2128)

val DividerColor = Color(0xFF20242B)
val DividerSubtle = Color(0xFF262B34)
val BorderSubtle = Color(0xFF2A2F3A)
val BorderSheet = Color(0xFF262B34)
val BorderDrawer = Color(0xFF242832)
val ToastBorder = Color(0xFF2F3540)
val ErrorToastBg = Color(0xFF33181D)
val ErrorToastBorder = Color(0xFF9E3B47)
val ErrorToastText = Color(0xFFFCA5A5)
val DragHandleColor = Color(0xFF343A46)
val BackdropColor = Color(0xFF07080A)

val TrackBg = Color(0xFF292E38)
val MiniTrackBg = Color(0xFF242830)
val CenterTick = Color(0xFF525968)
val ReverbSwitchBorder = Color(0xFF3A404D)

val AccentOrange = Color(0xFFF58A2C)
val AccentOrangeHover = Color(0xFFFF9A40)
val AccentOrangeTint = Color(0x24F58A2C)
val AccentOrangeRow = Color(0x14F58A2C)
val AccentOrangeBorder = Color(0x66F58A2C)

val TextPrimary = Color(0xFFFFFFFF)
val TextSecondary = Color(0xFFE5E7EB)
val TextLightGray = Color(0xFFD1D5DB)
val TextMuted = Color(0xFF8F96A3)
val TextSubtle = Color(0xFF9CA3AF)
val TextDim = Color(0xFF727987)
val ActiveSubtextOnAccent = Color(0xFF2B1F14)

@Immutable
data class AppAccentColors(
    val primary: Color = AccentOrange,
    val hover: Color = AccentOrangeHover,
    val tint: Color = AccentOrangeTint,
    val row: Color = AccentOrangeRow,
    val border: Color = AccentOrangeBorder
)
