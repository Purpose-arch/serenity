package com.serenity.vpn.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.NodeBadgeRule
import com.serenity.vpn.core.model.NodeCleanupRule
import com.serenity.vpn.core.subgroup.NodeDisplayFormatter
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.ui.icons.SereneIcons

/**
 * Tactile horizontal strip of template variable chips (`{num}`, `{int}`, `{word}`, `{any}`, `{space}`, `{emoji}`).
 */
@Composable
internal fun VariableChipsRow(
    onInsert: (String) -> Unit,
) {
    val palette = LocalSerenePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NodeDisplayFormatter.TEMPLATE_VARIABLES.forEach { variable ->
            DialogMiniActionPill(
                label = variable,
                onClick = { onInsert(variable) },
                accent = palette.accent,
                active = true,
            )
        }
    }
}

/**
 * Redesigned user-defined cleanup rules card with inset fields, variable strip, and regex mode.
 */
@Composable
internal fun CleanupRulesSection(
    rules: List<NodeCleanupRule>,
    onUpdateRules: (List<NodeCleanupRule>) -> Unit,
) {
    val palette = LocalSerenePalette.current
    var pattern by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var isRegex by remember { mutableStateOf(false) }

    val hasInput = pattern.trim().isNotEmpty()
    val isValid = !hasInput || NodeDisplayFormatter.isValidPattern(pattern, isRegex)
    val canAdd = hasInput && isValid
    val removeLabel = stringResource(R.string.display_remove_label).lowercase()

    DialogInsetCard(
        contentPadding = 12.dp,
        contentSpacing = 8.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SereneFadingText(
                text = stringResource(R.string.display_cleanup_rules_section).lowercase(),
                style = MaterialTheme.typography.titleSmall,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
            )
            DialogMiniActionPill(
                label = stringResource(R.string.display_regex_chip).lowercase(),
                onClick = { isRegex = !isRegex },
                accent = palette.accent,
                active = isRegex,
            )
        }

        if (rules.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rules.forEachIndexed { idx, rule ->
                    val summary = buildString {
                        append(rule.pattern)
                        append(" → ")
                        append(rule.replacement.ifEmpty { removeLabel })
                        if (rule.isRegex) append(" · regex")
                    }
                    RuleItemRow(
                        text = summary,
                        enabled = rule.enabled,
                        onToggle = {
                            onUpdateRules(
                                rules.mapIndexed { i, r -> if (i == idx) r.copy(enabled = !r.enabled) else r },
                            )
                        },
                        onDelete = {
                            onUpdateRules(rules.filterIndexed { i, _ -> i != idx })
                        },
                    )
                }
            }
            DialogHairlineDivider()
        }

        AnimatedVisibility(
            visible = !isRegex,
            enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(180, easing = SereneMotion.FluidSheetEase)),
            exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.display_vars_hint).lowercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                )
                VariableChipsRow(onInsert = { variable -> pattern += variable })
            }
        }

        DialogInsetTextField(
            value = pattern,
            onValueChange = { pattern = it },
            placeholder = stringResource(R.string.display_cleanup_pattern_hint).lowercase(),
            isError = !isValid,
            minHeight = 40.dp,
        )

        AnimatedVisibility(
            visible = !isValid,
            enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(160, easing = SereneMotion.FluidSheetEase)),
            exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
        ) {
            Text(
                text = stringResource(R.string.display_invalid_pattern).lowercase(),
                style = MaterialTheme.typography.labelMedium,
                color = palette.danger,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DialogInsetTextField(
                value = replacement,
                onValueChange = { replacement = it },
                placeholder = stringResource(R.string.display_cleanup_replace_hint).lowercase(),
                minHeight = 40.dp,
                modifier = Modifier.weight(1f),
            )
            AddRuleCircleButton(enabled = canAdd) {
                onUpdateRules(
                    rules + NodeCleanupRule(
                        pattern = pattern.trim(),
                        replacement = replacement,
                        isRegex = isRegex,
                        enabled = true,
                    ),
                )
                pattern = ""
                replacement = ""
            }
        }
    }
}

/**
 * Redesigned user-defined badge rules card (`match -> subtitle label`).
 */
@Composable
internal fun BadgeRulesSection(
    rules: List<NodeBadgeRule>,
    onUpdateRules: (List<NodeBadgeRule>) -> Unit,
) {
    val palette = LocalSerenePalette.current
    var newMatch by remember { mutableStateOf("") }
    var newLabel by remember { mutableStateOf("") }
    var isRegex by remember { mutableStateOf(false) }

    val hasMatch = newMatch.trim().isNotEmpty()
    val isValid = !hasMatch || NodeDisplayFormatter.isValidPattern(newMatch, isRegex)
    val canAdd = hasMatch && newLabel.trim().isNotEmpty() && isValid

    DialogInsetCard(
        contentPadding = 12.dp,
        contentSpacing = 8.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SereneFadingText(
                text = stringResource(R.string.display_rules_section).lowercase(),
                style = MaterialTheme.typography.titleSmall,
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
            )
            DialogMiniActionPill(
                label = stringResource(R.string.display_regex_chip).lowercase(),
                onClick = { isRegex = !isRegex },
                accent = palette.accent,
                active = isRegex,
            )
        }

        if (rules.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rules.forEachIndexed { idx, rule ->
                    val summary = buildString {
                        append(rule.match.lowercase())
                        append(" → ")
                        append(rule.label.lowercase())
                        if (rule.isRegex) append(" · regex")
                    }
                    RuleItemRow(
                        text = summary,
                        enabled = rule.enabled,
                        onToggle = {
                            onUpdateRules(
                                rules.mapIndexed { i, r -> if (i == idx) r.copy(enabled = !r.enabled) else r },
                            )
                        },
                        onDelete = {
                            onUpdateRules(rules.filterIndexed { i, _ -> i != idx })
                        },
                    )
                }
            }
            DialogHairlineDivider()
        }

        AnimatedVisibility(
            visible = !isRegex,
            enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(180, easing = SereneMotion.FluidSheetEase)),
            exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.display_vars_hint).lowercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                )
                VariableChipsRow(onInsert = { variable -> newMatch += variable })
            }
        }

        DialogInsetTextField(
            value = newMatch,
            onValueChange = { newMatch = it },
            placeholder = stringResource(R.string.display_rule_match_hint).lowercase(),
            isError = !isValid,
            minHeight = 40.dp,
        )

        AnimatedVisibility(
            visible = !isValid,
            enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(160, easing = SereneMotion.FluidSheetEase)),
            exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
        ) {
            Text(
                text = stringResource(R.string.display_invalid_pattern).lowercase(),
                style = MaterialTheme.typography.labelMedium,
                color = palette.danger,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DialogInsetTextField(
                value = newLabel,
                onValueChange = { newLabel = it },
                placeholder = stringResource(R.string.display_rule_label_hint).lowercase(),
                minHeight = 40.dp,
                modifier = Modifier.weight(1f),
            )
            AddRuleCircleButton(enabled = canAdd) {
                onUpdateRules(
                    rules + NodeBadgeRule(
                        match = newMatch.trim(),
                        label = newLabel.trim().lowercase(),
                        isRegex = isRegex,
                        enabled = true,
                    ),
                )
                newMatch = ""
                newLabel = ""
            }
        }
    }
}

@Composable
private fun RuleItemRow(
    text: String,
    enabled: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    val bg by animateColorAsState(
        targetValue = if (enabled) palette.surfaceRow else palette.background.copy(alpha = 0.25f),
        animationSpec = SereneMotion.ColorTween,
        label = "RuleRowBg",
    )
    val fg by animateColorAsState(
        targetValue = if (enabled) palette.textPrimary else palette.textSecondary.copy(alpha = 0.55f),
        animationSpec = SereneMotion.ColorTween,
        label = "RuleRowFg",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .sereneRowSurface(
                shape = SereneDialogTokens.FieldShape,
                fillColor = bg,
                borderColor = if (enabled) palette.rimTop.copy(alpha = 0.65f) else Color.Transparent,
                borderWidth = 0.65.dp,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle,
            )
            .padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SereneGlassCheckbox(checked = enabled, onCheckedChange = { onToggle() })
        SereneFadingText(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(28.dp)
                .sereneTactileCapsule(
                    shape = SereneShapes.Capsule,
                    pressScale = 1.12f,
                    glowColor = palette.danger,
                    glowAlpha = 0.20f,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDelete,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = SereneIcons.Trash,
                contentDescription = stringResource(R.string.action_delete),
                tint = palette.danger.copy(alpha = 0.85f),
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun AddRuleCircleButton(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    val bg by animateColorAsState(
        targetValue = if (enabled) palette.accent else palette.surfaceRow,
        animationSpec = SereneMotion.ColorTween,
        label = "AddRuleBg",
    )
    val tint by animateColorAsState(
        targetValue = if (enabled) Color.White else palette.textSecondary.copy(alpha = 0.65f),
        animationSpec = SereneMotion.ColorTween,
        label = "AddRuleTint",
    )
    Box(
        modifier = Modifier
            .size(40.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.65f }
            .sereneTactileCapsule(
                enabled = enabled,
                shape = SereneShapes.Capsule,
                pressScale = 1.09f,
                glowColor = palette.accent,
                glowAlpha = 0.24f,
            )
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = bg,
                rimTop = if (enabled) Color(0x66FFFFFF) else palette.rimTop,
                rimBottom = palette.rimBottom,
                specularTopAlpha = if (enabled) 0.14f else 0f,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = SereneIcons.Plus,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}
