package com.serenity.vpn.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.SereneLiquidSegmentedControl
import com.serenity.vpn.ui.components.sereneClickable
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.icons.SereneIcons

enum class ServerSortMode(val label: String) {
    PING("пинг"),
    COUNTRY("страна"),
    PROTOCOL("протокол"),
    ORDER("порядок"),
}

/**
 * Symmetrical, balanced collapsible filter drawer for ServersScreen.
 * Uses strict concentric radii and equal inner horizontal padding for every row.
 */
@Composable
internal fun ServersFilterDrawer(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedSort: ServerSortMode,
    onSelectSort: (ServerSortMode) -> Unit,
    groupContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val sortItems = remember { ServerSortMode.entries.map { it to it.label } }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = SereneTokens.ScreenPaddingH)
            .sereneRowSurface(
                shape = SereneShapes.Outer,
                fillColor = palette.surfaceRow,
                borderColor = palette.rimTop,
            )
            .padding(vertical = SereneTokens.CardPadding),
        verticalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
    ) {
        // 1. Search input row (fully rounded pill capsule)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SereneTokens.CardPadding)
                .height(42.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(palette.surfaceSubtle.copy(alpha = 0.72f))
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = SereneIcons.Servers,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(16.dp),
            )
            BasicTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier.weight(1f),
                decorationBox = { innerTextField ->
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "поиск по имени, стране, протоколу…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary.copy(alpha = 0.70f),
                        )
                    }
                    innerTextField()
                },
            )
            if (searchQuery.isNotEmpty()) {
                Text(
                    text = "✕",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textSecondary,
                    modifier = Modifier.sereneClickable { onSearchQueryChange("") },
                )
            }
        }

        // 2. Symmetrical sort segmented control
        Box(modifier = Modifier.padding(horizontal = SereneTokens.CardPadding)) {
            SereneLiquidSegmentedControl(
                items = sortItems,
                selected = selectedSort,
                onSelect = onSelectSort,
                height = SereneTokens.SegmentedCompactHeight,
            )
        }

        // Hairline divider matching inner width
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SereneTokens.CardPadding)
                .height(0.6.dp)
                .background(palette.rimTop.copy(alpha = 0.5f)),
        )

        // 3. Group pills row (exact matching start/end padding)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "группы",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary,
                modifier = Modifier.padding(horizontal = SereneTokens.CardPadding),
            )
            groupContent()
        }
    }
}
