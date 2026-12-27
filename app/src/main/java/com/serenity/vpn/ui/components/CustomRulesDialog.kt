package com.serenity.vpn.ui.components

import java.util.Locale

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.CustomRouteRule
import com.serenity.vpn.core.model.RouteRuleAction
import com.serenity.vpn.core.model.RouteRuleMatchType
import com.serenity.vpn.core.rules.CustomRouteRuleEngine
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.icons.SereneIcons
import java.util.UUID

/**
 * Dialog for managing user-defined routing rules (`P2-02`) with Clash YAML clipboard import.
 */
@Composable
fun CustomRulesDialog(
    initialRules: List<CustomRouteRule>,
    onSave: (List<CustomRouteRule>) -> Unit,
    onDismiss: () -> Unit,
    anchorBoundsInRoot: Rect? = null,
) {
    val context = LocalContext.current
    val palette = LocalSerenePalette.current
    val rules = remember(initialRules) { mutableStateListOf<CustomRouteRule>().apply { addAll(initialRules) } }
    var draftValue by remember { mutableStateOf("") }
    var draftType by remember { mutableStateOf(RouteRuleMatchType.DOMAIN_SUFFIX) }
    var draftAction by remember { mutableStateOf(RouteRuleAction.DIRECT) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val invalidHint = stringResource(R.string.custom_rules_invalid).lowercase(Locale.ROOT)

    val typeItems = remember {
        listOf(
            RouteRuleMatchType.DOMAIN_SUFFIX to "suffix",
            RouteRuleMatchType.DOMAIN to "domain",
            RouteRuleMatchType.DOMAIN_KEYWORD to "keyword",
            RouteRuleMatchType.IP_CIDR to "cidr",
            RouteRuleMatchType.PACKAGE_NAME to "app",
        )
    }
    val actionItems = remember {
        listOf(
            RouteRuleAction.PROXY to "proxy",
            RouteRuleAction.DIRECT to "direct",
            RouteRuleAction.BLOCK to "block",
        )
    }

    SereneMorphDialog(
        onDismiss = onDismiss,
        anchorBoundsInRoot = anchorBoundsInRoot,
        cardModifier = Modifier.fillMaxHeight(0.84f),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.custom_rules_title).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                DialogMiniActionPill(
                    label = stringResource(R.string.custom_rules_import_clash).lowercase(Locale.ROOT),
                    accent = palette.accent,
                    active = true,
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clip = cm?.primaryClip
                            ?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)
                            ?.coerceToText(context)
                            ?.toString()
                            .orEmpty()
                        val imported = CustomRouteRuleEngine.parseClashRules(clip)
                        if (imported.isNotEmpty()) {
                            rules.addAll(imported)
                            errorText = null
                        } else {
                            errorText = invalidHint
                        }
                    },
                )
            }

            DialogInsetCard(contentPadding = 12.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SereneLiquidSegmentedControl(
                        items = typeItems,
                        selected = draftType,
                        onSelect = {
                            draftType = it
                            errorText = null
                        },
                        height = 32.dp,
                    )
                    SereneLiquidSegmentedControl(
                        items = actionItems,
                        selected = draftAction,
                        onSelect = { draftAction = it },
                        height = 32.dp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DialogInsetTextField(
                            value = draftValue,
                            onValueChange = {
                                draftValue = it
                                errorText = null
                            },
                            placeholder = stringResource(R.string.custom_rules_value_hint).lowercase(Locale.ROOT),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        DialogMiniActionPill(
                            label = "+",
                            accent = palette.accent,
                            active = draftValue.isNotBlank(),
                            onClick = {
                                val clean = draftValue.trim()
                                if (CustomRouteRuleEngine.isValidRuleValue(draftType, clean)) {
                                    rules.add(
                                        0,
                                        CustomRouteRule(
                                            id = "cr_${UUID.randomUUID().toString().take(8)}",
                                            enabled = true,
                                            matchType = draftType,
                                            value = clean,
                                            action = draftAction,
                                        ),
                                    )
                                    draftValue = ""
                                    errorText = null
                                } else {
                                    errorText = invalidHint
                                }
                            },
                        )
                    }
                    if (errorText != null) {
                        Text(
                            text = errorText.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.danger,
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap),
            ) {
                if (rules.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(R.string.custom_rules_empty).lowercase(Locale.ROOT),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                } else {
                    itemsIndexed(rules, key = { _, item -> item.id }) { index, rule ->
                        val shape = SereneShapes.expressiveGroupShape(
                            index = index,
                            count = rules.size,
                            outer = SereneShapes.InnerRadius,
                            inner = SereneShapes.GroupInnerRadius,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .sereneRowSurface(
                                    shape = shape,
                                    fillColor = palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.58f else 0.72f),
                                )
                                .clickable {
                                    rules[index] = rule.copy(enabled = !rule.enabled)
                                }
                                .padding(horizontal = SereneDialogTokens.SectionPadding, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SereneGlassCheckbox(
                                checked = rule.enabled,
                                onCheckedChange = { rules[index] = rule.copy(enabled = !rule.enabled) },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rule.value,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (rule.enabled) palette.textPrimary else palette.textSecondary,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "${rule.matchType.name.lowercase(Locale.ROOT)} · ${rule.action.name.lowercase(Locale.ROOT)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = when (rule.action) {
                                        RouteRuleAction.BLOCK -> palette.danger
                                        RouteRuleAction.DIRECT -> palette.connected
                                        RouteRuleAction.PROXY -> palette.accent
                                    },
                                )
                            }
                            Icon(
                                imageVector = SereneIcons.Trash,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = palette.danger.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .size(30.dp)
                                    .sereneClickable {
                                        val idx = rules.indexOfFirst { it.id == rule.id }
                                        if (idx >= 0) rules.removeAt(idx)
                                    }
                                    .padding(6.dp),
                            )
                        }
                    }
                }
            }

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
                        val snapshot = rules.toList()
                        dismissWithMorph { onSave(snapshot) }
                    },
                )
            }
        }
    }
}
