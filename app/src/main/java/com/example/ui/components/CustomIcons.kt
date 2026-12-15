package com.example.ui.components

import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.StartOffsetType
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Solid single eighth-note icon matching M12 3v10.55A4 4 0 1 0 14 17V7h4V3h-6z in the Solid Dark UI.
 */
@Composable
fun MusicNoteBoxIcon(
    color: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        drawCircle(
            color = color,
            radius = 4f * s,
            center = Offset(10f * s, 17f * s)
        )
        drawRect(
            color = color,
            topLeft = Offset(12f * s, 3f * s),
            size = Size(2f * s, 14f * s)
        )
        drawRect(
            color = color,
            topLeft = Offset(12f * s, 3f * s),
            size = Size(6f * s, 4f * s)
        )
    }
}

/**
 * Three vertical solid circular dots matching the header & track 3-dot icon in the Solid Dark UI.
 */
@Composable
fun DiamondMoreIcon(
    color: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val r = 1.7f * s
        val ys = floatArrayOf(5.5f, 12f, 18.5f)
        for (cy in ys) {
            drawCircle(
                color = color,
                radius = r,
                center = Offset(12f * s, cy * s)
            )
        }
    }
}

/**
 * Animated 3-bar equalizer indicator shown on the currently playing track pill.
 */
@Composable
fun EqualizerBars(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "eqBars")
    val b1 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 360, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eq1"
    )
    val b2 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 360, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse,
            initialStartOffset = StartOffset(200, StartOffsetType.FastForward)
        ),
        label = "eq2"
    )
    val b3 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 360, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse,
            initialStartOffset = StartOffset(400, StartOffsetType.FastForward)
        ),
        label = "eq3"
    )

    Canvas(modifier = modifier.size(width = 13.dp, height = 14.dp)) {
        val barW = 2.5.dp.toPx()
        val gap = 2.5.dp.toPx()
        val radius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        val scales = if (isPlaying) floatArrayOf(b1, b2, b3) else floatArrayOf(0.38f, 0.38f, 0.38f)
        for (i in 0 until 3) {
            val h = (size.height * scales[i]).coerceAtLeast(barW)
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barW + gap), size.height - h),
                size = Size(barW, h),
                cornerRadius = radius
            )
        }
    }
}

/**
 * Round-cap staggered hamburger menu icon matching drawerBtn SVG in the Solid Dark UI.
 */
@Composable
fun HamburgerMenuIcon(
    color: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 2.2f * s
        drawLine(color, Offset(4f * s, 7f * s), Offset(20f * s, 7f * s), sw, StrokeCap.Round)
        drawLine(color, Offset(4f * s, 12f * s), Offset(16f * s, 12f * s), sw, StrokeCap.Round)
        drawLine(color, Offset(4f * s, 17f * s), Offset(20f * s, 17f * s), sw, StrokeCap.Round)
    }
}

/**
 * Round-cap search icon matching searchToggleBtn SVG in the Solid Dark UI.
 */
@Composable
fun SharpSearchIcon(
    color: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 2.1f * s
        drawCircle(
            color = color,
            radius = 7f * s,
            center = Offset(11f * s, 11f * s),
            style = Stroke(width = sw)
        )
        drawLine(
            color = color,
            start = Offset(16.5f * s, 16.5f * s),
            end = Offset(21f * s, 21f * s),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Queue list with down arrow icon matching headerQueueBtn SVG in the Solid Dark UI.
 */
@Composable
fun QueueSortIcon(
    color: Color,
    size: Dp = 17.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 2f * s
        drawLine(color, Offset(4f * s, 6f * s), Offset(20f * s, 6f * s), sw, StrokeCap.Round)
        drawLine(color, Offset(4f * s, 12f * s), Offset(14f * s, 12f * s), sw, StrokeCap.Round)
        drawLine(color, Offset(4f * s, 18f * s), Offset(11f * s, 18f * s), sw, StrokeCap.Round)
        val arrowPath = Path().apply {
            moveTo(17f * s, 13f * s)
            lineTo(17f * s, 20f * s)
            moveTo(14.5f * s, 17.5f * s)
            lineTo(17f * s, 20f * s)
            lineTo(19.5f * s, 17.5f * s)
        }
        drawPath(arrowPath, color = color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * Circular reset arrow icon matching tempoResetBtn/pitchResetBtn/reverbResetBtn.
 */
@Composable
fun ResetCircleIcon(
    color: Color,
    size: Dp = 15.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 2.1f * s
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 315f,
            useCenter = false,
            topLeft = Offset(3f * s, 3f * s),
            size = Size(18f * s, 18f * s),
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
        val head = Path().apply {
            moveTo(21f * s, 3f * s)
            lineTo(21f * s, 9f * s)
            lineTo(15f * s, 9f * s)
        }
        drawPath(head, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun SharpChevronDownIcon(
    color: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val path = Path().apply {
            moveTo(6f * s, 9f * s)
            lineTo(12f * s, 15f * s)
            lineTo(18f * s, 9f * s)
        }
        drawPath(path, color = color, style = Stroke(2.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun SharpMinusIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        drawLine(color, Offset(5f * s, 12f * s), Offset(19f * s, 12f * s), 2.4f * s, StrokeCap.Round)
    }
}

@Composable
fun SharpPlusIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 2.4f * s
        drawLine(color, Offset(12f * s, 5f * s), Offset(12f * s, 19f * s), sw, StrokeCap.Round)
        drawLine(color, Offset(5f * s, 12f * s), Offset(19f * s, 12f * s), sw, StrokeCap.Round)
    }
}

@Composable
fun TransportPlayIcon(color: Color, size: Dp = 28.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val path = Path().apply {
            moveTo(7f * s, 4f * s)
            lineTo(7f * s, 20f * s)
            lineTo(20f * s, 12f * s)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
fun TransportPauseIcon(color: Color, size: Dp = 28.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        drawRect(color = color, topLeft = Offset(6f * s, 5f * s), size = Size(4.5f * s, 14f * s))
        drawRect(color = color, topLeft = Offset(13.5f * s, 5f * s), size = Size(4.5f * s, 14f * s))
    }
}

@Composable
fun TransportRepeatIcon(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val path = Path().apply {
            moveTo(7f * s, 7f * s)
            lineTo(17f * s, 7f * s)
            lineTo(17f * s, 10f * s)
            lineTo(21f * s, 6f * s)
            lineTo(17f * s, 2f * s)
            lineTo(17f * s, 5f * s)
            lineTo(5f * s, 5f * s)
            lineTo(5f * s, 11f * s)
            lineTo(7f * s, 11f * s)
            close()

            moveTo(17f * s, 17f * s)
            lineTo(7f * s, 17f * s)
            lineTo(7f * s, 14f * s)
            lineTo(3f * s, 18f * s)
            lineTo(7f * s, 22f * s)
            lineTo(7f * s, 19f * s)
            lineTo(19f * s, 19f * s)
            lineTo(19f * s, 13f * s)
            lineTo(17f * s, 13f * s)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
fun TransportPrevIcon(color: Color, size: Dp = 21.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        drawRoundRect(
            color = color,
            topLeft = Offset(5f * s, 5f * s),
            size = Size(3f * s, 14f * s),
            cornerRadius = CornerRadius(1f * s, 1f * s)
        )
        val tri = Path().apply {
            moveTo(19f * s, 5f * s)
            lineTo(9f * s, 12f * s)
            lineTo(19f * s, 19f * s)
            close()
        }
        drawPath(tri, color = color)
    }
}

@Composable
fun TransportNextIcon(color: Color, size: Dp = 21.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val tri = Path().apply {
            moveTo(5f * s, 5f * s)
            lineTo(15f * s, 12f * s)
            lineTo(5f * s, 19f * s)
            close()
        }
        drawPath(tri, color = color)
        drawRoundRect(
            color = color,
            topLeft = Offset(16f * s, 5f * s),
            size = Size(3f * s, 14f * s),
            cornerRadius = CornerRadius(1f * s, 1f * s)
        )
    }
}

@Composable
fun TransportRewindIcon(color: Color, size: Dp = 21.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val p = Path().apply {
            moveTo(11f * s, 5f * s); lineTo(2f * s, 12f * s); lineTo(11f * s, 19f * s); close()
            moveTo(22f * s, 5f * s); lineTo(13f * s, 12f * s); lineTo(22f * s, 19f * s); close()
        }
        drawPath(p, color = color)
    }
}

@Composable
fun TransportForwardIcon(color: Color, size: Dp = 21.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val p = Path().apply {
            moveTo(13f * s, 5f * s); lineTo(22f * s, 12f * s); lineTo(13f * s, 19f * s); close()
            moveTo(2f * s, 5f * s); lineTo(11f * s, 12f * s); lineTo(2f * s, 19f * s); close()
        }
        drawPath(p, color = color)
    }
}

/**
 * Parallel horizontal right arrows matching shuffleOffIcon in the Solid Dark UI.
 */
@Composable
fun TransportShuffleOffIcon(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val st = Stroke(2.1f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            moveTo(4f * s, 8f * s); lineTo(19f * s, 8f * s)
            moveTo(16f * s, 5f * s); lineTo(19f * s, 8f * s); lineTo(16f * s, 11f * s)
            moveTo(4f * s, 16f * s); lineTo(19f * s, 16f * s)
            moveTo(16f * s, 13f * s); lineTo(19f * s, 16f * s); lineTo(16f * s, 19f * s)
        }
        drawPath(p, color = color, style = st)
    }
}

/**
 * Crossing arrows matching shuffleOnIcon in the Solid Dark UI.
 */
@Composable
fun TransportShuffleIcon(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val st = Stroke(2.1f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            moveTo(16f * s, 3f * s); lineTo(21f * s, 3f * s); lineTo(21f * s, 8f * s)
            moveTo(4f * s, 20f * s); lineTo(21f * s, 3f * s)
            moveTo(21f * s, 16f * s); lineTo(21f * s, 21f * s); lineTo(16f * s, 21f * s)
            moveTo(15f * s, 15f * s); lineTo(21f * s, 21f * s)
            moveTo(4f * s, 4f * s); lineTo(9f * s, 9f * s)
        }
        drawPath(p, color = color, style = st)
    }
}

@Composable
fun DocumentNextIcon(color: Color, size: Dp = 15.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val st = Stroke(2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            moveTo(14f * s, 2f * s); lineTo(6f * s, 2f * s); lineTo(6f * s, 22f * s)
            lineTo(18f * s, 22f * s); lineTo(18f * s, 8f * s); close()
            moveTo(14f * s, 2f * s); lineTo(14f * s, 8f * s); lineTo(20f * s, 8f * s)
        }
        drawPath(p, color = color, style = st)
    }
}
