package com.rcst20.currentmusic.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class CtPrivacySwipeTest {
    private fun swipe(eligible: Boolean = true) = CtPrivacySwipe(8f, 48f, 500L, eligible)
    private fun CtPrivacySwipe.move(x: Float, y: Float = 0f, time: Long = 600L,
        pressed: Boolean = true, multi: Boolean = false) = update(x, y, time, pressed, multi)

    @Test fun tapAndQuickHorizontalSlidePass() {
        val tap = swipe()
        assertEquals(CtPrivacySwipe.Decision.PASS, tap.move(0f, time = 100L, pressed = false))
        val fast = swipe()
        assertEquals(CtPrivacySwipe.Decision.PASS, fast.move(-20f, time = 120L))
        assertEquals(CtPrivacySwipe.Decision.PASS, fast.move(-60f, time = 700L))
    }

    @Test fun stationaryHoldThenLeftRevealsOnceAndBlocksRelease() {
        val state = swipe()
        assertEquals(CtPrivacySwipe.Decision.PASS, state.move(2f, time = 500L))
        assertEquals(CtPrivacySwipe.Decision.BLOCK, state.move(-12f))
        assertEquals(CtPrivacySwipe.Decision.REVEAL, state.move(-48f))
        assertEquals(CtPrivacySwipe.Decision.BLOCK, state.move(-70f))
        assertEquals(CtPrivacySwipe.Decision.BLOCK, state.move(-70f, pressed = false))
    }

    @Test fun verticalMultitouchAndAbortedPrivacyNeverSelect() {
        val vertical = swipe()
        assertEquals(CtPrivacySwipe.Decision.BLOCK, vertical.move(-2f, y = 15f, time = 90L))
        assertEquals(CtPrivacySwipe.Decision.BLOCK, vertical.move(-80f))
        val multi = swipe()
        assertEquals(CtPrivacySwipe.Decision.BLOCK, multi.move(-1f, multi = true))
        assertEquals(CtPrivacySwipe.Decision.BLOCK, multi.move(-80f))
        val aborted = swipe()
        assertEquals(CtPrivacySwipe.Decision.BLOCK, aborted.move(-15f))
        assertEquals(CtPrivacySwipe.Decision.BLOCK, aborted.move(0f, pressed = false))
    }

    @Test fun rightwardOrIneligibleGesturesCannotReveal() {
        val right = swipe()
        assertEquals(CtPrivacySwipe.Decision.PASS, right.move(15f))
        assertEquals(CtPrivacySwipe.Decision.PASS, right.move(-60f))
        assertEquals(CtPrivacySwipe.Decision.PASS, swipe(false).move(-60f))
    }
}
