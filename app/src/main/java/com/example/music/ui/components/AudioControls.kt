package com.example.music.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.music.ui.theme.LocalAppAccent
import com.example.music.ui.theme.SurfaceIcon
import com.example.ui.theme.NexaPillSwitch
import com.example.ui.theme.NexaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

/**
 * Theme-matched center-origin slider styled identically to the video player's KinoXDotSeekBar.
 */
@Composable
fun CenterOriginSleekSlider(
    fraction: Float,
    onFractionChange: (Float) -> Unit,
    trackHeightDp: Float,
    contentDescriptionText: String,
    testTagName: String,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    val currentOnFractionChange by rememberUpdatedState(onFractionChange)
    val palette = NexaTheme.colors
    val accent = LocalAppAccent.current
    val clamped = fraction.coerceIn(0f, 1f)

    val idleTrackDp = trackHeightDp.coerceIn(2.5f, 6.0f).dp
    val activeTrackDp = (trackHeightDp + 1.4f).coerceIn(3.5f, 7.5f).dp
    val trackDp by animateDpAsState(
        targetValue = if (isDragging) activeTrackDp else idleTrackDp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "centerSliderTrack"
    )
    val thumbDp by animateDpAsState(
        targetValue = if (isDragging) 8.4.dp else 7.2.dp,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = Spring.StiffnessMedium),
        label = "centerSliderThumb"
    )
    val inactiveTrack = if (palette.isDark) {
        Color.White.copy(alpha = 0.24f)
    } else {
        palette.inkPrimary.copy(alpha = 0.16f)
    }
    val tickColor = if (palette.isDark) {
        Color.White.copy(alpha = 0.42f)
    } else {
        palette.inkPrimary.copy(alpha = 0.30f)
    }

    Box(
        modifier = modifier
            .height(48.dp)
            .testTag(testTagName)
            .semantics { contentDescription = contentDescriptionText }
            .pointerInput(Unit) {
                val padX = 9.dp.toPx()
                detectTapGestures { offset ->
                    val trackW = (size.width.toFloat() - padX * 2f).coerceAtLeast(1f)
                    currentOnFractionChange(((offset.x - padX) / trackW).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                val padX = 9.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val trackW = (size.width.toFloat() - padX * 2f).coerceAtLeast(1f)
                        currentOnFractionChange(((offset.x - padX) / trackW).coerceIn(0f, 1f))
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val trackW = (size.width.toFloat() - padX * 2f).coerceAtLeast(1f)
                        currentOnFractionChange(((change.position.x - padX) / trackW).coerceIn(0f, 1f))
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val h = trackDp.toPx()
            val cy = size.height / 2f
            val padX = 9.dp.toPx()
            val trackW = (size.width - padX * 2f).coerceAtLeast(1f)
            val corner = CornerRadius(h / 2f, h / 2f)

            drawRoundRect(
                color = inactiveTrack,
                topLeft = Offset(padX, cy - h / 2f),
                size = Size(trackW, h),
                cornerRadius = corner
            )

            // Center origin neutral tick (50%)
            val tickW = 2.dp.toPx()
            val tickH = (h + 6.dp.toPx()).coerceAtLeast(11.dp.toPx())
            val centerX = padX + trackW * 0.5f
            drawRoundRect(
                color = tickColor,
                topLeft = Offset(centerX - tickW / 2f, cy - tickH / 2f),
                size = Size(tickW, tickH),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )

            val thumbX = padX + trackW * clamped
            val fillLeft = min(centerX, thumbX)
            val fillWidth = abs(thumbX - centerX)
            if (fillWidth > 0.5f) {
                drawRoundRect(
                    color = accent.primary,
                    topLeft = Offset(fillLeft, cy - h / 2f),
                    size = Size(fillWidth, h),
                    cornerRadius = corner
                )
            }

            // Round dot thumb matching KinoXDotSeekBar
            val outerR = thumbDp.toPx()
            val borderPx = 2.0.dp.toPx()
            val center = Offset(thumbX, cy)
            drawCircle(color = Color.Black.copy(alpha = 0.28f), radius = outerR + 1.4.dp.toPx(), center = center)
            drawCircle(color = accent.primary, radius = outerR, center = center)
            drawCircle(color = Color.White, radius = outerR, center = center, style = Stroke(width = borderPx))
        }
    }
}

/**
 * Theme-matched unipolar slider styled identically to the video player's KinoXDotSeekBar.
 */
@Composable
fun UnipolarSleekSlider(
    fraction: Float,
    onFractionChange: (Float) -> Unit,
    trackHeightDp: Float,
    contentDescriptionText: String,
    testTagName: String,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    val currentOnFractionChange by rememberUpdatedState(onFractionChange)
    val palette = NexaTheme.colors
    val accent = LocalAppAccent.current
    val clamped = fraction.coerceIn(0f, 1f)

    val idleTrackDp = trackHeightDp.coerceIn(2.5f, 6.0f).dp
    val activeTrackDp = (trackHeightDp + 1.4f).coerceIn(3.5f, 7.5f).dp
    val trackDp by animateDpAsState(
        targetValue = if (isDragging) activeTrackDp else idleTrackDp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "uniSliderTrack"
    )
    val thumbDp by animateDpAsState(
        targetValue = if (isDragging) 8.4.dp else 7.2.dp,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = Spring.StiffnessMedium),
        label = "uniSliderThumb"
    )
    val inactiveTrack = if (palette.isDark) {
        Color.White.copy(alpha = 0.24f)
    } else {
        palette.inkPrimary.copy(alpha = 0.16f)
    }

    Box(
        modifier = modifier
            .height(48.dp)
            .testTag(testTagName)
            .semantics { contentDescription = contentDescriptionText }
            .pointerInput(Unit) {
                val padX = 9.dp.toPx()
                detectTapGestures { offset ->
                    val trackW = (size.width.toFloat() - padX * 2f).coerceAtLeast(1f)
                    currentOnFractionChange(((offset.x - padX) / trackW).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                val padX = 9.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val trackW = (size.width.toFloat() - padX * 2f).coerceAtLeast(1f)
                        currentOnFractionChange(((offset.x - padX) / trackW).coerceIn(0f, 1f))
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val trackW = (size.width.toFloat() - padX * 2f).coerceAtLeast(1f)
                        currentOnFractionChange(((change.position.x - padX) / trackW).coerceIn(0f, 1f))
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val h = trackDp.toPx()
            val cy = size.height / 2f
            val padX = 9.dp.toPx()
            val trackW = (size.width - padX * 2f).coerceAtLeast(1f)
            val corner = CornerRadius(h / 2f, h / 2f)

            drawRoundRect(
                color = inactiveTrack,
                topLeft = Offset(padX, cy - h / 2f),
                size = Size(trackW, h),
                cornerRadius = corner
            )

            val fillW = trackW * clamped
            if (fillW > 0.5f) {
                drawRoundRect(
                    color = accent.primary,
                    topLeft = Offset(padX, cy - h / 2f),
                    size = Size(fillW, h),
                    cornerRadius = corner
                )
            }

            val thumbX = padX + fillW
            val outerR = thumbDp.toPx()
            val borderPx = 2.0.dp.toPx()
            val center = Offset(thumbX, cy)
            drawCircle(color = Color.Black.copy(alpha = 0.28f), radius = outerR + 1.4.dp.toPx(), center = center)
            drawCircle(color = accent.primary, radius = outerR, center = center)
            drawCircle(color = Color.White, radius = outerR, center = center, style = Stroke(width = borderPx))
        }
    }
}

/**
 * Audio playback seekbar matching the video player's KinoXDotSeekBar:
 * thin rounded track (3.8dp idle / 5.2dp drag), theme accent fill, and round accent thumb dot with white ring.
 */
@Composable
fun AudioSeekbar(
    progress: Float,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onSeekCancel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    val currentOnPreview by rememberUpdatedState(onSeekPreview)
    val currentOnCommit by rememberUpdatedState(onSeekCommit)
    val currentOnCancel by rememberUpdatedState(onSeekCancel)

    val palette = NexaTheme.colors
    val accent = LocalAppAccent.current
    val displayed = if (isDragging) dragFraction else progress.coerceIn(0f, 1f)
    val trackHeightDp by animateDpAsState(
        targetValue = if (isDragging) 6.5.dp else 4.5.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "audioSeekTrack"
    )
    val thumbRadiusDp by animateDpAsState(
        targetValue = if (isDragging) 9.dp else 7.dp,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium),
        label = "audioSeekThumb"
    )
    val inactiveTrackColor = if (palette.isDark) {
        Color.White.copy(alpha = 0.16f)
    } else {
        palette.inkPrimary.copy(alpha = 0.12f)
    }
    val thumbRingColor = if (palette.isDark) Color.White else palette.cardBg

    Box(
        modifier = modifier
            .height(48.dp)
            .testTag("audio_seekbar")
            .pointerInput(Unit) {
                val padX = 8.dp.toPx()
                detectTapGestures { offset ->
                    val trackW = (size.width.toFloat() - padX * 2f).coerceAtLeast(1f)
                    val f = ((offset.x - padX) / trackW).coerceIn(0f, 1f)
                    currentOnCommit(f)
                }
            }
            .pointerInput(Unit) {
                val padX = 8.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val trackW = (size.width.toFloat() - padX * 2f).coerceAtLeast(1f)
                        dragFraction = ((offset.x - padX) / trackW).coerceIn(0f, 1f)
                        currentOnPreview(dragFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val trackW = (size.width.toFloat() - padX * 2f).coerceAtLeast(1f)
                        dragFraction = ((change.position.x - padX) / trackW).coerceIn(0f, 1f)
                        currentOnPreview(dragFraction)
                    },
                    onDragEnd = {
                        isDragging = false
                        currentOnCommit(dragFraction)
                    },
                    onDragCancel = {
                        isDragging = false
                        currentOnCancel()
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padX = 8.dp.toPx()
            val trackW = (size.width - padX * 2f).coerceAtLeast(1f)
            val h = trackHeightDp.toPx()
            val cy = size.height / 2f
            val corner = CornerRadius(h / 2f, h / 2f)
            val fillWidth = (trackW * displayed).coerceIn(0f, trackW)

            drawRoundRect(
                color = inactiveTrackColor,
                topLeft = Offset(padX, cy - h / 2f),
                size = Size(trackW, h),
                cornerRadius = corner
            )

            if (fillWidth > 0f) {
                drawRoundRect(
                    color = accent.primary,
                    topLeft = Offset(padX, cy - h / 2f),
                    size = Size(fillWidth.coerceAtLeast(h.coerceAtMost(trackW)), h),
                    cornerRadius = corner
                )
            }

            val thumbX = padX + trackW * displayed
            val outerR = thumbRadiusDp.toPx()
            val ringPx = 2.2.dp.toPx()
            drawCircle(
                color = Color.Black.copy(alpha = if (palette.isDark) 0.35f else 0.18f),
                radius = outerR + 1.5.dp.toPx(),
                center = Offset(thumbX, cy)
            )
            drawCircle(
                color = accent.primary,
                radius = outerR,
                center = Offset(thumbX, cy)
            )
            drawCircle(
                color = thumbRingColor,
                radius = outerR,
                center = Offset(thumbX, cy),
                style = Stroke(width = ringPx)
            )
        }
    }
}

/**
 * Reuses the video player's exact pill switch (44dp x 24dp).
 */
@Composable
fun ReverbSquareSwitch(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    modifier: Modifier = Modifier
) {
    NexaPillSwitch(
        checked = checked,
        onCheckedChange = { onCheckedChange() },
        accentColor = LocalAppAccent.current.primary,
        modifier = modifier.semantics { contentDescription = "Toggle Reverb" },
        testTag = "reverb_toggle_switch"
    )
}

/**
 * Icon button with 48dp minimum touch target, optional circular inner background,
 * and tactile micro-scale press response.
 */
@Composable
fun SharpIconButton(
    onClick: () -> Unit,
    contentDescriptionText: String,
    testTagName: String,
    modifier: Modifier = Modifier,
    touchSize: Dp = 48.dp,
    visualCircleSize: Dp? = null,
    visualCircleColor: Color = SurfaceIcon,
    visualCircleBorderColor: Color? = null,
    repeatOnHold: Boolean = false,
    content: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val currentOnClick by rememberUpdatedState(onClick)
    val clipShape = if (visualCircleSize != null) CircleShape else RoundedCornerShape(14.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isClickablePressed by interactionSource.collectIsPressedAsState()
    var isHoldPressed by remember { mutableStateOf(false) }
    val isPressed = isClickablePressed || isHoldPressed
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "iconBtnPressScale"
    )

    val baseModifier = modifier
        .size(touchSize)
        .clip(clipShape)
        .testTag(testTagName)
        .semantics { contentDescription = contentDescriptionText }

    val innerContent: @Composable () -> Unit = {
        if (visualCircleSize != null) {
            Box(
                modifier = Modifier
                    .size(visualCircleSize)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .clip(CircleShape)
                    .background(visualCircleColor)
                    .then(
                        if (visualCircleBorderColor != null) {
                            Modifier.border(0.75.dp, visualCircleBorderColor, CircleShape)
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                content()
            }
        } else {
            Box(
                modifier = Modifier.graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                },
                contentAlignment = Alignment.Center
            ) {
                content()
            }
        }
    }

    if (repeatOnHold) {
        Box(
            modifier = baseModifier.pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isHoldPressed = true
                    currentOnClick()
                    val job = scope.launch {
                        delay(360L)
                        while (true) {
                            currentOnClick()
                            delay(65L)
                        }
                    }
                    try {
                        do {
                            val event = awaitPointerEvent()
                        } while (event.changes.any { it.pressed })
                    } finally {
                        isHoldPressed = false
                        job.cancel()
                    }
                }
            },
            contentAlignment = Alignment.Center
        ) {
            innerContent()
        }
    } else {
        Box(
            modifier = baseModifier.clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
            contentAlignment = Alignment.Center
        ) {
            innerContent()
        }
    }
}

/**
 * Album artwork thumbnail with strictly per-song embedded artwork extraction (keyed by trackUri),
 * smooth Coil crossfade, optional high-res hero decoding, and a polished theme-matched gradient placeholder.
 */
@Composable
fun TrackArtworkBox(
    iconTint: Color,
    boxSize: Dp,
    cornerRadius: Dp = 10.dp,
    iconSize: Dp = 18.dp,
    shape: Shape = RoundedCornerShape(cornerRadius),
    backgroundColor: Color = SurfaceIcon,
    trackUri: String? = null,
    highRes: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val customLoader = remember(context) { TrackArtworkLoader.get(context) }
    val hasTrackUri = !trackUri.isNullOrBlank()
    val requestMaxPx = if (highRes) 640 else 280
    val palette = NexaTheme.colors
    val accent = LocalAppAccent.current
    val isHero = boxSize >= 120.dp

    val baseDarkTop = if (backgroundColor != SurfaceIcon) backgroundColor else palette.surfaceHover
    val topTone = if (palette.isDark) {
        lerp(baseDarkTop, accent.primary, if (isHero) 0.34f else 0.24f)
    } else {
        val lightBase = if (backgroundColor != SurfaceIcon) backgroundColor else Color.White
        lerp(lightBase, accent.primary, if (isHero) 0.18f else 0.14f)
    }
    val bottomTone = if (palette.isDark) {
        lerp(palette.cardBg, accent.primary, if (isHero) 0.14f else 0.08f)
    } else {
        lerp(palette.pillBg, accent.primary, if (isHero) 0.28f else 0.22f)
    }

    Box(
        modifier = modifier
            .size(boxSize)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(topTone, bottomTone)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Subtle inner radial accent glow + decorative rings for hero fallback
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.primary.copy(alpha = if (palette.isDark) (if (isHero) 0.28f else 0.20f) else (if (isHero) 0.22f else 0.16f)),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.48f),
                    radius = size.minDimension * 0.68f
                )
            )
            if (isHero) {
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                val outerDisc = size.minDimension * 0.36f
                val innerDisc = size.minDimension * 0.25f
                drawCircle(
                    color = accent.primary.copy(alpha = if (palette.isDark) 0.16f else 0.12f),
                    radius = outerDisc,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
                drawCircle(
                    color = accent.primary.copy(alpha = if (palette.isDark) 0.12f else 0.10f),
                    radius = innerDisc,
                    center = center
                )
            }
        }

        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = iconTint.copy(alpha = if (isHero) 0.92f else 0.88f),
            modifier = Modifier.size(if (isHero) boxSize * 0.28f else iconSize.coerceAtLeast(20.dp))
        )

        if (hasTrackUri) {
            coil.compose.AsyncImage(
                model = coil.request.ImageRequest.Builder(context)
                    .data(TrackArtworkRequest(trackUri = trackUri, maxSizePx = requestMaxPx))
                    .crossfade(true)
                    .build(),
                imageLoader = customLoader,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
