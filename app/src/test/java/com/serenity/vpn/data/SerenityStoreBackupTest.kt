package com.serenity.vpn.data

import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.CustomRouteRule
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.NodeProtocol
import com.serenity.vpn.core.model.PerAppMode
import com.serenity.vpn.core.model.RouteRuleAction
import com.serenity.vpn.core.model.RouteRuleMatchType
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.model.Subscription
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SerenityStoreBackupTest {
    @Test
    fun roundTripsFullSnapshotAndIgnoresUnknownFutureFields() {
        val dir = Files.createTempDirectory("serenity_backup_test").toFile()
        try {
            val store = SerenityStore(dir)
            val rule = CustomRouteRule(
                id = "cr1",
                matchType = RouteRuleMatchType.DOMAIN_SUFFIX,
                value = "test.invalid",
                action = RouteRuleAction.DIRECT,
            )
            val group = NodeGroupRule(id = "grp_eu", name = "europe", chainDetourGroupId = null)
            val sub = Subscription(id = "sub1", title = "main", url = "https" + "://sub.invalid/feed", nodeCount = 1)
            val node = Node("n1", "sub1", "nl1", "NL", NodeProtocol.TROJAN, "", "nl.invalid", 443)
            store.update {
                it.copy(
                    settings = AppSettings(perAppMode = PerAppMode.ALLOW_ONLY, customRouteRules = listOf(rule)),
                    subscriptions = listOf(sub),
                    nodes = listOf(node),
                    groups = listOf(group),
                    bypassPackages = setOf("ru.sberbankmobile"),
                    globalSelectionMode = SelectionMode.MANUAL,
                    manualNodeId = "n1",
                    pinnedGroupId = "grp_eu",
                )
            }
            val exported = store.exportSnapshotJson()
            val withFutureField = exported.replaceFirst("{", "{\"futureFeatureFlag\":true,")

            val dir2 = Files.createTempDirectory("serenity_backup_restore").toFile()
            try {
                val restoredStore = SerenityStore(dir2)
                val result = restoredStore.importSnapshotJson(withFutureField)
                assertTrue(result.isSuccess)
                val snap = result.getOrThrow()
                assertEquals(PerAppMode.ALLOW_ONLY, snap.settings.perAppMode)
                assertEquals(1, snap.settings.customRouteRules.size)
                assertEquals(1, snap.subscriptions.size)
                assertEquals(1, snap.nodes.size)
                assertEquals("grp_eu", snap.pinnedGroupId)
                assertEquals("n1", snap.manualNodeId)
                assertEquals(SelectionMode.MANUAL, snap.globalSelectionMode)
                assertTrue("ru.sberbankmobile" in snap.bypassPackages)
            } finally {
                dir2.deleteRecursively()
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
