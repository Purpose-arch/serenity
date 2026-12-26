package com.serenity.vpn.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes

/**
 * Android TV D-pad and keyboard focus modifier with a subtle Liquid Glass accent ring (`P5-04`).
 */
@Composable
fun Modifier.sereneFocusable(
    shape: Shape = SereneShapes.Capsule,
    enabled: Boolean = true,
    ringWidth: Dp = 2.dp,
): Modifier {
    val palette = LocalSerenePalette.current
    var isFocused by remember { mutableStateOf(false) }
    return this
        .onFocusChanged { isFocused = it.isFocused }
        .focusable(enabled = enabled)
        .then(
            if (isFocused) {
                Modifier.border(
                    width = ringWidth,
                    color = palette.accent,
                    shape = shape,
                )
            } else {
                Modifier
            },
        )
}
