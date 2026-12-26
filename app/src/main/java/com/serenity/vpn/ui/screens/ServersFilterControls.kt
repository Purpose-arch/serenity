package com.serenity.vpn.ui.screens

import java.util.Locale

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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.SereneHairlineDivider
import com.serenity.vpn.ui.components.sereneClickable
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.icons.SereneIcons

enum class ServerSortMode(val labelRes: Int) {
    PING(R.string.servers_sort_ping),
    COUNTRY(R.string.servers_sort_country),
    PROTOCOL(R.string.servers_sort_protocol),
    ORDER(R.string.servers_sort_order),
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
    groupContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val sortPing = stringResource(R.string.servers_sort_ping).lowercase(Locale.ROOT)
    val sortCountry = stringResource(R.string.servers_sort_country).lowercase(Locale.ROOT)
    val sortProtocol = stringResource(R.string.servers_sort_protocol).lowercase(Locale.ROOT)
    val sortOrder = stringResource(R.string.servers_sort_order).lowercase(Locale.ROOT)
    val clearSearchDesc = stringResource(R.string.servers_search_clear)
    val sortItems = remember(sortPing, sortCountry, sortProtocol, sortOrder) {
        listOf(
            ServerSortMode.PING to sortPing,
            ServerSortMode.COUNTRY to sortCountry,
            ServerSortMode.PROTOCOL to sortProtocol,
            ServerSortMode.ORDER to sortOrder,
        )
    }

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
                .clip(CircleShape)
                .background(palette.surfaceSubtle.copy(alpha = 0.72f))
                .padding(start = 16.dp, end = 8.dp),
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
                            text = stringResource(R.string.servers_search_hint).lowercase(Locale.ROOT),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary.copy(alpha = 0.70f),
                            maxLines = 1,
                        )
                    }
                    innerTextField()
                },
            )
            if (searchQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .semantics {
                            role = Role.Button
                            contentDescription = clearSearchDesc
                        }
                        .sereneClickable { onSearchQueryChange("") },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = SereneIcons.Plus,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = 45f },
                    )
                }
            }
        }

        // 2. Symmetrical sort segmented control (gracefully wraps on narrow screens < 360dp)
        Box(modifier = Modifier.padding(horizontal = SereneTokens.CardPadding)) {
            AdaptiveSegmentedControl(
                items = sortItems,
                selected = selectedSort,
                onSelect = onSelectSort,
                height = SereneTokens.SegmentedCompactHeight,
            )
        }

        if (groupContent != null) {
            // Unified hairline divider matching inner width
            SereneHairlineDivider(
                modifier = Modifier.padding(horizontal = SereneTokens.CardPadding),
            )

            // 3. Group pills row (exact matching start/end padding)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.servers_groups_label).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(horizontal = SereneTokens.CardPadding),
                )
                groupContent()
            }
        }
    }
}
