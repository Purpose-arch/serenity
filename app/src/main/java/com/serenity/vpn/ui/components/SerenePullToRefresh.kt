package com.serenity.vpn.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Zero-chrome pull-to-refresh controller.
 * Renders no floating UI above the list: dragging rotates the existing refresh
 * arrow inside the header button, and releasing starts the expanding `%` capsule.
 * This composable handles only the arming haptic tick on threshold crossing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SerenePullToRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val armed = state.distanceFraction >= 1f && !isRefreshing
    var wasArmed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) {
        if (armed && !wasArmed) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        wasArmed = armed
    }
}

/**
 * Computes a light, tactile rubber-band downward offset while dragging the list,
 * settling cleanly back to `0.dp` once refreshing starts (no wasted gap above row 0).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberSerenePullContentOffsetPx(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    refreshingGap: Dp = 0.dp,
    maxPullGap: Dp = 34.dp,
): Float {
    val density = LocalDensity.current
    val reducedMotion = rememberPrefersReducedMotion()
    val rawFraction = state.distanceFraction.coerceIn(0f, 1.35f)
    val targetPx = with(density) {
        when {
            isRefreshing -> refreshingGap.toPx()
            else -> {
                val damped = rawFraction.coerceAtMost(1f) * 0.85f +
                    (rawFraction - 1f).coerceAtLeast(0f) * 0.20f
                damped * maxPullGap.toPx()
            }
        }
    }
    val animated by animateFloatAsState(
        targetValue = targetPx,
        animationSpec = if (isRefreshing || rawFraction <= 0.001f) {
            if (reducedMotion) snap() else SereneMotion.SpatialDefault
        } else {
            snap()
        },
        label = "PtrListOffsetY",
    )
    return animated
}
