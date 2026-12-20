package com.serenity.vpn.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SereneDockPhysicsTest {

    @Test
    fun rubberBand_isBoundedAndSymmetric() {
        assertEquals(0f, SereneDockPhysics.rubberBand(0f, 100f), 1e-4f)
        assertEquals(0f, SereneDockPhysics.rubberBand(50f, 0f), 1e-4f)
        val pos = SereneDockPhysics.rubberBand(10_000f, 50f)
        val neg = SereneDockPhysics.rubberBand(-10_000f, 50f)
        assertTrue(pos in 0f..50f)
        assertEquals(-pos, neg, 1e-4f)
    }

    @Test
    fun saturate_clampsExtremeInputs() {
        assertEquals(0f, SereneDockPhysics.saturate(0f), 1e-4f)
        assertTrue(SereneDockPhysics.saturate(1000f) > 0.999f)
        assertTrue(SereneDockPhysics.saturate(-1000f) < -0.999f)
    }

    @Test
    fun jellyTarget_handlesExtremeVelocityAndBraking() {
        val accel = SereneDockPhysics.jellyTarget(velocity = 5000f, acceleration = 0f)
        assertTrue(accel in 0f..0.24f)
        val brake = SereneDockPhysics.jellyTarget(velocity = 100f, acceleration = -10_000f)
        assertTrue(brake in -0.18f..0.24f)
    }

    @Test
    fun projectFlingIndex_clampsToAdjacentTabAndBounds() {
        assertEquals(
            1,
            SereneDockPhysics.projectFlingIndex(
                targetPos = 0f,
                velocityPxPerSec = 50_000f,
                slotWidthPx = 200f,
                currentIndex = 0,
                lastIndex = 3,
            ),
        )
        assertEquals(
            0,
            SereneDockPhysics.projectFlingIndex(
                targetPos = 0f,
                velocityPxPerSec = -50_000f,
                slotWidthPx = 200f,
                currentIndex = 0,
                lastIndex = 3,
            ),
        )
        assertEquals(
            2,
            SereneDockPhysics.projectFlingIndex(
                targetPos = 3f,
                velocityPxPerSec = -50_000f,
                slotWidthPx = 200f,
                currentIndex = 3,
                lastIndex = 3,
            ),
        )
    }

    @Test
    fun pressGrowth_handlesZeroAndNormalSizes() {
        assertEquals(0f, SereneDockPhysics.pressGrowth(0f), 1e-4f)
        assertTrue(SereneDockPhysics.pressGrowth(1000f) > 0f)
    }
}
