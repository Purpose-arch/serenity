package com.serenity.vpn.vpn.plugin

import java.io.File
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
    fun `catalog resolves provider ids and exposes https download urls`() {
        assertEquals(ExternalPluginCatalog.amneziaWg31.id, ExternalPluginCatalog.findByProviderId("amneziawg")?.id)
        assertEquals(ExternalPluginCatalog.naiveProxy.id, ExternalPluginCatalog.findByProviderId("NAIVE")?.id)
        assertEquals(ExternalPluginCatalog.mieru.id, ExternalPluginCatalog.findByProviderId("mieru")?.id)
        assertEquals(ExternalPluginCatalog.finalMask.id, ExternalPluginCatalog.findByProviderId("xray")?.id)
        assertNull(ExternalPluginCatalog.findByProviderId("nonexistent"))

        ExternalPluginCatalog.all.forEach { plugin ->
            assertTrue("missing https downloadUrl for ${plugin.id}", plugin.downloadUrl?.startsWith("https://") == true)
            assertTrue("missing providerIds for ${plugin.id}", plugin.providerIds.isNotEmpty())
        }
    }

    @Test
    fun `resolved plugin reports install and executable readiness accurately`() {
        val none = ResolvedPlugin(ExternalPluginCatalog.mieru, PluginInstallSource.NONE)
        assertFalse(none.isInstalled)
        assertFalse(none.isExecutableReady)

        val companionOnly = ResolvedPlugin(
            descriptor = ExternalPluginCatalog.amneziaWg31,
            source = PluginInstallSource.COMPANION_APP,
            version = "3.1",
            packageName = "org.amnezia.awg",
        )
        assertTrue(companionOnly.isInstalled)
        assertFalse(companionOnly.isExecutableReady)

        val bundled = ResolvedPlugin(
            descriptor = ExternalPluginCatalog.naiveProxy,
            source = PluginInstallSource.BUNDLED_NATIVE,
            executablePath = "/data/app/lib/arm64/libnaive.so",
        )
        assertTrue(bundled.isInstalled)
        assertTrue(bundled.isExecutableReady)
    }

    @Test
    fun `process runner builds default args and stops cleanly when idle`() {
        val cfg = File("/tmp/test-plugin.json")
        assertEquals(listOf(cfg.absolutePath), ExternalPluginProcessRunner.defaultArgs(ExternalPluginCatalog.naiveProxy.id, cfg))
        assertEquals(listOf("run", cfg.absolutePath), ExternalPluginProcessRunner.defaultArgs(ExternalPluginCatalog.mieru.id, cfg))
        assertEquals(listOf("-f", cfg.absolutePath), ExternalPluginProcessRunner.defaultArgs(ExternalPluginCatalog.amneziaWg31.id, cfg))
        assertEquals(listOf("run", "-c", cfg.absolutePath), ExternalPluginProcessRunner.defaultArgs(ExternalPluginCatalog.finalMask.id, cfg))

        val runner = ExternalPluginProcessRunner("test")
        assertFalse(runner.isAlive())
        assertTrue(runner.stopProcess().isSuccess)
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
