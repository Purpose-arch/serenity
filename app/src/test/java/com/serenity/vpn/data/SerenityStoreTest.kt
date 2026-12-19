package com.serenity.vpn.data

import com.serenity.vpn.core.model.GroupFilter
import com.serenity.vpn.core.model.NetworkScope
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.RouteMode
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SerenityStoreTest {
    @Test
    fun persistsSnapshotAtomicallyAcrossReload() = runBlocking {
        val dir = createTempDirectory("serenity_store_test").toFile()
        try {
            val store1 = SerenityStore(dir)
            store1.update { snap ->
                snap.copy(
                    settings = snap.settings.copy(routeMode = RouteMode.GLOBAL, tunMtu = 1360),
                    groups = listOf(
                        NodeGroupRule(
                            id = "g1",
                            name = "lte без рф",
                            networkScope = NetworkScope.CELLULAR_ONLY,
                            exclude = GroupFilter(countries = listOf("RU")),
                        ),
                    ),
                    bypassPackages = RussianBypassPresets.DEFAULT_PACKAGES,
                )
            }
            store1.flush()

            val store2 = SerenityStore(dir)
            val loaded = store2.snapshot.value
            assertEquals(RouteMode.GLOBAL, loaded.settings.routeMode)
            assertEquals(1360, loaded.settings.tunMtu)
            assertEquals(1, loaded.groups.size)
            assertEquals("lte без рф", loaded.groups.first().name)
            assertTrue("ru.sberbankmobile" in loaded.bypassPackages)
            assertTrue("ru.rostel" in loaded.bypassPackages)
        } finally {
            dir.deleteRecursively()
        }
    }
}
