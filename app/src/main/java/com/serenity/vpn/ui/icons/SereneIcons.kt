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
 * Clean geometric icon set for Serenity.
 * Built on a 24x24 optical grid with balanced contours and consistent weight.
 * `Home` is intentionally preserved verbatim.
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
        alpha: Float = 1f,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) {
        path(
            stroke = ink,
            strokeAlpha = alpha,
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        )
    }

    /** Sculptural sanctuary arch home icon with smooth bezier dome and rounded doorway cutout. */
    val Home: ImageVector by lazy {
        icon("SereneHome") {
            fillPath(PathFillType.EvenOdd) {
                moveTo(10.3f, 3.35f)
                quadTo(12f, 2.0f, 13.7f, 3.35f)
                lineTo(19.95f, 8.35f)
                quadTo(21.15f, 9.35f, 21.15f, 10.9f)
                lineTo(21.15f, 17.6f)
                quadTo(21.15f, 21.0f, 17.75f, 21.0f)
                lineTo(6.25f, 21.0f)
                quadTo(2.85f, 21.0f, 2.85f, 17.6f)
                lineTo(2.85f, 10.9f)
                quadTo(2.85f, 9.35f, 4.05f, 8.35f)
                close()
                // Smooth arched portal cutout
                moveTo(9.35f, 21.0f)
                lineTo(9.35f, 15.1f)
                arcTo(2.65f, 2.65f, 0f, false, true, 14.65f, 15.1f)
                lineTo(14.65f, 21.0f)
                close()
            }
            // Subtle inner skylight dot at upper roof center
            fillPath(alpha = 0.28f) {
                moveTo(12f, 7.3f)
                arcTo(1.25f, 1.25f, 0f, true, false, 12f, 9.8f)
                arcTo(1.25f, 1.25f, 0f, true, false, 12f, 7.3f)
                close()
            }
        }
    }

    /** Solid circle with true circular-arc rounded navigation arrow cutout (exact Set C trace). */
    val Servers: ImageVector by lazy {
        icon("SereneServers") {
            fillPath(PathFillType.EvenOdd) {
                moveTo(12.0f, 2.8f)
                arcTo(9.2f, 9.2f, 0f, true, false, 12.0f, 21.2f)
                arcTo(9.2f, 9.2f, 0f, true, false, 12.0f, 2.8f)
                close()
                moveTo(14.94f, 8.25f)
                arcTo(0.62f, 0.62f, 0f, false, true, 15.75f, 9.06f)
                lineTo(12.90f, 15.78f)
                arcTo(0.72f, 0.72f, 0f, false, true, 11.55f, 15.72f)
                lineTo(10.89f, 13.69f)
                arcTo(0.90f, 0.90f, 0f, false, false, 10.31f, 13.11f)
                lineTo(8.28f, 12.45f)
                arcTo(0.72f, 0.72f, 0f, false, true, 8.22f, 11.10f)
                close()
            }
        }
    }

    /** Bold interlocking subscription link icon (clean SF Symbols geometry). */
    val Subscriptions: ImageVector by lazy {
        icon("SereneSubscriptions") {
            strokePath(width = 2.6f) {
                moveTo(10.15f, 13.85f)
                lineTo(13.85f, 10.15f)
                moveTo(10.9f, 7.8f)
                lineTo(12.85f, 5.85f)
                arcTo(3.85f, 3.85f, 0f, false, true, 18.3f, 11.3f)
                lineTo(16.35f, 13.25f)
                moveTo(13.1f, 16.2f)
                lineTo(11.15f, 18.15f)
                arcTo(3.85f, 3.85f, 0f, false, true, 5.7f, 12.7f)
                lineTo(7.65f, 10.75f)
            }
        }
    }

    /** Smooth chunky 6-tooth rounded gear with circular center cutout (exact Set B trace). */
    val Settings: ImageVector by lazy {
        icon("SereneSettings") {
            fillPath(PathFillType.EvenOdd) {
                moveTo(9.97f, 4.02f)
                quadTo(10.17f, 2.98f, 11.22f, 2.98f)
                lineTo(12.78f, 2.98f)
                quadTo(13.83f, 2.98f, 14.03f, 4.02f)
                lineTo(14.11f, 4.45f)
                quadTo(14.31f, 5.48f, 15.22f, 6.00f)
                lineTo(15.58f, 6.21f)
                quadTo(16.49f, 6.74f, 17.49f, 6.39f)
                lineTo(17.90f, 6.25f)
                quadTo(18.89f, 5.90f, 19.42f, 6.81f)
                lineTo(20.20f, 8.17f)
                quadTo(20.72f, 9.08f, 19.93f, 9.77f)
                lineTo(19.60f, 10.05f)
                quadTo(18.80f, 10.74f, 18.80f, 11.79f)
                lineTo(18.80f, 12.21f)
                quadTo(18.80f, 13.26f, 19.60f, 13.95f)
                lineTo(19.93f, 14.23f)
                quadTo(20.72f, 14.92f, 20.20f, 15.83f)
                lineTo(19.42f, 17.19f)
                quadTo(18.89f, 18.10f, 17.90f, 17.75f)
                lineTo(17.49f, 17.61f)
                quadTo(16.49f, 17.26f, 15.58f, 17.79f)
                lineTo(15.22f, 18.00f)
                quadTo(14.31f, 18.52f, 14.11f, 19.55f)
                lineTo(14.03f, 19.98f)
                quadTo(13.83f, 21.02f, 12.78f, 21.02f)
                lineTo(11.22f, 21.02f)
                quadTo(10.17f, 21.02f, 9.97f, 19.98f)
                lineTo(9.89f, 19.55f)
                quadTo(9.69f, 18.52f, 8.78f, 18.00f)
                lineTo(8.42f, 17.79f)
                quadTo(7.51f, 17.26f, 6.51f, 17.61f)
                lineTo(6.10f, 17.75f)
                quadTo(5.11f, 18.10f, 4.58f, 17.19f)
                lineTo(3.80f, 15.83f)
                quadTo(3.28f, 14.92f, 4.07f, 14.23f)
                lineTo(4.40f, 13.95f)
                quadTo(5.20f, 13.26f, 5.20f, 12.21f)
                lineTo(5.20f, 11.79f)
                quadTo(5.20f, 10.74f, 4.40f, 10.05f)
                lineTo(4.07f, 9.77f)
                quadTo(3.28f, 9.08f, 3.80f, 8.17f)
                lineTo(4.58f, 6.81f)
                quadTo(5.11f, 5.90f, 6.10f, 6.25f)
                lineTo(6.51f, 6.39f)
                quadTo(7.51f, 6.74f, 8.42f, 6.21f)
                lineTo(8.78f, 6.00f)
                quadTo(9.69f, 5.48f, 9.89f, 4.45f)
                close()
                moveTo(12.0f, 8.87f)
                arcTo(3.13f, 3.13f, 0f, true, false, 12.0f, 15.13f)
                arcTo(3.13f, 3.13f, 0f, true, false, 12.0f, 8.87f)
                close()
            }
        }
    }

    /** Crisp sculptural Apple-style power glyph with balanced weight. */
    val Power: ImageVector by lazy {
        icon("SerenePower") {
            strokePath(width = 2.5f) {
                moveTo(12f, 3.4f)
                lineTo(12f, 10.8f)
            }
            strokePath(width = 2.35f, alpha = 0.92f) {
                moveTo(6.75f, 6.75f)
                arcTo(7.65f, 7.65f, 0f, true, false, 17.25f, 6.75f)
            }
        }
    }

    /** Soft capsule plus with subtle rounded weight. */
    val Plus: ImageVector by lazy {
        icon("SerenePlus") {
            fillPath {
                moveTo(12f, 4.5f)
                arcTo(1.45f, 1.45f, 0f, false, true, 13.45f, 5.95f)
                lineTo(13.45f, 10.55f)
                lineTo(18.05f, 10.55f)
                arcTo(1.45f, 1.45f, 0f, false, true, 19.5f, 12.0f)
                arcTo(1.45f, 1.45f, 0f, false, true, 18.05f, 13.45f)
                lineTo(13.45f, 13.45f)
                lineTo(13.45f, 18.05f)
                arcTo(1.45f, 1.45f, 0f, false, true, 12.0f, 19.5f)
                arcTo(1.45f, 1.45f, 0f, false, true, 10.55f, 18.05f)
                lineTo(10.55f, 13.45f)
                lineTo(5.95f, 13.45f)
                arcTo(1.45f, 1.45f, 0f, false, true, 4.5f, 12.0f)
                arcTo(1.45f, 1.45f, 0f, false, true, 5.95f, 10.55f)
                lineTo(10.55f, 10.55f)
                lineTo(10.55f, 5.95f)
                arcTo(1.45f, 1.45f, 0f, false, true, 12.0f, 4.5f)
                close()
            }
        }
    }

    /** Crisp rounded checkmark with optical balance. */
    val Check: ImageVector by lazy {
        icon("SereneCheck") {
            strokePath(width = 2.5f) {
                moveTo(5.0f, 12.6f)
                lineTo(9.8f, 17.4f)
                lineTo(19.0f, 7.0f)
            }
        }
    }

    /** Fluid rounded opposing sync arcs with capsule-rounded arrowheads. */
    val Refresh: ImageVector by lazy {
        icon("SereneRefresh") {
            strokePath(width = 2.2f) {
                moveTo(5.0f, 10.2f)
                arcTo(7.2f, 7.2f, 0f, false, true, 17.5f, 7.1f)
            }
            strokePath(width = 2.2f, alpha = 0.78f) {
                moveTo(19.0f, 13.8f)
                arcTo(7.2f, 7.2f, 0f, false, true, 6.5f, 16.9f)
            }
            strokePath(width = 2.1f) {
                moveTo(18.1f, 4.6f)
                lineTo(18.0f, 8.1f)
                lineTo(14.5f, 8.0f)
            }
            strokePath(width = 2.1f, alpha = 0.78f) {
                moveTo(5.9f, 19.4f)
                lineTo(6.0f, 15.9f)
                lineTo(9.5f, 16.0f)
            }
        }
    }

    /** Soft rounded trash bin with floating translucent lid and clean pill slots. */
    val Trash: ImageVector by lazy {
        icon("SereneTrash") {
            fillPath(alpha = 0.62f) {
                moveTo(9.4f, 3.3f)
                lineTo(14.6f, 3.3f)
                quadTo(15.8f, 3.3f, 15.8f, 4.5f)
                lineTo(15.8f, 5.5f)
                lineTo(19.2f, 5.5f)
                quadTo(20.2f, 5.5f, 20.2f, 6.5f)
                quadTo(20.2f, 7.5f, 19.2f, 7.5f)
                lineTo(4.8f, 7.5f)
                quadTo(3.8f, 7.5f, 3.8f, 6.5f)
                quadTo(3.8f, 5.5f, 4.8f, 5.5f)
                lineTo(8.2f, 5.5f)
                lineTo(8.2f, 4.5f)
                quadTo(8.2f, 3.3f, 9.4f, 3.3f)
                close()
            }
            fillPath(PathFillType.EvenOdd) {
                moveTo(6.1f, 8.9f)
                lineTo(17.9f, 8.9f)
                lineTo(17.0f, 18.6f)
                quadTo(16.8f, 20.8f, 14.6f, 20.8f)
                lineTo(9.4f, 20.8f)
                quadTo(7.2f, 20.8f, 7.0f, 18.6f)
                close()
                moveTo(10.0f, 11.4f)
                quadTo(10.8f, 11.4f, 10.8f, 12.2f)
                lineTo(10.8f, 17.2f)
                quadTo(10.8f, 18.0f, 10.0f, 18.0f)
                quadTo(9.2f, 18.0f, 9.2f, 17.2f)
                lineTo(9.2f, 12.2f)
                quadTo(9.2f, 11.4f, 10.0f, 11.4f)
                close()
                moveTo(14.0f, 11.4f)
                quadTo(14.8f, 11.4f, 14.8f, 12.2f)
                lineTo(14.8f, 17.2f)
                quadTo(14.8f, 18.0f, 14.0f, 18.0f)
                quadTo(13.2f, 18.0f, 13.2f, 17.2f)
                lineTo(13.2f, 12.2f)
                quadTo(13.2f, 11.4f, 14.0f, 11.4f)
                close()
            }
        }
    }

    /** Plump solid rounded shield with crisp checkmark cutout (Set B). */
    val Shield: ImageVector by lazy {
        icon("SereneShield") {
            fillPath(PathFillType.EvenOdd) {
                moveTo(11.15f, 3.05f)
                quadTo(12.0f, 2.65f, 12.85f, 3.05f)
                lineTo(18.65f, 5.55f)
                quadTo(19.65f, 6.0f, 19.65f, 7.15f)
                lineTo(19.65f, 11.4f)
                curveTo(19.65f, 15.95f, 16.5f, 19.45f, 12.55f, 21.05f)
                quadTo(12.0f, 21.25f, 11.45f, 21.05f)
                curveTo(7.5f, 19.45f, 4.35f, 15.95f, 4.35f, 11.4f)
                lineTo(4.35f, 7.15f)
                quadTo(4.35f, 6.0f, 5.35f, 5.55f)
                close()
                moveTo(9.07f, 11.43f)
                lineTo(10.85f, 13.20f)
                lineTo(15.03f, 8.98f)
                arcTo(1.02f, 1.02f, 0f, false, true, 16.47f, 10.42f)
                lineTo(11.38f, 15.56f)
                quadTo(10.85f, 16.10f, 10.32f, 15.57f)
                lineTo(7.63f, 12.87f)
                arcTo(1.02f, 1.02f, 0f, false, true, 9.07f, 11.43f)
                close()
            }
        }
    }

    /** Layered optical Wifi waves with progressive depth fade and solid core droplet. */
    val Wifi: ImageVector by lazy {
        icon("SereneWifi") {
            strokePath(width = 2.15f, alpha = 0.44f) {
                moveTo(3.1f, 9.3f)
                arcTo(12.5f, 12.5f, 0f, false, true, 20.9f, 9.3f)
            }
            strokePath(width = 2.15f, alpha = 0.72f) {
                moveTo(6.4f, 12.8f)
                arcTo(8.0f, 8.0f, 0f, false, true, 17.6f, 12.8f)
            }
            strokePath(width = 2.15f) {
                moveTo(9.6f, 16.0f)
                arcTo(3.8f, 3.8f, 0f, false, true, 14.4f, 16.0f)
            }
            fillPath {
                moveTo(13.65f, 18.85f)
                arcTo(1.65f, 1.65f, 0f, true, true, 10.35f, 18.85f)
                arcTo(1.65f, 1.65f, 0f, true, true, 13.65f, 18.85f)
                close()
            }
        }
    }

    /** Progressive capsule signal bars for cellular connectivity. */
    val Cellular: ImageVector by lazy {
        icon("SereneCellular") {
            strokePath(width = 2.8f, alpha = 0.40f) {
                moveTo(5.0f, 18.8f)
                lineTo(5.0f, 16.0f)
            }
            strokePath(width = 2.8f, alpha = 0.62f) {
                moveTo(9.6f, 18.8f)
                lineTo(9.6f, 12.6f)
            }
            strokePath(width = 2.8f, alpha = 0.82f) {
                moveTo(14.3f, 18.8f)
                lineTo(14.3f, 9.1f)
            }
            strokePath(width = 2.8f) {
                moveTo(19.0f, 18.8f)
                lineTo(19.0f, 5.4f)
            }
        }
    }

    /** Balanced 2x2 plump rounded squircle grid with alternating duotone opacity (Set C). */
    val Apps: ImageVector by lazy {
        icon("SereneApps") {
            fillPath {
                moveTo(5.40f, 3.15f)
                lineTo(8.55f, 3.15f)
                quadTo(10.80f, 3.15f, 10.80f, 5.40f)
                lineTo(10.80f, 8.55f)
                quadTo(10.80f, 10.80f, 8.55f, 10.80f)
                lineTo(5.40f, 10.80f)
                quadTo(3.15f, 10.80f, 3.15f, 8.55f)
                lineTo(3.15f, 5.40f)
                quadTo(3.15f, 3.15f, 5.40f, 3.15f)
                close()
                moveTo(15.45f, 13.20f)
                lineTo(18.60f, 13.20f)
                quadTo(20.85f, 13.20f, 20.85f, 15.45f)
                lineTo(20.85f, 18.60f)
                quadTo(20.85f, 20.85f, 18.60f, 20.85f)
                lineTo(15.45f, 20.85f)
                quadTo(13.20f, 20.85f, 13.20f, 18.60f)
                lineTo(13.20f, 15.45f)
                quadTo(13.20f, 13.20f, 15.45f, 13.20f)
                close()
            }
            fillPath(alpha = 0.48f) {
                moveTo(15.45f, 3.15f)
                lineTo(18.60f, 3.15f)
                quadTo(20.85f, 3.15f, 20.85f, 5.40f)
                lineTo(20.85f, 8.55f)
                quadTo(20.85f, 10.80f, 18.60f, 10.80f)
                lineTo(15.45f, 10.80f)
                quadTo(13.20f, 10.80f, 13.20f, 8.55f)
                lineTo(13.20f, 5.40f)
                quadTo(13.20f, 3.15f, 15.45f, 3.15f)
                close()
                moveTo(5.40f, 13.20f)
                lineTo(8.55f, 13.20f)
                quadTo(10.80f, 13.20f, 10.80f, 15.45f)
                lineTo(10.80f, 18.60f)
                quadTo(10.80f, 20.85f, 8.55f, 20.85f)
                lineTo(5.40f, 20.85f)
                quadTo(3.15f, 20.85f, 3.15f, 18.60f)
                lineTo(3.15f, 15.45f)
                quadTo(3.15f, 13.20f, 5.40f, 13.20f)
                close()
            }
        }
    }

    /** Dual-tone glass battery capsule with crisp bolt cutout. */
    val Battery: ImageVector by lazy {
        icon("SereneBattery") {
            fillPath(alpha = 0.22f) {
                moveTo(5.2f, 7.3f)
                lineTo(16.2f, 7.3f)
                quadTo(18.6f, 7.3f, 18.6f, 9.7f)
                lineTo(18.6f, 14.3f)
                quadTo(18.6f, 16.7f, 16.2f, 16.7f)
                lineTo(5.2f, 16.7f)
                quadTo(2.8f, 16.7f, 2.8f, 14.3f)
                lineTo(2.8f, 9.7f)
                quadTo(2.8f, 7.3f, 5.2f, 7.3f)
                close()
            }
            strokePath(width = 1.85f) {
                moveTo(5.2f, 7.3f)
                lineTo(16.2f, 7.3f)
                quadTo(18.6f, 7.3f, 18.6f, 9.7f)
                lineTo(18.6f, 14.3f)
                quadTo(18.6f, 16.7f, 16.2f, 16.7f)
                lineTo(5.2f, 16.7f)
                quadTo(2.8f, 16.7f, 2.8f, 14.3f)
                lineTo(2.8f, 9.7f)
                quadTo(2.8f, 7.3f, 5.2f, 7.3f)
                close()
                moveTo(21.1f, 10.5f)
                lineTo(21.1f, 13.5f)
            }
            fillPath {
                moveTo(11.9f, 8.9f)
                lineTo(8.5f, 12.6f)
                lineTo(10.8f, 12.6f)
                lineTo(9.7f, 15.4f)
                lineTo(13.1f, 11.4f)
                lineTo(10.8f, 11.4f)
                close()
            }
        }
    }

    /** Balanced rounded chevron. */
    val ChevronRight: ImageVector by lazy {
        icon("SereneChevronRight") {
            strokePath(width = 2.3f) {
                moveTo(9.2f, 6.2f)
                lineTo(15.2f, 12f)
                lineTo(9.2f, 17.8f)
            }
        }
    }

    /** Dual-tone rounded stylus with soft translucent cap. */
    val Edit: ImageVector by lazy {
        icon("SereneEdit") {
            fillPath(alpha = 0.45f) {
                moveTo(16.4f, 3.7f)
                quadTo(17.7f, 2.4f, 19.0f, 3.7f)
                lineTo(20.3f, 5.0f)
                quadTo(21.6f, 6.3f, 20.3f, 7.6f)
                lineTo(18.7f, 9.2f)
                lineTo(14.8f, 5.3f)
                close()
            }
            fillPath {
                moveTo(13.8f, 6.3f)
                lineTo(17.7f, 10.2f)
                lineTo(8.8f, 19.1f)
                quadTo(8.3f, 19.6f, 7.6f, 19.7f)
                lineTo(4.2f, 20.3f)
                quadTo(3.4f, 20.4f, 3.6f, 19.6f)
                lineTo(4.3f, 16.2f)
                quadTo(4.4f, 15.5f, 4.9f, 15.0f)
                close()
            }
        }
    }

    /** Bold rounded-square terminal outline with crisp chevron prompt and underscore (Set C). */
    val Document: ImageVector by lazy {
        icon("SereneDocument") {
            strokePath(width = 2.25f) {
                moveTo(7.70f, 3.60f)
                lineTo(16.30f, 3.60f)
                quadTo(20.40f, 3.60f, 20.40f, 7.70f)
                lineTo(20.40f, 16.30f)
                quadTo(20.40f, 20.40f, 16.30f, 20.40f)
                lineTo(7.70f, 20.40f)
                quadTo(3.60f, 20.40f, 3.60f, 16.30f)
                lineTo(3.60f, 7.70f)
                quadTo(3.60f, 3.60f, 7.70f, 3.60f)
                close()
            }
            strokePath(width = 2.2f) {
                moveTo(7.95f, 8.95f)
                lineTo(11.35f, 12.0f)
                lineTo(7.95f, 15.05f)
                moveTo(12.55f, 15.05f)
                lineTo(16.15f, 15.05f)
            }
        }
    }

    /** Layered dual-tone glass copy cards. */
    val Copy: ImageVector by lazy {
        icon("SereneCopy") {
            fillPath(alpha = 0.34f) {
                moveTo(6.8f, 3.4f)
                lineTo(14.2f, 3.4f)
                quadTo(16.2f, 3.4f, 16.2f, 5.4f)
                lineTo(16.2f, 6.4f)
                lineTo(10.0f, 6.4f)
                quadTo(6.6f, 6.4f, 6.6f, 9.8f)
                lineTo(6.6f, 16.2f)
                lineTo(6.8f, 16.2f)
                quadTo(4.6f, 16.2f, 4.6f, 14.0f)
                lineTo(4.6f, 5.6f)
                quadTo(4.6f, 3.4f, 6.8f, 3.4f)
                close()
            }
            fillPath {
                moveTo(10.0f, 7.8f)
                lineTo(17.2f, 7.8f)
                quadTo(19.6f, 7.8f, 19.6f, 10.2f)
                lineTo(19.6f, 18.0f)
                quadTo(19.6f, 20.4f, 17.2f, 20.4f)
                lineTo(10.0f, 20.4f)
                quadTo(7.6f, 20.4f, 7.6f, 18.0f)
                lineTo(7.6f, 10.2f)
                quadTo(7.6f, 7.8f, 10.0f, 7.8f)
                close()
            }
        }
    }

    /** Solid circle with crisp lowercase i cutout (Set B). */
    val Info: ImageVector by lazy {
        icon("SereneInfo") {
            fillPath(PathFillType.EvenOdd) {
                moveTo(12.0f, 2.8f)
                arcTo(9.2f, 9.2f, 0f, true, false, 12.0f, 21.2f)
                arcTo(9.2f, 9.2f, 0f, true, false, 12.0f, 2.8f)
                close()
                // Crisp dot cutout
                moveTo(12.0f, 6.25f)
                arcTo(1.38f, 1.38f, 0f, true, false, 12.0f, 9.01f)
                arcTo(1.38f, 1.38f, 0f, true, false, 12.0f, 6.25f)
                close()
                // Rounded pill stem cutout
                moveTo(10.82f, 11.75f)
                arcTo(1.18f, 1.18f, 0f, false, true, 13.18f, 11.75f)
                lineTo(13.18f, 16.65f)
                arcTo(1.18f, 1.18f, 0f, false, true, 10.82f, 16.65f)
                close()
            }
        }
    }

    /** Crisp 3-bar funnel/filter lines with rounded caps. */
    val Filter: ImageVector by lazy {
        icon("SereneFilter") {
            strokePath(width = 2.0f) {
                moveTo(4.5f, 7.0f)
                lineTo(19.5f, 7.0f)
                moveTo(7.5f, 12.0f)
                lineTo(16.5f, 12.0f)
                moveTo(10.25f, 17.0f)
                lineTo(13.75f, 17.0f)
            }
        }
    }

    /** Soft rounded QR scanner frame with translucent core squircle and horizontal scan beam (v5). */
    val QrCode: ImageVector by lazy {
        icon("SereneQrCode") {
            strokePath(width = 2.15f) {
                moveTo(4.2f, 9.2f)
                lineTo(4.2f, 7.2f)
                arcTo(3.0f, 3.0f, 0f, false, true, 7.2f, 4.2f)
                lineTo(9.2f, 4.2f)
                moveTo(14.8f, 4.2f)
                lineTo(16.8f, 4.2f)
                arcTo(3.0f, 3.0f, 0f, false, true, 19.8f, 7.2f)
                lineTo(19.8f, 9.2f)
                moveTo(19.8f, 14.8f)
                lineTo(19.8f, 16.8f)
                arcTo(3.0f, 3.0f, 0f, false, true, 16.8f, 19.8f)
                lineTo(14.8f, 19.8f)
                moveTo(9.2f, 19.8f)
                lineTo(7.2f, 19.8f)
                arcTo(3.0f, 3.0f, 0f, false, true, 4.2f, 16.8f)
                lineTo(4.2f, 14.8f)
            }
            fillPath(alpha = 0.32f) {
                moveTo(9.7f, 7.3f)
                lineTo(14.3f, 7.3f)
                arcTo(2.4f, 2.4f, 0f, false, true, 16.7f, 9.7f)
                lineTo(16.7f, 14.3f)
                arcTo(2.4f, 2.4f, 0f, false, true, 14.3f, 16.7f)
                lineTo(9.7f, 16.7f)
                arcTo(2.4f, 2.4f, 0f, false, true, 7.3f, 14.3f)
                lineTo(7.3f, 9.7f)
                arcTo(2.4f, 2.4f, 0f, false, true, 9.7f, 7.3f)
                close()
            }
            strokePath(width = 2.2f) {
                moveTo(6.4f, 12.0f)
                lineTo(17.6f, 12.0f)
            }
        }
    }
}
