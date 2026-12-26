package com.serenity.vpn.vpn.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreBackendRegistryTest {
    private class FakeBackend(
        override val descriptor: CorePluginDescriptor,
        override val isAvailable: Boolean = true,
    ) : VpnCoreBackend {
        var running = false
        override fun start(configJson: String): Result<Unit> {
            running = true
            return Result.success(Unit)
        }
        override fun stop(): Result<Unit> {
            running = false
            return Result.success(Unit)
        }
    }

    @Test
    fun enforcesSingleActiveBackendAtATime() {
        val singBox = FakeBackend(CorePluginDescriptor("sing-box", "sing-box", setOf("vless", "anytls"), isBuiltIn = true))
        val xray = FakeBackend(CorePluginDescriptor("xray", "xray plugin", setOf("vless", "xhttp")))
        val registry = CoreBackendRegistry(listOf(singBox, xray))

        assertTrue(registry.activate("sing-box", "{}").isSuccess)
        assertTrue(singBox.running)
        assertEquals("sing-box", registry.activeBackend()?.descriptor?.id)

        assertTrue(registry.activate("xray", "{}").isSuccess)
        assertTrue(!singBox.running)
        assertTrue(xray.running)
        assertEquals("xray", registry.activeBackend()?.descriptor?.id)

        assertTrue(registry.stopActive().isSuccess)
        assertTrue(!xray.running)
        assertNull(registry.activeBackend())
    }
}
