package com.serenity.vpn.vpn

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnNotificationBuilderTest {
    @Test
    fun hidesStopActionWhenLockdownIsEnabled() {
        assertFalse(VpnNotificationBuilder.shouldShowStopAction(isLockdownEnabled = true))
    }

    @Test
    fun showsStopActionWhenLockdownIsDisabled() {
        assertTrue(VpnNotificationBuilder.shouldShowStopAction(isLockdownEnabled = false))
    }
}
