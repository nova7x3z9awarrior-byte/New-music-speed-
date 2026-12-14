package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

val BgMain = Color(0xFF0B0E11)
val BgBar = Color(0xFF080A0C)
val SplashBg = Color(0xFF05080D)
val SurfaceIcon = Color(0xFF161B21)
val SurfaceSheet = Color(0xFF101419)
val SurfaceMenu = Color(0xFF13171D)
val SurfaceDrawer = Color(0xFF0E1216)
val SurfaceInput = Color(0xFF14191F)

val DividerColor = Color(0xFF171C22)
val DividerSubtle = Color(0xFF14181E)
val BorderSubtle = Color(0xFF222933)
val BorderSheet = Color(0xFF1E252D)
val BorderDrawer = Color(0xFF1B222A)
val ToastBorder = Color(0xFF262E38)

val TrackBg = Color(0xFF222830)
val MiniTrackBg = Color(0xFF1C2129)
val CenterTick = Color(0xFF46505E)
val ReverbSwitchBorder = Color(0xFF48525E)

val AccentLime = Color(0xFFC6F600)
val AccentLimeHover = Color(0xFFD4FF1A)
val AccentLimeTint = Color(0x24C6F600)
val AccentLimeRow = Color(0x0FC6F600)
val AccentLimeBorder = Color(0x66C6F600)

val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFFE5E7EB)
val TextMuted = Color(0xFF8A94A0)
val TextSubtle = Color(0xFF9CA3AF)
val TextDim = Color(0xFF6B7280)

@Immutable
data class AppAccentColors(
    val primary: Color = AccentLime,
    val hover: Color = AccentLimeHover,
    val tint: Color = AccentLimeTint,
    val row: Color = AccentLimeRow,
    val border: Color = AccentLimeBorder
)
