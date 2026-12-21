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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Custom crisp vector icons replacing material-icons-extended and material-icons-core to keep APK lean.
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

    private val strokeFill = SolidColor(Color.Black)

    val ArrowBack: ImageVector by lazy {
        icon("ArrowBack", autoMirror = true) {
            path(fill = strokeFill) {
                moveTo(20f, 11f); horizontalLineTo(7.83f); lineTo(13.42f, 5.41f)
                lineTo(12f, 4f); lineTo(4f, 12f); lineTo(12f, 20f)
                lineTo(13.41f, 18.59f); lineTo(7.83f, 13f); horizontalLineTo(20f); close()
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            path(fill = strokeFill) {
                moveTo(9f, 16.17f); lineTo(4.83f, 12f); lineTo(3.41f, 13.41f)
                lineTo(9f, 19f); lineTo(21f, 7f); lineTo(19.59f, 5.59f); close()
            }
        }
    }

    val Favorite: ImageVector by lazy {
        icon("Favorite") {
            path(fill = strokeFill) {
                moveTo(12f, 21.35f)
                lineTo(10.55f, 20.03f)
                curveTo(5.4f, 15.36f, 2f, 12.28f, 2f, 8.5f)
                curveTo(2f, 5.42f, 4.42f, 3f, 7.5f, 3f)
                curveTo(9.24f, 3f, 10.91f, 3.81f, 12f, 5.09f)
                curveTo(13.09f, 3.81f, 14.76f, 3f, 16.5f, 3f)
                curveTo(19.58f, 3f, 22f, 5.42f, 22f, 8.5f)
                curveTo(22f, 12.28f, 18.6f, 15.36f, 13.45f, 20.04f)
                lineTo(12f, 21.35f)
                close()
            }
        }
    }

    val FavoriteBorder: ImageVector by lazy {
        icon("FavoriteBorder") {
            path(fill = strokeFill) {
                moveTo(16.5f, 3f)
                curveTo(14.76f, 3f, 13.09f, 3.81f, 12f, 5.09f)
                curveTo(10.91f, 3.81f, 9.24f, 3f, 7.5f, 3f)
                curveTo(4.42f, 3f, 2f, 5.42f, 2f, 8.5f)
                curveTo(2f, 12.28f, 5.4f, 15.36f, 10.55f, 20.04f)
                lineTo(12f, 21.35f)
                lineTo(13.45f, 20.03f)
                curveTo(18.6f, 15.36f, 22f, 12.28f, 22f, 8.5f)
                curveTo(22f, 5.42f, 19.58f, 3f, 16.5f, 3f)
                close()
                moveTo(12.1f, 18.55f)
                lineTo(12f, 18.65f)
                lineTo(11.9f, 18.55f)
                curveTo(7.14f, 14.24f, 4f, 11.39f, 4f, 8.5f)
                curveTo(4f, 6.5f, 5.5f, 5f, 7.5f, 5f)
                curveTo(9.04f, 5f, 10.54f, 5.99f, 11.07f, 7.36f)
                horizontalLineTo(12.94f)
                curveTo(13.46f, 5.99f, 14.96f, 5f, 16.5f, 5f)
                curveTo(18.5f, 5f, 20f, 6.5f, 20f, 8.5f)
                curveTo(20f, 11.39f, 16.86f, 14.24f, 12.1f, 18.55f)
                close()
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            path(fill = strokeFill) {
                moveTo(19f, 6.41f); lineTo(17.59f, 5f); lineTo(12f, 10.59f)
                lineTo(6.41f, 5f); lineTo(5f, 6.41f); lineTo(10.59f, 12f)
                lineTo(5f, 17.59f); lineTo(6.41f, 19f); lineTo(12f, 13.41f)
                lineTo(17.59f, 19f); lineTo(19f, 17.59f); lineTo(13.41f, 12f); close()
            }
        }
    }

    val KeyboardArrowUp: ImageVector by lazy {
        icon("KeyboardArrowUp") {
            path(fill = strokeFill) {
                moveTo(7.41f, 15.41f); lineTo(12f, 10.83f); lineTo(16.59f, 15.41f)
                lineTo(18f, 14f); lineTo(12f, 8f); lineTo(6f, 14f); close()
            }
        }
    }

    val KeyboardArrowDown: ImageVector by lazy {
        icon("KeyboardArrowDown") {
            path(fill = strokeFill) {
                moveTo(7.41f, 8.59f); lineTo(12f, 13.17f); lineTo(16.59f, 8.59f)
                lineTo(18f, 10f); lineTo(12f, 16f); lineTo(6f, 10f); close()
            }
        }
    }

    val PlayArrow: ImageVector by lazy {
        icon("PlayArrow") {
            path(fill = strokeFill) {
                moveTo(8f, 5.14f); verticalLineTo(19.14f); lineTo(19f, 12.14f); close()
            }
        }
    }

    val Sort: ImageVector by lazy {
        icon("Sort") {
            path(fill = strokeFill) {
                moveTo(3f, 18f); horizontalLineTo(9f); verticalLineTo(16f); horizontalLineTo(3f); close()
                moveTo(3f, 6f); verticalLineTo(8f); horizontalLineTo(21f); verticalLineTo(6f); close()
                moveTo(3f, 13f); horizontalLineTo(15f); verticalLineTo(11f); horizontalLineTo(3f); close()
            }
        }
    }

    val Shuffle: ImageVector by lazy {
        icon("Shuffle") {
            path(fill = strokeFill) {
                moveTo(10.59f, 9.17f); lineTo(5.41f, 4f); lineTo(4f, 5.41f)
                lineTo(9.17f, 10.58f); lineTo(10.59f, 9.17f); close()
                moveTo(14.5f, 4f); lineTo(16.54f, 6.04f); lineTo(4f, 18.59f)
                lineTo(5.41f, 20f); lineTo(17.96f, 7.46f); lineTo(20f, 9.5f); verticalLineTo(4f); close()
                moveTo(14.83f, 13.41f); lineTo(13.42f, 14.82f); lineTo(16.55f, 17.95f)
                lineTo(14.5f, 20f); horizontalLineTo(20f); verticalLineTo(14.5f)
                lineTo(17.96f, 16.54f); close()
            }
        }
    }

    val LibraryMusic: ImageVector by lazy {
        icon("LibraryMusic") {
            path(fill = strokeFill) {
                moveTo(20f, 2f); horizontalLineTo(8f); curveTo(6.9f, 2f, 6f, 2.9f, 6f, 4f)
                verticalLineTo(16f); curveTo(6f, 17.1f, 6.9f, 18f, 8f, 18f); horizontalLineTo(20f)
                curveTo(21.1f, 18f, 22f, 17.1f, 22f, 16f); verticalLineTo(4f)
                curveTo(22f, 2.9f, 21.1f, 2f, 20f, 2f); close()
                moveTo(20f, 16f); horizontalLineTo(8f); verticalLineTo(4f); horizontalLineTo(20f); close()
                moveTo(12.5f, 14.5f); curveTo(13.88f, 14.5f, 15f, 13.38f, 15f, 12f)
                verticalLineTo(7f); horizontalLineTo(17f); verticalLineTo(5f); horizontalLineTo(13.5f)
                verticalLineTo(10.51f); curveTo(13.19f, 10.3f, 12.86f, 10.17f, 12.5f, 10.17f)
                curveTo(11.12f, 10.17f, 10f, 11.29f, 10f, 12.67f)
                curveTo(10f, 13.68f, 11.12f, 14.5f, 12.5f, 14.5f); close()
                moveTo(4f, 6f); horizontalLineTo(2f); verticalLineTo(20f)
                curveTo(2f, 21.1f, 2.9f, 22f, 4f, 22f); horizontalLineTo(18f); verticalLineTo(20f)
                horizontalLineTo(4f); close()
            }
        }
    }

    val Folder: ImageVector by lazy {
        icon("Folder") {
            path(fill = strokeFill) {
                moveTo(10f, 4f); horizontalLineTo(4f); curveTo(2.9f, 4f, 2.01f, 4.9f, 2.01f, 6f)
                lineTo(2f, 18f); curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f); horizontalLineTo(20f)
                curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f); verticalLineTo(8f)
                curveTo(22f, 6.9f, 21.1f, 6f, 20f, 6f); horizontalLineTo(12f); close()
                moveTo(20f, 18f); horizontalLineTo(4f); verticalLineTo(6f); horizontalLineTo(9.17f)
                lineTo(11.17f, 8f); horizontalLineTo(20f); close()
            }
        }
    }

    val CreateNewFolder: ImageVector by lazy {
        icon("CreateNewFolder") {
            path(fill = strokeFill) {
                moveTo(20f, 6f); horizontalLineTo(12f); lineTo(10f, 4f); horizontalLineTo(4f)
                curveTo(2.89f, 4f, 2.01f, 4.89f, 2.01f, 6f); lineTo(2f, 18f)
                curveTo(2f, 19.11f, 2.89f, 20f, 4f, 20f); horizontalLineTo(20f)
                curveTo(21.11f, 20f, 22f, 19.11f, 22f, 18f); verticalLineTo(8f)
                curveTo(22f, 6.89f, 21.11f, 6f, 20f, 6f); close()
                moveTo(20f, 18f); horizontalLineTo(4f); verticalLineTo(6f); horizontalLineTo(9.17f)
                lineTo(11.17f, 8f); horizontalLineTo(20f); close()
                moveTo(12f, 14f); horizontalLineTo(14f); verticalLineTo(16f); horizontalLineTo(16f)
                verticalLineTo(14f); horizontalLineTo(18f); verticalLineTo(12f); horizontalLineTo(16f)
                verticalLineTo(10f); horizontalLineTo(14f); verticalLineTo(12f); horizontalLineTo(12f); close()
            }
        }
    }

    val PlaylistPlay: ImageVector by lazy {
        icon("PlaylistPlay") {
            path(fill = strokeFill) {
                moveTo(3f, 10f); horizontalLineTo(14f); verticalLineTo(12f); horizontalLineTo(3f); close()
                moveTo(3f, 6f); horizontalLineTo(14f); verticalLineTo(8f); horizontalLineTo(3f); close()
                moveTo(3f, 14f); horizontalLineTo(10f); verticalLineTo(16f); horizontalLineTo(3f); close()
                moveTo(16f, 13f); verticalLineTo(21f); lineTo(22f, 17f); close()
            }
        }
    }

    val PlaylistAdd: ImageVector by lazy {
        icon("PlaylistAdd") {
            path(fill = strokeFill) {
                moveTo(14f, 10f); horizontalLineTo(3f); verticalLineTo(12f); horizontalLineTo(14f); close()
                moveTo(14f, 6f); horizontalLineTo(3f); verticalLineTo(8f); horizontalLineTo(14f); close()
                moveTo(18f, 14f); verticalLineTo(10f); horizontalLineTo(16f); verticalLineTo(14f)
                horizontalLineTo(12f); verticalLineTo(16f); horizontalLineTo(16f); verticalLineTo(20f)
                horizontalLineTo(18f); verticalLineTo(16f); horizontalLineTo(22f); verticalLineTo(14f); close()
                moveTo(3f, 16f); horizontalLineTo(10f); verticalLineTo(14f); horizontalLineTo(3f); close()
            }
        }
    }

    val QueueMusic: ImageVector by lazy {
        icon("QueueMusic") {
            path(fill = strokeFill) {
                moveTo(15f, 6f); horizontalLineTo(3f); verticalLineTo(8f); horizontalLineTo(15f); close()
                moveTo(15f, 10f); horizontalLineTo(3f); verticalLineTo(12f); horizontalLineTo(15f); close()
                moveTo(3f, 16f); horizontalLineTo(11f); verticalLineTo(14f); horizontalLineTo(3f); close()
                moveTo(17f, 6f); verticalLineTo(14.18f); curveTo(16.69f, 14.07f, 16.35f, 14f, 16f, 14f)
                curveTo(14.34f, 14f, 13f, 15.34f, 13f, 17f)
                curveTo(13f, 18.66f, 14.34f, 20f, 16f, 20f)
                curveTo(17.66f, 20f, 19f, 18.66f, 19f, 17f); verticalLineTo(8f)
                horizontalLineTo(22f); verticalLineTo(6f); close()
            }
        }
    }

    val AudioFile: ImageVector by lazy {
        icon("AudioFile") {
            path(fill = strokeFill) {
                moveTo(14f, 2f); horizontalLineTo(6f); curveTo(4.9f, 2f, 4f, 2.9f, 4f, 4f)
                verticalLineTo(20f); curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f); horizontalLineTo(18f)
                curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f); verticalLineTo(8f); close()
                moveTo(18f, 20f); horizontalLineTo(6f); verticalLineTo(4f); horizontalLineTo(13f)
                verticalLineTo(9f); horizontalLineTo(18f); close()
                moveTo(16f, 11f); horizontalLineTo(13f); verticalLineTo(14.55f)
                curveTo(12.53f, 14.21f, 11.96f, 14f, 11.33f, 14f)
                curveTo(9.86f, 14f, 8.67f, 15.19f, 8.67f, 16.67f)
                curveTo(8.67f, 18.14f, 9.86f, 19.33f, 11.33f, 19.33f)
                curveTo(12.81f, 19.33f, 14f, 18.14f, 14f, 16.67f); verticalLineTo(13f)
                horizontalLineTo(16f); close()
            }
        }
    }

    val Refresh: ImageVector by lazy {
        icon("Refresh") {
            path(fill = strokeFill) {
                moveTo(17.65f, 6.35f)
                curveTo(16.2f, 4.9f, 14.21f, 4f, 12f, 4f)
                curveTo(7.58f, 4f, 4.01f, 7.58f, 4.01f, 12f)
                curveTo(4.01f, 16.42f, 7.58f, 20f, 12f, 20f)
                curveTo(15.73f, 20f, 18.84f, 17.45f, 19.73f, 14f)
                horizontalLineTo(17.65f)
                curveTo(16.83f, 16.33f, 14.61f, 18f, 12f, 18f)
                curveTo(8.69f, 18f, 6f, 15.31f, 6f, 12f)
                curveTo(6f, 8.69f, 8.69f, 6f, 12f, 6f)
                curveTo(13.66f, 6f, 15.14f, 6.69f, 16.22f, 7.78f)
                lineTo(13f, 11f); horizontalLineTo(20f); verticalLineTo(4f); close()
            }
        }
    }

    val RestartAlt: ImageVector by lazy {
        icon("RestartAlt") {
            path(fill = strokeFill) {
                moveTo(12f, 5f); verticalLineTo(1f); lineTo(7f, 6f); lineTo(12f, 11f); verticalLineTo(7f)
                curveTo(15.31f, 7f, 18f, 9.69f, 18f, 13f)
                curveTo(18f, 16.31f, 15.31f, 19f, 12f, 19f)
                curveTo(8.69f, 19f, 6f, 16.31f, 6f, 13f); horizontalLineTo(4f)
                curveTo(4f, 17.42f, 7.58f, 21f, 12f, 21f)
                curveTo(16.42f, 21f, 20f, 17.42f, 20f, 13f)
                curveTo(20f, 8.58f, 16.42f, 5f, 12f, 5f); close()
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            path(fill = strokeFill) {
                moveTo(19.14f, 12.94f); curveTo(19.18f, 12.64f, 19.2f, 12.33f, 19.2f, 12f)
                curveTo(19.2f, 11.68f, 19.18f, 11.36f, 19.13f, 11.06f); lineTo(21.16f, 9.48f)
                curveTo(21.34f, 9.34f, 21.39f, 9.07f, 21.28f, 8.87f); lineTo(19.36f, 5.55f)
                curveTo(19.24f, 5.33f, 18.99f, 5.26f, 18.77f, 5.33f); lineTo(16.38f, 6.29f)
                curveTo(15.88f, 5.91f, 15.35f, 5.59f, 14.76f, 5.35f); lineTo(14.4f, 2.81f)
                curveTo(14.36f, 2.57f, 14.16f, 2.4f, 13.92f, 2.4f); horizontalLineTo(10.08f)
                curveTo(9.84f, 2.4f, 9.65f, 2.57f, 9.61f, 2.81f); lineTo(9.25f, 5.35f)
                curveTo(8.66f, 5.59f, 8.12f, 5.92f, 7.63f, 6.29f); lineTo(5.24f, 5.33f)
                curveTo(5.02f, 5.25f, 4.77f, 5.33f, 4.65f, 5.55f); lineTo(2.74f, 8.87f)
                curveTo(2.62f, 9.08f, 2.66f, 9.34f, 2.86f, 9.48f); lineTo(4.89f, 11.06f)
                curveTo(4.84f, 11.36f, 4.8f, 11.69f, 4.8f, 12f)
                curveTo(4.8f, 12.31f, 4.82f, 12.64f, 4.87f, 12.94f); lineTo(2.84f, 14.52f)
                curveTo(2.66f, 14.66f, 2.61f, 14.93f, 2.72f, 15.13f); lineTo(4.64f, 18.45f)
                curveTo(4.76f, 18.67f, 5.01f, 18.74f, 5.23f, 18.67f); lineTo(7.62f, 17.71f)
                curveTo(8.12f, 18.09f, 8.65f, 18.41f, 9.24f, 18.65f); lineTo(9.6f, 21.19f)
                curveTo(9.65f, 21.43f, 9.84f, 21.6f, 10.08f, 21.6f); horizontalLineTo(13.92f)
                curveTo(14.16f, 21.6f, 14.36f, 21.43f, 14.39f, 21.19f); lineTo(14.75f, 18.65f)
                curveTo(15.34f, 18.41f, 15.88f, 18.09f, 16.37f, 17.71f); lineTo(18.76f, 18.67f)
                curveTo(18.98f, 18.75f, 19.23f, 18.67f, 19.35f, 18.45f); lineTo(21.27f, 15.13f)
                curveTo(21.39f, 14.91f, 21.34f, 14.66f, 21.15f, 14.52f); close()
                moveTo(12f, 15.6f); curveTo(10.02f, 15.6f, 8.4f, 13.98f, 8.4f, 12f)
                curveTo(8.4f, 10.02f, 10.02f, 8.4f, 12f, 8.4f)
                curveTo(13.98f, 8.4f, 15.6f, 10.02f, 15.6f, 12f)
                curveTo(15.6f, 13.98f, 13.98f, 15.6f, 12f, 15.6f); close()
            }
        }
    }

    val DeleteOutline: ImageVector by lazy {
        icon("DeleteOutline") {
            path(fill = strokeFill) {
                moveTo(6f, 19f); curveTo(6f, 20.1f, 6.9f, 21f, 8f, 21f); horizontalLineTo(16f)
                curveTo(17.1f, 21f, 18f, 20.1f, 18f, 19f); verticalLineTo(7f); horizontalLineTo(6f); close()
                moveTo(8f, 9f); horizontalLineTo(16f); verticalLineTo(19f); horizontalLineTo(8f); close()
                moveTo(15.5f, 4f); lineTo(14.5f, 3f); horizontalLineTo(9.5f); lineTo(8.5f, 4f)
                horizontalLineTo(5f); verticalLineTo(6f); horizontalLineTo(19f); verticalLineTo(4f); close()
            }
        }
    }

    val Share: ImageVector by lazy {
        icon("Share") {
            path(fill = strokeFill) {
                moveTo(18f, 16.08f); curveTo(17.24f, 16.08f, 16.56f, 16.38f, 16.04f, 16.85f)
                lineTo(8.91f, 12.7f); curveTo(8.96f, 12.47f, 9f, 12.24f, 9f, 12f)
                curveTo(9f, 11.76f, 8.96f, 11.53f, 8.91f, 11.3f); lineTo(15.96f, 7.19f)
                curveTo(16.5f, 7.69f, 17.21f, 8f, 18f, 8f)
                curveTo(19.66f, 8f, 21f, 6.66f, 21f, 5f)
                curveTo(21f, 3.34f, 19.66f, 2f, 18f, 2f)
                curveTo(16.34f, 2f, 15f, 3.34f, 15f, 5f)
                curveTo(15f, 5.24f, 15.04f, 5.47f, 15.09f, 5.7f); lineTo(8.04f, 9.81f)
                curveTo(7.5f, 9.31f, 6.79f, 9f, 6f, 9f)
                curveTo(4.34f, 9f, 3f, 10.34f, 3f, 12f)
                curveTo(3f, 13.66f, 4.34f, 15f, 6f, 15f)
                curveTo(6.79f, 15f, 7.5f, 14.69f, 8.04f, 14.19f); lineTo(15.16f, 18.35f)
                curveTo(15.11f, 18.56f, 15.08f, 18.78f, 15.08f, 19f)
                curveTo(15.08f, 20.61f, 16.39f, 21.92f, 18f, 21.92f)
                curveTo(19.61f, 21.92f, 20.92f, 20.61f, 20.92f, 19f)
                curveTo(20.92f, 17.39f, 19.61f, 16.08f, 18f, 16.08f); close()
            }
        }
    }

    val FileDownload: ImageVector by lazy {
        icon("FileDownload") {
            path(fill = strokeFill) {
                moveTo(19f, 9f); horizontalLineTo(15f); verticalLineTo(3f); horizontalLineTo(9f)
                verticalLineTo(9f); horizontalLineTo(5f); lineTo(12f, 16f); close()
                moveTo(5f, 18f); verticalLineTo(20f); horizontalLineTo(19f); verticalLineTo(18f); close()
            }
        }
    }

    val FileUpload: ImageVector by lazy {
        icon("FileUpload") {
            path(fill = strokeFill) {
                moveTo(9f, 16f); horizontalLineTo(15f); verticalLineTo(10f); horizontalLineTo(19f)
                lineTo(12f, 3f); lineTo(5f, 10f); horizontalLineTo(9f); close()
                moveTo(5f, 18f); verticalLineTo(20f); horizontalLineTo(19f); verticalLineTo(18f); close()
            }
        }
    }

    val Info: ImageVector by lazy {
        icon("Info") {
            path(fill = strokeFill) {
                moveTo(11f, 7f); horizontalLineTo(13f); verticalLineTo(9f); horizontalLineTo(11f); close()
                moveTo(11f, 11f); horizontalLineTo(13f); verticalLineTo(17f); horizontalLineTo(11f); close()
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f); close()
                moveTo(12f, 20f); curveTo(7.59f, 20f, 4f, 16.41f, 4f, 12f)
                curveTo(4f, 7.59f, 7.59f, 4f, 12f, 4f)
                curveTo(16.41f, 4f, 20f, 7.59f, 20f, 12f)
                curveTo(20f, 16.41f, 16.41f, 20f, 12f, 20f); close()
            }
        }
    }

    val EditRename: ImageVector by lazy {
        icon("EditRename") {
            path(fill = strokeFill) {
                moveTo(3f, 17.25f); verticalLineTo(21f); horizontalLineTo(6.75f)
                lineTo(17.81f, 9.94f); lineTo(14.06f, 6.19f); close()
                moveTo(20.71f, 7.04f); curveTo(21.1f, 6.65f, 21.1f, 6.02f, 20.71f, 5.63f)
                lineTo(18.37f, 3.29f); curveTo(17.98f, 2.9f, 17.35f, 2.9f, 16.96f, 3.29f)
                lineTo(15.13f, 5.12f); lineTo(18.88f, 8.87f); close()
            }
        }
    }

    val Album: ImageVector by lazy {
        icon("Album") {
            path(fill = strokeFill) {
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f); close()
                moveTo(12f, 20f); curveTo(7.59f, 20f, 4f, 16.41f, 4f, 12f)
                curveTo(4f, 7.59f, 7.59f, 4f, 12f, 4f)
                curveTo(16.41f, 4f, 20f, 7.59f, 20f, 12f)
                curveTo(20f, 16.41f, 16.41f, 20f, 12f, 20f); close()
                moveTo(12f, 7.5f); curveTo(9.52f, 7.5f, 7.5f, 9.52f, 7.5f, 12f)
                curveTo(7.5f, 14.48f, 9.52f, 16.5f, 12f, 16.5f)
                curveTo(14.48f, 16.5f, 16.5f, 14.48f, 16.5f, 12f)
                curveTo(16.5f, 9.52f, 14.48f, 7.5f, 12f, 7.5f); close()
                moveTo(12f, 13f); curveTo(11.45f, 13f, 11f, 12.55f, 11f, 12f)
                curveTo(11f, 11.45f, 11.45f, 11f, 12f, 11f)
                curveTo(12.55f, 11f, 13f, 11.45f, 13f, 12f)
                curveTo(13f, 12.55f, 12.55f, 13f, 12f, 13f); close()
            }
        }
    }

    val Person: ImageVector by lazy {
        icon("Person") {
            path(fill = strokeFill) {
                moveTo(12f, 6f); curveTo(13.1f, 6f, 14f, 6.9f, 14f, 8f)
                curveTo(14f, 9.1f, 13.1f, 10f, 12f, 10f)
                curveTo(10.9f, 10f, 10f, 9.1f, 10f, 8f)
                curveTo(10f, 6.9f, 10.9f, 6f, 12f, 6f); close()
                moveTo(12f, 15f); curveTo(14.7f, 15f, 17.8f, 16.29f, 18f, 17.01f)
                verticalLineTo(18f); horizontalLineTo(6f); verticalLineTo(17f)
                curveTo(6.2f, 16.29f, 9.3f, 15f, 12f, 15f); close()
                moveTo(12f, 4f); curveTo(9.79f, 4f, 8f, 5.79f, 8f, 8f)
                curveTo(8f, 10.21f, 9.79f, 12f, 12f, 12f)
                curveTo(14.21f, 12f, 16f, 10.21f, 16f, 8f)
                curveTo(16f, 5.79f, 14.21f, 4f, 12f, 4f); close()
                moveTo(12f, 13f); curveTo(9.33f, 13f, 4f, 14.34f, 4f, 17f)
                verticalLineTo(20f); horizontalLineTo(20f); verticalLineTo(17f)
                curveTo(20f, 14.34f, 14.67f, 13f, 12f, 13f); close()
            }
        }
    }

    val TuneEqualizer: ImageVector by lazy {
        icon("TuneEqualizer") {
            path(fill = strokeFill) {
                moveTo(3f, 17f); verticalLineTo(19f); horizontalLineTo(9f); verticalLineTo(17f); close()
                moveTo(3f, 5f); verticalLineTo(7f); horizontalLineTo(13f); verticalLineTo(5f); close()
                moveTo(13f, 21f); verticalLineTo(19f); horizontalLineTo(21f); verticalLineTo(17f)
                horizontalLineTo(13f); verticalLineTo(15f); horizontalLineTo(11f); verticalLineTo(21f); close()
                moveTo(7f, 9f); verticalLineTo(11f); horizontalLineTo(3f); verticalLineTo(13f)
                horizontalLineTo(7f); verticalLineTo(15f); horizontalLineTo(9f); verticalLineTo(9f); close()
                moveTo(21f, 13f); verticalLineTo(11f); horizontalLineTo(11f); verticalLineTo(13f); close()
                moveTo(15f, 9f); horizontalLineTo(17f); verticalLineTo(7f); horizontalLineTo(21f)
                verticalLineTo(5f); horizontalLineTo(17f); verticalLineTo(3f); horizontalLineTo(15f); close()
            }
        }
    }

    val VisibilityOff: ImageVector by lazy {
        icon("VisibilityOff") {
            path(fill = strokeFill) {
                moveTo(12f, 6f); curveTo(15.79f, 6f, 19.17f, 8.13f, 20.82f, 11.5f)
                curveTo(20.23f, 12.72f, 19.39f, 13.77f, 18.39f, 14.62f); lineTo(19.8f, 16.03f)
                curveTo(21.19f, 14.87f, 22.3f, 13.31f, 23f, 11.5f)
                curveTo(21.27f, 7.11f, 17f, 4f, 12f, 4f)
                curveTo(10.73f, 4f, 9.51f, 4.2f, 8.36f, 4.57f); lineTo(10.01f, 6.22f)
                curveTo(10.66f, 6.08f, 11.32f, 6f, 12f, 6f); close()
                moveTo(2.01f, 3.87f); lineTo(4.69f, 6.55f)
                curveTo(3.06f, 7.83f, 1.77f, 9.53f, 1f, 11.5f)
                curveTo(2.73f, 15.89f, 7f, 19f, 12f, 19f)
                curveTo(13.52f, 19f, 14.97f, 18.7f, 16.3f, 18.18f); lineTo(19.73f, 21.61f)
                lineTo(21.14f, 20.2f); lineTo(3.42f, 2.46f); close()
                moveTo(12f, 17f); curveTo(8.21f, 17f, 4.83f, 14.87f, 3.18f, 11.5f)
                curveTo(3.87f, 10.08f, 4.91f, 8.88f, 6.17f, 8.03f); lineTo(8.05f, 9.91f)
                curveTo(7.71f, 10.39f, 7.5f, 10.97f, 7.5f, 11.6f)
                curveTo(7.5f, 13.26f, 8.84f, 14.6f, 10.5f, 14.6f)
                curveTo(11.13f, 14.6f, 11.71f, 14.39f, 12.19f, 14.05f); lineTo(14.67f, 16.53f)
                curveTo(13.82f, 16.84f, 12.93f, 17f, 12f, 17f); close()
            }
        }
    }

    val Visibility: ImageVector by lazy {
        icon("Visibility") {
            path(fill = strokeFill) {
                moveTo(12f, 6f); curveTo(15.79f, 6f, 19.17f, 8.13f, 20.82f, 11.5f)
                curveTo(19.17f, 14.87f, 15.79f, 17f, 12f, 17f)
                curveTo(8.21f, 17f, 4.83f, 14.87f, 3.18f, 11.5f)
                curveTo(4.83f, 8.13f, 8.21f, 6f, 12f, 6f); close()
                moveTo(12f, 4f); curveTo(7f, 4f, 2.73f, 7.11f, 1f, 11.5f)
                curveTo(2.73f, 15.89f, 7f, 19f, 12f, 19f)
                curveTo(17f, 19f, 21.27f, 15.89f, 23f, 11.5f)
                curveTo(21.27f, 7.11f, 17f, 4f, 12f, 4f); close()
                moveTo(12f, 9f); curveTo(13.38f, 9f, 14.5f, 10.12f, 14.5f, 11.5f)
                curveTo(14.5f, 12.88f, 13.38f, 14f, 12f, 14f)
                curveTo(10.62f, 14f, 9.5f, 12.88f, 9.5f, 11.5f)
                curveTo(9.5f, 10.12f, 10.62f, 9f, 12f, 9f); close()
            }
        }
    }

    val Bedtime: ImageVector by lazy {
        icon("Bedtime") {
            path(fill = strokeFill) {
                moveTo(11.1f, 12.08f)
                curveTo(8.77f, 7.57f, 10.6f, 3.6f, 11.63f, 2.01f)
                curveTo(6.27f, 2.2f, 1.98f, 6.59f, 1.98f, 12f)
                curveTo(1.98f, 17.52f, 6.46f, 22f, 11.98f, 22f)
                curveTo(15.27f, 22f, 18.18f, 20.41f, 20.01f, 17.96f)
                curveTo(16.05f, 17.8f, 13.08f, 15.9f, 11.1f, 12.08f); close()
            }
        }
    }
}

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
        val r = 2.05f * s
        val ys = floatArrayOf(5f, 12f, 19f)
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
fun SharpChevronRightIcon(
    color: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val path = Path().apply {
            moveTo(9f * s, 6f * s)
            lineTo(15f * s, 12f * s)
            lineTo(9f * s, 18f * s)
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
            moveTo(8.2f * s, 5.2f * s)
            cubicTo(8.2f * s, 4.15f * s, 9.35f * s, 3.52f * s, 10.23f * s, 4.08f * s)
            lineTo(19.95f * s, 10.88f * s)
            cubicTo(20.72f * s, 11.42f * s, 20.72f * s, 12.58f * s, 19.95f * s, 13.12f * s)
            lineTo(10.23f * s, 19.92f * s)
            cubicTo(9.35f * s, 20.48f * s, 8.2f * s, 19.85f * s, 8.2f * s, 18.8f * s)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
fun TransportPauseIcon(color: Color, size: Dp = 28.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val r = CornerRadius(1.6f * s, 1.6f * s)
        drawRoundRect(
            color = color,
            topLeft = Offset(6.2f * s, 4.8f * s),
            size = Size(4.2f * s, 14.4f * s),
            cornerRadius = r
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(13.6f * s, 4.8f * s),
            size = Size(4.2f * s, 14.4f * s),
            cornerRadius = r
        )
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
            topLeft = Offset(5.2f * s, 5.4f * s),
            size = Size(2.7f * s, 13.2f * s),
            cornerRadius = CornerRadius(1.35f * s, 1.35f * s)
        )
        val tri = Path().apply {
            moveTo(18.5f * s, 6.2f * s)
            lineTo(10.1f * s, 11.4f * s)
            cubicTo(9.45f * s, 11.8f * s, 9.45f * s, 12.2f * s, 10.1f * s, 12.6f * s)
            lineTo(18.5f * s, 17.8f * s)
            cubicTo(19.15f * s, 18.2f * s, 19.6f * s, 17.85f * s, 19.6f * s, 17.1f * s)
            lineTo(19.6f * s, 6.9f * s)
            cubicTo(19.6f * s, 6.15f * s, 19.15f * s, 5.8f * s, 18.5f * s, 6.2f * s)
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
            moveTo(5.5f * s, 6.2f * s)
            lineTo(13.9f * s, 11.4f * s)
            cubicTo(14.55f * s, 11.8f * s, 14.55f * s, 12.2f * s, 13.9f * s, 12.6f * s)
            lineTo(5.5f * s, 17.8f * s)
            cubicTo(4.85f * s, 18.2f * s, 4.4f * s, 17.85f * s, 4.4f * s, 17.1f * s)
            lineTo(4.4f * s, 6.9f * s)
            cubicTo(4.4f * s, 6.15f * s, 4.85f * s, 5.8f * s, 5.5f * s, 6.2f * s)
            close()
        }
        drawPath(tri, color = color)
        drawRoundRect(
            color = color,
            topLeft = Offset(16.1f * s, 5.4f * s),
            size = Size(2.7f * s, 13.2f * s),
            cornerRadius = CornerRadius(1.35f * s, 1.35f * s)
        )
    }
}

@Composable
fun TransportRewindIcon(color: Color, size: Dp = 24.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        fun filledLeftTriangle(tipX: Float, backX: Float): Path = Path().apply {
            moveTo(backX * s, 6.7f * s)
            lineTo((tipX + 0.6f) * s, 11.45f * s)
            cubicTo((tipX - 0.05f) * s, 11.82f * s, (tipX - 0.05f) * s, 12.18f * s, (tipX + 0.6f) * s, 12.55f * s)
            lineTo(backX * s, 17.3f * s)
            cubicTo((backX + 0.65f) * s, 17.7f * s, (backX + 1.05f) * s, 17.35f * s, (backX + 1.05f) * s, 16.65f * s)
            lineTo((backX + 1.05f) * s, 7.35f * s)
            cubicTo((backX + 1.05f) * s, 6.65f * s, (backX + 0.65f) * s, 6.3f * s, backX * s, 6.7f * s)
            close()
        }
        drawPath(filledLeftTriangle(tipX = 3.2f, backX = 10.7f), color = color)
        drawPath(filledLeftTriangle(tipX = 12.2f, backX = 19.7f), color = color)
    }
}

@Composable
fun TransportForwardIcon(color: Color, size: Dp = 24.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        fun filledRightTriangle(backX: Float, tipX: Float): Path = Path().apply {
            moveTo(backX * s, 6.7f * s)
            lineTo((tipX - 0.6f) * s, 11.45f * s)
            cubicTo((tipX + 0.05f) * s, 11.82f * s, (tipX + 0.05f) * s, 12.18f * s, (tipX - 0.6f) * s, 12.55f * s)
            lineTo(backX * s, 17.3f * s)
            cubicTo((backX - 0.65f) * s, 17.7f * s, (backX - 1.05f) * s, 17.35f * s, (backX - 1.05f) * s, 16.65f * s)
            lineTo((backX - 1.05f) * s, 7.35f * s)
            cubicTo((backX - 1.05f) * s, 6.65f * s, (backX - 0.65f) * s, 6.3f * s, backX * s, 6.7f * s)
            close()
        }
        drawPath(filledRightTriangle(backX = 4.3f, tipX = 11.8f), color = color)
        drawPath(filledRightTriangle(backX = 13.3f, tipX = 20.8f), color = color)
    }
}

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
