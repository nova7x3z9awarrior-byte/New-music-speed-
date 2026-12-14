package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Crisp geometric double-note icon matching the exact SVG in the UI spec.
 */
@Composable
fun MusicNoteBoxIcon(
    color: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val stroke = Stroke(width = 2f * s, cap = StrokeCap.Square, join = StrokeJoin.Miter)

        val beamPath = Path().apply {
            moveTo(9f * s, 17f * s)
            lineTo(9f * s, 5f * s)
            lineTo(20f * s, 3f * s)
            lineTo(20f * s, 15f * s)
        }
        drawPath(beamPath, color = color, style = stroke)

        drawRoundRect(
            color = color,
            topLeft = Offset(4f * s, 15f * s),
            size = Size(5f * s, 5f * s),
            cornerRadius = CornerRadius(1f * s, 1f * s),
            style = stroke
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(15f * s, 13f * s),
            size = Size(5f * s, 5f * s),
            cornerRadius = CornerRadius(1f * s, 1f * s),
            style = stroke
        )
    }
}

/**
 * Three vertical diamond dots icon matching the exact rotated-square SVG in the UI spec.
 */
@Composable
fun DiamondMoreIcon(
    color: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val stroke = Stroke(width = 2f * s, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val ys = floatArrayOf(5.5f, 12f, 18.5f)
        for (cy in ys) {
            rotate(degrees = 45f, pivot = Offset(12f * s, cy * s)) {
                drawRect(
                    color = color,
                    topLeft = Offset(10.5f * s, (cy - 1.5f) * s),
                    size = Size(3f * s, 3f * s),
                    style = stroke
                )
            }
        }
    }
}

/**
 * Sharp square-cap hamburger menu icon matching the UI spec.
 */
@Composable
fun HamburgerMenuIcon(
    color: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 2f * s
        for (y in floatArrayOf(7f, 12f, 17f)) {
            drawLine(
                color = color,
                start = Offset(4f * s, y * s),
                end = Offset(20f * s, y * s),
                strokeWidth = sw,
                cap = StrokeCap.Square
            )
        }
    }
}

/**
 * Sharp square-cap search icon matching the UI spec.
 */
@Composable
fun SharpSearchIcon(
    color: Color,
    size: Dp = 19.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 2f * s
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
            cap = StrokeCap.Square
        )
    }
}

/**
 * Queue list with down arrow icon matching headerQueueBtn SVG in the UI spec.
 */
@Composable
fun QueueSortIcon(
    color: Color,
    size: Dp = 19.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 2f * s
        drawLine(color, Offset(4f * s, 6f * s), Offset(20f * s, 6f * s), sw, StrokeCap.Square)
        drawLine(color, Offset(4f * s, 12f * s), Offset(14f * s, 12f * s), sw, StrokeCap.Square)
        drawLine(color, Offset(4f * s, 18f * s), Offset(11f * s, 18f * s), sw, StrokeCap.Square)
        val arrowPath = Path().apply {
            moveTo(17f * s, 13f * s)
            lineTo(17f * s, 20f * s)
            moveTo(14.5f * s, 17.5f * s)
            lineTo(17f * s, 20f * s)
            lineTo(19.5f * s, 17.5f * s)
        }
        drawPath(arrowPath, color = color, style = Stroke(sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
    }
}

/**
 * Circular reset arrow icon matching tempoResetBtn/pitchResetBtn/reverbResetBtn.
 */
@Composable
fun ResetCircleIcon(
    color: Color,
    size: Dp = 17.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 2f * s
        drawArc(
            color = color,
            startAngle = -45f,
            sweepAngle = 315f,
            useCenter = false,
            topLeft = Offset(3f * s, 3f * s),
            size = Size(18f * s, 18f * s),
            style = Stroke(width = sw, cap = StrokeCap.Square)
        )
        val head = Path().apply {
            moveTo(21f * s, 3f * s)
            lineTo(21f * s, 9f * s)
            lineTo(15f * s, 9f * s)
        }
        drawPath(head, color = color, style = Stroke(width = sw, cap = StrokeCap.Square, join = StrokeJoin.Miter))
    }
}

@Composable
fun SharpChevronDownIcon(
    color: Color,
    size: Dp = 19.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val path = Path().apply {
            moveTo(6f * s, 9f * s)
            lineTo(12f * s, 15f * s)
            lineTo(18f * s, 9f * s)
        }
        drawPath(path, color = color, style = Stroke(2.1f * s, cap = StrokeCap.Square, join = StrokeJoin.Miter))
    }
}

@Composable
fun SharpMinusIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        drawLine(color, Offset(5f * s, 12f * s), Offset(19f * s, 12f * s), 2.2f * s, StrokeCap.Square)
    }
}

@Composable
fun SharpPlusIcon(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 2.2f * s
        drawLine(color, Offset(12f * s, 5f * s), Offset(12f * s, 19f * s), sw, StrokeCap.Square)
        drawLine(color, Offset(5f * s, 12f * s), Offset(19f * s, 12f * s), sw, StrokeCap.Square)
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
        val st = Stroke(2f * s, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val p1 = Path().apply {
            moveTo(17f * s, 2f * s); lineTo(21f * s, 6f * s); lineTo(17f * s, 10f * s)
            moveTo(3f * s, 11f * s); lineTo(3f * s, 6f * s); lineTo(21f * s, 6f * s)
            moveTo(7f * s, 22f * s); lineTo(3f * s, 18f * s); lineTo(7f * s, 14f * s)
            moveTo(21f * s, 13f * s); lineTo(21f * s, 18f * s); lineTo(3f * s, 18f * s)
        }
        drawPath(p1, color = color, style = st)
    }
}

@Composable
fun TransportPrevIcon(color: Color, size: Dp = 21.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val st = Stroke(2f * s, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val tri = Path().apply {
            moveTo(19f * s, 20f * s); lineTo(9f * s, 12f * s); lineTo(19f * s, 4f * s); close()
        }
        drawPath(tri, color = color, style = st)
        drawLine(color, Offset(5f * s, 19f * s), Offset(5f * s, 5f * s), 2f * s, StrokeCap.Square)
    }
}

@Composable
fun TransportNextIcon(color: Color, size: Dp = 21.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val st = Stroke(2f * s, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val tri = Path().apply {
            moveTo(5f * s, 4f * s); lineTo(15f * s, 12f * s); lineTo(5f * s, 20f * s); close()
        }
        drawPath(tri, color = color, style = st)
        drawLine(color, Offset(19f * s, 5f * s), Offset(19f * s, 19f * s), 2f * s, StrokeCap.Square)
    }
}

@Composable
fun TransportRewindIcon(color: Color, size: Dp = 21.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val st = Stroke(2f * s, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val p1 = Path().apply {
            moveTo(11f * s, 19f * s); lineTo(2f * s, 12f * s); lineTo(11f * s, 5f * s); close()
            moveTo(22f * s, 19f * s); lineTo(13f * s, 12f * s); lineTo(22f * s, 5f * s); close()
        }
        drawPath(p1, color = color, style = st)
    }
}

@Composable
fun TransportForwardIcon(color: Color, size: Dp = 21.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val st = Stroke(2f * s, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val p1 = Path().apply {
            moveTo(13f * s, 19f * s); lineTo(22f * s, 12f * s); lineTo(13f * s, 5f * s); close()
            moveTo(2f * s, 19f * s); lineTo(11f * s, 12f * s); lineTo(2f * s, 5f * s); close()
        }
        drawPath(p1, color = color, style = st)
    }
}

@Composable
fun TransportShuffleIcon(color: Color, size: Dp = 19.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val st = Stroke(2f * s, cap = StrokeCap.Square, join = StrokeJoin.Miter)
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
        val st = Stroke(2f * s, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val p = Path().apply {
            moveTo(14f * s, 2f * s); lineTo(6f * s, 2f * s); lineTo(6f * s, 22f * s)
            lineTo(18f * s, 22f * s); lineTo(18f * s, 8f * s); close()
            moveTo(14f * s, 2f * s); lineTo(14f * s, 8f * s); lineTo(20f * s, 8f * s)
        }
        drawPath(p, color = color, style = st)
    }
}
