package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.shadow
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
import com.example.ui.theme.CenterTick
import com.example.ui.theme.LocalAppAccent
import com.example.ui.theme.SurfaceIcon
import com.example.ui.theme.SwitchTrackOff
import com.example.ui.theme.TrackBg
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

/**
 * Apple Music-style slim translucent capsule center-origin slider that thickens smoothly on drag.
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

    val heightScale by animateFloatAsState(
        targetValue = if (isDragging) 1.55f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "sliderHeightScale"
    )
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.15f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "sliderThumbScale"
    )
    val accent = LocalAppAccent.current
    val clamped = fraction.coerceIn(0f, 1f)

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
            val h = (trackHeightDp.coerceIn(3f, 8f) * heightScale).dp.toPx()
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

            // Subtle neutral center tick (50%)
            val tickW = 2.dp.toPx()
            val tickH = (h + 6.dp.toPx()).coerceAtLeast(12.dp.toPx())
            val centerX = padX + trackW * 0.5f
            drawRoundRect(
                color = CenterTick,
                topLeft = Offset(centerX - tickW / 2f, cy - tickH / 2f),
                size = Size(tickW, tickH),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )

            // Center-origin fill in luminous white / accent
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

            // Tactile white iOS UISlider knob with soft elevation halo
            val outerR = (10.dp * thumbScale).toPx()
            drawCircle(
                color = Color.Black.copy(alpha = 0.28f),
                radius = outerR + 1.5.dp.toPx(),
                center = Offset(thumbX, cy + 1.dp.toPx())
            )
            drawCircle(
                color = Color.White,
                radius = outerR,
                center = Offset(thumbX, cy)
            )
        }
    }
}

/**
 * Apple Music-style unipolar translucent capsule slider for Reverb mix & EQ boost.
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

    val heightScale by animateFloatAsState(
        targetValue = if (isDragging) 1.55f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "uniSliderHeightScale"
    )
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.15f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "uniSliderThumbScale"
    )
    val accent = LocalAppAccent.current
    val clamped = fraction.coerceIn(0f, 1f)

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
            val h = (trackHeightDp.coerceIn(3f, 8f) * heightScale).dp.toPx()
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
            val outerR = (9.5.dp * thumbScale).toPx()
            drawCircle(
                color = Color.Black.copy(alpha = 0.28f),
                radius = outerR + 1.5.dp.toPx(),
                center = Offset(thumbX, cy + 1.dp.toPx())
            )
            drawCircle(
                color = Color.White,
                radius = outerR,
                center = Offset(thumbX, cy)
            )
        }
    }
}

/**
 * Iconic Apple Music playback scrubber: slim frosted capsule bar that swells gently on touch/drag
 * with a clean glowing white progress fill.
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

    val displayed = if (isDragging) dragFraction else progress.coerceIn(0f, 1f)
    val trackHeightDp by animateDpAsState(
        targetValue = if (isDragging) 12.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "appleSeekHeight"
    )
    val activeFillColor by animateColorAsState(
        targetValue = if (isDragging) Color.White else Color.White.copy(alpha = 0.86f),
        label = "appleSeekFill"
    )

    Box(
        modifier = modifier
            .height(36.dp)
            .testTag("audio_seekbar")
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val trackW = size.width.toFloat().coerceAtLeast(1f)
                    val f = (offset.x / trackW).coerceIn(0f, 1f)
                    currentOnCommit(f)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val trackW = size.width.toFloat().coerceAtLeast(1f)
                        dragFraction = (offset.x / trackW).coerceIn(0f, 1f)
                        currentOnPreview(dragFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val trackW = size.width.toFloat().coerceAtLeast(1f)
                        dragFraction = (change.position.x / trackW).coerceIn(0f, 1f)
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
            val h = trackHeightDp.toPx()
            val cy = size.height / 2f
            val trackW = size.width.coerceAtLeast(1f)
            val corner = CornerRadius(h / 2f, h / 2f)

            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset(0f, cy - h / 2f),
                size = Size(trackW, h),
                cornerRadius = corner
            )

            val fillW = (trackW * displayed).coerceAtLeast(if (displayed > 0.002f) h else 0f)
            if (fillW > 0.5f) {
                drawRoundRect(
                    color = activeFillColor,
                    topLeft = Offset(0f, cy - h / 2f),
                    size = Size(fillW.coerceAtMost(trackW), h),
                    cornerRadius = corner
                )
            }
        }
    }
}

/**
 * Authentic iOS-style pill toggle switch (white thumb, accent ON track, muted charcoal OFF track).
 */
@Composable
fun ReverbSquareSwitch(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAppAccent.current
    val bgColor by animateColorAsState(
        targetValue = if (checked) accent.primary else SwitchTrackOff,
        label = "reverbBg"
    )
    val knobOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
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
                indication = null,
                onClick = onCheckedChange
            )
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 51.dp, height = 31.dp)
                .clip(CircleShape)
                .background(bgColor),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = knobOffset)
                    .size(27.dp)
                    .shadow(
                        elevation = 3.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = 0.35f),
                        spotColor = Color.Black.copy(alpha = 0.35f)
                    )
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

/**
 * Icon button with 48dp minimum touch target, optional frosted circular inner background,
 * and tactile Apple-style micro-scale press response.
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
                    .background(visualCircleColor),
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
 * smooth Coil crossfade, optional high-res hero decoding, and branded MusicNote fallback.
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
