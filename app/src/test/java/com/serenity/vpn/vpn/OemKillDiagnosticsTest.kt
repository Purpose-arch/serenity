package com.serenity.vpn.vpn

import android.app.ApplicationExitInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OemKillDiagnosticsTest {
    private val pkg = "com.serenity.vpn"

    @Test
    fun flagsLowMemoryAndExcessiveResourceUsageOnBgProcess() {
        assertTrue(
            OemKillDiagnostics.isAbnormalBackgroundExit(
                ApplicationExitInfo.REASON_LOW_MEMORY,
                "$pkg:bg",
                pkg,
            ),
        )
        assertTrue(
            OemKillDiagnostics.isAbnormalBackgroundExit(
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
                "$pkg:bg",
                pkg,
            ),
        )
        assertTrue(
            OemKillDiagnostics.isAbnormalBackgroundExit(
                ApplicationExitInfo.REASON_OTHER,
                "$pkg:bg",
                pkg,
            ),
        )
    }

    @Test
    fun ignoresExpectedExitsAndUiProcess() {
        assertFalse(
            OemKillDiagnostics.isAbnormalBackgroundExit(
                ApplicationExitInfo.REASON_USER_REQUESTED,
                "$pkg:bg",
                pkg,
            ),
        )
        assertFalse(
            OemKillDiagnostics.isAbnormalBackgroundExit(
                ApplicationExitInfo.REASON_EXIT_SELF,
                "$pkg:bg",
                pkg,
            ),
        )
        assertFalse(
            OemKillDiagnostics.isAbnormalBackgroundExit(
                ApplicationExitInfo.REASON_PACKAGE_UPDATED,
                "$pkg:bg",
                pkg,
            ),
        )
        assertFalse(
            OemKillDiagnostics.isAbnormalBackgroundExit(
                ApplicationExitInfo.REASON_LOW_MEMORY,
                pkg,
                pkg,
            ),
        )
    }
}
