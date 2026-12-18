package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.premiumClickable
import com.example.ui.theme.BackdropColor
import com.example.ui.theme.DragHandleColor
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.SurfaceSheet
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * Flush bottom-attached sheet container (#16191F, rounded-t-[26dp]) with uninterrupted single-gesture swipe-down dismissal.
 */
@Composable
internal fun BottomSheetContainer(
    allowSwipeDismiss: Boolean = true,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    var measuredSheetHeightPx by remember { mutableFloatStateOf(900f) }
    var liveDragOffsetPx by remember { mutableFloatStateOf(0f) }
    var isUserDragging by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }

    val sheetOffsetAnim = remember { Animatable(600f) }
    val backdropAlphaAnim = remember { Animatable(0f) }

    val enterEasing = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
    val minDismissThresholdPx = with(density) { 86.dp.toPx() }
    val minFlingVelocityPx = with(density) { 360.dp.toPx() }

    LaunchedEffect(Unit) {
        launch {
            sheetOffsetAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 240, easing = enterEasing)
            )
        }
        launch {
            backdropAlphaAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 200)
            )
        }
    }

    fun dismissSmoothly() {
        if (isClosing) return
        isClosing = true
        val startOffset = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
        isUserDragging = false
        val targetExitPx = (measuredSheetHeightPx + 140f).coerceAtLeast(startOffset + 320f)
        scope.launch {
            sheetOffsetAnim.snapTo(startOffset.coerceAtLeast(0f))
            launch {
                backdropAlphaAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 175)
                )
            }
            sheetOffsetAnim.animateTo(
                targetValue = targetExitPx,
                animationSpec = tween(durationMillis = 190, easing = FastOutLinearInEasing)
            )
            currentOnDismiss()
        }
    }

    fun snapBackSmoothly() {
        if (isClosing) return
        val startOffset = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
        isUserDragging = false
        liveDragOffsetPx = 0f
        scope.launch {
            sheetOffsetAnim.snapTo(startOffset.coerceAtLeast(0f))
            sheetOffsetAnim.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }

    fun settleDrag(velocityY: Float = 0f) {
        if (isClosing) return
        val currentOffset = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
        val threshold = min(minDismissThresholdPx, measuredSheetHeightPx * 0.22f).coerceAtLeast(48f)
        if (allowSwipeDismiss && (velocityY > minFlingVelocityPx || currentOffset > threshold)) {
            dismissSmoothly()
        } else {
            snapBackSmoothly()
        }
    }

    val sheetNestedScroll = remember(allowSwipeDismiss) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (allowSwipeDismiss && !isClosing && source == NestedScrollSource.UserInput) {
                    val activeOffset = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
                    if (activeOffset > 0f && available.y < 0f) {
                        isUserDragging = true
                        val next = (activeOffset + available.y).coerceAtLeast(0f)
                        val consumedY = next - activeOffset
                        liveDragOffsetPx = next
                        return Offset(0f, consumedY)
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (allowSwipeDismiss && !isClosing && source == NestedScrollSource.UserInput && available.y > 0f) {
                    val base = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
                    isUserDragging = true
                    liveDragOffsetPx = (base + available.y).coerceAtLeast(0f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val activeOffset = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
                if (allowSwipeDismiss && !isClosing && activeOffset > 0f) {
                    settleDrag(velocityY = available.y)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val activeOffset = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
                if (!isClosing && activeOffset > 0f) {
                    settleDrag(velocityY = available.y)
                }
                return Velocity.Zero
            }
        }
    }

    val displayedOffsetY = (if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value).coerceAtLeast(0f)
    val dragAlphaFactor = (1f - (displayedOffsetY / measuredSheetHeightPx.coerceAtLeast(1f)) * 0.65f)
        .coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackdropColor.copy(alpha = 0.85f * backdropAlphaAnim.value * dragAlphaFactor))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { dismissSmoothly() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { sz ->
                    if (sz.height > 0) {
                        measuredSheetHeightPx = sz.height.toFloat()
                    }
                }
                .graphicsLayer {
                    translationY = displayedOffsetY
                }
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(SurfaceSheet)
                .nestedScroll(sheetNestedScroll)
                .pointerInput(allowSwipeDismiss) {
                    if (allowSwipeDismiss) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                if (!isClosing) {
                                    liveDragOffsetPx = if (isUserDragging) liveDragOffsetPx else sheetOffsetAnim.value
                                    isUserDragging = true
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (!isClosing) {
                                    val next = (liveDragOffsetPx + dragAmount).coerceAtLeast(0f)
                                    if (next > 0f || dragAmount > 0f) {
                                        change.consume()
                                        isUserDragging = true
                                        liveDragOffsetPx = next
                                    }
                                }
                            },
                            onDragEnd = { settleDrag(velocityY = 0f) },
                            onDragCancel = { settleDrag(velocityY = 0f) }
                        )
                    }
                }
                .clickable(enabled = false) {}
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 24.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(DragHandleColor)
                    .align(Alignment.CenterHorizontally)
            )
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
internal fun SheetActionRow(
    label: String,
    icon: ImageVector,
    accent: Boolean = false,
    testTagName: String? = null,
    onClick: () -> Unit
) {
    val accentColors = LocalAppAccent.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .premiumClickable(pressScale = 0.97f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (accent) accentColors.primary else TextSecondary,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            fontFamily = InterFont,
            fontWeight = if (accent) FontWeight.Bold else FontWeight.Medium,
            fontSize = 14.sp,
            color = if (accent) accentColors.primary else TextPrimary
        )
    }
}
