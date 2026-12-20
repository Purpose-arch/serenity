package com.serenity.vpn.data

import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import com.serenity.vpn.core.model.Subscription
import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SerenityStoreBackupTest {
    @Test
    fun exportAndImportBackup_roundTripsSnapshot() {
        val dir1 = createTempDirectory("serenity_bak1").toFile()
        val dir2 = createTempDirectory("serenity_bak2").toFile()
        try {
            val store1 = SerenityStore(dir1)
            store1.update { snap ->
                snap.copy(
                    subscriptions = listOf(Subscription(id = "s1", title = "Test", url = "https://example.com/sub", nodeCount = 1)),
                    nodes = listOf(
                        Node(
                            nodeId = "n1",
                            subscriptionId = "s1",
                            tag = "DE",
                            name = "DE",
                            protocol = NodeProtocol.VLESS,
                            server = "de.example.com",
                            port = 443,
                            subscriptionIds = setOf("s1"),
                        ),
                    ),
                )
            }
            val exported = store1.exportSnapshotJson()

            val store2 = SerenityStore(dir2)
            val result = store2.importSnapshotJson(exported)
            assertTrue(result.isSuccess)
            assertEquals(1, store2.snapshot.value.subscriptions.size)
            assertEquals("n1", store2.snapshot.value.nodes.first().nodeId)
            assertEquals(setOf("s1"), store2.snapshot.value.nodes.first().ownerSubscriptionIds)
        } finally {
            dir1.deleteRecursively()
            dir2.deleteRecursively()
        }
    }
}
