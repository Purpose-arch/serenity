package com.serenity.vpn.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Refined SF-Symbols-inspired geometric icon set for Serenity.
 * Balanced optical padding on a 24x24 grid with consistent rounded strokes and true arcs.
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

    private fun ImageVector.Builder.strokePath(
        width: Float = 1.8f,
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

    private fun ImageVector.Builder.fillPath(
        alpha: Float = 1f,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) {
        path(
            fill = ink,
            fillAlpha = alpha,
            pathBuilder = block,
        )
    }

    /** Soft-filled modern house with rounded roof and recessed door arch. */
    val Home: ImageVector by lazy {
        icon("SereneHome") {
            strokePath(1.9f) {
                moveTo(3.5f, 10.6f)
                lineTo(10.8f, 4.35f)
                quadTo(12f, 3.35f, 13.2f, 4.35f)
                lineTo(20.5f, 10.6f)
            }
            strokePath(1.85f) {
                moveTo(5.75f, 9.1f)
                lineTo(5.75f, 17.6f)
                quadTo(5.75f, 20f, 8.15f, 20f)
                lineTo(15.85f, 20f)
                quadTo(18.25f, 20f, 18.25f, 17.6f)
                lineTo(18.25f, 9.1f)
            }
            strokePath(1.8f) {
                moveTo(10f, 19.8f)
                lineTo(10f, 15.6f)
                arcTo(2f, 2f, 0f, false, true, 14f, 15.6f)
                lineTo(14f, 19.8f)
            }
        }
    }

    /** Elegant geometric globe with latitude & meridian arcs (clean server-location symbol). */
    val Servers: ImageVector by lazy {
        icon("SereneServers") {
            strokePath(1.85f) {
                moveTo(20.5f, 12f)
                arcTo(8.5f, 8.5f, 0f, true, true, 3.5f, 12f)
                arcTo(8.5f, 8.5f, 0f, true, true, 20.5f, 12f)
                close()
            }
            strokePath(1.6f) {
                moveTo(3.8f, 12f)
                lineTo(20.2f, 12f)
                moveTo(12f, 3.5f)
                curveTo(14.8f, 6.2f, 15.6f, 9f, 15.6f, 12f)
                curveTo(15.6f, 15f, 14.8f, 17.8f, 12f, 20.5f)
                moveTo(12f, 3.5f)
                curveTo(9.2f, 6.2f, 8.4f, 9f, 8.4f, 12f)
                curveTo(8.4f, 15f, 9.2f, 17.8f, 12f, 20.5f)
            }
        }
    }

    /** Layered subscription cards with rounded concentric depth. */
    val Subscriptions: ImageVector by lazy {
        icon("SereneSubscriptions") {
            strokePath(1.85f) {
                moveTo(12f, 4.2f)
                lineTo(20.2f, 8.4f)
                lineTo(12f, 12.6f)
                lineTo(3.8f, 8.4f)
                close()
            }
            strokePath(1.85f) {
                moveTo(4.2f, 12.4f)
                lineTo(12f, 16.4f)
                lineTo(19.8f, 12.4f)
            }
            strokePath(1.85f) {
                moveTo(4.2f, 16.2f)
                lineTo(12f, 20.2f)
                lineTo(19.8f, 16.2f)
            }
        }
    }

    /** Refined rounded precision sliders with crisp circular knobs. */
    val Settings: ImageVector by lazy {
        icon("SereneSettings") {
            strokePath(1.85f) {
                moveTo(4f, 7f)
                lineTo(12.2f, 7f)
                moveTo(17.8f, 7f)
                lineTo(20f, 7f)
                moveTo(4f, 17f)
                lineTo(6.2f, 17f)
                moveTo(11.8f, 17f)
                lineTo(20f, 17f)
                moveTo(4f, 12f)
                lineTo(20f, 12f)
            }
            strokePath(1.85f) {
                moveTo(17.6f, 7f)
                arcTo(2.6f, 2.6f, 0f, true, true, 12.4f, 7f)
                arcTo(2.6f, 2.6f, 0f, true, true, 17.6f, 7f)
                close()
                moveTo(11.6f, 17f)
                arcTo(2.6f, 2.6f, 0f, true, true, 6.4f, 17f)
                arcTo(2.6f, 2.6f, 0f, true, true, 11.6f, 17f)
                close()
            }
        }
    }

    /** Symmetrical Apple-style power glyph. */
    val Power: ImageVector by lazy {
        icon("SerenePower") {
            strokePath(2.2f) {
                moveTo(12f, 3.8f)
                lineTo(12f, 11.2f)
            }
            strokePath(2.2f) {
                moveTo(7.05f, 6.85f)
                arcTo(7.4f, 7.4f, 0f, true, false, 16.95f, 6.85f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        icon("SerenePlus") {
            strokePath(2.0f) {
                moveTo(12f, 5.2f)
                lineTo(12f, 18.8f)
                moveTo(5.2f, 12f)
                lineTo(18.8f, 12f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("SereneCheck") {
            strokePath(2.2f) {
                moveTo(5.2f, 12.6f)
                lineTo(9.8f, 17.2f)
                lineTo(18.8f, 7.2f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        icon("SereneRefresh") {
            strokePath(1.85f) {
                moveTo(19.5f, 12f)
                arcTo(7.5f, 7.5f, 0f, true, true, 17.3f, 6.7f)
                lineTo(19.8f, 9.2f)
                moveTo(19.8f, 4.8f)
                lineTo(19.8f, 9.2f)
                lineTo(15.4f, 9.2f)
            }
        }
    }

    val Trash: ImageVector by lazy {
        icon("SereneTrash") {
            strokePath(1.8f) {
                moveTo(5f, 7.2f)
                lineTo(19f, 7.2f)
                moveTo(9.5f, 7.2f)
                lineTo(9.5f, 5.2f)
                quadTo(9.5f, 4.2f, 10.5f, 4.2f)
                lineTo(13.5f, 4.2f)
                quadTo(14.5f, 4.2f, 14.5f, 5.2f)
                lineTo(14.5f, 7.2f)
                moveTo(7.2f, 7.2f)
                lineTo(8f, 18.4f)
                quadTo(8.15f, 20f, 9.8f, 20f)
                lineTo(14.2f, 20f)
                quadTo(15.85f, 20f, 16f, 18.4f)
                lineTo(16.8f, 7.2f)
            }
        }
    }

    val Shield: ImageVector by lazy {
        icon("SereneShield") {
            strokePath(1.85f) {
                moveTo(12f, 3.6f)
                lineTo(19.2f, 6.4f)
                lineTo(19.2f, 11.8f)
                curveTo(19.2f, 16.2f, 16f, 19.2f, 12f, 20.6f)
                curveTo(8f, 19.2f, 4.8f, 16.2f, 4.8f, 11.8f)
                lineTo(4.8f, 6.4f)
                close()
            }
            strokePath(1.85f) {
                moveTo(9.1f, 12.2f)
                lineTo(11.1f, 14.2f)
                lineTo(15.2f, 10f)
            }
        }
    }

    val Wifi: ImageVector by lazy {
        icon("SereneWifi") {
            strokePath(1.85f) {
                moveTo(3.4f, 9.4f)
                arcTo(12.2f, 12.2f, 0f, false, true, 20.6f, 9.4f)
                moveTo(6.6f, 12.8f)
                arcTo(7.8f, 7.8f, 0f, false, true, 17.4f, 12.8f)
                moveTo(9.6f, 16f)
                arcTo(3.8f, 3.8f, 0f, false, true, 14.4f, 16f)
            }
            fillPath {
                moveTo(13.2f, 18.6f)
                arcTo(1.2f, 1.2f, 0f, true, true, 10.8f, 18.6f)
                arcTo(1.2f, 1.2f, 0f, true, true, 13.2f, 18.6f)
                close()
            }
        }
    }

    val Cellular: ImageVector by lazy {
        icon("SereneCellular") {
            strokePath(2.0f) {
                moveTo(5.5f, 18.5f)
                lineTo(5.5f, 16f)
                moveTo(9.8f, 18.5f)
                lineTo(9.8f, 13f)
                moveTo(14.2f, 18.5f)
                lineTo(14.2f, 9.8f)
                moveTo(18.5f, 18.5f)
                lineTo(18.5f, 6f)
            }
        }
    }

    val Apps: ImageVector by lazy {
        icon("SereneApps") {
            strokePath(1.85f) {
                moveTo(5.5f, 4.5f)
                lineTo(8.5f, 4.5f)
                quadTo(10f, 4.5f, 10f, 6f)
                lineTo(10f, 9f)
                quadTo(10f, 10.5f, 8.5f, 10.5f)
                lineTo(5.5f, 10.5f)
                quadTo(4f, 10.5f, 4f, 9f)
                lineTo(4f, 6f)
                quadTo(4f, 4.5f, 5.5f, 4.5f)
                close()
                moveTo(15.5f, 4.5f)
                lineTo(18.5f, 4.5f)
                quadTo(20f, 4.5f, 20f, 6f)
                lineTo(20f, 9f)
                quadTo(20f, 10.5f, 18.5f, 10.5f)
                lineTo(15.5f, 10.5f)
                quadTo(14f, 10.5f, 14f, 9f)
                lineTo(14f, 6f)
                quadTo(14f, 4.5f, 15.5f, 4.5f)
                close()
                moveTo(5.5f, 14f)
                lineTo(8.5f, 14f)
                quadTo(10f, 14f, 10f, 15.5f)
                lineTo(10f, 18.5f)
                quadTo(10f, 20f, 8.5f, 20f)
                lineTo(5.5f, 20f)
                quadTo(4f, 20f, 4f, 18.5f)
                lineTo(4f, 15.5f)
                quadTo(4f, 14f, 5.5f, 14f)
                close()
                moveTo(15.5f, 14f)
                lineTo(18.5f, 14f)
                quadTo(20f, 14f, 20f, 15.5f)
                lineTo(20f, 18.5f)
                quadTo(20f, 20f, 18.5f, 20f)
                lineTo(15.5f, 20f)
                quadTo(14f, 20f, 14f, 18.5f)
                lineTo(14f, 15.5f)
                quadTo(14f, 14f, 15.5f, 14f)
                close()
            }
        }
    }

    val Battery: ImageVector by lazy {
        icon("SereneBattery") {
            strokePath(1.85f) {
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
            strokePath(1.75f) {
                moveTo(11.6f, 9.8f)
                lineTo(9.4f, 12.2f)
                lineTo(11.4f, 12.2f)
                lineTo(10.2f, 14.4f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("SereneChevronRight") {
            strokePath(1.9f) {
                moveTo(9.4f, 6.2f)
                lineTo(15.2f, 12f)
                lineTo(9.4f, 17.8f)
            }
        }
    }
}
