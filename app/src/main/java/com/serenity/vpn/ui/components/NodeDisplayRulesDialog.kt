package com.serenity.vpn.ui.components

import java.util.Locale

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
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

private enum class DisplayRulesTab { CLEANUP, SUBTITLE, BADGES }

/**
 * Redesigned from scratch: crisp, focused `server names` dialog.
 * - Pinned live before → after hero preview card always visible while editing.
 * - Clean 3-tab Liquid Glass switcher (`cleanup` / `subtitle` / `badge rules`)
 *   replacing the long vertical stack so every option is readable in a single glance.
 * - Sticky footer with `cancel` and `save`.
 */
@Composable
fun NodeDisplayRulesDialog(
    initial: NodeDisplaySettings,
    sampleNodes: List<Node> = emptyList(),
    anchorBoundsInRoot: Rect? = null,
    onDismissStart: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (NodeDisplaySettings) -> Unit,
) {
    val palette = LocalSerenePalette.current
    var draft by remember { mutableStateOf(initial) }
    var activeTab by remember { mutableStateOf(DisplayRulesTab.CLEANUP) }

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
        previewNode.countryCode?.uppercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
            ?: CountryDictionary.detectCountryCode(previewNode.name)
    }
    val formattedPreview = remember(previewNode, draft) {
        NodeDisplayFormatter.format(previewNode, draft)
    }

    SereneMorphDialog(
        onDismiss = onDismiss,
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
        cardModifier = Modifier.heightIn(max = 620.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
        ) {
            // Header with tactile reset pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SereneFadingText(
                    text = stringResource(R.string.display_title).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                DialogMiniActionPill(
                    label = stringResource(R.string.display_reset).lowercase(Locale.ROOT),
                    onClick = { draft = NodeDisplaySettings() },
                )
            }

            // Pinned live before → after hero preview
            DialogInsetCard(
                fillColor = palette.accentSoft,
                borderColor = palette.accent.copy(alpha = 0.38f),
                contentPadding = 10.dp,
                contentSpacing = 4.dp,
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
                            coalesceMs = 24L,
                        )
                        AnimatedVisibility(
                            visible = formattedPreview.subtitle.isNotEmpty(),
                            enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(180)),
                            exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
                        ) {
                            SmoothRollingText(
                                text = formattedPreview.subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textSecondary,
                                coalesceMs = 24L,
                            )
                        }
                    }
                    val badgeMs = previewNode.latencyMs?.takeIf { it > 0 }
                    if (badgeMs != null) {
                        Box(
                            modifier = Modifier
                                .background(palette.connected.copy(alpha = 0.14f), SereneShapes.Capsule)
                                .padding(horizontal = SereneTokens.BadgePaddingH, vertical = SereneTokens.BadgePaddingV),
                        ) {
                            Text(
                                text = stringResource(R.string.servers_ms, badgeMs).lowercase(Locale.ROOT),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.connected,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Focused 3-tab switcher
            SereneLiquidSegmentedControl(
                items = listOf(
                    DisplayRulesTab.CLEANUP to stringResource(R.string.display_clean_section).lowercase(Locale.ROOT),
                    DisplayRulesTab.SUBTITLE to stringResource(R.string.display_subtitle_section).lowercase(Locale.ROOT),
                    DisplayRulesTab.BADGES to stringResource(R.string.display_rules_section).lowercase(Locale.ROOT),
                ),
                selected = activeTab,
                onSelect = { activeTab = it },
                height = SereneTokens.SegmentedCompactHeight,
            )

            // Active tab body
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
            ) {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        fadeIn(tween(160, easing = SereneMotion.ButterEase)) togetherWith
                            fadeOut(tween(100, easing = SereneMotion.ButterEase))
                    },
                    label = "DisplayRulesTabContent",
                ) { tab ->
                    when (tab) {
                        DisplayRulesTab.CLEANUP -> Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            DialogInsetCard(
                                contentPadding = 12.dp,
                                contentSpacing = 10.dp,
                            ) {
                                DisplayToggleRow(
                                    label = stringResource(R.string.display_strip_emojis).lowercase(Locale.ROOT),
                                    checked = draft.stripEmojis,
                                ) { draft = draft.copy(stripEmojis = !draft.stripEmojis) }
                                DialogHairlineDivider()
                                DisplayToggleRow(
                                    label = stringResource(R.string.display_strip_numbers).lowercase(Locale.ROOT),
                                    checked = draft.stripNumbers,
                                ) { draft = draft.copy(stripNumbers = !draft.stripNumbers) }
                                DialogHairlineDivider()
                                DisplayToggleRow(
                                    label = stringResource(R.string.display_strip_multipliers).lowercase(Locale.ROOT),
                                    checked = draft.stripMultipliers,
                                ) { draft = draft.copy(stripMultipliers = !draft.stripMultipliers) }
                                DialogHairlineDivider()
                                DialogInsetTextField(
                                    value = draft.removeTokens,
                                    onValueChange = { draft = draft.copy(removeTokens = it) },
                                    placeholder = stringResource(R.string.display_remove_tokens_hint).lowercase(Locale.ROOT),
                                    minHeight = 46.dp,
                                )
                            }
                            CleanupRulesSection(
                                rules = draft.cleanupRules,
                                onUpdateRules = { updated -> draft = draft.copy(cleanupRules = updated) },
                            )
                        }

                        DisplayRulesTab.SUBTITLE -> DialogInsetCard(
                            contentPadding = 12.dp,
                            contentSpacing = 10.dp,
                        ) {
                            Text(
                                text = stringResource(R.string.display_subtitle_section).lowercase(Locale.ROOT),
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.textPrimary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SereneGlassPillChip(
                                    label = stringResource(R.string.display_show_protocol).lowercase(Locale.ROOT),
                                    selected = draft.showProtocol,
                                    onClick = { draft = draft.copy(showProtocol = !draft.showProtocol) },
                                    modifier = Modifier.weight(1f),
                                )
                                SereneGlassPillChip(
                                    label = stringResource(R.string.display_show_transport).lowercase(Locale.ROOT),
                                    selected = draft.showTransport,
                                    onClick = { draft = draft.copy(showTransport = !draft.showTransport) },
                                    modifier = Modifier.weight(1f),
                                )
                                SereneGlassPillChip(
                                    label = stringResource(R.string.display_show_security).lowercase(Locale.ROOT),
                                    selected = draft.showSecurity,
                                    onClick = { draft = draft.copy(showSecurity = !draft.showSecurity) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        DisplayRulesTab.BADGES -> BadgeRulesSection(
                            rules = draft.badgeRules,
                            onUpdateRules = { updated -> draft = draft.copy(badgeRules = updated) },
                        )
                    }
                }
            }

            // Sticky footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = SereneDialogTokens.FooterTopGap),
                horizontalArrangement = Arrangement.spacedBy(SereneDialogTokens.FooterButtonGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DialogFooterGhostButton(
                    text = stringResource(R.string.action_cancel).lowercase(Locale.ROOT),
                    color = palette.textSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = { dismissWithMorph() },
                )
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_save).lowercase(Locale.ROOT),
                    enabled = true,
                    modifier = Modifier.weight(1f),
                    fillWidth = true,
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
            style = MaterialTheme.typography.bodyMedium,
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
