package com.serenity.vpn.vpn.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginBackendsTest {
    @Test
    fun `catalog resolves external protocols case-insensitively`() {
        assertEquals(ExternalPluginCatalog.amneziaWg31.id, ExternalPluginCatalog.findByProtocol("AWG")?.id)
        assertEquals(ExternalPluginCatalog.naiveProxy.id, ExternalPluginCatalog.findByProtocol("NaiveProxy")?.id)
        assertEquals(ExternalPluginCatalog.mieru.id, ExternalPluginCatalog.findByProtocol("mieru")?.id)
        assertEquals(ExternalPluginCatalog.finalMask.id, ExternalPluginCatalog.findByProtocol("FinalMask")?.id)
        assertNull(ExternalPluginCatalog.findByProtocol("unknown-proto"))
    }

    @Test
    fun `unavailable external plugin fails fast without starting`() {
        var started = false
        val backend = ExternalPluginBackend(
            descriptor = ExternalPluginCatalog.mieru,
            availabilityCheck = { false },
            starter = {
                started = true
                Result.success(Unit)
            },
            stopper = { Result.success(Unit) },
        )
        assertFalse(backend.isAvailable)
        val result = backend.start("{}")
        assertTrue(result.isFailure)
        assertFalse(started)
    }

    @Test
    fun `registry enforces single active core across plugin switches`() {
        val log = mutableListOf<String>()
        val first = ExternalPluginBackend(
            descriptor = ExternalPluginCatalog.amneziaWg31,
            availabilityCheck = { true },
            starter = {
                log.add("start:awg")
                Result.success(Unit)
            },
            stopper = {
                log.add("stop:awg")
                Result.success(Unit)
            },
        )
        val second = ExternalPluginBackend(
            descriptor = ExternalPluginCatalog.naiveProxy,
            availabilityCheck = { true },
            starter = {
                log.add("start:naive")
                Result.success(Unit)
            },
            stopper = {
                log.add("stop:naive")
                Result.success(Unit)
            },
        )
        val registry = CoreBackendRegistry(listOf(first, second))
        assertTrue(registry.activate(first.descriptor.id, "{}").isSuccess)
        assertTrue(registry.activate(second.descriptor.id, "{}").isSuccess)
        assertEquals(listOf("start:awg", "stop:awg", "start:naive"), log)
        assertNotNull(registry.activeBackend())
        assertEquals(second.descriptor.id, registry.activeBackend()?.descriptor?.id)
    }

    @Test
    fun `hev bridge builds valid yaml config`() {
        val yaml = HevSocks5TunnelBridge.buildYamlConfig(
            socks5Port = 10808,
            mtu = 1360,
            ipv6Address = "fc00::1",
        )
        assertTrue(yaml.contains("mtu: 1360"))
        assertTrue(yaml.contains("port: 10808"))
        assertTrue(yaml.contains("address: 127.0.0.1"))
        assertTrue(yaml.contains("ipv6: 'fc00::1'"))
        assertTrue(yaml.contains("udp: 'udp'"))
    }
}
