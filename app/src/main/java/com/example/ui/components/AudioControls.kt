package com.example.ui.components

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BgMain
import com.example.ui.theme.CenterTick
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.ReverbSwitchBorder
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.TextSubtle
import com.example.ui.theme.TrackBg
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

/**
 * Center-origin sleek slider matching .sleek-slider-wrap with white-ringed thumb dot in the Solid Dark UI.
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

    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.18f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "sliderThumbScale"
    )
    val accent = LocalAppAccent.current
    val thumbColor = if (isDragging) accent.hover else accent.primary
    val clamped = fraction.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(48.dp)
            .testTag(testTagName)
            .semantics { contentDescription = contentDescriptionText }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    currentOnFractionChange((offset.x / w).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        currentOnFractionChange((offset.x / w).coerceIn(0f, 1f))
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        currentOnFractionChange((change.position.x / w).coerceIn(0f, 1f))
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val h = if (isDragging) (trackHeightDp + 1f).dp.toPx() else trackHeightDp.dp.toPx()
            val cy = size.height / 2f
            val padX = 9.dp.toPx()
            val trackW = (size.width - padX * 2f).coerceAtLeast(1f)
            val corner = CornerRadius(h / 2f, h / 2f)

            // Background track (#292E38)
            drawRoundRect(
                color = TrackBg,
                topLeft = Offset(padX, cy - h / 2f),
                size = Size(trackW, h),
                cornerRadius = corner
            )

            // Center neutral tick (50%, #525968)
            val tickW = 2.dp.toPx()
            val tickH = 12.dp.toPx()
            val centerX = padX + trackW * 0.5f
            drawRoundRect(
                color = CenterTick,
                topLeft = Offset(centerX - tickW / 2f, cy - tickH / 2f),
                size = Size(tickW, tickH),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )

            // Center-origin accent fill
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

            // 17dp dot thumb with 2.5dp white ring
            val outerR = 8.5.dp.toPx() * thumbScale
            val borderW = 2.5.dp.toPx()
            drawCircle(
                color = Color.White,
                radius = outerR,
                center = Offset(thumbX, cy)
            )
            drawCircle(
                color = thumbColor,
                radius = (outerR - borderW).coerceAtLeast(1f),
                center = Offset(thumbX, cy)
            )
        }
    }
}

/**
 * Left-origin sleek slider matching Solid Dark styling for Wet/Dry/Room & Bass Boost controls.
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

    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.18f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "uniSliderThumbScale"
    )
    val accent = LocalAppAccent.current
    val thumbColor = if (isDragging) accent.hover else accent.primary
    val clamped = fraction.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(48.dp)
            .testTag(testTagName)
            .semantics { contentDescription = contentDescriptionText }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    currentOnFractionChange((offset.x / w).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        currentOnFractionChange((offset.x / w).coerceIn(0f, 1f))
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        currentOnFractionChange((change.position.x / w).coerceIn(0f, 1f))
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val h = if (isDragging) (trackHeightDp + 1f).dp.toPx() else trackHeightDp.dp.toPx()
            val cy = size.height / 2f
            val padX = 9.dp.toPx()
            val trackW = (size.width - padX * 2f).coerceAtLeast(1f)
            val corner = CornerRadius(h / 2f, h / 2f)

            drawRoundRect(
                color = TrackBg,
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
            val outerR = 7.5.dp.toPx() * thumbScale
            val borderW = 2.2.dp.toPx()
            drawCircle(
                color = Color.White,
                radius = outerR,
                center = Offset(thumbX, cy)
            )
            drawCircle(
                color = thumbColor,
                radius = (outerR - borderW).coerceAtLeast(1f),
                center = Offset(thumbX, cy)
            )
        }
    }
}

/**
 * Audio playback seekbar matching .seekbar-wrap with white-ringed thumb dot in the Solid Dark UI.
 */
@Composable
fun AudioSeekbar(
    progress: Float,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    val currentOnPreview by rememberUpdatedState(onSeekPreview)
    val currentOnCommit by rememberUpdatedState(onSeekCommit)

    val displayed = if (isDragging) dragFraction else progress.coerceIn(0f, 1f)
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.18f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "seekThumbScale"
    )
    val accent = LocalAppAccent.current
    val thumbColor = if (isDragging) accent.hover else accent.primary

    Box(
        modifier = modifier
            .height(48.dp)
            .testTag("audio_seekbar")
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val f = (offset.x / w).coerceIn(0f, 1f)
                    currentOnCommit(f)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        dragFraction = (offset.x / w).coerceIn(0f, 1f)
                        currentOnPreview(dragFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        dragFraction = (change.position.x / w).coerceIn(0f, 1f)
                        currentOnPreview(dragFraction)
                    },
                    onDragEnd = {
                        isDragging = false
                        currentOnCommit(dragFraction)
                    },
                    onDragCancel = { isDragging = false }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val h = 6.dp.toPx()
            val cy = size.height / 2f
            val padX = 9.dp.toPx()
            val trackW = (size.width - padX * 2f).coerceAtLeast(1f)
            val corner = CornerRadius(h / 2f, h / 2f)

            drawRoundRect(
                color = TrackBg,
                topLeft = Offset(padX, cy - h / 2f),
                size = Size(trackW, h),
                cornerRadius = corner
            )

            val fillW = trackW * displayed
            if (fillW > 0.5f) {
                drawRoundRect(
                    color = accent.primary,
                    topLeft = Offset(padX, cy - h / 2f),
                    size = Size(fillW, h),
                    cornerRadius = corner
                )
            }

            val thumbX = padX + fillW
            val outerR = 8.5.dp.toPx() * thumbScale
            val borderW = 2.5.dp.toPx()
            drawCircle(
                color = Color.White,
                radius = outerR,
                center = Offset(thumbX, cy)
            )
            drawCircle(
                color = thumbColor,
                radius = (outerR - borderW).coerceAtLeast(1f),
                center = Offset(thumbX, cy)
            )
        }
    }
}

/**
 * Solid pill Reverb toggle switch matching .reverb-switch (52dp x 30dp, CircleShape, 20dp knob).
 */
@Composable
fun ReverbSquareSwitch(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    val bgColor by animateColorAsState(
        targetValue = if (checked) accent.primary else TrackBg,
        label = "reverbBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) accent.primary else ReverbSwitchBorder,
        label = "reverbBorder"
    )
    val knobColor by animateColorAsState(
        targetValue = if (checked) BgMain else TextSubtle,
        label = "reverbKnob"
    )
    val knobOffset by animateDpAsState(
        targetValue = if (checked) 27.dp else 5.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "reverbKnobOffset"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag("reverb_toggle_switch")
            .semantics { contentDescription = "Toggle Reverb" }
            .clickable(
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 26.dp, color = accent.primary.copy(alpha = 0.35f)),
                onClick = onCheckedChange
            )
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 52.dp, height = 30.dp)
                .clip(CircleShape)
                .background(bgColor)
                .border(2.dp, borderColor, CircleShape),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = knobOffset)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(knobColor)
            )
        }
    }
}

/**
 * Icon button with 48dp minimum touch target, optional solid circular inner background (.circle-btn),
 * and optional press-and-hold repeat.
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
    val accent = LocalAppAccent.current
    val scope = rememberCoroutineScope()
    val currentOnClick by rememberUpdatedState(onClick)
    val clipShape = if (visualCircleSize != null) CircleShape else RoundedCornerShape(14.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isClickablePressed by interactionSource.collectIsPressedAsState()
    var isHoldPressed by remember { mutableStateOf(false) }
    val isPressed = isClickablePressed || isHoldPressed
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "iconBtnPressScale"
    )
    val pressGlowAlpha by animateFloatAsState(
        targetValue = if (isPressed) 0.14f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "iconBtnPressGlow"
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
                            Modifier.border(1.dp, visualCircleBorderColor, CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .drawWithContent {
                        drawContent()
                        if (pressGlowAlpha > 0.002f) {
                            drawRect(accent.primary.copy(alpha = pressGlowAlpha))
                        }
                    },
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
                indication = ripple(bounded = true, color = accent.primary.copy(alpha = 0.34f)),
                onClick = onClick
            ),
            contentAlignment = Alignment.Center
        ) {
            innerContent()
        }
    }
}

/**
 * Album artwork thumbnail with per-song embedded artwork extraction (keyed by trackUri),
 * smooth Coil crossfade, and branded MusicNote fallback.
 */
@Composable
fun TrackArtworkBox(
    albumArtUri: String?,
    iconTint: Color,
    boxSize: Dp,
    cornerRadius: Dp = 12.dp,
    iconSize: Dp = 18.dp,
    shape: Shape = RoundedCornerShape(cornerRadius),
    backgroundColor: Color = SurfaceIcon,
    trackUri: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val customLoader = remember(context) { TrackArtworkLoader.get(context) }
    val hasTrackUri = !trackUri.isNullOrBlank()
    val hasFallbackArt = !albumArtUri.isNullOrBlank()

    Box(
        modifier = modifier
            .size(boxSize)
            .clip(shape)
            .background(backgroundColor),
        contentAlignment = Alignment.Center
    ) {
        MusicNoteBoxIcon(color = iconTint, size = iconSize)
        if (hasTrackUri) {
            coil.compose.AsyncImage(
                model = coil.request.ImageRequest.Builder(context)
                    .data(TrackArtworkRequest(trackUri = trackUri, fallbackAlbumArtUri = albumArtUri))
                    .crossfade(true)
                    .build(),
                imageLoader = customLoader,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (hasFallbackArt) {
            coil.compose.AsyncImage(
                model = coil.request.ImageRequest.Builder(context)
                    .data(albumArtUri)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
