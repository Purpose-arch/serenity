package com.serenity.vpn.ui.components

import java.util.Locale

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.NodeProtocol
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.ui.icons.SereneIcons

/**
 * Extracted filter section cards for [SubgroupEditorDialog] to keep each file concise.
 */
@Composable
internal fun SubgroupProtocolsCard(
    title: String,
    availableProtocols: List<NodeProtocol>,
    selectedProtocols: Set<NodeProtocol>,
    expanded: Boolean,
    accentColor: Color,
    allText: String,
    onToggleExpanded: () -> Unit,
    onToggleProtocol: (NodeProtocol) -> Unit,
) {
    val palette = LocalSerenePalette.current
    val summary = if (selectedProtocols.isEmpty()) {
        allText
    } else {
        selectedProtocols.sortedBy { it.ordinal }.joinToString(", ") { it.name.lowercase(Locale.ROOT) }
    }
    val chevronRot by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = SereneMotion.SpatialFast,
        label = "ProtoChevron_$title",
    )
    DialogInsetCard(
        borderColor = if (selectedProtocols.isNotEmpty()) accentColor.copy(alpha = 0.36f) else null,
        contentPadding = 12.dp,
        contentSpacing = 10.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onToggleExpanded,
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = palette.textPrimary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SereneFadingText(
                    text = summary,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selectedProtocols.isEmpty()) palette.textSecondary else accentColor,
                    maxLines = 1,
                    fadeWidth = 14.dp,
                )
                Icon(
                    imageVector = SereneIcons.ChevronRight,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer { rotationZ = chevronRot },
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(180)),
            exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
        ) {
            SereneChipGrid(
                items = availableProtocols,
                columns = 3,
                label = { proto -> proto.name.lowercase(Locale.ROOT) },
                isSelected = { proto -> proto in selectedProtocols },
                accentColor = accentColor,
                onToggle = onToggleProtocol,
            )
        }
    }
}

@Composable
internal fun SubgroupSubscriptionsCard(
    subscriptions: List<Subscription>,
    selectedSubIds: Set<String>,
    onToggleSub: (String) -> Unit,
) {
    val palette = LocalSerenePalette.current
    DialogInsetCard(
        contentPadding = 12.dp,
        contentSpacing = 8.dp,
    ) {
        Text(
            text = stringResource(R.string.subgroup_subs_label).lowercase(Locale.ROOT),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = palette.textPrimary,
        )
        SereneChipGrid(
            items = subscriptions,
            columns = 2,
            label = { sub -> sub.title.lowercase(Locale.ROOT) },
            isSelected = { sub -> sub.id in selectedSubIds },
            accentColor = palette.accent,
            onToggle = { sub -> onToggleSub(sub.id) },
        )
    }
}

@Composable
internal fun SubgroupKeywordsAndRegexCard(
    includeKeywords: String,
    excludeKeywords: String,
    includeRegex: String,
    excludeRegex: String,
    onIncludeKeywordsChange: (String) -> Unit,
    onExcludeKeywordsChange: (String) -> Unit,
    onIncludeRegexChange: (String) -> Unit,
    onExcludeRegexChange: (String) -> Unit,
) {
    val palette = LocalSerenePalette.current
    val incRegexInvalid = remember(includeRegex) {
        includeRegex.isNotBlank() && runCatching { Regex(includeRegex) }.isFailure
    }
    val excRegexInvalid = remember(excludeRegex) {
        excludeRegex.isNotBlank() && runCatching { Regex(excludeRegex) }.isFailure
    }

    DialogInsetCard(
        contentPadding = 12.dp,
        contentSpacing = 8.dp,
    ) {
        Text(
            text = stringResource(R.string.subgroup_keywords_hint).lowercase(Locale.ROOT),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = palette.textPrimary,
        )
        DialogInsetTextField(
            value = includeKeywords,
            onValueChange = onIncludeKeywordsChange,
            placeholder = stringResource(R.string.subgroup_keywords_include_hint).lowercase(Locale.ROOT),
            leadingDotColor = palette.connected,
            accentColor = palette.connected,
            minHeight = 40.dp,
        )
        DialogInsetTextField(
            value = excludeKeywords,
            onValueChange = onExcludeKeywordsChange,
            placeholder = stringResource(R.string.subgroup_keywords_exclude_hint).lowercase(Locale.ROOT),
            leadingDotColor = palette.danger,
            accentColor = palette.danger,
            minHeight = 40.dp,
        )
        DialogHairlineDivider()
        DialogInsetTextField(
            value = includeRegex,
            onValueChange = onIncludeRegexChange,
            placeholder = stringResource(R.string.subgroup_regex_include_hint).lowercase(Locale.ROOT),
            leadingDotColor = palette.connected,
            accentColor = palette.connected,
            isError = incRegexInvalid,
            minHeight = 40.dp,
        )
        DialogInsetTextField(
            value = excludeRegex,
            onValueChange = onExcludeRegexChange,
            placeholder = stringResource(R.string.subgroup_regex_exclude_hint).lowercase(Locale.ROOT),
            leadingDotColor = palette.danger,
            accentColor = palette.danger,
            isError = excRegexInvalid,
            minHeight = 40.dp,
        )
    }
}
