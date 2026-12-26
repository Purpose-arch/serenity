package com.serenity.vpn.core.subgroup

import com.serenity.vpn.core.model.GroupFilter
import com.serenity.vpn.core.model.NetworkScope
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.NodeProtocol
import com.serenity.vpn.core.model.SelectionMode
import java.util.UUID

/**
 * Ready-made smart group templates for Wi-Fi vs Cellular routing (`P1-03`).
 */
object NodeGroupPresets {
    const val CELLULAR_RECOMMENDED_MTU = 1360

    fun wifiFastRule(
        id: String = "grp_wifi_${UUID.randomUUID().toString().take(8)}",
        name: String = "wi-fi (fast)",
    ): NodeGroupRule = NodeGroupRule(
        id = id,
        name = name,
        enabled = true,
        networkScope = NetworkScope.WIFI_ONLY,
        selectionMode = SelectionMode.AUTO_URLTEST,
        include = GroupFilter(
            protocols = listOf(
                NodeProtocol.HYSTERIA2,
                NodeProtocol.TUIC,
                NodeProtocol.VLESS,
            ),
        ),
    )

    fun cellularAntiDpiRule(
        id: String = "grp_cell_${UUID.randomUUID().toString().take(8)}",
        name: String = "cellular (anti-dpi)",
    ): NodeGroupRule = NodeGroupRule(
        id = id,
        name = name,
        enabled = true,
        networkScope = NetworkScope.CELLULAR_ONLY,
        selectionMode = SelectionMode.AUTO_URLTEST,
        include = GroupFilter(
            protocols = listOf(
                NodeProtocol.VLESS,
                NodeProtocol.ANYTLS,
                NodeProtocol.TROJAN,
            ),
        ),
    )
}
