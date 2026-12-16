package com.example.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight bundled Material-style vector icons used in place of the ~20 MB
 * material-icons-extended artifact to dramatically shrink APK size and speed builds.
 */
object AppIcons {
    private val fill = SolidColor(Color.Black)

    private inline fun icon(
        name: String,
        autoMirror: Boolean = false,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror,
    ).apply(block).build()

    val Pause: ImageVector by lazy {
        icon("Pause") {
            path(fill = fill) {
                moveTo(6f, 19f); horizontalLineTo(10f); verticalLineTo(5f); horizontalLineTo(6f); close()
                moveTo(14f, 5f); verticalLineTo(19f); horizontalLineTo(18f); verticalLineTo(5f); close()
            }
        }
    }

    val SkipNext: ImageVector by lazy {
        icon("SkipNext") {
            path(fill = fill) {
                moveTo(6f, 18f); lineTo(14.5f, 12f); lineTo(6f, 6f); close()
                moveTo(16f, 6f); verticalLineTo(18f); horizontalLineTo(18f); verticalLineTo(6f); close()
            }
        }
    }

    val SkipPrevious: ImageVector by lazy {
        icon("SkipPrevious") {
            path(fill = fill) {
                moveTo(6f, 6f); horizontalLineTo(8f); verticalLineTo(18f); horizontalLineTo(6f); close()
                moveTo(9.5f, 12f); lineTo(18f, 18f); verticalLineTo(6f); close()
            }
        }
    }

    val Shuffle: ImageVector by lazy {
        icon("Shuffle") {
            path(fill = fill) {
                moveTo(10.59f, 9.17f); lineTo(5.41f, 4f); lineTo(4f, 5.41f); lineTo(9.17f, 10.58f); close()
                moveTo(14.5f, 4f); lineTo(16.54f, 6.04f); lineTo(4f, 18.59f); lineTo(5.41f, 20f); lineTo(17.96f, 7.46f); lineTo(20f, 9.5f); verticalLineTo(4f); close()
                moveTo(14.83f, 13.41f); lineTo(13.42f, 14.82f); lineTo(16.55f, 17.95f); lineTo(14.5f, 20f); horizontalLineTo(20f); verticalLineTo(14.5f); lineTo(17.96f, 16.54f); close()
            }
        }
    }

    val Repeat: ImageVector by lazy {
        icon("Repeat") {
            path(fill = fill) {
                moveTo(7f, 7f); horizontalLineTo(17f); verticalLineTo(10f); lineTo(21f, 6f); lineTo(17f, 2f); verticalLineTo(5f); horizontalLineTo(5f); verticalLineTo(11f); horizontalLineTo(7f); close()
                moveTo(17f, 17f); horizontalLineTo(7f); verticalLineTo(14f); lineTo(3f, 18f); lineTo(7f, 22f); verticalLineTo(19f); horizontalLineTo(19f); verticalLineTo(13f); horizontalLineTo(17f); close()
            }
        }
    }

    val RepeatOne: ImageVector by lazy {
        icon("RepeatOne") {
            path(fill = fill) {
                moveTo(7f, 7f); horizontalLineTo(17f); verticalLineTo(10f); lineTo(21f, 6f); lineTo(17f, 2f); verticalLineTo(5f); horizontalLineTo(5f); verticalLineTo(11f); horizontalLineTo(7f); close()
                moveTo(17f, 17f); horizontalLineTo(7f); verticalLineTo(14f); lineTo(3f, 18f); lineTo(7f, 22f); verticalLineTo(19f); horizontalLineTo(19f); verticalLineTo(13f); horizontalLineTo(17f); close()
                moveTo(13f, 15f); verticalLineTo(9f); horizontalLineTo(12f); lineTo(10f, 10f); verticalLineTo(11f); horizontalLineTo(11.5f); verticalLineTo(15f); close()
            }
        }
    }

    val QueueMusic: ImageVector by lazy {
        icon("QueueMusic", autoMirror = true) {
            path(fill = fill) {
                moveTo(15f, 6f); horizontalLineTo(3f); verticalLineTo(8f); horizontalLineTo(15f); close()
                moveTo(15f, 10f); horizontalLineTo(3f); verticalLineTo(12f); horizontalLineTo(15f); close()
                moveTo(3f, 16f); horizontalLineTo(11f); verticalLineTo(14f); horizontalLineTo(3f); close()
                moveTo(17f, 6f); verticalLineTo(14.18f)
                curveTo(16.69f, 14.07f, 16.35f, 14f, 16f, 14f)
                curveTo(14.34f, 14f, 13f, 15.34f, 13f, 17f)
                curveTo(13f, 18.66f, 14.34f, 20f, 16f, 20f)
                curveTo(17.66f, 20f, 19f, 18.66f, 19f, 17f)
                verticalLineTo(8f); horizontalLineTo(22f); verticalLineTo(6f); close()
            }
        }
    }

    val PlaylistAdd: ImageVector by lazy {
        icon("PlaylistAdd", autoMirror = true) {
            path(fill = fill) {
                moveTo(14f, 10f); horizontalLineTo(3f); verticalLineTo(12f); horizontalLineTo(14f); close()
                moveTo(14f, 6f); horizontalLineTo(3f); verticalLineTo(8f); horizontalLineTo(14f); close()
                moveTo(18f, 14f); verticalLineTo(10f); horizontalLineTo(16f); verticalLineTo(14f); horizontalLineTo(12f); verticalLineTo(16f); horizontalLineTo(16f); verticalLineTo(20f); horizontalLineTo(18f); verticalLineTo(16f); horizontalLineTo(22f); verticalLineTo(14f); close()
                moveTo(3f, 16f); horizontalLineTo(10f); verticalLineTo(14f); horizontalLineTo(3f); close()
            }
        }
    }

    val Equalizer: ImageVector by lazy {
        icon("Equalizer") {
            path(fill = fill) {
                moveTo(10f, 20f); horizontalLineTo(14f); verticalLineTo(4f); horizontalLineTo(10f); close()
                moveTo(4f, 20f); horizontalLineTo(8f); verticalLineTo(12f); horizontalLineTo(4f); close()
                moveTo(16f, 9f); verticalLineTo(20f); horizontalLineTo(20f); verticalLineTo(9f); close()
            }
        }
    }

    val GraphicEq: ImageVector by lazy {
        icon("GraphicEq") {
            path(fill = fill) {
                moveTo(7f, 18f); horizontalLineTo(9f); verticalLineTo(6f); horizontalLineTo(7f); close()
                moveTo(11f, 22f); horizontalLineTo(13f); verticalLineTo(2f); horizontalLineTo(11f); close()
                moveTo(3f, 14f); horizontalLineTo(5f); verticalLineTo(10f); horizontalLineTo(3f); close()
                moveTo(15f, 18f); horizontalLineTo(17f); verticalLineTo(6f); horizontalLineTo(15f); close()
                moveTo(19f, 10f); verticalLineTo(14f); horizontalLineTo(21f); verticalLineTo(10f); close()
            }
        }
    }

    val Tune: ImageVector by lazy {
        icon("Tune") {
            path(fill = fill) {
                moveTo(3f, 17f); verticalLineTo(19f); horizontalLineTo(9f); verticalLineTo(17f); close()
                moveTo(3f, 5f); verticalLineTo(7f); horizontalLineTo(13f); verticalLineTo(5f); close()
                moveTo(13f, 21f); verticalLineTo(19f); horizontalLineTo(21f); verticalLineTo(17f); horizontalLineTo(13f); verticalLineTo(15f); horizontalLineTo(11f); verticalLineTo(21f); close()
                moveTo(7f, 9f); verticalLineTo(11f); horizontalLineTo(3f); verticalLineTo(13f); horizontalLineTo(7f); verticalLineTo(15f); horizontalLineTo(9f); verticalLineTo(9f); close()
                moveTo(21f, 13f); verticalLineTo(11f); horizontalLineTo(11f); verticalLineTo(13f); close()
                moveTo(15f, 9f); horizontalLineTo(17f); verticalLineTo(7f); horizontalLineTo(21f); verticalLineTo(5f); horizontalLineTo(17f); verticalLineTo(3f); horizontalLineTo(15f); close()
            }
        }
    }

    val HighQuality: ImageVector by lazy {
        icon("HighQuality") {
            path(fill = fill) {
                moveTo(19f, 4f); horizontalLineTo(5f)
                curveTo(3.89f, 4f, 3f, 4.9f, 3f, 6f); verticalLineTo(18f)
                curveTo(3f, 19.1f, 3.89f, 20f, 5f, 20f); horizontalLineTo(19f)
                curveTo(20.1f, 20f, 21f, 19.1f, 21f, 18f); verticalLineTo(6f)
                curveTo(21f, 4.9f, 20.1f, 4f, 19f, 4f); close()
                moveTo(11f, 15f); horizontalLineTo(9.5f); verticalLineTo(13f); horizontalLineTo(7.5f); verticalLineTo(15f); horizontalLineTo(6f); verticalLineTo(9f); horizontalLineTo(7.5f); verticalLineTo(11.5f); horizontalLineTo(9.5f); verticalLineTo(9f); horizontalLineTo(11f); close()
                moveTo(18f, 14f)
                curveTo(18f, 14.55f, 17.55f, 15f, 17f, 15f); horizontalLineTo(16.25f); verticalLineTo(16.5f); horizontalLineTo(14.75f); verticalLineTo(15f); horizontalLineTo(14f)
                curveTo(13.45f, 15f, 13f, 14.55f, 13f, 14f); verticalLineTo(10f)
                curveTo(13f, 9.45f, 13.45f, 9f, 14f, 9f); horizontalLineTo(17f)
                curveTo(17.55f, 9f, 18f, 9.45f, 18f, 10f); close()
                moveTo(14.5f, 13.5f); horizontalLineTo(16.5f); verticalLineTo(10.5f); horizontalLineTo(14.5f); close()
            }
        }
    }

    val MusicNote: ImageVector by lazy {
        icon("MusicNote") {
            path(fill = fill) {
                moveTo(12f, 3f); verticalLineTo(13.55f)
                curveTo(11.41f, 13.21f, 10.73f, 13f, 10f, 13f)
                curveTo(7.79f, 13f, 6f, 14.79f, 6f, 17f)
                curveTo(6f, 19.21f, 7.79f, 21f, 10f, 21f)
                curveTo(12.21f, 21f, 14f, 19.21f, 14f, 17f)
                verticalLineTo(7f); horizontalLineTo(18f); verticalLineTo(3f); close()
            }
        }
    }

    val LibraryMusic: ImageVector by lazy {
        icon("LibraryMusic") {
            path(fill = fill) {
                moveTo(20f, 2f); horizontalLineTo(8f)
                curveTo(6.9f, 2f, 6f, 2.9f, 6f, 4f); verticalLineTo(16f)
                curveTo(6f, 17.1f, 6.9f, 18f, 8f, 18f); horizontalLineTo(20f)
                curveTo(21.1f, 18f, 22f, 17.1f, 22f, 16f); verticalLineTo(4f)
                curveTo(22f, 2.9f, 21.1f, 2f, 20f, 2f); close()
                moveTo(18f, 7f); horizontalLineTo(15f); verticalLineTo(12.5f)
                curveTo(15f, 13.88f, 13.88f, 15f, 12.5f, 15f)
                curveTo(11.12f, 15f, 10f, 13.88f, 10f, 12.5f)
                curveTo(10f, 11.12f, 11.12f, 10f, 12.5f, 10f)
                curveTo(13.07f, 10f, 13.58f, 10.19f, 14f, 10.51f)
                verticalLineTo(5f); horizontalLineTo(18f); close()
                moveTo(4f, 6f); horizontalLineTo(2f); verticalLineTo(20f)
                curveTo(2f, 21.1f, 2.9f, 22f, 4f, 22f); horizontalLineTo(18f); verticalLineTo(20f); horizontalLineTo(4f); close()
            }
        }
    }

    val AudioFile: ImageVector by lazy {
        icon("AudioFile") {
            path(fill = fill) {
                moveTo(14f, 2f); horizontalLineTo(6f)
                curveTo(4.9f, 2f, 4f, 2.9f, 4f, 4f); verticalLineTo(20f)
                curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f); horizontalLineTo(18f)
                curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f); verticalLineTo(8f); close()
                moveTo(16f, 13f); horizontalLineTo(13f); verticalLineTo(16.75f)
                curveTo(13f, 18f, 11.99f, 19f, 10.75f, 19f)
                curveTo(9.51f, 19f, 8.5f, 18f, 8.5f, 16.75f)
                curveTo(8.5f, 15.51f, 9.51f, 14.5f, 10.75f, 14.5f)
                curveTo(11.2f, 14.5f, 11.62f, 14.64f, 11.97f, 14.88f)
                verticalLineTo(11f); horizontalLineTo(16f); close()
                moveTo(13f, 9f); verticalLineTo(3.5f); lineTo(18.5f, 9f); close()
            }
        }
    }

    val FolderOpen: ImageVector by lazy {
        icon("FolderOpen") {
            path(fill = fill) {
                moveTo(20f, 6f); horizontalLineTo(12f); lineTo(10f, 4f); horizontalLineTo(4f)
                curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f); verticalLineTo(18f)
                curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f); horizontalLineTo(20f)
                curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f); verticalLineTo(8f)
                curveTo(22f, 6.9f, 21.1f, 6f, 20f, 6f); close()
                moveTo(20f, 18f); horizontalLineTo(4f); verticalLineTo(8f); horizontalLineTo(20f); close()
            }
        }
    }

    val Album: ImageVector by lazy {
        icon("Album") {
            path(fill = fill) {
                moveTo(12f, 2f)
                curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f); close()
                moveTo(12f, 16.5f)
                curveTo(9.51f, 16.5f, 7.5f, 14.49f, 7.5f, 12f)
                curveTo(7.5f, 9.51f, 9.51f, 7.5f, 12f, 7.5f)
                curveTo(14.49f, 7.5f, 16.5f, 9.51f, 16.5f, 12f)
                curveTo(16.5f, 14.49f, 14.49f, 16.5f, 12f, 16.5f); close()
                moveTo(12f, 11f)
                curveTo(11.45f, 11f, 11f, 11.45f, 11f, 12f)
                curveTo(11f, 12.55f, 11.45f, 13f, 12f, 13f)
                curveTo(12.55f, 13f, 13f, 12.55f, 13f, 12f)
                curveTo(13f, 11.45f, 12.55f, 11f, 12f, 11f); close()
            }
        }
    }

    val DeleteOutline: ImageVector by lazy {
        icon("DeleteOutline") {
            path(fill = fill) {
                moveTo(6f, 19f)
                curveTo(6f, 20.1f, 6.9f, 21f, 8f, 21f); horizontalLineTo(16f)
                curveTo(17.1f, 21f, 18f, 20.1f, 18f, 19f); verticalLineTo(7f); horizontalLineTo(6f); close()
                moveTo(8f, 9f); horizontalLineTo(16f); verticalLineTo(19f); horizontalLineTo(8f); close()
                moveTo(15.5f, 4f); lineTo(14.5f, 3f); horizontalLineTo(9.5f); lineTo(8.5f, 4f); horizontalLineTo(5f); verticalLineTo(6f); horizontalLineTo(19f); verticalLineTo(4f); close()
            }
        }
    }

    val DeleteSweep: ImageVector by lazy {
        icon("DeleteSweep") {
            path(fill = fill) {
                moveTo(15f, 16f); horizontalLineTo(19f); verticalLineTo(18f); horizontalLineTo(15f); close()
                moveTo(15f, 8f); horizontalLineTo(22f); verticalLineTo(10f); horizontalLineTo(15f); close()
                moveTo(15f, 12f); horizontalLineTo(21f); verticalLineTo(14f); horizontalLineTo(15f); close()
                moveTo(3f, 18f)
                curveTo(3f, 19.1f, 3.9f, 20f, 5f, 20f); horizontalLineTo(11f)
                curveTo(12.1f, 20f, 13f, 19.1f, 13f, 18f); verticalLineTo(8f); horizontalLineTo(3f); close()
                moveTo(14f, 5f); horizontalLineTo(11f); lineTo(10f, 4f); horizontalLineTo(6f); lineTo(5f, 5f); horizontalLineTo(2f); verticalLineTo(7f); horizontalLineTo(14f); close()
            }
        }
    }

    val Headphones: ImageVector by lazy {
        icon("Headphones") {
            path(fill = fill) {
                moveTo(12f, 3f)
                curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f); verticalLineTo(19f)
                curveTo(3f, 20.1f, 3.9f, 21f, 5f, 21f); horizontalLineTo(9f); verticalLineTo(13f); horizontalLineTo(5f); verticalLineTo(12f)
                curveTo(5f, 8.13f, 8.13f, 5f, 12f, 5f)
                curveTo(15.87f, 5f, 19f, 8.13f, 19f, 12f); verticalLineTo(13f); horizontalLineTo(15f); verticalLineTo(21f); horizontalLineTo(19f)
                curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f); verticalLineTo(12f)
                curveTo(21f, 7.03f, 16.97f, 3f, 12f, 3f); close()
            }
        }
    }

    val Speaker: ImageVector by lazy {
        icon("Speaker") {
            path(fill = fill) {
                moveTo(17f, 2f); horizontalLineTo(7f)
                curveTo(5.9f, 2f, 5f, 2.9f, 5f, 4f); verticalLineTo(20f)
                curveTo(5f, 21.1f, 5.9f, 22f, 7f, 22f); horizontalLineTo(17f)
                curveTo(18.1f, 22f, 19f, 21.1f, 19f, 20f); verticalLineTo(4f)
                curveTo(19f, 2.9f, 18.1f, 2f, 17f, 2f); close()
                moveTo(12f, 4f)
                curveTo(13.1f, 4f, 14f, 4.9f, 14f, 6f)
                curveTo(14f, 7.1f, 13.1f, 8f, 12f, 8f)
                curveTo(10.9f, 8f, 10f, 7.1f, 10f, 6f)
                curveTo(10f, 4.9f, 10.9f, 4f, 12f, 4f); close()
                moveTo(12f, 20f)
                curveTo(9.24f, 20f, 7f, 17.76f, 7f, 15f)
                curveTo(7f, 12.24f, 9.24f, 10f, 12f, 10f)
                curveTo(14.76f, 10f, 17f, 12.24f, 17f, 15f)
                curveTo(17f, 17.76f, 14.76f, 20f, 12f, 20f); close()
                moveTo(12f, 12f)
                curveTo(10.34f, 12f, 9f, 13.34f, 9f, 15f)
                curveTo(9f, 16.66f, 10.34f, 18f, 12f, 18f)
                curveTo(13.66f, 18f, 15f, 16.66f, 15f, 15f)
                curveTo(15f, 13.34f, 13.66f, 12f, 12f, 12f); close()
            }
        }
    }

    val DarkMode: ImageVector by lazy {
        icon("DarkMode") {
            path(fill = fill) {
                moveTo(12f, 3f)
                curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f)
                curveTo(3f, 16.97f, 7.03f, 21f, 12f, 21f)
                curveTo(16.97f, 21f, 21f, 16.97f, 21f, 12f)
                curveTo(21f, 11.54f, 20.96f, 11.08f, 20.9f, 10.64f)
                curveTo(19.92f, 12.01f, 18.32f, 12.9f, 16.5f, 12.9f)
                curveTo(13.52f, 12.9f, 11.1f, 10.48f, 11.1f, 7.5f)
                curveTo(11.1f, 5.69f, 11.99f, 4.08f, 13.36f, 3.11f)
                curveTo(12.92f, 3.04f, 12.46f, 3f, 12f, 3f); close()
            }
        }
    }

    val LightMode: ImageVector by lazy {
        icon("LightMode") {
            path(fill = fill) {
                moveTo(12f, 7f)
                curveTo(9.24f, 7f, 7f, 9.24f, 7f, 12f)
                curveTo(7f, 14.76f, 9.24f, 17f, 12f, 17f)
                curveTo(14.76f, 17f, 17f, 14.76f, 17f, 12f)
                curveTo(17f, 9.24f, 14.76f, 7f, 12f, 7f); close()
                moveTo(11f, 1f); verticalLineTo(4f); horizontalLineTo(13f); verticalLineTo(1f); close()
                moveTo(11f, 20f); verticalLineTo(23f); horizontalLineTo(13f); verticalLineTo(20f); close()
                moveTo(1f, 11f); horizontalLineTo(4f); verticalLineTo(13f); horizontalLineTo(1f); close()
                moveTo(20f, 11f); horizontalLineTo(23f); verticalLineTo(13f); horizontalLineTo(20f); close()
                moveTo(4.22f, 5.64f); lineTo(6.34f, 7.76f); lineTo(7.76f, 6.34f); lineTo(5.64f, 4.22f); close()
                moveTo(16.24f, 17.66f); lineTo(18.36f, 19.78f); lineTo(19.78f, 18.36f); lineTo(17.66f, 16.24f); close()
                moveTo(18.36f, 4.22f); lineTo(16.24f, 6.34f); lineTo(17.66f, 7.76f); lineTo(19.78f, 5.64f); close()
                moveTo(6.34f, 16.24f); lineTo(4.22f, 18.36f); lineTo(5.64f, 19.78f); lineTo(7.76f, 17.66f); close()
            }
        }
    }

    val ExpandMore: ImageVector by lazy {
        icon("ExpandMore") {
            path(fill = fill) {
                moveTo(16.59f, 8.59f); lineTo(12f, 13.17f); lineTo(7.41f, 8.59f); lineTo(6f, 10f); lineTo(12f, 16f); lineTo(18f, 10f); close()
            }
        }
    }

    val ExpandLess: ImageVector by lazy {
        icon("ExpandLess") {
            path(fill = fill) {
                moveTo(12f, 8f); lineTo(6f, 14f); lineTo(7.41f, 15.41f); lineTo(12f, 10.83f); lineTo(16.59f, 15.41f); lineTo(18f, 14f); close()
            }
        }
    }

    val RestartAlt: ImageVector by lazy {
        icon("RestartAlt") {
            path(fill = fill) {
                moveTo(12f, 5f); verticalLineTo(2f); lineTo(8f, 6f); lineTo(12f, 10f); verticalLineTo(7f)
                curveTo(15.31f, 7f, 18f, 9.69f, 18f, 13f)
                curveTo(18f, 16.31f, 15.31f, 19f, 12f, 19f)
                curveTo(8.69f, 19f, 6f, 16.31f, 6f, 13f); horizontalLineTo(4f)
                curveTo(4f, 17.42f, 7.58f, 21f, 12f, 21f)
                curveTo(16.42f, 21f, 20f, 17.42f, 20f, 13f)
                curveTo(20f, 8.58f, 16.42f, 5f, 12f, 5f); close()
            }
        }
    }

    val Sync: ImageVector by lazy {
        icon("Sync") {
            path(fill = fill) {
                moveTo(12f, 4f); verticalLineTo(1f); lineTo(8f, 5f); lineTo(12f, 9f); verticalLineTo(6f)
                curveTo(15.31f, 6f, 18f, 8.69f, 18f, 12f)
                curveTo(18f, 13.01f, 17.75f, 13.97f, 17.3f, 14.8f); lineTo(18.76f, 16.26f)
                curveTo(19.54f, 15.03f, 20f, 13.57f, 20f, 12f)
                curveTo(20f, 7.58f, 16.42f, 4f, 12f, 4f); close()
                moveTo(12f, 18f)
                curveTo(8.69f, 18f, 6f, 15.31f, 6f, 12f)
                curveTo(6f, 10.99f, 6.25f, 10.03f, 6.7f, 9.2f); lineTo(5.24f, 7.74f)
                curveTo(4.46f, 8.97f, 4f, 10.43f, 4f, 12f)
                curveTo(4f, 16.42f, 7.58f, 20f, 12f, 20f); verticalLineTo(23f); lineTo(16f, 19f); lineTo(12f, 15f); close()
            }
        }
    }

    val Logout: ImageVector by lazy {
        icon("Logout", autoMirror = true) {
            path(fill = fill) {
                moveTo(17f, 7f); lineTo(15.59f, 8.41f); lineTo(18.17f, 11f); horizontalLineTo(8f); verticalLineTo(13f); horizontalLineTo(18.17f); lineTo(15.59f, 15.58f); lineTo(17f, 17f); lineTo(22f, 12f); close()
                moveTo(4f, 5f); horizontalLineTo(12f); verticalLineTo(3f); horizontalLineTo(4f)
                curveTo(2.9f, 3f, 2f, 3.9f, 2f, 5f); verticalLineTo(19f)
                curveTo(2f, 20.1f, 2.9f, 21f, 4f, 21f); horizontalLineTo(12f); verticalLineTo(19f); horizontalLineTo(4f); close()
            }
        }
    }

    val Lyrics: ImageVector by lazy {
        icon("Lyrics") {
            path(fill = fill) {
                moveTo(4f, 4f); horizontalLineTo(18f)
                curveTo(19.1f, 4f, 20f, 4.9f, 20f, 6f); verticalLineTo(16f)
                curveTo(20f, 17.1f, 19.1f, 18f, 18f, 18f); horizontalLineTo(7f); lineTo(3f, 22f); verticalLineTo(6f)
                curveTo(3f, 4.9f, 3.9f, 4f, 4f, 4f); close()
                moveTo(6f, 8f); verticalLineTo(10f); horizontalLineTo(16f); verticalLineTo(8f); close()
                moveTo(6f, 12f); verticalLineTo(14f); horizontalLineTo(13f); verticalLineTo(12f); close()
            }
        }
    }

    val MoreHoriz: ImageVector by lazy {
        icon("MoreHoriz") {
            path(fill = fill) {
                moveTo(6f, 10f)
                curveTo(4.9f, 10f, 4f, 10.9f, 4f, 12f)
                curveTo(4f, 13.1f, 4.9f, 14f, 6f, 14f)
                curveTo(7.1f, 14f, 8f, 13.1f, 8f, 12f)
                curveTo(8f, 10.9f, 7.1f, 10f, 6f, 10f); close()
                moveTo(18f, 10f)
                curveTo(16.9f, 10f, 16f, 10.9f, 16f, 12f)
                curveTo(16f, 13.1f, 16.9f, 14f, 18f, 14f)
                curveTo(19.1f, 14f, 20f, 13.1f, 20f, 12f)
                curveTo(20f, 10.9f, 19.1f, 10f, 18f, 10f); close()
                moveTo(12f, 10f)
                curveTo(10.9f, 10f, 10f, 10.9f, 10f, 12f)
                curveTo(10f, 13.1f, 10.9f, 14f, 12f, 14f)
                curveTo(13.1f, 14f, 14f, 13.1f, 14f, 12f)
                curveTo(14f, 10.9f, 13.1f, 10f, 12f, 10f); close()
            }
        }
    }

    val ContentCopy: ImageVector by lazy {
        icon("ContentCopy") {
            path(fill = fill) {
                moveTo(16f, 1f); horizontalLineTo(4f)
                curveTo(2.9f, 1f, 2f, 1.9f, 2f, 3f); verticalLineTo(17f); horizontalLineTo(4f); verticalLineTo(3f); horizontalLineTo(16f); close()
                moveTo(19f, 5f); horizontalLineTo(8f)
                curveTo(6.9f, 5f, 6f, 5.9f, 6f, 7f); verticalLineTo(21f)
                curveTo(6f, 22.1f, 6.9f, 23f, 8f, 23f); horizontalLineTo(19f)
                curveTo(20.1f, 23f, 21f, 22.1f, 21f, 21f); verticalLineTo(7f)
                curveTo(21f, 5.9f, 20.1f, 5f, 19f, 5f); close()
                moveTo(19f, 21f); horizontalLineTo(8f); verticalLineTo(7f); horizontalLineTo(19f); close()
            }
        }
    }

    val ChatBubbleOutline: ImageVector by lazy {
        icon("ChatBubbleOutline") {
            path(fill = fill) {
                moveTo(20f, 2f); horizontalLineTo(4f)
                curveTo(2.9f, 2f, 2f, 2.9f, 2f, 4f); verticalLineTo(22f); lineTo(6f, 18f); horizontalLineTo(20f)
                curveTo(21.1f, 18f, 22f, 17.1f, 22f, 16f); verticalLineTo(4f)
                curveTo(22f, 2.9f, 21.1f, 2f, 20f, 2f); close()
                moveTo(20f, 16f); horizontalLineTo(6f); lineTo(4f, 18f); verticalLineTo(4f); horizontalLineTo(20f); close()
            }
        }
    }

    val Forum: ImageVector by lazy {
        icon("Forum") {
            path(fill = fill) {
                moveTo(21f, 6f); horizontalLineTo(19f); verticalLineTo(15f); horizontalLineTo(6f); verticalLineTo(17f)
                curveTo(6f, 17.55f, 6.45f, 18f, 7f, 18f); horizontalLineTo(18f); lineTo(22f, 22f); verticalLineTo(7f)
                curveTo(22f, 6.45f, 21.55f, 6f, 21f, 6f); close()
                moveTo(17f, 12f); verticalLineTo(3f)
                curveTo(17f, 2.45f, 16.55f, 2f, 16f, 2f); horizontalLineTo(3f)
                curveTo(2.45f, 2f, 2f, 2.45f, 2f, 3f); verticalLineTo(17f); lineTo(6f, 13f); horizontalLineTo(16f)
                curveTo(16.55f, 13f, 17f, 12.55f, 17f, 12f); close()
            }
        }
    }

    val PublicGlobe: ImageVector by lazy {
        icon("PublicGlobe") {
            path(fill = fill, pathFillType = PathFillType.EvenOdd) {
                moveTo(12f, 2f)
                curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f); close()
                moveTo(11f, 19.93f)
                curveTo(7.05f, 19.44f, 4f, 16.08f, 4f, 12f)
                curveTo(4f, 11.38f, 4.08f, 10.79f, 4.21f, 10.21f)
                lineTo(9f, 15f); verticalLineTo(16f)
                curveTo(9f, 17.1f, 9.9f, 18f, 11f, 18f); close()
                moveTo(17.9f, 17.39f)
                curveTo(17.64f, 16.58f, 16.9f, 16f, 16f, 16f); horizontalLineTo(15f); verticalLineTo(13f)
                curveTo(15f, 12.45f, 14.55f, 12f, 14f, 12f); horizontalLineTo(8f); verticalLineTo(10f); horizontalLineTo(10f)
                curveTo(10.55f, 10f, 11f, 9.55f, 11f, 9f); verticalLineTo(7f); horizontalLineTo(13f)
                curveTo(14.1f, 7f, 15f, 6.1f, 15f, 5f); verticalLineTo(4.59f)
                curveTo(17.93f, 5.78f, 20f, 8.65f, 20f, 12f)
                curveTo(20f, 14.08f, 19.2f, 15.97f, 17.9f, 17.39f); close()
            }
        }
    }

    val Language: ImageVector by lazy {
        icon("Language") {
            path(fill = fill) {
                moveTo(11.99f, 2f)
                curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f)
                curveTo(2f, 17.52f, 6.47f, 22f, 11.99f, 22f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                curveTo(22f, 6.48f, 17.52f, 2f, 11.99f, 2f); close()
                moveTo(18.92f, 8f); horizontalLineTo(15.97f)
                curveTo(15.65f, 6.75f, 15.19f, 5.55f, 14.59f, 4.44f)
                curveTo(16.43f, 5.07f, 17.96f, 6.35f, 18.92f, 8f); close()
                moveTo(12f, 4.04f)
                curveTo(12.83f, 5.24f, 13.48f, 6.57f, 13.91f, 8f); horizontalLineTo(10.09f)
                curveTo(10.52f, 6.57f, 11.17f, 5.24f, 12f, 4.04f); close()
                moveTo(4.26f, 14f)
                curveTo(4.1f, 13.36f, 4f, 12.69f, 4f, 12f)
                curveTo(4f, 11.31f, 4.1f, 10.64f, 4.26f, 10f); horizontalLineTo(7.64f)
                curveTo(7.56f, 10.66f, 7.5f, 11.32f, 7.5f, 12f)
                curveTo(7.5f, 12.68f, 7.56f, 13.34f, 7.64f, 14f); close()
                moveTo(5.08f, 16f); horizontalLineTo(8.03f)
                curveTo(8.35f, 17.25f, 8.81f, 18.45f, 9.41f, 19.56f)
                curveTo(7.57f, 18.93f, 6.04f, 17.66f, 5.08f, 16f); close()
                moveTo(8.03f, 8f); horizontalLineTo(5.08f)
                curveTo(6.04f, 6.34f, 7.57f, 5.07f, 9.41f, 4.44f)
                curveTo(8.81f, 5.55f, 8.35f, 6.75f, 8.03f, 8f); close()
                moveTo(12f, 19.96f)
                curveTo(11.17f, 18.76f, 10.52f, 17.43f, 10.09f, 16f); horizontalLineTo(13.91f)
                curveTo(13.48f, 17.43f, 12.83f, 18.76f, 12f, 19.96f); close()
                moveTo(14.34f, 14f); horizontalLineTo(9.66f)
                curveTo(9.57f, 13.34f, 9.5f, 12.68f, 9.5f, 12f)
                curveTo(9.5f, 11.32f, 9.57f, 10.65f, 9.66f, 10f); horizontalLineTo(14.34f)
                curveTo(14.43f, 10.65f, 14.5f, 11.32f, 14.5f, 12f)
                curveTo(14.5f, 12.68f, 14.43f, 13.34f, 14.34f, 14f); close()
                moveTo(14.59f, 19.56f)
                curveTo(15.19f, 18.45f, 15.65f, 17.25f, 15.97f, 16f); horizontalLineTo(18.92f)
                curveTo(17.96f, 17.65f, 16.43f, 18.93f, 14.59f, 19.56f); close()
                moveTo(16.36f, 14f)
                curveTo(16.44f, 13.34f, 16.5f, 12.68f, 16.5f, 12f)
                curveTo(16.5f, 11.32f, 16.44f, 10.66f, 16.36f, 10f); horizontalLineTo(19.74f)
                curveTo(19.9f, 10.64f, 20f, 11.31f, 20f, 12f)
                curveTo(20f, 12.69f, 19.9f, 13.36f, 19.74f, 14f); close()
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            path(fill = fill) {
                moveTo(9f, 16.17f); lineTo(4.83f, 12f); lineTo(3.41f, 13.41f); lineTo(9f, 19f); lineTo(21f, 7f); lineTo(19.59f, 5.59f); close()
            }
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            path(fill = fill) {
                moveTo(5f, 20f); horizontalLineTo(19f); verticalLineTo(18f); horizontalLineTo(5f); close()
                moveTo(19f, 9f); horizontalLineTo(15f); verticalLineTo(3f); horizontalLineTo(9f); verticalLineTo(9f); horizontalLineTo(5f); lineTo(12f, 16f); close()
            }
        }
    }

    val DownloadDone: ImageVector by lazy {
        icon("DownloadDone") {
            path(fill = fill) {
                moveTo(5f, 18f); horizontalLineTo(19f); verticalLineTo(20f); horizontalLineTo(5f); close()
                moveTo(9.6f, 15.3f); lineTo(5f, 10.7f); lineTo(6.4f, 9.3f); lineTo(9.6f, 12.5f); lineTo(17.6f, 4.5f); lineTo(19f, 5.9f); close()
            }
        }
    }

    val QrCode: ImageVector by lazy {
        icon("QrCode") {
            path(fill = fill) {
                moveTo(3f, 11f); horizontalLineTo(11f); verticalLineTo(3f); horizontalLineTo(3f); close()
                moveTo(5f, 5f); horizontalLineTo(9f); verticalLineTo(9f); horizontalLineTo(5f); close()
                moveTo(3f, 21f); horizontalLineTo(11f); verticalLineTo(13f); horizontalLineTo(3f); close()
                moveTo(5f, 15f); horizontalLineTo(9f); verticalLineTo(19f); horizontalLineTo(5f); close()
                moveTo(13f, 3f); verticalLineTo(11f); horizontalLineTo(21f); verticalLineTo(3f); close()
                moveTo(19f, 9f); horizontalLineTo(15f); verticalLineTo(5f); horizontalLineTo(19f); close()
                moveTo(19f, 19f); horizontalLineTo(21f); verticalLineTo(21f); horizontalLineTo(19f); close()
                moveTo(13f, 13f); horizontalLineTo(15f); verticalLineTo(15f); horizontalLineTo(13f); close()
                moveTo(15f, 15f); horizontalLineTo(17f); verticalLineTo(17f); horizontalLineTo(15f); close()
                moveTo(13f, 17f); horizontalLineTo(15f); verticalLineTo(19f); horizontalLineTo(13f); close()
                moveTo(15f, 19f); horizontalLineTo(17f); verticalLineTo(21f); horizontalLineTo(15f); close()
                moveTo(17f, 17f); horizontalLineTo(19f); verticalLineTo(19f); horizontalLineTo(17f); close()
                moveTo(17f, 13f); horizontalLineTo(19f); verticalLineTo(15f); horizontalLineTo(17f); close()
                moveTo(19f, 15f); horizontalLineTo(21f); verticalLineTo(17f); horizontalLineTo(19f); close()
            }
        }
    }

    val Computer: ImageVector by lazy {
        icon("Computer") {
            path(fill = fill) {
                moveTo(20f, 18f)
                curveTo(21.1f, 18f, 21.99f, 17.1f, 21.99f, 16f); lineTo(22f, 6f)
                curveTo(22f, 4.9f, 21.1f, 4f, 20f, 4f); horizontalLineTo(4f)
                curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f); verticalLineTo(16f)
                curveTo(2f, 17.1f, 2.9f, 18f, 4f, 18f); horizontalLineTo(0f); verticalLineTo(20f); horizontalLineTo(24f); verticalLineTo(18f); close()
                moveTo(4f, 6f); horizontalLineTo(20f); verticalLineTo(16f); horizontalLineTo(4f); close()
            }
        }
    }

    val Smartphone: ImageVector by lazy {
        icon("Smartphone") {
            path(fill = fill) {
                moveTo(17f, 1.01f); lineTo(7f, 1f)
                curveTo(5.9f, 1f, 5f, 1.9f, 5f, 3f); verticalLineTo(21f)
                curveTo(5f, 22.1f, 5.9f, 23f, 7f, 23f); horizontalLineTo(17f)
                curveTo(18.1f, 23f, 19f, 22.1f, 19f, 21f); verticalLineTo(3f)
                curveTo(19f, 1.9f, 18.1f, 1.01f, 17f, 1.01f); close()
                moveTo(17f, 19f); horizontalLineTo(7f); verticalLineTo(5f); horizontalLineTo(17f); close()
            }
        }
    }

    val Usb: ImageVector by lazy {
        icon("Usb") {
            path(fill = fill) {
                moveTo(15f, 7f); verticalLineTo(11f); horizontalLineTo(16f); verticalLineTo(13f); horizontalLineTo(13f); verticalLineTo(5f); horizontalLineTo(15f); lineTo(12f, 1f); lineTo(9f, 5f); horizontalLineTo(11f); verticalLineTo(13f); horizontalLineTo(8f); verticalLineTo(10.93f)
                curveTo(8.7f, 10.56f, 9.2f, 9.85f, 9.2f, 9f)
                curveTo(9.2f, 7.79f, 8.21f, 6.8f, 7f, 6.8f)
                curveTo(5.79f, 6.8f, 4.8f, 7.79f, 4.8f, 9f)
                curveTo(4.8f, 9.85f, 5.3f, 10.56f, 6f, 10.93f); verticalLineTo(13f)
                curveTo(6f, 14.1f, 6.9f, 15f, 8f, 15f); horizontalLineTo(11f); verticalLineTo(18.05f)
                curveTo(10.29f, 18.41f, 9.8f, 19.14f, 9.8f, 20f)
                curveTo(9.8f, 21.21f, 10.79f, 22.2f, 12f, 22.2f)
                curveTo(13.21f, 22.2f, 14.2f, 21.21f, 14.2f, 20f)
                curveTo(14.2f, 19.14f, 13.71f, 18.41f, 13f, 18.05f); verticalLineTo(15f); horizontalLineTo(16f)
                curveTo(17.1f, 15f, 18f, 14.1f, 18f, 13f); verticalLineTo(11f); horizontalLineTo(19f); verticalLineTo(7f); close()
            }
        }
    }
}
