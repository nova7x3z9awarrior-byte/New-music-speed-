package com.example.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

@Immutable
data class NexaPalette(
    val isDark: Boolean,
    val bgPlain: Color,
    val cardBg: Color,
    val surfaceElevated: Color,
    val surfaceHover: Color,
    val pillBg: Color,
    val pillActiveBg: Color,
    val pillActiveInk: Color,
    val inkPrimary: Color,
    val inkSilver: Color,
    val inkSecondary: Color,
    val lineSubtle: Color,
    val borderPopover: Color,
    val thumbBg: Color,
    val toggleOff: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val danger: Color
)

fun buildNexaPalette(isDark: Boolean, accent: Color): NexaPalette =
    if (isDark) {
        NexaPalette(
            isDark = true,
            bgPlain = Color(0xFF0A0A0A),
            cardBg = Color(0xFF121316),
            surfaceElevated = Color(0xFF151618),
            surfaceHover = Color(0xFF1D1F22),
            pillBg = Color(0xFF151618),
            pillActiveBg = accent,
            pillActiveInk = onAccentColor(accent),
            inkPrimary = Color(0xFFF7F7F1),
            inkSilver = Color(0xFFC9D0D6),
            inkSecondary = Color(0xFF6F7780),
            lineSubtle = Color(0xFF16181B),
            borderPopover = Color(0xFF222428),
            thumbBg = Color(0xFF16181B),
            toggleOff = Color(0xFF2E3238),
            accent = accent,
            accentSoft = accent.copy(alpha = 0.14f),
            onAccent = onAccentColor(accent),
            danger = Color(0xFFFF3E5E)
        )
    } else {
        NexaPalette(
            isDark = false,
            bgPlain = Color(0xFFF7F7F5),
            cardBg = Color(0xFFFFFFFF),
            surfaceElevated = Color(0xFFFFFFFF),
            surfaceHover = Color(0xFFECECEE),
            pillBg = Color(0xFFEFEFF2),
            pillActiveBg = Color(0xFF111114),
            pillActiveInk = Color(0xFFFFFFFF),
            inkPrimary = Color(0xFF111114),
            inkSilver = Color(0xFF45494F),
            inkSecondary = Color(0xFF6B7280),
            lineSubtle = Color(0xFFE5E5EA),
            borderPopover = Color(0xFFD6D8DE),
            thumbBg = Color(0xFFEAEAEF),
            toggleOff = Color(0xFFD1D1D6),
            accent = accent,
            accentSoft = accent.copy(alpha = 0.16f),
            onAccent = onAccentColor(accent),
            danger = Color(0xFFE11D48)
        )
    }

val LocalNexaPalette = staticCompositionLocalOf {
    buildNexaPalette(isDark = true, accent = AccentPreset.INDIGO.color)
}

object NexaTheme {
    val colors: NexaPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalNexaPalette.current
}

/**
 * Exact HTML 50dp × 50dp rounded-13dp folder icon rendered in Compose Canvas.
 * Supports deterministic curated gradient pairs matching the HTML reference.
 */
@Composable
fun NexaFolderIcon(
    darkMode: Boolean,
    highlighted: Boolean,
    accentColor: Color,
    colorIndex: Int = 0,
    modifier: Modifier = Modifier.size(50.dp)
) {
    val pair = remember(colorIndex) {
        val safeIdx = abs(colorIndex) % FolderGradientPairs.size
        FolderGradientPairs[safeIdx]
    }

    Canvas(modifier = modifier) {
        val sx = size.width / 56f
        val sy = size.height / 56f
        val outerFill = if (darkMode) Color(0xFF121316) else Color(0xFFF0F1F4)
        val outerStroke = if (darkMode) Color(0xFF26292E) else Color(0xFFD2D5DC)
        val frontFill = if (darkMode) Color(0xFF1B1D21) else Color(0xFFE1E4EA)
        val bevelColor = if (darkMode) Color(0xFF2D3138) else Color(0xFFC5C9D2)

        // Outer rounded square container (2,4,52,48 rx=13)
        drawRoundRect(
            color = outerFill,
            topLeft = Offset(2f * sx, 4f * sy),
            size = Size(52f * sx, 48f * sy),
            cornerRadius = CornerRadius(13f * sx, 13f * sy)
        )
        drawRoundRect(
            color = outerStroke,
            topLeft = Offset(2f * sx, 4f * sy),
            size = Size(52f * sx, 48f * sy),
            cornerRadius = CornerRadius(13f * sx, 13f * sy),
            style = Stroke(width = (1.5f * sx).coerceAtLeast(1f))
        )

        // Peeking gradient tab layer (5,7 -> 51,25 top rounded 10)
        val gradBrush = Brush.linearGradient(
            colors = listOf(pair.first, pair.second),
            start = Offset(12f * sx, 4f * sy),
            end = Offset(52f * sx, 24f * sy)
        )
        val tabPath = Path().apply {
            moveTo(5f * sx, 17f * sy)
            cubicTo(5f * sx, 11.477f * sy, 9.477f * sx, 7f * sy, 15f * sx, 7f * sy)
            lineTo(41f * sx, 7f * sy)
            cubicTo(46.523f * sx, 7f * sy, 51f * sx, 11.477f * sy, 51f * sx, 17f * sy)
            lineTo(51f * sx, 25f * sy)
            lineTo(5f * sx, 25f * sy)
            close()
        }
        drawPath(tabPath, brush = gradBrush)

        // Front beveled flap (matches SVG path M4 21...)
        val frontPath = Path().apply {
            moveTo(4f * sx, 21f * sy)
            cubicTo(4f * sx, 18.791f * sy, 5.791f * sx, 17f * sy, 8f * sx, 17f * sy)
            lineTo(21.2f * sx, 17f * sy)
            cubicTo(22.4f * sx, 17f * sy, 23.5f * sx, 17.55f * sy, 24.25f * sx, 18.5f * sy)
            lineTo(26.4f * sx, 21.2f * sy)
            cubicTo(27.15f * sx, 22.15f * sy, 28.25f * sx, 22.7f * sy, 29.45f * sx, 22.7f * sy)
            lineTo(48f * sx, 22.7f * sy)
            cubicTo(50.209f * sx, 22.7f * sy, 52f * sx, 24.491f * sy, 52f * sx, 26.7f * sy)
            lineTo(52f * sx, 41f * sy)
            cubicTo(52f * sx, 46.523f * sy, 47.523f * sx, 51f * sy, 42f * sx, 51f * sy)
            lineTo(14f * sx, 51f * sy)
            cubicTo(8.477f * sx, 51f * sy, 4f * sx, 46.523f * sy, 4f * sx, 41f * sy)
            close()
        }
        drawPath(frontPath, color = frontFill)

        // Top bevel stroke
        val bevelPath = Path().apply {
            moveTo(4.5f * sx, 21f * sy)
            cubicTo(4.5f * sx, 19.067f * sy, 6.067f * sx, 17.5f * sy, 8f * sx, 17.5f * sy)
            lineTo(21.2f * sx, 17.5f * sy)
            cubicTo(22.25f * sx, 17.5f * sy, 23.22f * sx, 17.98f * sy, 23.88f * sx, 18.81f * sy)
            lineTo(26.03f * sx, 21.51f * sy)
            cubicTo(26.86f * sx, 22.56f * sy, 28.12f * sx, 23.2f * sy, 29.45f * sx, 23.2f * sy)
            lineTo(48f * sx, 23.2f * sy)
            cubicTo(49.933f * sx, 23.2f * sy, 51.5f * sx, 24.767f * sy, 51.5f * sx, 26.7f * sy)
        }
        drawPath(
            path = bevelPath,
            color = bevelColor,
            style = Stroke(width = (1f * sx).coerceAtLeast(1f))
        )
    }
}

@Composable
fun NexaFolderPermissionIcon(
    darkMode: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier.size(64.dp)
) {
    val plusTint = onAccentColor(accentColor)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        NexaFolderIcon(
            darkMode = darkMode,
            highlighted = false,
            accentColor = accentColor,
            colorIndex = 0,
            modifier = Modifier.size(56.dp)
        )
        Canvas(modifier = Modifier.size(64.dp)) {
            val cx = size.width * 0.74f
            val cy = size.height * 0.70f
            val r = size.minDimension * 0.19f
            drawCircle(
                color = if (darkMode) Color(0xFF0A0A0A) else Color.White,
                radius = r + 3.dp.toPx(),
                center = Offset(cx, cy)
            )
            drawCircle(
                color = accentColor,
                radius = r,
                center = Offset(cx, cy)
            )
            val strokeWidth = 2.dp.toPx()
            val pad = r * 0.42f
            drawLine(
                color = plusTint,
                start = Offset(cx - pad, cy),
                end = Offset(cx + pad, cy),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
            drawLine(
                color = plusTint,
                start = Offset(cx, cy - pad),
                end = Offset(cx, cy + pad),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Exact 44dp x 24dp pill switch with zero animation and >=48dp touch target.
 */
@Composable
fun NexaPillSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    accentColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    large: Boolean = false,
    testTag: String? = null
) {
    val palette = NexaTheme.colors
    val trackColor = when {
        !enabled -> palette.toggleOff.copy(alpha = 0.5f)
        checked -> accentColor
        else -> palette.toggleOff
    }
    val thumbColor = when {
        checked && enabled -> onAccentColor(accentColor)
        enabled -> Color(0xFFF7F7F1)
        else -> Color.White.copy(alpha = 0.6f)
    }
    val trackWidth: Dp = if (large) 50.dp else 44.dp
    val trackHeight: Dp = if (large) 28.dp else 24.dp
    val thumbSize: Dp = if (large) 22.dp else 18.dp
    val checkedOffset: Dp = if (large) 22.dp else 20.dp

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(trackWidth)
                .height(trackHeight)
                .clip(RoundedCornerShape(trackHeight / 2))
                .background(trackColor)
                .padding(horizontal = 3.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = if (checked) checkedOffset else 0.dp)
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(thumbColor)
            )
        }
    }
}

/**
 * Rounded-square multi-select checkbox matching the selection screenshot:
 * 22dp, 6dp corner radius, muted gray outline unselected, active accent fill + checkmark when selected.
 */
@Composable
fun NexaSelectionCheckbox(
    isSelected: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val palette = NexaTheme.colors
    val shape = remember { RoundedCornerShape(6.dp) }
    val unselectedBorder = if (palette.isDark) Color(0xFF5A5E66) else palette.borderPopover
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(shape)
            .background(if (isSelected) accentColor else Color.Transparent)
            .then(
                if (isSelected) Modifier
                else Modifier.padding(0.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val strokePx = 1.8.dp.toPx()
            val radiusPx = 5.5.dp.toPx()
            if (!isSelected) {
                drawRoundRect(
                    color = unselectedBorder,
                    topLeft = Offset(strokePx / 2f, strokePx / 2f),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = strokePx)
                )
            } else {
                val checkInk = onAccentColor(accentColor)
                val path = Path().apply {
                    moveTo(size.width * 0.25f, size.height * 0.52f)
                    lineTo(size.width * 0.43f, size.height * 0.70f)
                    lineTo(size.width * 0.76f, size.height * 0.34f)
                }
                drawPath(
                    path = path,
                    color = checkInk,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
                )
            }
        }
    }
}

/**
 * Sleek modern rounded padlock icon for Private Vault actions in selection header.
 */
@Composable
fun NexaFolderLockIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(22.dp),
    unlocked: Boolean = false
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val stroke = 1.85f * sx
        val strokeStyle = Stroke(width = stroke, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)

        // Padlock shackle (open on the right side when unlocked)
        val shackle = if (unlocked) {
            Path().apply {
                moveTo(7.8f * sx, 10.6f * sy)
                lineTo(7.8f * sx, 6.2f * sy)
                cubicTo(
                    7.8f * sx, 3.5f * sy,
                    16.2f * sx, 3.5f * sy,
                    16.2f * sx, 6.2f * sy
                )
                lineTo(16.2f * sx, 7.3f * sy)
            }
        } else {
            Path().apply {
                moveTo(7.8f * sx, 10.6f * sy)
                lineTo(7.8f * sx, 7.6f * sy)
                cubicTo(
                    7.8f * sx, 4.9f * sy,
                    16.2f * sx, 4.9f * sy,
                    16.2f * sx, 7.6f * sy
                )
                lineTo(16.2f * sx, 10.6f * sy)
            }
        }
        drawPath(shackle, color = tint, style = strokeStyle)

        // Rounded padlock body
        drawRoundRect(
            color = tint,
            topLeft = Offset(4.8f * sx, 10.4f * sy),
            size = Size(14.4f * sx, 10.0f * sy),
            cornerRadius = CornerRadius(3.2f * sx, 3.2f * sy),
            style = strokeStyle
        )

        // Centered keyhole dot + stem
        drawCircle(
            color = tint,
            radius = 1.25f * sx,
            center = Offset(12.0f * sx, 14.5f * sy)
        )
        drawLine(
            color = tint,
            start = Offset(12.0f * sx, 15.2f * sy),
            end = Offset(12.0f * sx, 17.2f * sy),
            strokeWidth = 1.55f * sx,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Custom tilted phone with curved rotation arrows matching the reference screen-rotate icon.
 */
@Composable
fun NexaScreenRotateIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val stroke = 1.9f * sx
        val strokeStyle = Stroke(
            width = stroke,
            cap = StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round
        )

        // Tilted rounded smartphone body (+45° clockwise from horizontal)
        val cx = 12f * sx
        val cy = 12f * sy
        val phoneW = 12.6f * sx
        val phoneH = 7.4f * sy
        drawContext.canvas.save()
        drawContext.canvas.translate(cx, cy)
        drawContext.canvas.rotate(45f)
        drawRoundRect(
            color = tint,
            topLeft = Offset(-phoneW / 2f, -phoneH / 2f),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(1.9f * sx, 1.9f * sy),
            style = strokeStyle
        )
        drawContext.canvas.restore()

        val arcOval = androidx.compose.ui.geometry.Rect(
            left = 3.4f * sx,
            top = 3.4f * sy,
            right = 20.6f * sx,
            bottom = 20.6f * sy
        )

        // Top-right curved arrow sweeping counter-clockwise upward and left
        val topRightArc = Path().apply {
            arcTo(
                rect = arcOval,
                startAngleDegrees = -10f,
                sweepAngleDegrees = -68f,
                forceMoveTo = false
            )
        }
        drawPath(topRightArc, color = tint, style = strokeStyle)
        val topRightHead = Path().apply {
            moveTo(16.1f * sx, 2.3f * sy)
            lineTo(13.8f * sx, 3.6f * sy)
            lineTo(15.7f * sx, 5.5f * sy)
        }
        drawPath(topRightHead, color = tint, style = strokeStyle)

        // Bottom-left curved arrow sweeping counter-clockwise downward and right
        val bottomLeftArc = Path().apply {
            arcTo(
                rect = arcOval,
                startAngleDegrees = 170f,
                sweepAngleDegrees = -68f,
                forceMoveTo = false
            )
        }
        drawPath(bottomLeftArc, color = tint, style = strokeStyle)
        val bottomLeftHead = Path().apply {
            moveTo(7.9f * sx, 21.7f * sy)
            lineTo(10.2f * sx, 20.4f * sy)
            lineTo(8.3f * sx, 18.5f * sy)
        }
        drawPath(bottomLeftHead, color = tint, style = strokeStyle)
    }
}

/**
 * Sleek modern rounded Select-All icon matching NexaFolderLockIcon stroke weight.
 */
@Composable
fun NexaSelectAllIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(21.dp)
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val stroke = 1.85f * sx
        val strokeStyle = Stroke(
            width = stroke,
            cap = StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round
        )

        // Primary rounded square
        drawRoundRect(
            color = tint,
            topLeft = Offset(3.4f * sx, 3.4f * sy),
            size = Size(13.2f * sx, 13.2f * sy),
            cornerRadius = CornerRadius(3.4f * sx, 3.4f * sy),
            style = strokeStyle
        )

        // Crisp checkmark centered inside primary square
        val check = Path().apply {
            moveTo(6.9f * sx, 10.1f * sy)
            lineTo(9.1f * sx, 12.3f * sy)
            lineTo(13.2f * sx, 7.8f * sy)
        }
        drawPath(check, color = tint, style = strokeStyle)

        // Subtle outer stacked corner bracket representing multiple/all selection
        val backCorner = Path().apply {
            moveTo(20.6f * sx, 8.2f * sy)
            lineTo(20.6f * sx, 16.9f * sy)
            cubicTo(
                20.6f * sx, 19.0f * sy,
                19.0f * sx, 20.6f * sy,
                16.9f * sx, 20.6f * sy
            )
            lineTo(8.2f * sx, 20.6f * sy)
        }
        drawPath(backCorner, color = tint.copy(alpha = tint.alpha * 0.85f), style = strokeStyle)
    }
}

/**
 * Sleek modern stemless back chevron icon used across Player, Library, Settings, and Vault.
 */
@Composable
fun NexaBackChevronIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val path = Path().apply {
            moveTo(14.8f * sx, 5.5f * sy)
            lineTo(8.2f * sx, 12.0f * sy)
            lineTo(14.8f * sx, 18.5f * sy)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(
                width = 2.05f * sx,
                cap = StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round
            )
        )
    }
}

