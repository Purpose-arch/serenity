package com.serenity.vpn.ui.components

import java.util.Locale

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.DynamicRebuildSchedule
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes

private val TOP_PERCENT_OPTIONS = listOf(5, 10, 15, 20, 30)

@Composable
internal fun DynamicGroupSection(
    visible: Boolean,
    topPercent: Int,
    estimatedCount: Int,
    schedule: DynamicRebuildSchedule,
    onSelectPercent: (Int) -> Unit,
    onSelectSchedule: (DynamicRebuildSchedule) -> Unit,
) {
    val palette = LocalSerenePalette.current
    val twiceDaily = stringResource(R.string.subgroup_sched_twice_daily).lowercase(Locale.ROOT)
    val daily = stringResource(R.string.subgroup_sched_daily).lowercase(Locale.ROOT)
    val every3Days = stringResource(R.string.subgroup_sched_3_days).lowercase(Locale.ROOT)
    val weekly = stringResource(R.string.subgroup_sched_weekly).lowercase(Locale.ROOT)

    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(180)),
        exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
    ) {
        DialogInsetCard(
            borderColor = palette.accent.copy(alpha = 0.36f),
            contentPadding = 12.dp,
            contentSpacing = 10.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.subgroup_dynamic_title).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = palette.textPrimary,
                )
                Box(
                    modifier = Modifier
                        .sereneRowSurface(
                            shape = SereneShapes.Capsule,
                            fillColor = palette.accentSoft,
                            borderColor = palette.accent.copy(alpha = 0.38f),
                            borderWidth = 0.7.dp,
                        )
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.subgroup_dynamic_nodes_count,
                            estimatedCount,
                            estimatedCount,
                        ).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accent,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.subgroup_dynamic_percent).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary,
                )
                SereneChipGrid(
                    items = TOP_PERCENT_OPTIONS,
                    columns = 5,
                    label = { pct -> "$pct%" },
                    isSelected = { pct -> pct == topPercent },
                    accentColor = palette.accent,
                    onToggle = onSelectPercent,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.subgroup_dynamic_schedule).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary,
                )
                SereneChipGrid(
                    items = DynamicRebuildSchedule.entries,
                    columns = 2,
                    label = { s ->
                        when (s) {
                            DynamicRebuildSchedule.TWICE_DAILY -> twiceDaily
                            DynamicRebuildSchedule.DAILY -> daily
                            DynamicRebuildSchedule.EVERY_3_DAYS -> every3Days
                            DynamicRebuildSchedule.WEEKLY -> weekly
                        }
                    },
                    isSelected = { s -> s == schedule },
                    accentColor = palette.accent,
                    onToggle = onSelectSchedule,
                )
            }

            Text(
                text = stringResource(R.string.subgroup_dynamic_hint).lowercase(Locale.ROOT),
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
            )
        }
    }
}
