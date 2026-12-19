package com.serenity.vpn.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeDisplaySettings
import com.serenity.vpn.core.model.NodeProtocol
import com.serenity.vpn.core.subgroup.CountryDictionary
import com.serenity.vpn.core.subgroup.NodeDisplayFormatter
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens

/**
 * Morphing Liquid Glass dialog for decluttering server names & customizing subtitles.
 * Features a live-preview server card that morphs smoothly as quick toggles,
 * custom template-variable cleanup rules (`{num}`, `{word}`, `{any}`, regex),
 * and custom badge rules (`match -> label`) change.
 */
@Composable
fun NodeDisplayRulesDialog(
    initial: NodeDisplaySettings,
    sampleNodes: List<Node> = emptyList(),
    anchorBoundsInRoot: Rect? = null,
    onDismiss: () -> Unit,
    onSave: (NodeDisplaySettings) -> Unit,
) {
    val palette = LocalSerenePalette.current
    var draft by remember { mutableStateOf(initial) }

    val previewNode = remember(sampleNodes) {
        sampleNodes.firstOrNull { n ->
            n.name.contains("№") || n.name.contains("#") || n.name.contains("✨") ||
                n.name.contains("⭐") || n.name.contains("x", ignoreCase = true)
        } ?: sampleNodes.firstOrNull() ?: Node(
            nodeId = "preview",
            subscriptionId = "preview",
            tag = "preview",
            name = "🇩🇪 №17 germany 0.5x ✨ fast",
            protocol = NodeProtocol.VLESS,
            transport = "tcp",
            server = "de.example.com",
            port = 443,
            countryCode = "DE",
            rawParams = mapOf("security" to "reality"),
        )
    }

    val previewIso = remember(previewNode.countryCode, previewNode.name) {
        previewNode.countryCode?.uppercase()?.takeIf { it.isNotBlank() }
            ?: CountryDictionary.detectCountryCode(previewNode.name)
    }
    val formattedPreview = remember(previewNode, draft) {
        NodeDisplayFormatter.format(previewNode, draft)
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = palette.rimTop,
        errorBorderColor = palette.danger,
        focusedContainerColor = palette.background.copy(alpha = 0.35f),
        unfocusedContainerColor = palette.background.copy(alpha = 0.25f),
        focusedTextColor = palette.textPrimary,
        unfocusedTextColor = palette.textPrimary,
        focusedLabelColor = palette.accent,
        unfocusedLabelColor = palette.textSecondary,
    )

    SereneMorphDialog(
        onDismiss = onDismiss,
        anchorBoundsInRoot = anchorBoundsInRoot,
        cardModifier = Modifier.heightIn(max = 670.dp),
    ) { contentAlpha ->
        Column(
            modifier = Modifier.graphicsLayer {
                alpha = contentAlpha
                translationY = (1f - contentAlpha) * 14f
            },
            verticalArrangement = Arrangement.spacedBy(SereneTokens.DialogGap),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SereneFadingText(
                    text = stringResource(R.string.display_title).lowercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .sereneTactileCapsule(
                            shape = SereneShapes.Capsule,
                            pressScale = 1.07f,
                            glowColor = palette.accent,
                            glowAlpha = 0.16f,
                        )
                        .sereneRowSurface(
                            shape = SereneShapes.Capsule,
                            fillColor = palette.surfaceSubtle,
                            borderColor = palette.rimTop,
                            borderWidth = 0.65.dp,
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { draft = NodeDisplaySettings() }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = stringResource(R.string.display_reset).lowercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                        maxLines = 1,
                    )
                }
            }

            // Live morphing before → after preview card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = SereneMotion.ResizeSpring)
                    .sereneRowSurface(
                        shape = SereneShapes.Inner,
                        fillColor = palette.accentSoft,
                        borderColor = palette.accent.copy(alpha = 0.42f),
                        borderWidth = 0.75.dp,
                    )
                    .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.Space12),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SereneFadingText(
                    text = previewNode.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary.copy(alpha = 0.72f),
                    maxLines = 1,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CountryFlagBadge(
                        countryCode = previewIso,
                        height = 18.dp,
                        cornerRadius = 4.dp,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        SmoothRollingText(
                            text = formattedPreview.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent,
                            coalesceMs = 30L,
                        )
                        AnimatedVisibility(
                            visible = formattedPreview.subtitle.isNotEmpty(),
                            enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(180)),
                            exit = shrinkVertically(SereneMotion.ResizeSpring) + fadeOut(tween(130)),
                        ) {
                            SmoothRollingText(
                                text = formattedPreview.subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textSecondary,
                                coalesceMs = 30L,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .background(palette.connected.copy(alpha = 0.14f), SereneShapes.Capsule)
                            .padding(horizontal = SereneTokens.BadgePaddingH, vertical = SereneTokens.BadgePaddingV),
                    ) {
                        Text(
                            text = stringResource(R.string.servers_ms, 42).lowercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.connected,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Scrollable configuration sections
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Quick toggles section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .sereneRowSurface(
                            shape = SereneShapes.Inner,
                            fillColor = palette.background.copy(alpha = 0.44f),
                            borderColor = palette.rimTop,
                            borderWidth = 0.7.dp,
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.display_clean_section).lowercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textSecondary,
                    )
                    DisplayToggleRow(
                        label = stringResource(R.string.display_strip_emojis).lowercase(),
                        checked = draft.stripEmojis,
                    ) { draft = draft.copy(stripEmojis = !draft.stripEmojis) }
                    DisplayToggleRow(
                        label = stringResource(R.string.display_strip_numbers).lowercase(),
                        checked = draft.stripNumbers,
                    ) { draft = draft.copy(stripNumbers = !draft.stripNumbers) }
                    DisplayToggleRow(
                        label = stringResource(R.string.display_strip_multipliers).lowercase(),
                        checked = draft.stripMultipliers,
                    ) { draft = draft.copy(stripMultipliers = !draft.stripMultipliers) }
                    OutlinedTextField(
                        value = draft.removeTokens,
                        onValueChange = { draft = draft.copy(removeTokens = it) },
                        label = { Text(stringResource(R.string.display_remove_tokens_hint).lowercase()) },
                        singleLine = true,
                        shape = SereneShapes.Small,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Custom variable/regex cleanup rules
                CleanupRulesSection(
                    rules = draft.cleanupRules,
                    fieldColors = fieldColors,
                    onUpdateRules = { updated -> draft = draft.copy(cleanupRules = updated) },
                )

                // Subtitle toggles section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .sereneRowSurface(
                            shape = SereneShapes.Inner,
                            fillColor = palette.background.copy(alpha = 0.44f),
                            borderColor = palette.rimTop,
                            borderWidth = 0.7.dp,
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.display_subtitle_section).lowercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textSecondary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SereneGlassPillChip(
                            label = stringResource(R.string.display_show_protocol).lowercase(),
                            selected = draft.showProtocol,
                            onClick = { draft = draft.copy(showProtocol = !draft.showProtocol) },
                            modifier = Modifier.weight(1f),
                        )
                        SereneGlassPillChip(
                            label = stringResource(R.string.display_show_transport).lowercase(),
                            selected = draft.showTransport,
                            onClick = { draft = draft.copy(showTransport = !draft.showTransport) },
                            modifier = Modifier.weight(1f),
                        )
                        SereneGlassPillChip(
                            label = stringResource(R.string.display_show_security).lowercase(),
                            selected = draft.showSecurity,
                            onClick = { draft = draft.copy(showSecurity = !draft.showSecurity) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Custom badge rules section
                BadgeRulesSection(
                    rules = draft.badgeRules,
                    fieldColors = fieldColors,
                    onUpdateRules = { updated -> draft = draft.copy(badgeRules = updated) },
                )
            }

            // Footer buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.action_cancel).lowercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textSecondary,
                    modifier = Modifier
                        .sereneTactileCapsule(
                            shape = SereneShapes.Capsule,
                            pressScale = 1.07f,
                            glowColor = palette.accent,
                            glowAlpha = 0.14f,
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { dismissWithMorph {} }
                        .padding(horizontal = SereneTokens.Space12, vertical = SereneTokens.PillPaddingV + 2.dp),
                )
                SereneGlassPrimaryButton(
                    text = stringResource(R.string.action_save).lowercase(),
                    onClick = {
                        val toSave = draft
                        dismissWithMorph { onSave(toSave) }
                    },
                )
            }
        }
    }
}

@Composable
private fun DisplayToggleRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .sereneTactileCapsule(
                shape = SereneShapes.Small,
                pressScale = 1.015f,
                maxDragDp = 2f,
                glowColor = palette.accent,
                glowAlpha = 0.10f,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SereneFadingText(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = palette.textPrimary,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
        )
        SereneGlassSwitch(
            checked = checked,
            onCheckedChange = { onToggle() },
        )
    }
}
