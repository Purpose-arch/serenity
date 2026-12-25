package com.serenity.vpn.core.subgroup

import com.serenity.vpn.core.model.NetworkKind
import com.serenity.vpn.core.model.NetworkScope
import com.serenity.vpn.core.model.NodeProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeGroupPresetsTest {
    @Test
    fun selectsWifiOrCellularPresetMatchingNetworkKind() {
        val wifi = NodeGroupPresets.wifiFastRule(id = "wifi", name = "wi-fi")
        val cell = NodeGroupPresets.cellularAntiDpiRule(id = "cell", name = "lte")
        val rules = listOf(wifi, cell)

        assertEquals(NetworkScope.WIFI_ONLY, wifi.networkScope)
        assertTrue(NodeProtocol.HYSTERIA2 in wifi.include.protocols)
        assertEquals(NetworkScope.CELLULAR_ONLY, cell.networkScope)
        assertTrue(NodeProtocol.ANYTLS in cell.include.protocols)

        assertEquals("wifi", NodeGroupEngine.selectActiveRule(rules, NetworkKind.WIFI)?.id)
        assertEquals("cell", NodeGroupEngine.selectActiveRule(rules, NetworkKind.CELLULAR)?.id)
    }
}
