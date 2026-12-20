package com.serenity.vpn.ui.components

import android.net.TrafficStats
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.SereneShapes
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Refined dual-series traffic sparkline for the active server card on HomeScreen.
 * Renders smooth EMA-filtered download (rx) and upload (tx) cubic Bezier curves
 * with subtle dashed baseline guides, vertical area glow, glowing leading dot,
 * and compact pill speed badges inside a clean matte surface.
 */
@Composable
fun LiveTrafficSparkline(
    isActiveTab: Boolean,
    accentColor: Color,
    textColor: Color,
    surfaceColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 54.dp,
    sampleCount: Int = 32,
) {
    val rxSamples = remember(sampleCount) {
        mutableStateListOf<Float>().apply { repeat(sampleCount) { add(0f) } }
    }
    val txSamples = remember(sampleCount) {
        mutableStateListOf<Float>().apply { repeat(sampleCount) { add(0f) } }
    }
    var rxBytesPerSec by remember { mutableLongStateOf(0L) }
    var txBytesPerSec by remember { mutableLongStateOf(0L) }

    val txColor = textColor.copy(alpha = 0.55f)

    LaunchedEffect(isActiveTab) {
        if (!isActiveTab) return@LaunchedEffect
        var prevRx = TrafficStats.getTotalRxBytes().takeIf { it >= 0L } ?: 0L
        var prevTx = TrafficStats.getTotalTxBytes().takeIf { it >= 0L } ?: 0L
        var prevTime = android.os.SystemClock.elapsedRealtime()
        var smoothRx = 0f
        var smoothTx = 0f

        while (true) {
            delay(850L)
            val nowTime = android.os.SystemClock.elapsedRealtime()
            val dtSec = ((nowTime - prevTime).coerceAtLeast(250L)) / 1000f
            val curRx = TrafficStats.getTotalRxBytes().takeIf { it >= 0L } ?: prevRx
            val curTx = TrafficStats.getTotalTxBytes().takeIf { it >= 0L } ?: prevTx

            val rateRx = ((curRx - prevRx).coerceAtLeast(0L) / dtSec)
            val rateTx = ((curTx - prevTx).coerceAtLeast(0L) / dtSec)

            rxBytesPerSec = rateRx.toLong()
            txBytesPerSec = rateTx.toLong()

            smoothRx = if (smoothRx == 0f) rateRx else smoothRx * 0.45f + rateRx * 0.55f
            smoothTx = if (smoothTx == 0f) rateTx else smoothTx * 0.45f + rateTx * 0.55f

            if (rxSamples.size >= sampleCount) rxSamples.removeAt(0)
            if (txSamples.size >= sampleCount) txSamples.removeAt(0)
            rxSamples.add(smoothRx)
            txSamples.add(smoothTx)

            prevRx = curRx
            prevTx = curTx
            prevTime = nowTime
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(SereneShapes.Inner)
            .background(surfaceColor.copy(alpha = 0.52f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpeedBadge(
                dotColor = accentColor,
                label = "↓ ${formatSpeedCompact(rxBytesPerSec)}",
                textColor = textColor,
            )
            SpeedBadge(
                dotColor = txColor,
                label = "↑ ${formatSpeedCompact(txBytesPerSec)}",
                textColor = textColor.copy(alpha = 0.85f),
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            if (rxSamples.size < 2) return@Canvas
            val w = size.width
            val h = size.height
            val padY = 5.dp.toPx()
            val usableH = (h - padY * 2f).coerceAtLeast(1f)
            val peakRx = rxSamples.maxOrNull() ?: 0f
            val peakTx = txSamples.maxOrNull() ?: 0f
            val maxVal = maxOf(peakRx, peakTx, 8_192f)
            val stepX = w / (rxSamples.size - 1).coerceAtLeast(1)

            // Subtle dashed horizontal gridlines
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx()))
            listOf(0.33f, 0.66f).forEach { frac ->
                val y = padY + usableH * frac
                drawLine(
                    color = textColor.copy(alpha = 0.10f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 0.8.dp.toPx(),
                    pathEffect = dashEffect,
                )
            }

            fun buildCurve(values: List<Float>): Pair<List<Offset>, Path> {
                val pts = ArrayList<Offset>(values.size)
                for (i in values.indices) {
                    val x = i * stepX
                    val norm = (values[i] / maxVal).coerceIn(0f, 1f)
                    val y = h - padY - norm * usableH
                    pts.add(Offset(x, y))
                }
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    for (i in 1 until pts.size) {
                        val prev = pts[i - 1]
                        val curr = pts[i]
                        val cx = (prev.x + curr.x) * 0.5f
                        cubicTo(cx, prev.y, cx, curr.y, curr.x, curr.y)
                    }
                }
                return pts to path
            }

            // Secondary upload curve (subtle, no heavy fill)
            val (txPts, txPath) = buildCurve(txSamples)
            drawPath(
                path = txPath,
                color = txColor.copy(alpha = 0.45f),
                style = Stroke(
                    width = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            txPts.lastOrNull()?.let { tip ->
                drawCircle(
                    color = txColor.copy(alpha = 0.65f),
                    radius = 2.dp.toPx(),
                    center = tip,
                )
            }

            // Primary download curve with luminous vertical gradient fill
            val (rxPts, rxPath) = buildCurve(rxSamples)
            val fillPath = Path().apply {
                addPath(rxPath)
                lineTo(rxPts.last().x, h)
                lineTo(rxPts.first().x, h)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    0f to accentColor.copy(alpha = 0.30f),
                    0.65f to accentColor.copy(alpha = 0.08f),
                    1f to Color.Transparent,
                    startY = 0f,
                    endY = h,
                ),
            )
            drawPath(
                path = rxPath,
                brush = Brush.horizontalGradient(
                    0f to accentColor.copy(alpha = 0.22f),
                    0.55f to accentColor.copy(alpha = 0.85f),
                    1f to accentColor,
                ),
                style = Stroke(
                    width = 2.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            rxPts.lastOrNull()?.let { tip ->
                drawCircle(
                    color = accentColor.copy(alpha = 0.22f),
                    radius = 7.dp.toPx(),
                    center = tip,
                )
                drawCircle(
                    color = accentColor.copy(alpha = 0.45f),
                    radius = 4.dp.toPx(),
                    center = tip,
                )
                drawCircle(
                    color = accentColor,
                    radius = 2.3.dp.toPx(),
                    center = tip,
                )
            }
        }
    }
}

@Composable
private fun SpeedBadge(
    dotColor: Color,
    label: String,
    textColor: Color,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = FontFamily.Monospace,
            ),
            color = textColor,
        )
    }
}

private fun formatSpeedCompact(bytesPerSec: Long): String {
    val kb = bytesPerSec / 1024.0
    return if (kb >= 1024.0) {
        String.format(Locale.ROOT, "%.1f mb/s", kb / 1024.0)
    } else {
        String.format(Locale.ROOT, "%.0f kb/s", kb)
    }
}
