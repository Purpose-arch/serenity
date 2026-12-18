package com.serenity.vpn.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Crisp, solid-silhouette Apple SF Symbols-style icon set for Serenity.
 * Built on a 24x24 optical grid with balanced mass and clean rounded contours.
 */
object SereneIcons {
    private val ink = SolidColor(Color.Black)

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()

    private fun ImageVector.Builder.fillPath(
        fillType: PathFillType = PathFillType.NonZero,
        alpha: Float = 1f,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) {
        path(
            fill = ink,
            fillAlpha = alpha,
            pathFillType = fillType,
            pathBuilder = block,
        )
    }

    private fun ImageVector.Builder.strokePath(
        width: Float = 2.0f,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) {
        path(
            stroke = ink,
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        )
    }

    /** Solid modern SF-style house with arched doorway cutout. */
    val Home: ImageVector by lazy {
        icon("SereneHome") {
            fillPath(PathFillType.EvenOdd) {
                moveTo(10.75f, 3.55f)
                quadTo(12f, 2.5f, 13.25f, 3.55f)
                lineTo(20.1f, 9.25f)
                quadTo(20.85f, 9.9f, 20.85f, 10.9f)
                lineTo(20.85f, 11.4f)
                quadTo(20.85f, 12.1f, 20.15f, 12.1f)
                lineTo(19.2f, 12.1f)
                lineTo(19.2f, 18.2f)
                quadTo(19.2f, 20.5f, 16.9f, 20.5f)
                lineTo(7.1f, 20.5f)
                quadTo(4.8f, 20.5f, 4.8f, 18.2f)
                lineTo(4.8f, 12.1f)
                lineTo(3.85f, 12.1f)
                quadTo(3.15f, 12.1f, 3.15f, 11.4f)
                lineTo(3.15f, 10.9f)
                quadTo(3.15f, 9.9f, 3.9f, 9.25f)
                close()
                // Door cutout
                moveTo(9.8f, 20.5f)
                lineTo(9.8f, 15.6f)
                arcTo(2.2f, 2.2f, 0f, false, true, 14.2f, 15.6f)
                lineTo(14.2f, 20.5f)
                close()
            }
        }
    }

    /** Crisp SF-style dual-bar globe / network node icon (filled outer + clean arcs). */
    val Servers: ImageVector by lazy {
        icon("SereneServers") {
            fillPath(PathFillType.EvenOdd) {
                // Outer rounded-pill top bar
                moveTo(6f, 4.5f)
                lineTo(18f, 4.5f)
                quadTo(20.5f, 4.5f, 20.5f, 7f)
                lineTo(20.5f, 8.6f)
                quadTo(20.5f, 11.1f, 18f, 11.1f)
                lineTo(6f, 11.1f)
                quadTo(3.5f, 11.1f, 3.5f, 8.6f)
                lineTo(3.5f, 7f)
                quadTo(3.5f, 4.5f, 6f, 4.5f)
                close()
                // Status dot cutout
                moveTo(8.3f, 7.8f)
                arcTo(1.2f, 1.2f, 0f, true, false, 5.9f, 7.8f)
                arcTo(1.2f, 1.2f, 0f, true, false, 8.3f, 7.8f)
                close()
                // Second rounded-pill bottom bar
                moveTo(6f, 12.9f)
                lineTo(18f, 12.9f)
                quadTo(20.5f, 12.9f, 20.5f, 15.4f)
                lineTo(20.5f, 17f)
                quadTo(20.5f, 19.5f, 18f, 19.5f)
                lineTo(6f, 19.5f)
                quadTo(3.5f, 19.5f, 3.5f, 17f)
                lineTo(3.5f, 15.4f)
                quadTo(3.5f, 12.9f, 6f, 12.9f)
                close()
                // Status dot cutout
                moveTo(8.3f, 16.2f)
                arcTo(1.2f, 1.2f, 0f, true, false, 5.9f, 16.2f)
                arcTo(1.2f, 1.2f, 0f, true, false, 8.3f, 16.2f)
                close()
            }
        }
    }

    /** Sleek stacked rounded layers (filled top card + two clean lower shelves). */
    val Subscriptions: ImageVector by lazy {
        icon("SereneSubscriptions") {
            fillPath {
                moveTo(11.1f, 3.7f)
                quadTo(12f, 3.25f, 12.9f, 3.7f)
                lineTo(20.1f, 7.35f)
                quadTo(21f, 7.8f, 20.1f, 8.25f)
                lineTo(12.9f, 11.9f)
                quadTo(12f, 12.35f, 11.1f, 11.9f)
                lineTo(3.9f, 8.25f)
                quadTo(3f, 7.8f, 3.9f, 7.35f)
                close()
            }
            strokePath(2.1f) {
                moveTo(4.2f, 12.3f)
                lineTo(11.3f, 15.9f)
                quadTo(12f, 16.25f, 12.7f, 15.9f)
                lineTo(19.8f, 12.3f)
            }
            strokePath(2.1f) {
                moveTo(4.2f, 16.5f)
                lineTo(11.3f, 20.1f)
                quadTo(12f, 20.45f, 12.7f, 20.1f)
                lineTo(19.8f, 16.5f)
            }
        }
    }

    /** Crisp filled rounded gear mathematically centered at (12, 12) inside [2.4, 21.6]. */
    val Settings: ImageVector by lazy {
        icon("SereneSettings") {
            fillPath(PathFillType.EvenOdd) {
                moveTo(10.35f, 2.4f)
                lineTo(13.65f, 2.4f)
                lineTo(14.15f, 4.65f)
                lineTo(15.85f, 5.35f)
                lineTo(17.75f, 4.15f)
                lineTo(20.05f, 6.45f)
                lineTo(18.85f, 8.35f)
                lineTo(19.55f, 10.05f)
                lineTo(21.6f, 10.55f)
                lineTo(21.6f, 13.45f)
                lineTo(19.55f, 13.95f)
                lineTo(18.85f, 15.65f)
                lineTo(20.05f, 17.55f)
                lineTo(17.75f, 19.85f)
                lineTo(15.85f, 18.65f)
                lineTo(14.15f, 19.35f)
                lineTo(13.65f, 21.6f)
                lineTo(10.35f, 21.6f)
                lineTo(9.85f, 19.35f)
                lineTo(8.15f, 18.65f)
                lineTo(6.25f, 19.85f)
                lineTo(3.95f, 17.55f)
                lineTo(5.15f, 15.65f)
                lineTo(4.45f, 13.95f)
                lineTo(2.4f, 13.45f)
                lineTo(2.4f, 10.55f)
                lineTo(4.45f, 10.05f)
                lineTo(5.15f, 8.35f)
                lineTo(3.95f, 6.45f)
                lineTo(6.25f, 4.15f)
                lineTo(8.15f, 5.35f)
                lineTo(9.85f, 4.65f)
                close()
                moveTo(15.1f, 12f)
                arcTo(3.1f, 3.1f, 0f, true, false, 8.9f, 12f)
                arcTo(3.1f, 3.1f, 0f, true, false, 15.1f, 12f)
                close()
            }
        }
    }

    /** Bold, perfectly centered Apple-style power glyph. */
    val Power: ImageVector by lazy {
        icon("SerenePower") {
            strokePath(2.3f) {
                moveTo(12f, 3.4f)
                lineTo(12f, 11.2f)
            }
            strokePath(2.3f) {
                moveTo(6.9f, 6.6f)
                arcTo(7.6f, 7.6f, 0f, true, false, 17.1f, 6.6f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        icon("SerenePlus") {
            strokePath(2.2f) {
                moveTo(12f, 5.0f)
                lineTo(12f, 19.0f)
                moveTo(5.0f, 12f)
                lineTo(19.0f, 12f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("SereneCheck") {
            strokePath(2.4f) {
                moveTo(5.0f, 12.6f)
                lineTo(9.8f, 17.4f)
                lineTo(19.0f, 7.2f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        icon("SereneRefresh") {
            strokePath(2.0f) {
                moveTo(19.6f, 12f)
                arcTo(7.6f, 7.6f, 0f, true, true, 17.2f, 6.5f)
                lineTo(19.9f, 9.2f)
                moveTo(19.9f, 4.6f)
                lineTo(19.9f, 9.2f)
                lineTo(15.3f, 9.2f)
            }
        }
    }

    val Trash: ImageVector by lazy {
        icon("SereneTrash") {
            fillPath(PathFillType.EvenOdd) {
                moveTo(9.6f, 3.6f)
                lineTo(14.4f, 3.6f)
                quadTo(15.6f, 3.6f, 15.6f, 4.8f)
                lineTo(15.6f, 5.8f)
                lineTo(19.2f, 5.8f)
                quadTo(20.1f, 5.8f, 20.1f, 6.7f)
                quadTo(20.1f, 7.6f, 19.2f, 7.6f)
                lineTo(4.8f, 7.6f)
                quadTo(3.9f, 7.6f, 3.9f, 6.7f)
                quadTo(3.9f, 5.8f, 4.8f, 5.8f)
                lineTo(8.4f, 5.8f)
                lineTo(8.4f, 4.8f)
                quadTo(8.4f, 3.6f, 9.6f, 3.6f)
                close()
                moveTo(6.3f, 8.9f)
                lineTo(17.7f, 8.9f)
                lineTo(16.9f, 18.8f)
                quadTo(16.7f, 20.6f, 14.9f, 20.6f)
                lineTo(9.1f, 20.6f)
                quadTo(7.3f, 20.6f, 7.1f, 18.8f)
                close()
            }
        }
    }

    val Shield: ImageVector by lazy {
        icon("SereneShield") {
            fillPath(PathFillType.EvenOdd) {
                moveTo(12f, 3.0f)
                lineTo(19.4f, 6.0f)
                lineTo(19.4f, 11.7f)
                curveTo(19.4f, 16.4f, 16.1f, 19.6f, 12f, 21.0f)
                curveTo(7.9f, 19.6f, 4.6f, 16.4f, 4.6f, 11.7f)
                lineTo(4.6f, 6.0f)
                close()
                moveTo(15.7f, 9.6f)
                lineTo(14.5f, 8.4f)
                lineTo(11.1f, 11.8f)
                lineTo(9.5f, 10.2f)
                lineTo(8.3f, 11.4f)
                lineTo(11.1f, 14.2f)
                close()
            }
        }
    }

    val Wifi: ImageVector by lazy {
        icon("SereneWifi") {
            strokePath(2.0f) {
                moveTo(3.2f, 9.2f)
                arcTo(12.4f, 12.4f, 0f, false, true, 20.8f, 9.2f)
                moveTo(6.5f, 12.7f)
                arcTo(7.9f, 7.9f, 0f, false, true, 17.5f, 12.7f)
                moveTo(9.6f, 16.0f)
                arcTo(3.8f, 3.8f, 0f, false, true, 14.4f, 16.0f)
            }
            fillPath {
                moveTo(13.4f, 18.8f)
                arcTo(1.4f, 1.4f, 0f, true, true, 10.6f, 18.8f)
                arcTo(1.4f, 1.4f, 0f, true, true, 13.4f, 18.8f)
                close()
            }
        }
    }

    val Cellular: ImageVector by lazy {
        icon("SereneCellular") {
            strokePath(2.3f) {
                moveTo(5.2f, 18.8f)
                lineTo(5.2f, 15.8f)
                moveTo(9.7f, 18.8f)
                lineTo(9.7f, 12.6f)
                moveTo(14.3f, 18.8f)
                lineTo(14.3f, 9.2f)
                moveTo(18.8f, 18.8f)
                lineTo(18.8f, 5.4f)
            }
        }
    }

    val Apps: ImageVector by lazy {
        icon("SereneApps") {
            fillPath {
                moveTo(5.8f, 3.8f); lineTo(8.6f, 3.8f); quadTo(10.6f, 3.8f, 10.6f, 5.8f); lineTo(10.6f, 8.6f)
                quadTo(10.6f, 10.6f, 8.6f, 10.6f); lineTo(5.8f, 10.6f); quadTo(3.8f, 10.6f, 3.8f, 8.6f); lineTo(3.8f, 5.8f)
                quadTo(3.8f, 3.8f, 5.8f, 3.8f); close()
                moveTo(15.4f, 3.8f); lineTo(18.2f, 3.8f); quadTo(20.2f, 3.8f, 20.2f, 5.8f); lineTo(20.2f, 8.6f)
                quadTo(20.2f, 10.6f, 18.2f, 10.6f); lineTo(15.4f, 10.6f); quadTo(13.4f, 10.6f, 13.4f, 8.6f); lineTo(13.4f, 5.8f)
                quadTo(13.4f, 3.8f, 15.4f, 3.8f); close()
                moveTo(5.8f, 13.4f); lineTo(8.6f, 13.4f); quadTo(10.6f, 13.4f, 10.6f, 15.4f); lineTo(10.6f, 18.2f)
                quadTo(10.6f, 20.2f, 8.6f, 20.2f); lineTo(5.8f, 20.2f); quadTo(3.8f, 20.2f, 3.8f, 18.2f); lineTo(3.8f, 15.4f)
                quadTo(3.8f, 13.4f, 5.8f, 13.4f); close()
                moveTo(15.4f, 13.4f); lineTo(18.2f, 13.4f); quadTo(20.2f, 13.4f, 20.2f, 15.4f); lineTo(20.2f, 18.2f)
                quadTo(20.2f, 20.2f, 18.2f, 20.2f); lineTo(15.4f, 20.2f); quadTo(13.4f, 20.2f, 13.4f, 18.2f); lineTo(13.4f, 15.4f)
                quadTo(13.4f, 13.4f, 15.4f, 13.4f); close()
            }
        }
    }

    val Battery: ImageVector by lazy {
        icon("SereneBattery") {
            strokePath(1.9f) {
                moveTo(5f, 7.5f)
                lineTo(16.5f, 7.5f)
                quadTo(18.5f, 7.5f, 18.5f, 9.5f)
                lineTo(18.5f, 14.5f)
                quadTo(18.5f, 16.5f, 16.5f, 16.5f)
                lineTo(5f, 16.5f)
                quadTo(3f, 16.5f, 3f, 14.5f)
                lineTo(3f, 9.5f)
                quadTo(3f, 7.5f, 5f, 7.5f)
                close()
                moveTo(21f, 10.6f)
                lineTo(21f, 13.4f)
            }
            fillPath {
                moveTo(11.7f, 9.2f)
                lineTo(8.5f, 12.6f)
                lineTo(10.8f, 12.6f)
                lineTo(9.8f, 15.2f)
                lineTo(13.0f, 11.6f)
                lineTo(10.7f, 11.6f)
                close()
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("SereneChevronRight") {
            strokePath(2.1f) {
                moveTo(9.2f, 6.2f)
                lineTo(15.2f, 12f)
                lineTo(9.2f, 17.8f)
            }
        }
    }
}
