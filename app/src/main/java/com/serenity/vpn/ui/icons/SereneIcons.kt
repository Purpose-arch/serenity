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

    /** Sleek SF-style stacked subscription cards (front solid card + two crisp recessed shelves). */
    val Subscriptions: ImageVector by lazy {
        icon("SereneSubscriptions") {
            // Back top shelf
            fillPath(alpha = 0.36f) {
                moveTo(8.2f, 3.6f)
                lineTo(15.8f, 3.6f)
                quadTo(17.1f, 3.6f, 17.3f, 4.9f)
                lineTo(6.7f, 4.9f)
                quadTo(6.9f, 3.6f, 8.2f, 3.6f)
                close()
            }
            // Middle shelf
            fillPath(alpha = 0.62f) {
                moveTo(6.2f, 6.2f)
                lineTo(17.8f, 6.2f)
                quadTo(19.3f, 6.2f, 19.5f, 7.8f)
                lineTo(4.5f, 7.8f)
                quadTo(4.7f, 6.2f, 6.2f, 6.2f)
                close()
            }
            // Front solid card with clean pill cutouts
            fillPath(PathFillType.EvenOdd) {
                moveTo(5.6f, 9.2f)
                lineTo(18.4f, 9.2f)
                quadTo(20.6f, 9.2f, 20.6f, 11.4f)
                lineTo(20.6f, 17.8f)
                quadTo(20.6f, 20.0f, 18.4f, 20.0f)
                lineTo(5.6f, 20.0f)
                quadTo(3.4f, 20.0f, 3.4f, 17.8f)
                lineTo(3.4f, 11.4f)
                quadTo(3.4f, 9.2f, 5.6f, 9.2f)
                close()
                // Crisp inner bar cutout (subscription line)
                moveTo(7.4f, 13.0f)
                lineTo(13.8f, 13.0f)
                quadTo(14.7f, 13.0f, 14.7f, 13.85f)
                quadTo(14.7f, 14.7f, 13.8f, 14.7f)
                lineTo(7.4f, 14.7f)
                quadTo(6.5f, 14.7f, 6.5f, 13.85f)
                quadTo(6.5f, 13.0f, 7.4f, 13.0f)
                close()
                // Secondary short bar cutout
                moveTo(7.4f, 16.0f)
                lineTo(11.0f, 16.0f)
                quadTo(11.8f, 16.0f, 11.8f, 16.75f)
                quadTo(11.8f, 17.5f, 11.0f, 17.5f)
                lineTo(7.4f, 17.5f)
                quadTo(6.5f, 17.5f, 6.5f, 16.75f)
                quadTo(6.5f, 16.0f, 7.4f, 16.0f)
                close()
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

    /** Balanced rounded pill-cross with solid optical weight. */
    val Plus: ImageVector by lazy {
        icon("SerenePlus") {
            fillPath {
                // Vertical arm
                moveTo(12f, 4.6f)
                arcTo(1.35f, 1.35f, 0f, false, true, 13.35f, 5.95f)
                lineTo(13.35f, 10.65f)
                lineTo(18.05f, 10.65f)
                arcTo(1.35f, 1.35f, 0f, false, true, 19.4f, 12.0f)
                arcTo(1.35f, 1.35f, 0f, false, true, 18.05f, 13.35f)
                lineTo(13.35f, 13.35f)
                lineTo(13.35f, 18.05f)
                arcTo(1.35f, 1.35f, 0f, false, true, 12.0f, 19.4f)
                arcTo(1.35f, 1.35f, 0f, false, true, 10.65f, 18.05f)
                lineTo(10.65f, 13.35f)
                lineTo(5.95f, 13.35f)
                arcTo(1.35f, 1.35f, 0f, false, true, 4.6f, 12.0f)
                arcTo(1.35f, 1.35f, 0f, false, true, 5.95f, 10.65f)
                lineTo(10.65f, 10.65f)
                lineTo(10.65f, 5.95f)
                arcTo(1.35f, 1.35f, 0f, false, true, 12.0f, 4.6f)
                close()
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

    /** Balanced dual-arc sync/recheck arrows centered on (12, 12). */
    val Refresh: ImageVector by lazy {
        icon("SereneRefresh") {
            strokePath(2.15f) {
                // Top clockwise arc
                moveTo(5.2f, 9.8f)
                arcTo(7.1f, 7.1f, 0f, false, true, 17.6f, 7.3f)
                // Bottom clockwise arc
                moveTo(18.8f, 14.2f)
                arcTo(7.1f, 7.1f, 0f, false, true, 6.4f, 16.7f)
            }
            // Crisp top-right arrowhead
            fillPath {
                moveTo(18.7f, 4.6f)
                lineTo(19.4f, 9.0f)
                quadTo(19.5f, 9.7f, 18.8f, 9.6f)
                lineTo(14.4f, 8.9f)
                quadTo(13.8f, 8.8f, 14.2f, 8.3f)
                lineTo(18.1f, 4.4f)
                quadTo(18.6f, 4.0f, 18.7f, 4.6f)
                close()
            }
            // Crisp bottom-left arrowhead
            fillPath {
                moveTo(5.3f, 19.4f)
                lineTo(4.6f, 15.0f)
                quadTo(4.5f, 14.3f, 5.2f, 14.4f)
                lineTo(9.6f, 15.1f)
                quadTo(10.2f, 15.2f, 9.8f, 15.7f)
                lineTo(5.9f, 19.6f)
                quadTo(5.4f, 20.0f, 5.3f, 19.4f)
                close()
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

    /** Minimal rounded pencil icon for inline editing. */
    val Edit: ImageVector by lazy {
        icon("SereneEdit") {
            fillPath {
                moveTo(16.6f, 3.8f)
                quadTo(17.7f, 2.7f, 18.8f, 3.8f)
                lineTo(20.2f, 5.2f)
                quadTo(21.3f, 6.3f, 20.2f, 7.4f)
                lineTo(18.7f, 8.9f)
                lineTo(15.1f, 5.3f)
                close()
                moveTo(13.9f, 6.5f)
                lineTo(17.5f, 10.1f)
                lineTo(8.7f, 18.9f)
                quadTo(8.3f, 19.3f, 7.8f, 19.4f)
                lineTo(4.4f, 20.2f)
                quadTo(3.6f, 20.4f, 3.8f, 19.6f)
                lineTo(4.6f, 16.2f)
                quadTo(4.7f, 15.7f, 5.1f, 15.3f)
                close()
            }
        }
    }

    /** Rounded document/log sheet with crisp horizontal line cutouts. */
    val Document: ImageVector by lazy {
        icon("SereneDocument") {
            fillPath(PathFillType.EvenOdd) {
                moveTo(7.0f, 3.2f)
                lineTo(17.0f, 3.2f)
                quadTo(19.2f, 3.2f, 19.2f, 5.4f)
                lineTo(19.2f, 18.6f)
                quadTo(19.2f, 20.8f, 17.0f, 20.8f)
                lineTo(7.0f, 20.8f)
                quadTo(4.8f, 20.8f, 4.8f, 18.6f)
                lineTo(4.8f, 5.4f)
                quadTo(4.8f, 3.2f, 7.0f, 3.2f)
                close()
                // Line 1
                moveTo(8.2f, 7.7f)
                lineTo(15.8f, 7.7f)
                quadTo(16.6f, 7.7f, 16.6f, 8.5f)
                quadTo(16.6f, 9.3f, 15.8f, 9.3f)
                lineTo(8.2f, 9.3f)
                quadTo(7.4f, 9.3f, 7.4f, 8.5f)
                quadTo(7.4f, 7.7f, 8.2f, 7.7f)
                close()
                // Line 2
                moveTo(8.2f, 11.2f)
                lineTo(15.8f, 11.2f)
                quadTo(16.6f, 11.2f, 16.6f, 12.0f)
                quadTo(16.6f, 12.8f, 15.8f, 12.8f)
                lineTo(8.2f, 12.8f)
                quadTo(7.4f, 12.8f, 7.4f, 12.0f)
                quadTo(7.4f, 11.2f, 8.2f, 11.2f)
                close()
                // Line 3
                moveTo(8.2f, 14.7f)
                lineTo(12.8f, 14.7f)
                quadTo(13.6f, 14.7f, 13.6f, 15.5f)
                quadTo(13.6f, 16.3f, 12.8f, 16.3f)
                lineTo(8.2f, 16.3f)
                quadTo(7.4f, 16.3f, 7.4f, 15.5f)
                quadTo(7.4f, 14.7f, 8.2f, 14.7f)
                close()
            }
        }
    }

    /** Clean overlapping rounded cards for copy action. */
    val Copy: ImageVector by lazy {
        icon("SereneCopy") {
            strokePath(1.9f) {
                moveTo(9.8f, 8.0f)
                lineTo(17.4f, 8.0f)
                quadTo(19.4f, 8.0f, 19.4f, 10.0f)
                lineTo(19.4f, 18.2f)
                quadTo(19.4f, 20.2f, 17.4f, 20.2f)
                lineTo(9.8f, 20.2f)
                quadTo(7.8f, 20.2f, 7.8f, 18.2f)
                lineTo(7.8f, 10.0f)
                quadTo(7.8f, 8.0f, 9.8f, 8.0f)
                close()
            }
            strokePath(1.9f) {
                moveTo(15.6f, 5.2f)
                quadTo(15.6f, 3.8f, 14.0f, 3.8f)
                lineTo(6.6f, 3.8f)
                quadTo(4.6f, 3.8f, 4.6f, 5.8f)
                lineTo(4.6f, 14.0f)
                quadTo(4.6f, 15.6f, 6.0f, 15.6f)
            }
        }
    }

    /** Solid rounded info badge with crisp i cutout. */
    val Info: ImageVector by lazy {
        icon("SereneInfo") {
            fillPath(PathFillType.EvenOdd) {
                moveTo(12f, 3.0f)
                arcTo(9.0f, 9.0f, 0f, true, false, 12f, 21.0f)
                arcTo(9.0f, 9.0f, 0f, true, false, 12f, 3.0f)
                close()
                // Dot
                moveTo(12f, 7.1f)
                arcTo(1.1f, 1.1f, 0f, true, true, 12f, 9.3f)
                arcTo(1.1f, 1.1f, 0f, true, true, 12f, 7.1f)
                close()
                // Stem
                moveTo(11.0f, 11.2f)
                quadTo(11.0f, 10.5f, 12.0f, 10.5f)
                quadTo(13.0f, 10.5f, 13.0f, 11.2f)
                lineTo(13.0f, 16.0f)
                quadTo(13.0f, 16.9f, 12.0f, 16.9f)
                quadTo(11.0f, 16.9f, 11.0f, 16.0f)
                close()
            }
        }
    }
}
