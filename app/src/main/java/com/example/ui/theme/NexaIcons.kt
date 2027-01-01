package com.example.ui.theme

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
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * Exact HTML Footer Home icon (filled when active, stroked outline when inactive).
 */
@Composable
fun NexaHomeNavIcon(
    filled: Boolean,
    tint: Color,
    modifier: Modifier = Modifier.size(20.dp)
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val path = Path().apply {
            moveTo(12f * sx, 3.172f * sy)
            lineTo(3f * sx, 10.672f * sy)
            lineTo(3f * sx, 20f * sy)
            quadraticTo(3f * sx, 21f * sy, 4f * sx, 21f * sy)
            lineTo(9f * sx, 21f * sy)
            lineTo(9f * sx, 15f * sy)
            lineTo(15f * sx, 15f * sy)
            lineTo(15f * sx, 21f * sy)
            lineTo(20f * sx, 21f * sy)
            quadraticTo(21f * sx, 21f * sy, 21f * sx, 20f * sy)
            lineTo(21f * sx, 10.672f * sy)
            close()
        }
        if (filled) {
            drawPath(path, color = tint, style = Fill)
        } else {
            drawPath(
                path,
                color = tint,
                style = Stroke(width = 2.0f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

/**
 * Rounded play-triangle nav icon matching the Video tab aesthetic.
 */
@Composable
fun NexaVideoNavIcon(
    filled: Boolean,
    tint: Color,
    modifier: Modifier = Modifier.size(20.dp)
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val path = Path().apply {
            moveTo(6.5f * sx, 4.6f * sy)
            quadraticTo(6.5f * sx, 3.6f * sy, 7.4f * sx, 4.1f * sy)
            lineTo(19.6f * sx, 11.1f * sy)
            quadraticTo(20.5f * sx, 11.6f * sy, 20.5f * sx, 12.0f * sy)
            quadraticTo(20.5f * sx, 12.4f * sy, 19.6f * sx, 12.9f * sy)
            lineTo(7.4f * sx, 19.9f * sy)
            quadraticTo(6.5f * sx, 20.4f * sy, 6.5f * sx, 19.4f * sy)
            close()
        }
        if (filled) {
            drawPath(path, color = tint, style = Fill)
        } else {
            drawPath(
                path,
                color = tint,
                style = Stroke(width = 2.0f * sx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

/**
 * Exact HTML Footer Me icon (circle head + shoulders arc, filled when active, stroked when inactive).
 */
@Composable
fun NexaMeNavIcon(
    filled: Boolean,
    tint: Color,
    modifier: Modifier = Modifier.size(20.dp)
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val stroke = 2.0f * sx
        val style = if (filled) Fill else Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)

        drawCircle(
            color = tint,
            radius = 4f * sx,
            center = Offset(12f * sx, 7f * sy),
            style = style
        )

        val bodyPath = Path().apply {
            moveTo(4f * sx, 21f * sy)
            lineTo(4f * sx, 19f * sy)
            cubicTo(4f * sx, 16.791f * sy, 5.791f * sx, 15f * sy, 8f * sx, 15f * sy)
            lineTo(16f * sx, 15f * sy)
            cubicTo(18.209f * sx, 15f * sy, 20f * sx, 16.791f * sy, 20f * sx, 19f * sy)
            lineTo(20f * sx, 21f * sy)
            if (filled) close()
        }
        drawPath(bodyPath, color = tint, style = style)
    }
}

/**
 * Crisp geometric Play triangle matching HTML Floating Resume FAB (<polygon points="6 4 20 12 6 20 6 4"/>).
 */
@Composable
fun NexaPlayTriangleIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(20.dp)
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val path = Path().apply {
            moveTo(7.5f * sx, 4f * sy)
            lineTo(21.5f * sx, 12f * sy)
            lineTo(7.5f * sx, 20f * sy)
            close()
        }
        drawPath(path, color = tint, style = Fill)
    }
}

/**
 * Sleek modern rounded 6-lobe outlined settings gear matching Nexa icon stroke weight.
 */
@Composable
fun NexaSettingsGearIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(18.dp)
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val cx = 12f
        val cy = 12f
        val stroke = 1.85f * sx
        val style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)

        fun polar(deg: Double, radius: Float): Offset {
            val rad = Math.toRadians(deg)
            return Offset(
                x = (cx + radius * kotlin.math.cos(rad).toFloat()) * sx,
                y = (cy + radius * kotlin.math.sin(rad).toFloat()) * sy
            )
        }

        val rIn = 7.35f
        val rMid = 8.65f
        val rOut = 9.95f
        val gearPath = Path().apply {
            for (i in 0 until 6) {
                val a = i * 60.0 - 90.0
                val pStart = polar(a - 21.0, rIn)
                if (i == 0) {
                    moveTo(pStart.x, pStart.y)
                }
                // Left base fillet up to flank
                val cLeftBase = polar(a - 15.0, rIn)
                val pLeftMid = polar(a - 12.0, rMid)
                quadraticTo(cLeftBase.x, cLeftBase.y, pLeftMid.x, pLeftMid.y)

                // Left flank & rounded tooth crown
                val pLeftShoulder = polar(a - 9.8, rOut - 0.55f)
                lineTo(pLeftShoulder.x, pLeftShoulder.y)

                val cLeftCrown = polar(a - 8.4, rOut + 0.12f)
                val pCrownLeft = polar(a - 4.0, rOut + 0.18f)
                quadraticTo(cLeftCrown.x, cLeftCrown.y, pCrownLeft.x, pCrownLeft.y)

                val cCrown = polar(a, rOut + 0.22f)
                val pCrownRight = polar(a + 4.0, rOut + 0.18f)
                quadraticTo(cCrown.x, cCrown.y, pCrownRight.x, pCrownRight.y)

                val cRightCrown = polar(a + 8.4, rOut + 0.12f)
                val pRightShoulder = polar(a + 9.8, rOut - 0.55f)
                quadraticTo(cRightCrown.x, cRightCrown.y, pRightShoulder.x, pRightShoulder.y)

                // Right flank & base fillet back to root circle
                val pRightMid = polar(a + 12.0, rMid)
                lineTo(pRightMid.x, pRightMid.y)

                val cRightBase = polar(a + 15.0, rIn)
                val pValleyStart = polar(a + 21.0, rIn)
                quadraticTo(cRightBase.x, cRightBase.y, pValleyStart.x, pValleyStart.y)

                // Smooth concave valley arc along root circle to next tooth
                val cValley = polar(a + 30.0, rIn + 0.10f)
                val pNextStart = polar(a + 39.0, rIn)
                quadraticTo(cValley.x, cValley.y, pNextStart.x, pNextStart.y)
            }
            close()
        }

        drawPath(gearPath, color = tint, style = style)
        drawCircle(
            color = tint,
            radius = 3.2f * sx,
            center = Offset(cx * sx, cy * sy),
            style = style
        )
    }
}

/**
 * Modern minimalist Trash icon (tapered rounded bin, arched handle, delicate inner slats).
 */
@Composable
fun NexaTrashIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(21.dp)
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val stroke = 1.85f * sx
        val strokeStyle = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Lid bar
        drawLine(
            color = tint,
            start = Offset(4.2f * sx, 6.8f * sy),
            end = Offset(19.8f * sx, 6.8f * sy),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        // Rounded top handle arch
        val handle = Path().apply {
            moveTo(9.0f * sx, 6.8f * sy)
            lineTo(9.0f * sx, 4.9f * sy)
            quadraticTo(9.0f * sx, 3.6f * sy, 10.3f * sx, 3.6f * sy)
            lineTo(13.7f * sx, 3.6f * sy)
            quadraticTo(15.0f * sx, 3.6f * sy, 15.0f * sx, 4.9f * sy)
            lineTo(15.0f * sx, 6.8f * sy)
        }
        drawPath(handle, color = tint, style = strokeStyle)

        // Slightly tapered rounded bin
        val bin = Path().apply {
            moveTo(6.0f * sx, 6.8f * sy)
            lineTo(6.9f * sx, 18.4f * sy)
            quadraticTo(7.05f * sx, 20.2f * sy, 8.85f * sx, 20.2f * sy)
            lineTo(15.15f * sx, 20.2f * sy)
            quadraticTo(16.95f * sx, 20.2f * sy, 17.1f * sx, 18.4f * sy)
            lineTo(18.0f * sx, 6.8f * sy)
        }
        drawPath(bin, color = tint, style = strokeStyle)

        // Subtle inner vertical lines
        drawLine(
            color = tint,
            start = Offset(10.2f * sx, 11.0f * sy),
            end = Offset(10.45f * sx, 16.4f * sy),
            strokeWidth = 1.6f * sx,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(13.8f * sx, 11.0f * sy),
            end = Offset(13.55f * sx, 16.4f * sy),
            strokeWidth = 1.6f * sx,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Clean Search magnifying-glass icon with a compact shorter handle.
 */
@Composable
fun NexaSearchIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val stroke = 2.0f * sx
        val cx = 10.8f * sx
        val cy = 10.8f * sy
        val radius = 6.4f * sx

        drawCircle(
            color = tint,
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = stroke)
        )
        // Compact short handle starting cleanly at outer circle edge (45 deg)
        drawLine(
            color = tint,
            start = Offset((10.8f + 4.7f) * sx, (10.8f + 4.7f) * sy),
            end = Offset((10.8f + 7.2f) * sx, (10.8f + 7.2f) * sy),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Modern Share icon with a sleek curved forward-out arrow and open rounded tray.
 */
@Composable
fun NexaShareIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(20.dp)
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        val stroke = 1.9f * sx
        val strokeStyle = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Sleek open rounded container tray (open at top-right for the curved arrow)
        val tray = Path().apply {
            moveTo(10.8f * sx, 5.2f * sy)
            lineTo(7.4f * sx, 5.2f * sy)
            quadraticTo(4.5f * sx, 5.2f * sy, 4.5f * sx, 8.1f * sy)
            lineTo(4.5f * sx, 16.4f * sy)
            quadraticTo(4.5f * sx, 19.3f * sy, 7.4f * sx, 19.3f * sy)
            lineTo(16.2f * sx, 19.3f * sy)
            quadraticTo(19.1f * sx, 19.3f * sy, 19.1f * sx, 16.4f * sy)
            lineTo(19.1f * sx, 13.8f * sy)
        }
        drawPath(tray, color = tint, style = strokeStyle)

        // Graceful curved forward-out arrow
        val arrowShaft = Path().apply {
            moveTo(9.6f * sx, 14.4f * sy)
            cubicTo(
                10.3f * sx, 9.8f * sy,
                13.5f * sx, 6.7f * sy,
                19.2f * sx, 5.6f * sy
            )
        }
        drawPath(arrowShaft, color = tint, style = strokeStyle)

        // Crisp rounded arrowhead
        val arrowHead = Path().apply {
            moveTo(14.5f * sx, 4.7f * sy)
            lineTo(19.4f * sx, 5.5f * sy)
            lineTo(17.9f * sx, 10.0f * sy)
        }
        drawPath(arrowHead, color = tint, style = strokeStyle)
    }
}


