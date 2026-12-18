package com.serenity.vpn.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.RouteMode
import com.serenity.vpn.core.model.ThemeMode
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneTactileCapsule

@Composable
fun SettingsScreen(
    routeMode: RouteMode,
    onSelectRouteMode: (RouteMode) -> Unit,
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            text = stringResource(R.string.tab_settings).lowercase(),
            style = MaterialTheme.typography.headlineSmall,
            color = palette.textPrimary,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .sereneGlass(
                    shape = SereneShapes.Outer,
                    fillColor = palette.surfaceGlass,
                    rimTop = palette.rimTop,
                    rimBottom = palette.rimBottom,
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "режим маршрутизации",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
            )
            CapsuleSelectorRow(
                items = listOf(RouteMode.RULE to "rule", RouteMode.GLOBAL to "global", RouteMode.DIRECT to "direct"),
                selected = routeMode,
                onSelect = onSelectRouteMode,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .sereneGlass(
                    shape = SereneShapes.Outer,
                    fillColor = palette.surfaceGlass,
                    rimTop = palette.rimTop,
                    rimBottom = palette.rimBottom,
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "тема",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
            )
            CapsuleSelectorRow(
                items = listOf(ThemeMode.AUTO to "авто", ThemeMode.DARK to "тёмная", ThemeMode.LIGHT to "светлая"),
                selected = themeMode,
                onSelect = onSelectThemeMode,
            )
        }
    }
}

@Composable
private fun <T> CapsuleSelectorRow(
    items: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val palette = LocalSerenePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(palette.background.copy(alpha = 0.45f), SereneShapes.Capsule)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEach { (value, label) ->
            val isSelected = value == selected
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .sereneTactileCapsule(
                        shape = SereneShapes.Capsule,
                        pressScale = 1.04f,
                        glowColor = palette.glow,
                        glowAlpha = 0.16f,
                    )
                    .background(
                        color = if (isSelected) palette.accentSoft else palette.background.copy(alpha = 0f),
                        shape = SereneShapes.Capsule,
                    )
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = { onSelect(value) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) palette.accent else palette.textSecondary,
                )
            }
        }
    }
}
