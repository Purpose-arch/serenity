package com.serenity.vpn.vpn.privileged

import org.junit.Assert.assertEquals
import org.junit.Test

class ShizukuHelperTest {

    @Test
    fun generatesExpectedAdbShellCommands() {
        assertEquals(
            "cmd deviceidle whitelist +com.serenity.vpn",
            ShizukuHelper.batteryWhitelistCommand(),
        )
        assertEquals(
            "cmd appops set com.serenity.vpn RUN_IN_BACKGROUND allow",
            ShizukuHelper.backgroundAppOpsCommand(),
        )
        assertEquals(
            "cmd appops set com.serenity.vpn RUN_ANY_IN_BACKGROUND allow",
            ShizukuHelper.anyBackgroundAppOpsCommand(),
        )
        assertEquals(
            "settings get global private_dns_mode",
            ShizukuHelper.privateDnsQueryCommand(),
        )
        assertEquals(
            "settings get secure always_on_vpn_lockdown",
            ShizukuHelper.lockdownVpnQueryCommand(),
        )
    }
}
