package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import com.example.ui.theme.LocalAppAccent

/**
 * Tactile, flagship-grade press feedback combining a soft bouncy micro-scale,
 * a subtle luminous surface sheen on press, and an accent-harmonized bounded ripple.
 */
fun Modifier.premiumClickable(
    enabled: Boolean = true,
    pressScale: Float = 0.965f,
    rippleColor: Color = Color.Unspecified,
    bounded: Boolean = true,
    glowOnAccent: Boolean = false,
    role: Role? = null,
    onClick: () -> Unit
): Modifier = composed {
    val accent = LocalAppAccent.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.68f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "premiumPressScale"
    )
    val pressSheenAlpha by animateFloatAsState(
        targetValue = if (pressed && enabled) (if (glowOnAccent) 0.14f else 0.07f) else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "premiumPressSheen"
    )

    val resolvedRipple = when {
        rippleColor != Color.Unspecified -> rippleColor
        glowOnAccent -> Color.White.copy(alpha = 0.36f)
        else -> accent.primary.copy(alpha = 0.30f)
    }

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .drawWithContent {
            drawContent()
            if (pressSheenAlpha > 0.002f) {
                drawRect(
                    color = if (glowOnAccent) Color.White.copy(alpha = pressSheenAlpha)
                    else accent.primary.copy(alpha = pressSheenAlpha)
                )
            }
        }
        .clickable(
            enabled = enabled,
            role = role,
            interactionSource = interactionSource,
            indication = ripple(bounded = bounded, color = resolvedRipple),
            onClick = onClick
        )
}
