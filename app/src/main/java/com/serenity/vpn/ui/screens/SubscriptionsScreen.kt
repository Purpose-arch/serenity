package com.serenity.vpn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons

@Composable
fun SubscriptionsScreen(modifier: Modifier = Modifier) {
    val palette = LocalSerenePalette.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.tab_subscriptions).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .sereneTactileCapsule(
                        shape = SereneShapes.Capsule,
                        pressScale = 1.055f,
                        glowColor = palette.glow,
                    )
                    .sereneGlass(
                        shape = SereneShapes.Capsule,
                        fillColor = palette.surfaceGlass,
                        rimTop = palette.rimTop,
                        rimBottom = palette.rimBottom,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SereneIcons.Plus,
                    contentDescription = "добавить подписку",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .sereneGlass(
                    shape = SereneShapes.Outer,
                    fillColor = palette.surfaceGlass,
                    rimTop = palette.rimTop,
                    rimBottom = palette.rimBottom,
                )
                .padding(24.dp),
        ) {
            Text(
                text = "поддерживаются ссылки провайдеров, base64, json и clash yaml",
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textSecondary,
            )
        }
    }
}
