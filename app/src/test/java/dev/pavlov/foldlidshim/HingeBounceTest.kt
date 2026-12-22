package dev.pavlov.foldlidshim

import org.junit.Assert.*
import org.junit.Test

class HingeBounceTest {
    private fun sample(b: HingeBounce, at: Long, angle: Float, magnet: Boolean = false) =
        b.closed(at, angle == 0f, angle, angle == 0f, magnet)

    @Test fun returnAfter198msIgnoresBounce() {
        val b = HingeBounce()
        b.requested(0)
        assertTrue(sample(b, 119, 90f))
        assertEquals(419L, b.deadline)
        assertTrue(sample(b, 317, 0f))
        assertEquals(198L, b.ignoredAfterMs)
        assertEquals(90f, b.ignoredAngle, 0f)
        assertNull(b.deadline)
    }
    @Test fun singleOpeningSampleExpiresWithoutMoreSamplesOrRearming() {
        val b = HingeBounce()
        b.requested(0)
        assertTrue(sample(b, 119, 90f))
        assertTrue(sample(b, 418, 90f))
        assertFalse(sample(b, 419, 90f))
        assertFalse(sample(b, 420, 90f))
        assertNull(b.deadline)
    }
    @Test fun magneticOpeningBypassesHold() {
        val b = HingeBounce()
        b.requested(0)
        assertTrue(sample(b, 100, 90f))
        assertFalse(sample(b, 110, 90f, true))
        assertNull(b.deadline)
        assertFalse(sample(b, 120, 90f))
    }
    @Test fun outsideWindowAndWithoutRequestNoHold() {
        val b = HingeBounce()
        assertFalse(sample(b, 0, 90f))
        b.requested(100)
        assertFalse(sample(b, 1600, 90f))
    }
    @Test fun openingStartedInsideWindowKeepsFull300ms() {
        val b = HingeBounce()
        b.requested(0)
        assertTrue(sample(b, 1499, 90f))
        assertTrue(sample(b, 1798, 90f))
        assertFalse(sample(b, 1799, 90f))
    }
    @Test fun bounceWindowHoldReportsItsLengthOnce() {
        val b = HingeBounce()
        b.requested(0)
        assertTrue(sample(b, 119, 90f))
        assertEquals(300L, b.startedHoldMs)
        assertTrue(sample(b, 200, 90f))
        assertNull(b.startedHoldMs)
    }
    @Test fun closedHingeJumpingStraightToFullyOpenIsHeldWithoutRequestWindow() {
        val b = HingeBounce()
        assertTrue(sample(b, 0, 0f))
        assertTrue(sample(b, 5000, 180f))
        assertEquals(900L, b.startedHoldMs)
        assertEquals(5900L, b.deadline)
        assertTrue(sample(b, 5200, 0f))
        assertEquals(200L, b.ignoredAfterMs)
        assertEquals(180f, b.ignoredAngle, 0f)
        assertNull(b.startedHoldMs)
        assertNull(b.deadline)
    }
    @Test fun jumpReturningAfter800msIsIgnoredAndRearmsForTheNextGlitch() {
        val b = HingeBounce()
        sample(b, 0, 0f)
        assertTrue(sample(b, 100, 180f))
        assertTrue(sample(b, 899, 180f))
        assertTrue(sample(b, 900, 0f))
        assertEquals(800L, b.ignoredAfterMs)
        assertTrue(sample(b, 1100, 180f))
        assertEquals(2000L, b.deadline)
        assertTrue(sample(b, 1300, 0f))
        assertEquals(200L, b.ignoredAfterMs)
    }
    @Test fun jumpLasting900msIsAcceptedWithoutRearming() {
        val b = HingeBounce()
        sample(b, 0, 0f)
        assertTrue(sample(b, 100, 180f))
        assertTrue(sample(b, 999, 180f))
        assertFalse(sample(b, 1000, 180f))
        assertFalse(sample(b, 1001, 180f))
        assertNull(b.deadline)
    }
    @Test fun middleZoneSampleAfterJumpAcceptsOpeningAtOnce() {
        val b = HingeBounce()
        sample(b, 0, 0f)
        assertTrue(sample(b, 100, 180f))
        assertFalse(sample(b, 500, 90f))
        assertNull(b.deadline)
        assertFalse(sample(b, 700, 180f))
    }
    @Test fun openingThroughMiddleZoneIsNeverTreatedAsJump() {
        val b = HingeBounce()
        sample(b, 0, 0f)
        assertFalse(sample(b, 5000, 90f))
        assertFalse(sample(b, 5200, 180f))
        assertNull(b.startedHoldMs)
        assertNull(b.deadline)
    }
    @Test fun magneticOpeningDisarmsJumpHold() {
        val b = HingeBounce()
        sample(b, 0, 0f)
        assertFalse(b.closed(5000, false, 0f, true, true))
        assertFalse(sample(b, 5300, 180f))
        assertNull(b.deadline)
        sample(b, 9000, 0f)
        b.release()
        assertFalse(sample(b, 9300, 180f))
    }
    @Test fun newClosedRequestDoesNotShortenJumpHold() {
        val b = HingeBounce()
        sample(b, 0, 0f)
        assertTrue(sample(b, 100, 180f))
        b.requested(150)
        assertEquals(1000L, b.deadline)
        assertTrue(sample(b, 800, 180f))
        assertFalse(sample(b, 1000, 180f))
    }
    @Test fun jumpInsideBounceWindowGetsLongHold() {
        val b = HingeBounce()
        b.requested(0)
        sample(b, 50, 0f)
        assertTrue(sample(b, 300, 180f))
        assertEquals(1200L, b.deadline)
    }
    @Test fun firstFullyOpenSampleWithoutClosedHistoryIsNotHeld() {
        val b = HingeBounce()
        assertFalse(sample(b, 0, 180f))
        assertNull(b.deadline)
    }
}
