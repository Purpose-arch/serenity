package com.serenity.vpn.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import com.serenity.vpn.R
import com.serenity.vpn.ui.icons.SereneIcons

enum class SereneTab(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    HOME(R.string.tab_home, SereneIcons.Home),
    SERVERS(R.string.tab_servers, SereneIcons.Servers),
    SUBSCRIPTIONS(R.string.tab_subscriptions, SereneIcons.Subscriptions),
    SETTINGS(R.string.tab_settings, SereneIcons.Settings),
}
