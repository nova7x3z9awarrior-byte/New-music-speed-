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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * SF Symbols-inspired iOS icon set with optical stroke weights, smooth rounded caps/joins,
 * and Apple Music proportions — zero external icon-font overhead.
 */
object AppVectors {

    private fun icon(
        name: String,
        autoMirror: Boolean = false,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror
    ).apply(block).build()

    private val ink = SolidColor(Color.Black)

    // SF: chevron.left
    val ArrowBack: ImageVector by lazy {
        icon("ChevronLeft", autoMirror = true) {
            path(
                stroke = ink,
                strokeLineWidth = 2.15f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 4.5f)
                lineTo(7.5f, 12f)
                lineTo(15f, 19.5f)
            }
        }
    }

    // SF: checkmark
    val Check: ImageVector by lazy {
        icon("Checkmark") {
            path(
                stroke = ink,
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 12.7f)
                lineTo(9.4f, 17.6f)
                lineTo(19.5f, 6.4f)
            }
        }
    }

    // SF: star.fill (Apple Music iOS Favorite)
    val Favorite: ImageVector by lazy {
        icon("StarFill") {
            path(
                fill = ink,
                stroke = ink,
                strokeLineWidth = 1.2f,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 2.8f)
                lineTo(14.78f, 8.48f)
                lineTo(21.05f, 9.38f)
                lineTo(16.52f, 13.78f)
                lineTo(17.59f, 20.02f)
                lineTo(12f, 17.08f)
                lineTo(6.41f, 20.02f)
                lineTo(7.48f, 13.78f)
                lineTo(2.95f, 9.38f)
                lineTo(9.22f, 8.48f)
                close()
            }
        }
    }

    // SF: star (Apple Music iOS Favorite outline)
    val FavoriteBorder: ImageVector by lazy {
        icon("StarOutline") {
            path(
                stroke = ink,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.0f)
                lineTo(14.7f, 8.52f)
                lineTo(20.8f, 9.4f)
                lineTo(16.4f, 13.68f)
                lineTo(17.44f, 19.75f)
                lineTo(12f, 16.88f)
                lineTo(6.56f, 19.75f)
                lineTo(7.6f, 13.68f)
                lineTo(3.2f, 9.4f)
                lineTo(9.3f, 8.52f)
                close()
            }
        }
    }

    // SF: xmark
    val Close: ImageVector by lazy {
        icon("Xmark") {
            path(
                stroke = ink,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(6.2f, 6.2f); lineTo(17.8f, 17.8f)
                moveTo(17.8f, 6.2f); lineTo(6.2f, 17.8f)
            }
        }
    }

    // SF: chevron.up
    val KeyboardArrowUp: ImageVector by lazy {
        icon("ChevronUp") {
            path(
                stroke = ink,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 15f)
                lineTo(12f, 9f)
                lineTo(18f, 15f)
            }
        }
    }

    // SF: chevron.down
    val KeyboardArrowDown: ImageVector by lazy {
        icon("ChevronDown") {
            path(
                stroke = ink,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 9f)
                lineTo(12f, 15f)
                lineTo(18f, 9f)
            }
        }
    }

    // SF: play.fill (rounded corners)
    val PlayArrow: ImageVector by lazy {
        icon("PlayFill") {
            path(fill = ink) {
                moveTo(7.4f, 4.9f)
                curveTo(7.4f, 3.85f, 8.55f, 3.22f, 9.45f, 3.78f)
                lineTo(19.65f, 10.88f)
                curveTo(20.42f, 11.42f, 20.42f, 12.58f, 19.65f, 13.12f)
                lineTo(9.45f, 20.22f)
                curveTo(8.55f, 20.78f, 7.4f, 20.15f, 7.4f, 19.1f)
                close()
            }
        }
    }

    // SF: arrow.up.arrow.down
    val Sort: ImageVector by lazy {
        icon("ArrowUpArrowDown") {
            path(
                stroke = ink,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8f, 19f); lineTo(8f, 5f)
                moveTo(4.6f, 8.4f); lineTo(8f, 5f); lineTo(11.4f, 8.4f)
                moveTo(16f, 5f); lineTo(16f, 19f)
                moveTo(12.6f, 15.6f); lineTo(16f, 19f); lineTo(19.4f, 15.6f)
            }
        }
    }

    // SF: shuffle (smooth S-curve crossing arrows)
    val Shuffle: ImageVector by lazy {
        icon("Shuffle") {
            path(
                stroke = ink,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Upper-right curve
                moveTo(3.5f, 16.8f)
                lineTo(6.2f, 16.8f)
                curveTo(9.5f, 16.8f, 11.2f, 12f, 11.9f, 10.6f)
                curveTo(12.7f, 9f, 14.2f, 7.2f, 17.5f, 7.2f)
                lineTo(20.2f, 7.2f)
                // Upper arrowhead
                moveTo(17.6f, 4.4f); lineTo(20.5f, 7.2f); lineTo(17.6f, 10f)
                // Lower-right curve
                moveTo(3.5f, 7.2f)
                lineTo(6.2f, 7.2f)
                curveTo(8.1f, 7.2f, 9.4f, 8.3f, 10.3f, 9.8f)
                moveTo(13.6f, 14.2f)
                curveTo(14.6f, 15.7f, 15.9f, 16.8f, 17.5f, 16.8f)
                lineTo(20.2f, 16.8f)
                // Lower arrowhead
                moveTo(17.6f, 14f); lineTo(20.5f, 16.8f); lineTo(17.6f, 19.6f)
            }
        }
    }

    // SF: rectangle.stack (Apple Music Library outline)
    val LibraryMusic: ImageVector by lazy {
        icon("RectangleStack") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7.5f, 3.2f); lineTo(16.5f, 3.2f)
                moveTo(5.2f, 6.2f); lineTo(18.8f, 6.2f)
                moveTo(5.4f, 9.2f)
                lineTo(18.6f, 9.2f)
                curveTo(19.9f, 9.2f, 20.8f, 10.1f, 20.8f, 11.4f)
                lineTo(20.8f, 18.4f)
                curveTo(20.8f, 19.7f, 19.9f, 20.6f, 18.6f, 20.6f)
                lineTo(5.4f, 20.6f)
                curveTo(4.1f, 20.6f, 3.2f, 19.7f, 3.2f, 18.4f)
                lineTo(3.2f, 11.4f)
                curveTo(3.2f, 10.1f, 4.1f, 9.2f, 5.4f, 9.2f)
                close()
            }
        }
    }

    // SF: rectangle.stack.fill (Apple Music Library active tab)
    val LibraryMusicFilled: ImageVector by lazy {
        icon("RectangleStackFill") {
            path(
                stroke = ink,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(7.5f, 3.4f); lineTo(16.5f, 3.4f)
                moveTo(5.2f, 6.3f); lineTo(18.8f, 6.3f)
            }
            path(fill = ink) {
                moveTo(5.4f, 8.8f)
                lineTo(18.6f, 8.8f)
                curveTo(20.1f, 8.8f, 21.1f, 9.8f, 21.1f, 11.3f)
                lineTo(21.1f, 18.5f)
                curveTo(21.1f, 20f, 20.1f, 21f, 18.6f, 21f)
                lineTo(5.4f, 21f)
                curveTo(3.9f, 21f, 2.9f, 20f, 2.9f, 18.5f)
                lineTo(2.9f, 11.3f)
                curveTo(2.9f, 9.8f, 3.9f, 8.8f, 5.4f, 8.8f)
                close()
            }
        }
    }

    // SF: folder
    val Folder: ImageVector by lazy {
        icon("Folder") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 7.6f)
                curveTo(3f, 6.1f, 4.1f, 5f, 5.6f, 5f)
                lineTo(8.7f, 5f)
                curveTo(9.4f, 5f, 10f, 5.3f, 10.4f, 5.8f)
                lineTo(11.6f, 7.3f)
                lineTo(18.4f, 7.3f)
                curveTo(19.9f, 7.3f, 21f, 8.4f, 21f, 9.9f)
                lineTo(21f, 17.2f)
                curveTo(21f, 18.7f, 19.9f, 19.8f, 18.4f, 19.8f)
                lineTo(5.6f, 19.8f)
                curveTo(4.1f, 19.8f, 3f, 18.7f, 3f, 17.2f)
                close()
            }
        }
    }

    // SF: folder.fill
    val FolderFilled: ImageVector by lazy {
        icon("FolderFill") {
            path(fill = ink) {
                moveTo(2.6f, 7.4f)
                curveTo(2.6f, 5.8f, 3.8f, 4.6f, 5.4f, 4.6f)
                lineTo(8.8f, 4.6f)
                curveTo(9.6f, 4.6f, 10.3f, 4.95f, 10.8f, 5.55f)
                lineTo(12.1f, 7.1f)
                lineTo(18.6f, 7.1f)
                curveTo(20.2f, 7.1f, 21.4f, 8.3f, 21.4f, 9.9f)
                lineTo(21.4f, 17.4f)
                curveTo(21.4f, 19f, 20.2f, 20.2f, 18.6f, 20.2f)
                lineTo(5.4f, 20.2f)
                curveTo(3.8f, 20.2f, 2.6f, 19f, 2.6f, 17.4f)
                close()
            }
        }
    }

    // SF: folder.badge.plus
    val CreateNewFolder: ImageVector by lazy {
        icon("FolderBadgePlus") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(13.2f, 19.6f)
                lineTo(5.6f, 19.6f)
                curveTo(4.1f, 19.6f, 3f, 18.5f, 3f, 17f)
                lineTo(3f, 7.6f)
                curveTo(3f, 6.1f, 4.1f, 5f, 5.6f, 5f)
                lineTo(8.7f, 5f)
                curveTo(9.4f, 5f, 10f, 5.3f, 10.4f, 5.8f)
                lineTo(11.6f, 7.3f)
                lineTo(18.4f, 7.3f)
                curveTo(19.9f, 7.3f, 21f, 8.4f, 21f, 9.9f)
                lineTo(21f, 13.2f)
                moveTo(18f, 14.5f); lineTo(18f, 20.5f)
                moveTo(15f, 17.5f); lineTo(21f, 17.5f)
            }
        }
    }

    // SF: music.note.list
    val PlaylistPlay: ImageVector by lazy {
        icon("MusicNoteList") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3.5f, 6.5f); lineTo(13.5f, 6.5f)
                moveTo(3.5f, 11.5f); lineTo(11.8f, 11.5f)
                moveTo(3.5f, 16.5f); lineTo(9.8f, 16.5f)
                moveTo(17f, 16.8f); lineTo(17f, 6.2f); lineTo(20.6f, 5.1f)
            }
            path(fill = ink) {
                moveTo(15.0f, 18.8f)
                curveTo(13.6f, 18.8f, 12.6f, 17.8f, 12.7f, 16.6f)
                curveTo(12.8f, 15.3f, 14.0f, 14.4f, 15.4f, 14.4f)
                curveTo(16.6f, 14.4f, 17.5f, 15.1f, 17.5f, 16.2f)
                curveTo(17.5f, 17.6f, 16.4f, 18.8f, 15.0f, 18.8f)
                close()
            }
        }
    }

    // SF: music.note.list (filled active tab variant)
    val PlaylistPlayFilled: ImageVector by lazy {
        icon("MusicNoteListFilled") {
            path(
                stroke = ink,
                strokeLineWidth = 2.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3.5f, 6.5f); lineTo(13.5f, 6.5f)
                moveTo(3.5f, 11.5f); lineTo(11.6f, 11.5f)
                moveTo(3.5f, 16.5f); lineTo(9.4f, 16.5f)
                moveTo(17.0f, 16.8f); lineTo(17.0f, 6.0f); lineTo(20.9f, 4.9f)
            }
            path(fill = ink) {
                moveTo(14.8f, 19.3f)
                curveTo(13.2f, 19.3f, 12.1f, 18.2f, 12.2f, 16.7f)
                curveTo(12.3f, 15.1f, 13.7f, 14.1f, 15.4f, 14.1f)
                curveTo(16.8f, 14.1f, 17.9f, 15.0f, 17.9f, 16.3f)
                curveTo(17.9f, 17.9f, 16.5f, 19.3f, 14.8f, 19.3f)
                close()
            }
        }
    }

    // SF: text.badge.plus
    val PlaylistAdd: ImageVector by lazy {
        icon("TextBadgePlus") {
            path(
                stroke = ink,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(3.5f, 6.5f); lineTo(18.5f, 6.5f)
                moveTo(3.5f, 11.5f); lineTo(14.5f, 11.5f)
                moveTo(3.5f, 16.5f); lineTo(11f, 16.5f)
                moveTo(17.5f, 13.5f); lineTo(17.5f, 19.5f)
                moveTo(14.5f, 16.5f); lineTo(20.5f, 16.5f)
            }
        }
    }

    // SF: list.bullet (Apple Music Playing Next)
    val QueueMusic: ImageVector by lazy {
        icon("ListBullet") {
            path(fill = ink) {
                moveTo(4.3f, 7.2f); curveTo(3.6f, 7.2f, 3f, 6.6f, 3f, 5.9f)
                curveTo(3f, 5.2f, 3.6f, 4.6f, 4.3f, 4.6f)
                curveTo(5f, 4.6f, 5.6f, 5.2f, 5.6f, 5.9f)
                curveTo(5.6f, 6.6f, 5f, 7.2f, 4.3f, 7.2f); close()
                moveTo(4.3f, 13.3f); curveTo(3.6f, 13.3f, 3f, 12.7f, 3f, 12f)
                curveTo(3f, 11.3f, 3.6f, 10.7f, 4.3f, 10.7f)
                curveTo(5f, 10.7f, 5.6f, 11.3f, 5.6f, 12f)
                curveTo(5.6f, 12.7f, 5f, 13.3f, 4.3f, 13.3f); close()
                moveTo(4.3f, 19.4f); curveTo(3.6f, 19.4f, 3f, 18.8f, 3f, 18.1f)
                curveTo(3f, 17.4f, 3.6f, 16.8f, 4.3f, 16.8f)
                curveTo(5f, 16.8f, 5.6f, 17.4f, 5.6f, 18.1f)
                curveTo(5.6f, 18.8f, 5f, 19.4f, 4.3f, 19.4f); close()
            }
            path(
                stroke = ink,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(8.5f, 5.9f); lineTo(20.5f, 5.9f)
                moveTo(8.5f, 12f); lineTo(20.5f, 12f)
                moveTo(8.5f, 18.1f); lineTo(20.5f, 18.1f)
            }
        }
    }

    // SF: waveform
    val AudioFile: ImageVector by lazy {
        icon("Waveform") {
            path(
                stroke = ink,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(4f, 10.5f); lineTo(4f, 13.5f)
                moveTo(8f, 7f); lineTo(8f, 17f)
                moveTo(12f, 4f); lineTo(12f, 20f)
                moveTo(16f, 7.8f); lineTo(16f, 16.2f)
                moveTo(20f, 10.5f); lineTo(20f, 13.5f)
            }
        }
    }

    // SF: arrow.clockwise
    val Refresh: ImageVector by lazy {
        icon("ArrowClockwise") {
            path(
                stroke = ink,
                strokeLineWidth = 1.95f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(18.6f, 8.2f)
                curveTo(17.2f, 5.8f, 14.8f, 4.3f, 12f, 4.3f)
                curveTo(7.75f, 4.3f, 4.3f, 7.75f, 4.3f, 12f)
                curveTo(4.3f, 16.25f, 7.75f, 19.7f, 12f, 19.7f)
                curveTo(15.6f, 19.7f, 18.6f, 17.2f, 19.45f, 13.85f)
                moveTo(19.2f, 4.4f); lineTo(19.2f, 8.6f); lineTo(15f, 8.6f)
            }
        }
    }

    // SF: arrow.counterclockwise
    val RestartAlt: ImageVector by lazy {
        icon("ArrowCounterclockwise") {
            path(
                stroke = ink,
                strokeLineWidth = 1.95f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.4f, 8.2f)
                curveTo(6.8f, 5.8f, 9.2f, 4.3f, 12f, 4.3f)
                curveTo(16.25f, 4.3f, 19.7f, 7.75f, 19.7f, 12f)
                curveTo(19.7f, 16.25f, 16.25f, 19.7f, 12f, 19.7f)
                curveTo(8.4f, 19.7f, 5.4f, 17.2f, 4.55f, 13.85f)
                moveTo(4.8f, 4.4f); lineTo(4.8f, 8.6f); lineTo(9f, 8.6f)
            }
        }
    }

    // SF: gearshape
    val Settings: ImageVector by lazy {
        icon("Gearshape") {
            path(
                stroke = ink,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(10.3f, 3.6f)
                curveTo(10.5f, 2.8f, 11.2f, 2.3f, 12f, 2.3f)
                curveTo(12.8f, 2.3f, 13.5f, 2.8f, 13.7f, 3.6f)
                lineTo(14.1f, 4.9f)
                curveTo(14.7f, 5.1f, 15.2f, 5.4f, 15.7f, 5.8f)
                lineTo(17f, 5.3f)
                curveTo(17.8f, 5f, 18.7f, 5.3f, 19.1f, 6f)
                curveTo(19.5f, 6.7f, 19.4f, 7.6f, 18.8f, 8.2f)
                lineTo(17.8f, 9.1f)
                curveTo(18f, 9.7f, 18.1f, 10.3f, 18.1f, 10.9f)
                lineTo(19.4f, 11.3f)
                curveTo(20.2f, 11.5f, 20.8f, 12.2f, 20.8f, 13f)
                curveTo(20.8f, 13.8f, 20.2f, 14.5f, 19.4f, 14.7f)
                lineTo(18.1f, 15.1f)
                curveTo(17.9f, 15.7f, 17.6f, 16.2f, 17.2f, 16.7f)
                lineTo(17.7f, 18f)
                curveTo(18f, 18.8f, 17.7f, 19.7f, 17f, 20.1f)
                curveTo(16.3f, 20.5f, 15.4f, 20.4f, 14.8f, 19.8f)
                lineTo(13.9f, 18.8f)
                curveTo(13.3f, 19f, 12.7f, 19.1f, 12f, 19.1f)
                curveTo(11.3f, 19.1f, 10.7f, 19f, 10.1f, 18.8f)
                lineTo(9.2f, 19.8f)
                curveTo(8.6f, 20.4f, 7.7f, 20.5f, 7f, 20.1f)
                curveTo(6.3f, 19.7f, 6f, 18.8f, 6.3f, 18f)
                lineTo(6.8f, 16.7f)
                curveTo(6.4f, 16.2f, 6.1f, 15.7f, 5.9f, 15.1f)
                lineTo(4.6f, 14.7f)
                curveTo(3.8f, 14.5f, 3.2f, 13.8f, 3.2f, 13f)
                curveTo(3.2f, 12.2f, 3.8f, 11.5f, 4.6f, 11.3f)
                lineTo(5.9f, 10.9f)
                curveTo(5.9f, 10.3f, 6f, 9.7f, 6.2f, 9.1f)
                lineTo(5.2f, 8.2f)
                curveTo(4.6f, 7.6f, 4.5f, 6.7f, 4.9f, 6f)
                curveTo(5.3f, 5.3f, 6.2f, 5f, 7f, 5.3f)
                lineTo(8.3f, 5.8f)
                curveTo(8.8f, 5.4f, 9.3f, 5.1f, 9.9f, 4.9f)
                close()
            }
            path(
                stroke = ink,
                strokeLineWidth = 1.75f
            ) {
                moveTo(15f, 12f)
                curveTo(15f, 13.66f, 13.66f, 15f, 12f, 15f)
                curveTo(10.34f, 15f, 9f, 13.66f, 9f, 12f)
                curveTo(9f, 10.34f, 10.34f, 9f, 12f, 9f)
                curveTo(13.66f, 9f, 15f, 10.34f, 15f, 12f)
                close()
            }
        }
    }

    // SF: trash
    val DeleteOutline: ImageVector by lazy {
        icon("Trash") {
            path(
                stroke = ink,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 6.5f); lineTo(20f, 6.5f)
                moveTo(9f, 6.5f); lineTo(9f, 4.8f)
                curveTo(9f, 4f, 9.7f, 3.4f, 10.5f, 3.4f)
                lineTo(13.5f, 3.4f)
                curveTo(14.3f, 3.4f, 15f, 4f, 15f, 4.8f)
                lineTo(15f, 6.5f)
                moveTo(6.2f, 6.5f)
                lineTo(7.1f, 18.6f)
                curveTo(7.2f, 19.8f, 8.2f, 20.6f, 9.4f, 20.6f)
                lineTo(14.6f, 20.6f)
                curveTo(15.8f, 20.6f, 16.8f, 19.8f, 16.9f, 18.6f)
                lineTo(17.8f, 6.5f)
                moveTo(10.2f, 10.6f); lineTo(10.5f, 16.6f)
                moveTo(13.8f, 10.6f); lineTo(13.5f, 16.6f)
            }
        }
    }

    // SF: square.and.arrow.up (iconic iOS Share button!)
    val Share: ImageVector by lazy {
        icon("SquareAndArrowUp") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Arrow shaft & head
                moveTo(12f, 14.5f); lineTo(12f, 3.5f)
                moveTo(8.3f, 7.2f); lineTo(12f, 3.5f); lineTo(15.7f, 7.2f)
                // Open rounded square box
                moveTo(8.6f, 9.6f)
                lineTo(6.8f, 9.6f)
                curveTo(5.5f, 9.6f, 4.6f, 10.5f, 4.6f, 11.8f)
                lineTo(4.6f, 18.2f)
                curveTo(4.6f, 19.5f, 5.5f, 20.4f, 6.8f, 20.4f)
                lineTo(17.2f, 20.4f)
                curveTo(18.5f, 20.4f, 19.4f, 19.5f, 19.4f, 18.2f)
                lineTo(19.4f, 11.8f)
                curveTo(19.4f, 10.5f, 18.5f, 9.6f, 17.2f, 9.6f)
                lineTo(15.4f, 9.6f)
            }
        }
    }

    // SF: square.and.arrow.down
    val FileDownload: ImageVector by lazy {
        icon("SquareAndArrowDown") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.5f); lineTo(12f, 14.6f)
                moveTo(8.4f, 11f); lineTo(12f, 14.6f); lineTo(15.6f, 11f)
                moveTo(8.6f, 9.2f)
                lineTo(6.8f, 9.2f)
                curveTo(5.5f, 9.2f, 4.6f, 10.1f, 4.6f, 11.4f)
                lineTo(4.6f, 18.2f)
                curveTo(4.6f, 19.5f, 5.5f, 20.4f, 6.8f, 20.4f)
                lineTo(17.2f, 20.4f)
                curveTo(18.5f, 20.4f, 19.4f, 19.5f, 19.4f, 18.2f)
                lineTo(19.4f, 11.4f)
                curveTo(19.4f, 10.1f, 18.5f, 9.2f, 17.2f, 9.2f)
                lineTo(15.4f, 9.2f)
            }
        }
    }

    // SF: arrow.up.doc
    val FileUpload: ImageVector by lazy {
        icon("ArrowUpDoc") {
            path(
                stroke = ink,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7.4f, 3.5f)
                lineTo(13.6f, 3.5f)
                lineTo(18.6f, 8.5f)
                lineTo(18.6f, 18.4f)
                curveTo(18.6f, 19.6f, 17.7f, 20.5f, 16.5f, 20.5f)
                lineTo(7.4f, 20.5f)
                curveTo(6.2f, 20.5f, 5.4f, 19.6f, 5.4f, 18.4f)
                lineTo(5.4f, 5.6f)
                curveTo(5.4f, 4.4f, 6.2f, 3.5f, 7.4f, 3.5f)
                close()
                moveTo(13.4f, 3.8f); lineTo(13.4f, 8.6f); lineTo(18.3f, 8.6f)
                moveTo(12f, 16.8f); lineTo(12f, 11.2f)
                moveTo(9.4f, 13.8f); lineTo(12f, 11.2f); lineTo(14.6f, 13.8f)
            }
        }
    }

    // SF: info.circle
    val Info: ImageVector by lazy {
        icon("InfoCircle") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f
            ) {
                moveTo(20.6f, 12f)
                curveTo(20.6f, 16.75f, 16.75f, 20.6f, 12f, 20.6f)
                curveTo(7.25f, 20.6f, 3.4f, 16.75f, 3.4f, 12f)
                curveTo(3.4f, 7.25f, 7.25f, 3.4f, 12f, 3.4f)
                curveTo(16.75f, 3.4f, 20.6f, 7.25f, 20.6f, 12f)
                close()
            }
            path(
                stroke = ink,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 11.3f); lineTo(12f, 16.4f)
            }
            path(fill = ink) {
                moveTo(12f, 9.1f)
                curveTo(11.3f, 9.1f, 10.75f, 8.55f, 10.75f, 7.85f)
                curveTo(10.75f, 7.15f, 11.3f, 6.6f, 12f, 6.6f)
                curveTo(12.7f, 6.6f, 13.25f, 7.15f, 13.25f, 7.85f)
                curveTo(13.25f, 8.55f, 12.7f, 9.1f, 12f, 9.1f)
                close()
            }
        }
    }

    // SF: square.and.pencil
    val EditRename: ImageVector by lazy {
        icon("SquareAndPencil") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12.4f, 5f)
                lineTo(6.6f, 5f)
                curveTo(5.1f, 5f, 4f, 6.1f, 4f, 7.6f)
                lineTo(4f, 17.6f)
                curveTo(4f, 19.1f, 5.1f, 20.2f, 6.6f, 20.2f)
                lineTo(16.6f, 20.2f)
                curveTo(18.1f, 20.2f, 19.2f, 19.1f, 19.2f, 17.6f)
                lineTo(19.2f, 11.8f)
                moveTo(11f, 13.4f)
                lineTo(18.6f, 5.8f)
                curveTo(19.3f, 5.1f, 19.3f, 4f, 18.6f, 3.3f)
                curveTo(17.9f, 2.6f, 16.8f, 2.6f, 16.1f, 3.3f)
                lineTo(8.5f, 10.9f)
                lineTo(8f, 14f)
                close()
            }
        }
    }

    // SF: opticaldisc (Albums outline)
    val Album: ImageVector by lazy {
        icon("OpticalDisc") {
            path(stroke = ink, strokeLineWidth = 1.85f) {
                moveTo(20.8f, 12f)
                curveTo(20.8f, 16.86f, 16.86f, 20.8f, 12f, 20.8f)
                curveTo(7.14f, 20.8f, 3.2f, 16.86f, 3.2f, 12f)
                curveTo(3.2f, 7.14f, 7.14f, 3.2f, 12f, 3.2f)
                curveTo(16.86f, 3.2f, 20.8f, 7.14f, 20.8f, 12f)
                close()
                moveTo(15.2f, 12f)
                curveTo(15.2f, 13.77f, 13.77f, 15.2f, 12f, 15.2f)
                curveTo(10.23f, 15.2f, 8.8f, 13.77f, 8.8f, 12f)
                curveTo(8.8f, 10.23f, 10.23f, 8.8f, 12f, 8.8f)
                curveTo(13.77f, 8.8f, 15.2f, 10.23f, 15.2f, 12f)
                close()
            }
            path(fill = ink) {
                moveTo(13.2f, 12f)
                curveTo(13.2f, 12.66f, 12.66f, 13.2f, 12f, 13.2f)
                curveTo(11.34f, 13.2f, 10.8f, 12.66f, 10.8f, 12f)
                curveTo(10.8f, 11.34f, 11.34f, 10.8f, 12f, 10.8f)
                curveTo(12.66f, 10.8f, 13.2f, 11.34f, 13.2f, 12f)
                close()
            }
        }
    }

    // SF: opticaldisc.fill (Albums active tab)
    val AlbumFilled: ImageVector by lazy {
        icon("OpticalDiscFill") {
            path(
                fill = ink,
                pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            ) {
                moveTo(21.1f, 12f)
                curveTo(21.1f, 17.03f, 17.03f, 21.1f, 12f, 21.1f)
                curveTo(6.97f, 21.1f, 2.9f, 17.03f, 2.9f, 12f)
                curveTo(2.9f, 6.97f, 6.97f, 2.9f, 12f, 2.9f)
                curveTo(17.03f, 2.9f, 21.1f, 6.97f, 21.1f, 12f)
                close()
                moveTo(15.2f, 12f)
                curveTo(15.2f, 13.77f, 13.77f, 15.2f, 12f, 15.2f)
                curveTo(10.23f, 15.2f, 8.8f, 13.77f, 8.8f, 12f)
                curveTo(8.8f, 10.23f, 10.23f, 8.8f, 12f, 8.8f)
                curveTo(13.77f, 8.8f, 15.2f, 10.23f, 15.2f, 12f)
                close()
            }
            path(fill = ink) {
                moveTo(13.3f, 12f)
                curveTo(13.3f, 12.72f, 12.72f, 13.3f, 12f, 13.3f)
                curveTo(11.28f, 13.3f, 10.7f, 12.72f, 10.7f, 12f)
                curveTo(10.7f, 11.28f, 11.28f, 10.7f, 12f, 10.7f)
                curveTo(12.72f, 10.7f, 13.3f, 11.28f, 13.3f, 12f)
                close()
            }
        }
    }

    // SF: person.crop.circle (Artists outline)
    val Person: ImageVector by lazy {
        icon("PersonCircle") {
            path(stroke = ink, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
                moveTo(20.6f, 12f)
                curveTo(20.6f, 16.75f, 16.75f, 20.6f, 12f, 20.6f)
                curveTo(7.25f, 20.6f, 3.4f, 16.75f, 3.4f, 12f)
                curveTo(3.4f, 7.25f, 7.25f, 3.4f, 12f, 3.4f)
                curveTo(16.75f, 3.4f, 20.6f, 7.25f, 20.6f, 12f)
                close()
                moveTo(14.8f, 9.6f)
                curveTo(14.8f, 11.15f, 13.55f, 12.4f, 12f, 12.4f)
                curveTo(10.45f, 12.4f, 9.2f, 11.15f, 9.2f, 9.6f)
                curveTo(9.2f, 8.05f, 10.45f, 6.8f, 12f, 6.8f)
                curveTo(13.55f, 6.8f, 14.8f, 8.05f, 14.8f, 9.6f)
                close()
                moveTo(6.3f, 18.2f)
                curveTo(7.5f, 16.1f, 9.6f, 14.9f, 12f, 14.9f)
                curveTo(14.4f, 14.9f, 16.5f, 16.1f, 17.7f, 18.2f)
            }
        }
    }

    // SF: person.crop.circle.fill (Artists active tab)
    val PersonFilled: ImageVector by lazy {
        icon("PersonCircleFill") {
            path(
                fill = ink,
                pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            ) {
                moveTo(21.1f, 12f)
                curveTo(21.1f, 17.03f, 17.03f, 21.1f, 12f, 21.1f)
                curveTo(6.97f, 21.1f, 2.9f, 17.03f, 2.9f, 12f)
                curveTo(2.9f, 6.97f, 6.97f, 2.9f, 12f, 2.9f)
                curveTo(17.03f, 2.9f, 21.1f, 6.97f, 21.1f, 12f)
                close()
                moveTo(15.1f, 9.4f)
                curveTo(15.1f, 11.11f, 13.71f, 12.5f, 12f, 12.5f)
                curveTo(10.29f, 12.5f, 8.9f, 11.11f, 8.9f, 9.4f)
                curveTo(8.9f, 7.69f, 10.29f, 6.3f, 12f, 6.3f)
                curveTo(13.71f, 6.3f, 15.1f, 7.69f, 15.1f, 9.4f)
                close()
                moveTo(18.2f, 18.2f)
                curveTo(16.8f, 15.6f, 14.5f, 14.5f, 12f, 14.5f)
                curveTo(9.5f, 14.5f, 7.2f, 15.6f, 5.8f, 18.2f)
                curveTo(7.4f, 19.6f, 9.6f, 20.4f, 12f, 20.4f)
                curveTo(14.4f, 20.4f, 16.6f, 19.6f, 18.2f, 18.2f)
                close()
            }
        }
    }

    // SF: slider.horizontal.3 (signature iOS controls icon)
    val TuneEqualizer: ImageVector by lazy {
        icon("SliderHorizontal3") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(3.5f, 6.5f); lineTo(7.4f, 6.5f)
                moveTo(11.6f, 6.5f); lineTo(20.5f, 6.5f)
                moveTo(3.5f, 12f); lineTo(12.4f, 12f)
                moveTo(16.6f, 12f); lineTo(20.5f, 12f)
                moveTo(3.5f, 17.5f); lineTo(6.4f, 17.5f)
                moveTo(10.6f, 17.5f); lineTo(20.5f, 17.5f)
            }
            path(stroke = ink, strokeLineWidth = 1.85f) {
                // Knob 1
                moveTo(11.6f, 6.5f)
                curveTo(11.6f, 7.66f, 10.66f, 8.6f, 9.5f, 8.6f)
                curveTo(8.34f, 8.6f, 7.4f, 7.66f, 7.4f, 6.5f)
                curveTo(7.4f, 5.34f, 8.34f, 4.4f, 9.5f, 4.4f)
                curveTo(10.66f, 4.4f, 11.6f, 5.34f, 11.6f, 6.5f); close()
                // Knob 2
                moveTo(16.6f, 12f)
                curveTo(16.6f, 13.16f, 15.66f, 14.1f, 14.5f, 14.1f)
                curveTo(13.34f, 14.1f, 12.4f, 13.16f, 12.4f, 12f)
                curveTo(12.4f, 10.84f, 13.34f, 9.9f, 14.5f, 9.9f)
                curveTo(15.66f, 9.9f, 16.6f, 10.84f, 16.6f, 12f); close()
                // Knob 3
                moveTo(10.6f, 17.5f)
                curveTo(10.6f, 18.66f, 9.66f, 19.6f, 8.5f, 19.6f)
                curveTo(7.34f, 19.6f, 6.4f, 18.66f, 6.4f, 17.5f)
                curveTo(6.4f, 16.34f, 7.34f, 15.4f, 8.5f, 15.4f)
                curveTo(9.66f, 15.4f, 10.6f, 16.34f, 10.6f, 17.5f); close()
            }
        }
    }

    // SF: eye.slash
    val VisibilityOff: ImageVector by lazy {
        icon("EyeSlash") {
            path(
                stroke = ink,
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 4f); lineTo(20f, 20f)
                moveTo(9.8f, 6.3f)
                curveTo(10.5f, 6.1f, 11.2f, 6f, 12f, 6f)
                curveTo(16.6f, 6f, 20f, 9.5f, 21.3f, 12f)
                curveTo(20.6f, 13.3f, 19.4f, 14.9f, 17.7f, 16.1f)
                moveTo(14.5f, 17.5f)
                curveTo(13.7f, 17.8f, 12.9f, 18f, 12f, 18f)
                curveTo(7.4f, 18f, 4f, 14.5f, 2.7f, 12f)
                curveTo(3.5f, 10.4f, 4.9f, 8.7f, 6.9f, 7.4f)
                moveTo(9.9f, 9.9f)
                curveTo(9.4f, 10.5f, 9.1f, 11.2f, 9.1f, 12f)
                curveTo(9.1f, 13.6f, 10.4f, 14.9f, 12f, 14.9f)
                curveTo(12.8f, 14.9f, 13.5f, 14.6f, 14.1f, 14.1f)
            }
        }
    }

    // SF: eye
    val Visibility: ImageVector by lazy {
        icon("Eye") {
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(2.6f, 12f)
                curveTo(4f, 8.9f, 7.6f, 5.8f, 12f, 5.8f)
                curveTo(16.4f, 5.8f, 20f, 8.9f, 21.4f, 12f)
                curveTo(20f, 15.1f, 16.4f, 18.2f, 12f, 18.2f)
                curveTo(7.6f, 18.2f, 4f, 15.1f, 2.6f, 12f)
                close()
                moveTo(15f, 12f)
                curveTo(15f, 13.66f, 13.66f, 15f, 12f, 15f)
                curveTo(10.34f, 15f, 9f, 13.66f, 9f, 12f)
                curveTo(9f, 10.34f, 10.34f, 9f, 12f, 9f)
                curveTo(13.66f, 9f, 15f, 10.34f, 15f, 12f)
                close()
            }
        }
    }

    // SF: moon.fill (smooth Apple crescent moon)
    val Bedtime: ImageVector by lazy {
        icon("MoonFill") {
            path(fill = ink) {
                moveTo(19.9f, 14.9f)
                curveTo(18.7f, 15.4f, 17.4f, 15.7f, 16f, 15.7f)
                curveTo(10.6f, 15.7f, 6.3f, 11.4f, 6.3f, 6f)
                curveTo(6.3f, 4.9f, 6.5f, 3.8f, 6.9f, 2.8f)
                curveTo(3.9f, 4.4f, 2f, 7.6f, 2f, 11.3f)
                curveTo(2f, 16.8f, 6.5f, 21.2f, 12f, 21.2f)
                curveTo(15.6f, 21.2f, 18.7f, 19.3f, 20.5f, 16.4f)
                curveTo(20.9f, 15.7f, 20.6f, 14.6f, 19.9f, 14.9f)
                close()
            }
        }
    }
}

/**
 * Iconic Apple Music double-beamed note glyph (SF: music.note.2) used for tracks without embedded art.
 */
@Composable
fun MusicNoteBoxIcon(
    color: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f

        // Slanted top connecting beam
        val beam = Path().apply {
            moveTo(9.1f * s, 5.7f * s)
            lineTo(18.7f * s, 3.4f * s)
            cubicTo(19.35f * s, 3.25f * s, 19.9f * s, 3.72f * s, 19.9f * s, 4.38f * s)
            lineTo(19.9f * s, 7.2f * s)
            lineTo(9.1f * s, 9.8f * s)
            close()
        }
        drawPath(beam, color = color)

        // Left & right stems
        drawRoundRect(
            color = color,
            topLeft = Offset(9.1f * s, 6.4f * s),
            size = Size(1.9f * s, 11.4f * s),
            cornerRadius = CornerRadius(0.95f * s, 0.95f * s)
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(18.0f * s, 4.3f * s),
            size = Size(1.9f * s, 11.4f * s),
            cornerRadius = CornerRadius(0.95f * s, 0.95f * s)
        )

        // Tilted oval noteheads (signature Apple Music silhouette)
        rotate(degrees = -18f, pivot = Offset(7.4f * s, 17.6f * s)) {
            drawOval(
                color = color,
                topLeft = Offset(3.9f * s, 15.1f * s),
                size = Size(7.1f * s, 5.1f * s)
            )
        }
        rotate(degrees = -18f, pivot = Offset(16.3f * s, 15.6f * s)) {
            drawOval(
                color = color,
                topLeft = Offset(12.8f * s, 13.1f * s),
                size = Size(7.1f * s, 5.1f * s)
            )
        }
    }
}

/**
 * Authentic iOS horizontal ellipsis (•••, SF: ellipsis) replacing Android vertical 3-dots.
 */
@Composable
fun DiamondMoreIcon(
    color: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val r = 2.0f * s
        val xs = floatArrayOf(5.2f, 12f, 18.8f)
        for (cx in xs) {
            drawCircle(
                color = color,
                radius = r,
                center = Offset(cx * s, 12f * s)
            )
        }
    }
}

/**
 * Animated 3-bar equalizer indicator shown on the currently playing track artwork.
 */
@Composable
fun EqualizerBars(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "eqBars")
    val b1 by transition.animateFloat(
        initialValue = 0.32f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 360, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eq1"
    )
    val b2 by transition.animateFloat(
        initialValue = 0.32f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 360, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse,
            initialStartOffset = StartOffset(200, StartOffsetType.FastForward)
        ),
        label = "eq2"
    )
    val b3 by transition.animateFloat(
        initialValue = 0.32f,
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
        val radius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
        val scales = if (isPlaying) floatArrayOf(b1, b2, b3) else floatArrayOf(0.36f, 0.36f, 0.36f)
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

// SF: line.3.horizontal
@Composable
fun HamburgerMenuIcon(
    color: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 1.95f * s
        drawLine(color, Offset(4f * s, 6.8f * s), Offset(20f * s, 6.8f * s), sw, StrokeCap.Round)
        drawLine(color, Offset(4f * s, 12f * s), Offset(20f * s, 12f * s), sw, StrokeCap.Round)
        drawLine(color, Offset(4f * s, 17.2f * s), Offset(20f * s, 17.2f * s), sw, StrokeCap.Round)
    }
}

// SF: magnifyingglass
@Composable
fun SharpSearchIcon(
    color: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 1.95f * s
        drawCircle(
            color = color,
            radius = 6.7f * s,
            center = Offset(10.6f * s, 10.6f * s),
            style = Stroke(width = sw)
        )
        drawLine(
            color = color,
            start = Offset(15.6f * s, 15.6f * s),
            end = Offset(20.6f * s, 20.6f * s),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}

// SF: arrow.counterclockwise
@Composable
fun ResetCircleIcon(
    color: Color,
    size: Dp = 15.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 2.0f * s
        drawArc(
            color = color,
            startAngle = -140f,
            sweepAngle = 295f,
            useCenter = false,
            topLeft = Offset(3.8f * s, 3.8f * s),
            size = Size(16.4f * s, 16.4f * s),
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
        val head = Path().apply {
            moveTo(4.6f * s, 3.8f * s)
            lineTo(4.6f * s, 8.8f * s)
            lineTo(9.6f * s, 8.8f * s)
        }
        drawPath(head, color = color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

// SF: chevron.down
@Composable
fun SharpChevronDownIcon(
    color: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val path = Path().apply {
            moveTo(5.6f * s, 9f * s)
            lineTo(12f * s, 15.4f * s)
            lineTo(18.4f * s, 9f * s)
        }
        drawPath(path, color = color, style = Stroke(2.15f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

// SF: chevron.right
@Composable
fun SharpChevronRightIcon(
    color: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val path = Path().apply {
            moveTo(9.2f * s, 5.6f * s)
            lineTo(15.6f * s, 12f * s)
            lineTo(9.2f * s, 18.4f * s)
        }
        drawPath(path, color = color, style = Stroke(2.15f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

// SF: minus
@Composable
fun SharpMinusIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        drawLine(color, Offset(5f * s, 12f * s), Offset(19f * s, 12f * s), 2.15f * s, StrokeCap.Round)
    }
}

// SF: plus
@Composable
fun SharpPlusIcon(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val sw = 2.15f * s
        drawLine(color, Offset(12f * s, 5f * s), Offset(12f * s, 19f * s), sw, StrokeCap.Round)
        drawLine(color, Offset(5f * s, 12f * s), Offset(19f * s, 12f * s), sw, StrokeCap.Round)
    }
}

// SF: play.fill
@Composable
fun TransportPlayIcon(color: Color, size: Dp = 28.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val path = Path().apply {
            moveTo(7.4f * s, 4.9f * s)
            cubicTo(7.4f * s, 3.85f * s, 8.55f * s, 3.22f * s, 9.45f * s, 3.78f * s)
            lineTo(19.65f * s, 10.88f * s)
            cubicTo(20.42f * s, 11.42f * s, 20.42f * s, 12.58f * s, 19.65f * s, 13.12f * s)
            lineTo(9.45f * s, 20.22f * s)
            cubicTo(8.55f * s, 20.78f * s, 7.4f * s, 20.15f * s, 7.4f * s, 19.1f * s)
            close()
        }
        drawPath(path, color = color)
    }
}

// SF: pause.fill
@Composable
fun TransportPauseIcon(color: Color, size: Dp = 28.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val r = CornerRadius(1.9f * s, 1.9f * s)
        drawRoundRect(
            color = color,
            topLeft = Offset(5.9f * s, 4.4f * s),
            size = Size(4.6f * s, 15.2f * s),
            cornerRadius = r
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(13.5f * s, 4.4f * s),
            size = Size(4.6f * s, 15.2f * s),
            cornerRadius = r
        )
    }
}

// SF: repeat (authentic smooth rounded-corner iOS repeat glyph)
@Composable
fun TransportRepeatIcon(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val st = Stroke(1.95f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            // Top horizontal + left curve
            moveTo(3.6f * s, 10.8f * s)
            lineTo(3.6f * s, 9.6f * s)
            cubicTo(3.6f * s, 7.6f * s, 5.1f * s, 6.2f * s, 7.1f * s, 6.2f * s)
            lineTo(19.2f * s, 6.2f * s)
            // Top arrowhead
            moveTo(16.4f * s, 3.4f * s)
            lineTo(19.4f * s, 6.2f * s)
            lineTo(16.4f * s, 9.0f * s)

            // Bottom horizontal + right curve
            moveTo(20.4f * s, 13.2f * s)
            lineTo(20.4f * s, 14.4f * s)
            cubicTo(20.4f * s, 16.4f * s, 18.9f * s, 17.8f * s, 16.9f * s, 17.8f * s)
            lineTo(4.8f * s, 17.8f * s)
            // Bottom arrowhead
            moveTo(7.6f * s, 15.0f * s)
            lineTo(4.6f * s, 17.8f * s)
            lineTo(7.6f * s, 20.6f * s)
        }
        drawPath(p, color = color, style = st)
    }
}

// SF: backward.end.fill
@Composable
fun TransportPrevIcon(color: Color, size: Dp = 21.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        drawRoundRect(
            color = color,
            topLeft = Offset(4.8f * s, 5.2f * s),
            size = Size(2.6f * s, 13.6f * s),
            cornerRadius = CornerRadius(1.3f * s, 1.3f * s)
        )
        val tri = Path().apply {
            moveTo(18.6f * s, 5.9f * s)
            lineTo(9.4f * s, 11.35f * s)
            cubicTo(8.75f * s, 11.75f * s, 8.75f * s, 12.25f * s, 9.4f * s, 12.65f * s)
            lineTo(18.6f * s, 18.1f * s)
            cubicTo(19.3f * s, 18.5f * s, 19.8f * s, 18.1f * s, 19.8f * s, 17.3f * s)
            lineTo(19.8f * s, 6.7f * s)
            cubicTo(19.8f * s, 5.9f * s, 19.3f * s, 5.5f * s, 18.6f * s, 5.9f * s)
            close()
        }
        drawPath(tri, color = color)
    }
}

// SF: forward.end.fill
@Composable
fun TransportNextIcon(color: Color, size: Dp = 21.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val tri = Path().apply {
            moveTo(5.4f * s, 5.9f * s)
            lineTo(14.6f * s, 11.35f * s)
            cubicTo(15.25f * s, 11.75f * s, 15.25f * s, 12.25f * s, 14.6f * s, 12.65f * s)
            lineTo(5.4f * s, 18.1f * s)
            cubicTo(4.7f * s, 18.5f * s, 4.2f * s, 18.1f * s, 4.2f * s, 17.3f * s)
            lineTo(4.2f * s, 6.7f * s)
            cubicTo(4.2f * s, 5.9f * s, 4.7f * s, 5.5f * s, 5.4f * s, 5.9f * s)
            close()
        }
        drawPath(tri, color = color)
        drawRoundRect(
            color = color,
            topLeft = Offset(16.6f * s, 5.2f * s),
            size = Size(2.6f * s, 13.6f * s),
            cornerRadius = CornerRadius(1.3f * s, 1.3f * s)
        )
    }
}

// SF: backward.fill
@Composable
fun TransportRewindIcon(color: Color, size: Dp = 24.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        fun filledLeftTriangle(tipX: Float, backX: Float): Path = Path().apply {
            moveTo(backX * s, 6.6f * s)
            lineTo((tipX + 0.6f) * s, 11.45f * s)
            cubicTo((tipX - 0.05f) * s, 11.82f * s, (tipX - 0.05f) * s, 12.18f * s, (tipX + 0.6f) * s, 12.55f * s)
            lineTo(backX * s, 17.4f * s)
            cubicTo((backX + 0.68f) * s, 17.8f * s, (backX + 1.1f) * s, 17.4f * s, (backX + 1.1f) * s, 16.65f * s)
            lineTo((backX + 1.1f) * s, 7.35f * s)
            cubicTo((backX + 1.1f) * s, 6.6f * s, (backX + 0.68f) * s, 6.2f * s, backX * s, 6.6f * s)
            close()
        }
        drawPath(filledLeftTriangle(tipX = 2.8f, backX = 10.6f), color = color)
        drawPath(filledLeftTriangle(tipX = 11.9f, backX = 19.7f), color = color)
    }
}

// SF: forward.fill
@Composable
fun TransportForwardIcon(color: Color, size: Dp = 24.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        fun filledRightTriangle(backX: Float, tipX: Float): Path = Path().apply {
            moveTo(backX * s, 6.6f * s)
            lineTo((tipX - 0.6f) * s, 11.45f * s)
            cubicTo((tipX + 0.05f) * s, 11.82f * s, (tipX + 0.05f) * s, 12.18f * s, (tipX - 0.6f) * s, 12.55f * s)
            lineTo(backX * s, 17.4f * s)
            cubicTo((backX - 0.68f) * s, 17.8f * s, (backX - 1.1f) * s, 17.4f * s, (backX - 1.1f) * s, 16.65f * s)
            lineTo((backX - 1.1f) * s, 7.35f * s)
            cubicTo((backX - 1.1f) * s, 6.6f * s, (backX - 0.68f) * s, 6.2f * s, backX * s, 6.6f * s)
            close()
        }
        drawPath(filledRightTriangle(backX = 4.3f, tipX = 12.1f), color = color)
        drawPath(filledRightTriangle(backX = 13.4f, tipX = 21.2f), color = color)
    }
}

// SF: shuffle (inactive/muted outline version)
@Composable
fun TransportShuffleOffIcon(color: Color, size: Dp = 20.dp) {
    TransportShuffleIcon(color = color, size = size)
}

// SF: shuffle (smooth crossing S-curves)
@Composable
fun TransportShuffleIcon(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val st = Stroke(1.95f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            moveTo(3.4f * s, 16.8f * s)
            lineTo(6.1f * s, 16.8f * s)
            cubicTo(9.4f * s, 16.8f * s, 11.1f * s, 12f * s, 11.9f * s, 10.6f * s)
            cubicTo(12.7f * s, 9.0f * s, 14.2f * s, 7.2f * s, 17.5f * s, 7.2f * s)
            lineTo(20.2f * s, 7.2f * s)
            moveTo(17.5f * s, 4.4f * s)
            lineTo(20.4f * s, 7.2f * s)
            lineTo(17.5f * s, 10.0f * s)

            moveTo(3.4f * s, 7.2f * s)
            lineTo(6.1f * s, 7.2f * s)
            cubicTo(8.0f * s, 7.2f * s, 9.3f * s, 8.3f * s, 10.2f * s, 9.8f * s)
            moveTo(13.6f * s, 14.2f * s)
            cubicTo(14.6f * s, 15.7f * s, 15.9f * s, 16.8f * s, 17.5f * s, 16.8f * s)
            lineTo(20.2f * s, 16.8f * s)
            moveTo(17.5f * s, 14.0f * s)
            lineTo(20.4f * s, 16.8f * s)
            lineTo(17.5f * s, 19.6f * s)
        }
        drawPath(p, color = color, style = st)
    }
}
