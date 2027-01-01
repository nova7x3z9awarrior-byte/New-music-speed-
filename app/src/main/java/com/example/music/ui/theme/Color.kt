package com.example.music.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.NexaPalette

// Snapshot-backed theme tokens synchronized live with the host app's NexaTheme.colors
var BgOuter by mutableStateOf(Color(0xFF0A0A0A))
var BgMain by mutableStateOf(Color(0xFF0A0A0A))
var BgBar by mutableStateOf(Color(0xFF121316))
var SplashBg by mutableStateOf(Color(0xFF0A0A0A))

var SurfaceIcon by mutableStateOf(Color(0xFF151618))
var SurfaceHover by mutableStateOf(Color(0xFF1D1F22))
var SurfaceElevated by mutableStateOf(Color(0xFF151618))
var SurfaceArtInactive by mutableStateOf(Color(0xFF1D1F22))
var SurfaceSheet by mutableStateOf(Color(0xFF151618))
var SurfaceMenu by mutableStateOf(Color(0xFF151618))
var SurfaceDrawer by mutableStateOf(Color(0xFF121316))
var SurfaceDrawerItem by mutableStateOf(Color(0xFF1D1F22))
var SurfaceInput by mutableStateOf(Color(0xFF151618))
var SurfaceToast by mutableStateOf(Color(0xFF1D1F22))
var MiniPlayerSurface by mutableStateOf(Color(0xFF151618))
var TabBarSurface by mutableStateOf(Color(0xFF0A0A0A))

var DividerColor by mutableStateOf(Color(0xFF16181B))
var DividerSubtle by mutableStateOf(Color(0xFF16181B))
var BorderSubtle by mutableStateOf(Color(0xFF222428))
var BorderSheet by mutableStateOf(Color(0xFF222428))
var BorderDrawer by mutableStateOf(Color(0xFF222428))
var ToastBorder by mutableStateOf(Color(0xFF222428))

var ErrorToastBg by mutableStateOf(Color(0xFF31101D))
var ErrorToastBorder by mutableStateOf(Color(0xFFFF3E5E))
var ErrorToastText by mutableStateOf(Color(0xFFFFB5C0))

var DragHandleColor by mutableStateOf(Color(0x4DF7F7F1))
var BackdropColor by mutableStateOf(Color(0xFF0A0A0A))
var TrackBg by mutableStateOf(Color(0x38F7F7F1))
var MiniTrackBg by mutableStateOf(Color(0x26F7F7F1))
var CenterTick by mutableStateOf(Color(0x73F7F7F1))
var ReverbSwitchBorder by mutableStateOf(Color(0xFF2E3238))
var SwitchTrackOff by mutableStateOf(Color(0xFF2E3238))

var AccentAppleRed by mutableStateOf(Color(0xFF6366F1))
var AccentAppleRedHover by mutableStateOf(Color(0xFF818CF8))
var AccentOrange by mutableStateOf(Color(0xFF6366F1))
var AccentOrangeHover by mutableStateOf(Color(0xFF818CF8))
var AccentOrangeTint by mutableStateOf(Color(0x296366F1))
var AccentOrangeRow by mutableStateOf(Color(0x146366F1))
var AccentOrangeBorder by mutableStateOf(Color(0x666366F1))

var TextPrimary by mutableStateOf(Color(0xFFF7F7F1))
var TextSecondary by mutableStateOf(Color(0xFFC9D0D6))
var TextLightGray by mutableStateOf(Color(0x99C9D0D6))
var TextMuted by mutableStateOf(Color(0xFF6F7780))
var TextSubtle by mutableStateOf(Color(0xFF9AA3AD))
var TextDim by mutableStateOf(Color(0xFF555D66))
var ActiveSubtextOnAccent by mutableStateOf(Color(0xCCF7F7F1))

@Immutable
data class AppAccentColors(
    val primary: Color = Color(0xFF6366F1),
    val hover: Color = Color(0xFF818CF8),
    val tint: Color = Color(0x296366F1),
    val row: Color = Color(0x146366F1),
    val border: Color = Color(0x666366F1),
    val onPrimary: Color = Color.White
)

internal fun syncMusicColorsFromNexa(palette: NexaPalette, accent: Color) {
    BgOuter = palette.bgPlain
    BgMain = palette.bgPlain
    BgBar = palette.cardBg
    SplashBg = palette.bgPlain

    SurfaceIcon = if (palette.isDark) palette.surfaceElevated else palette.pillBg
    SurfaceHover = palette.surfaceHover
    SurfaceElevated = palette.surfaceElevated
    SurfaceArtInactive = palette.thumbBg
    SurfaceSheet = palette.surfaceElevated
    SurfaceMenu = palette.surfaceElevated
    SurfaceDrawer = palette.cardBg
    SurfaceDrawerItem = palette.pillBg
    SurfaceInput = palette.pillBg
    SurfaceToast = palette.surfaceHover
    MiniPlayerSurface = palette.surfaceElevated
    TabBarSurface = palette.bgPlain

    DividerColor = palette.lineSubtle
    DividerSubtle = palette.lineSubtle
    BorderSubtle = palette.borderPopover
    BorderSheet = palette.borderPopover
    BorderDrawer = palette.borderPopover
    ToastBorder = palette.borderPopover

    ErrorToastBg = if (palette.isDark) Color(0xFF31101D) else Color(0xFFFFE4E6)
    ErrorToastBorder = palette.danger
    ErrorToastText = if (palette.isDark) Color(0xFFFFB5C0) else Color(0xFF9F1239)

    DragHandleColor = palette.inkPrimary.copy(alpha = 0.28f)
    BackdropColor = Color.Black
    TrackBg = palette.inkPrimary.copy(alpha = if (palette.isDark) 0.22f else 0.14f)
    MiniTrackBg = palette.inkPrimary.copy(alpha = if (palette.isDark) 0.15f else 0.10f)
    CenterTick = palette.inkPrimary.copy(alpha = 0.45f)
    ReverbSwitchBorder = palette.toggleOff
    SwitchTrackOff = palette.toggleOff

    AccentAppleRed = accent
    AccentAppleRedHover = accent.copy(alpha = 0.88f)
    AccentOrange = accent
    AccentOrangeHover = accent.copy(alpha = 0.88f)
    AccentOrangeTint = accent.copy(alpha = 0.16f)
    AccentOrangeRow = accent.copy(alpha = 0.08f)
    AccentOrangeBorder = accent.copy(alpha = 0.40f)

    TextPrimary = palette.inkPrimary
    TextSecondary = palette.inkSilver
    TextLightGray = palette.inkSilver.copy(alpha = 0.65f)
    TextMuted = palette.inkSecondary
    TextSubtle = palette.inkSilver.copy(alpha = 0.85f)
    TextDim = palette.inkSecondary.copy(alpha = 0.72f)
    ActiveSubtextOnAccent = palette.onAccent.copy(alpha = 0.82f)
}
