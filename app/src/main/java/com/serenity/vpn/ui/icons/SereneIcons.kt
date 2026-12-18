package com.serenity.vpn.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom lightweight vector icon set designed for Serenity (consistent 1.9dp rounded stroke).
 */
object SereneIcons {
    private fun strokeIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()

    private val stroke = SolidColor(Color.Black)

    val Home: ImageVector by lazy {
        strokeIcon("SereneHome") {
            path(stroke = stroke, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3.5f, 10.5f)
                lineTo(12f, 3.5f)
                lineTo(20.5f, 10.5f)
                moveTo(6f, 9f)
                lineTo(6f, 19.5f)
                curveTo(6f, 20.1f, 6.4f, 20.5f, 7f, 20.5f)
                lineTo(17f, 20.5f)
                curveTo(17.6f, 20.5f, 18f, 20.1f, 18f, 19.5f)
                lineTo(18f, 9f)
            }
        }
    }

    val Servers: ImageVector by lazy {
        strokeIcon("SereneServers") {
            path(stroke = stroke, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 6f)
                lineTo(19f, 6f)
                curveTo(20.1f, 6f, 20.5f, 6.6f, 20.5f, 7.5f)
                lineTo(20.5f, 9.5f)
                curveTo(20.5f, 10.4f, 20.1f, 11f, 19f, 11f)
                lineTo(5f, 11f)
                curveTo(3.9f, 11f, 3.5f, 10.4f, 3.5f, 9.5f)
                lineTo(3.5f, 7.5f)
                curveTo(3.5f, 6.6f, 3.9f, 6f, 5f, 6f)
                close()
                moveTo(5f, 13.5f)
                lineTo(19f, 13.5f)
                curveTo(20.1f, 13.5f, 20.5f, 14.1f, 20.5f, 15f)
                lineTo(20.5f, 17f)
                curveTo(20.5f, 17.9f, 20.1f, 18.5f, 19f, 18.5f)
                lineTo(5f, 18.5f)
                curveTo(3.9f, 18.5f, 3.5f, 17.9f, 3.5f, 17f)
                lineTo(3.5f, 15f)
                curveTo(3.5f, 14.1f, 3.9f, 13.5f, 5f, 13.5f)
                close()
                moveTo(7.5f, 8.5f)
                lineTo(7.6f, 8.5f)
                moveTo(7.5f, 16f)
                lineTo(7.6f, 16f)
            }
        }
    }

    val Subscriptions: ImageVector by lazy {
        strokeIcon("SereneSubs") {
            path(stroke = stroke, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(10f, 13.5f)
                lineTo(14f, 9.5f)
                moveTo(8.5f, 15f)
                lineTo(6.5f, 17f)
                curveTo(5.1f, 18.4f, 5.1f, 20f, 6.5f, 20f)
                curveTo(7.5f, 20f, 8.5f, 19.3f, 9.5f, 18.3f)
                lineTo(11f, 16.8f)
                moveTo(15.5f, 9f)
                lineTo(17.5f, 7f)
                curveTo(18.9f, 5.6f, 18.9f, 4f, 17.5f, 4f)
                curveTo(16.5f, 4f, 15.5f, 4.7f, 14.5f, 5.7f)
                lineTo(13f, 7.2f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("SereneSettings") {
            path(stroke = stroke, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 7.5f)
                lineTo(13f, 7.5f)
                moveTo(17f, 7.5f)
                lineTo(20f, 7.5f)
                moveTo(15f, 5.5f)
                curveTo(16.1f, 5.5f, 17f, 6.4f, 17f, 7.5f)
                curveTo(17f, 8.6f, 16.1f, 9.5f, 15f, 9.5f)
                curveTo(13.9f, 9.5f, 13f, 8.6f, 13f, 7.5f)
                curveTo(13f, 6.4f, 13.9f, 5.5f, 15f, 5.5f)
                close()
                moveTo(4f, 16.5f)
                lineTo(7f, 16.5f)
                moveTo(11f, 16.5f)
                lineTo(20f, 16.5f)
                moveTo(9f, 14.5f)
                curveTo(10.1f, 14.5f, 11f, 15.4f, 11f, 16.5f)
                curveTo(11f, 17.6f, 10.1f, 18.5f, 9f, 18.5f)
                curveTo(7.9f, 18.5f, 7f, 17.6f, 7f, 16.5f)
                curveTo(7f, 15.4f, 7.9f, 14.5f, 9f, 14.5f)
                close()
            }
        }
    }

    val Power: ImageVector by lazy {
        strokeIcon("SerenePower") {
            path(stroke = stroke, strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 4f)
                lineTo(12f, 11.5f)
                moveTo(7.2f, 6.8f)
                curveTo(4.2f, 9f, 3.8f, 13.4f, 6.2f, 16.4f)
                curveTo(8.7f, 19.6f, 13.4f, 20.1f, 16.6f, 17.6f)
                curveTo(19.8f, 15.1f, 20.2f, 10.4f, 17.7f, 7.2f)
                curveTo(17.4f, 6.9f, 17.1f, 6.6f, 16.8f, 6.4f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        strokeIcon("SerenePlus") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 5.5f)
                lineTo(12f, 18.5f)
                moveTo(5.5f, 12f)
                lineTo(18.5f, 12f)
            }
        }
    }
}
