package com.serenity.vpn.ui.navigation

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneTactileCapsule
import kotlin.math.abs

/**
 * Floating Liquid Glass bottom navigation capsule with droplet-stretching active pill.
 */
@Composable
fun SereneBottomBar(
    selectedTab: SereneTab,
    onSelectTab: (SereneTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val tabs = SereneTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .height(68.dp)
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = palette.surfaceGlass,
                rimTop = palette.rimTop,
                rimBottom = palette.rimBottom,
            )
            .padding(6.dp),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val itemWidth = maxWidth / tabs.size
            val targetOffset = itemWidth * selectedIndex
            val animatedOffset by animateDpAsState(
                targetValue = targetOffset,
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 360f),
                label = "BottomPillOffset",
            )
            val velocityDelta = abs(targetOffset.value - animatedOffset.value)
            val stretch by animateFloatAsState(
                targetValue = (velocityDelta / itemWidth.value.coerceAtLeast(1f)).coerceIn(0f, 0.22f),
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                label = "BottomPillStretch",
            )

            Box(
                modifier = Modifier
                    .offset(x = animatedOffset)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = 1f + stretch * 0.65f
                        scaleY = 1f - stretch * 0.22f
                    }
                    .background(palette.accentSoft, SereneShapes.Capsule),
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val tint = if (isSelected) palette.accent else palette.textSecondary
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .sereneTactileCapsule(
                                shape = SereneShapes.Capsule,
                                pressScale = 1.045f,
                                glowColor = palette.glow,
                                glowAlpha = 0.16f,
                            )
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelectTab(tab) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = stringResource(tab.labelRes),
                                tint = tint,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = stringResource(tab.labelRes).lowercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
