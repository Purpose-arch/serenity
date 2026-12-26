package com.serenity.vpn

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.serenity.vpn.vpn.SereneVpnService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SerenityInstrumentationTest {

    @Test
    fun appContextAndLibboxTagAreConfigured() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue("packageName must start with com.serenity.vpn", ctx.packageName.startsWith("com.serenity.vpn"))
        assertTrue("BuildConfig.LIBBOX_TAG must not be blank", BuildConfig.LIBBOX_TAG.isNotBlank())
        assertFalse("BuildConfig.LIBBOX_TAG should be resolved", BuildConfig.LIBBOX_TAG == "unknown")
    }

    @Test
    fun vpnServiceIsProtectedByBindPermission() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val pm = ctx.packageManager
        val info = pm.getServiceInfo(ComponentName(ctx, SereneVpnService::class.java), PackageManager.GET_META_DATA)
        assertNotNull(info)
        assertEquals("android.permission.BIND_VPN_SERVICE", info.permission)
    }

    @Test
    fun internalStorageIsAccessible() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(ctx.filesDir.exists() || ctx.filesDir.mkdirs())
        assertTrue(ctx.cacheDir.exists() || ctx.cacheDir.mkdirs())
    }
}
