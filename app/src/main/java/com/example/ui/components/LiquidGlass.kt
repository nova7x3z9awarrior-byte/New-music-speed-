package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * Shared iOS 26-inspired translucent Liquid Glass capsule styling.
 * Uses multi-layer GPU-friendly radial/vertical specular gradients and a subtle
 * fading rim reflection cached via `drawWithCache` (zero per-frame Brush allocations
 * and no solid Compose borders), so ambient color beneath the pill shines through.
 */
@Composable
fun Modifier.liquidGlassCapsule(
    primaryGlow: Color,
    secondaryGlow: Color,
    baseAlpha: Float = 0.48f
): Modifier {
    val baseFill = remember(baseAlpha) {
        Color(0xFF17131B).copy(alpha = baseAlpha)
    }

    return this
        .shadow(
            elevation = 20.dp,
            shape = CircleShape,
            ambientColor = Color.Black.copy(alpha = 0.60f),
            spotColor = primaryGlow.copy(alpha = 0.44f)
        )
        .clip(CircleShape)
        .background(baseFill)
        .drawWithCache {
            val w = size.width
            val h = size.height
            val cr = h / 2f
            val strokePx = 0.9.dp.toPx()
            val half = strokePx / 2f
            val stroke = Stroke(width = strokePx)

            val leftRefraction = Brush.radialGradient(
                colors = listOf(primaryGlow.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(w * 0.20f, h * 1.18f),
                radius = w * 0.46f
            )
            val rightRefraction = Brush.radialGradient(
                colors = listOf(secondaryGlow.copy(alpha = 0.25f), Color.Transparent),
                center = Offset(w * 0.82f, h * 1.18f),
                radius = w * 0.46f
            )
            val topSheen = Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = 0.26f),
                0.22f to Color.White.copy(alpha = 0.08f),
                0.54f to Color.White.copy(alpha = 0.01f),
                0.84f to Color.White.copy(alpha = 0.04f),
                1.0f to Color.White.copy(alpha = 0.12f)
            )
            val crescentGleam = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                center = Offset(w * 0.50f, -h * 0.35f),
                radius = w * 0.55f
            )
            val rimBrush = Brush.verticalGradient(
                0.0f to Color.White.copy(alpha = 0.38f),
                0.28f to Color.White.copy(alpha = 0.11f),
                0.65f to secondaryGlow.copy(alpha = 0.18f),
                1.0f to primaryGlow.copy(alpha = 0.28f)
            )

            onDrawBehind {
                drawRect(brush = leftRefraction)
                drawRect(brush = rightRefraction)
                drawRect(brush = topSheen)
                drawRect(brush = crescentGleam)
                drawRoundRect(
                    brush = rimBrush,
                    topLeft = Offset(half, half),
                    size = Size(w - strokePx, h - strokePx),
                    cornerRadius = CornerRadius(cr, cr),
                    style = stroke
                )
            }
        }
}
