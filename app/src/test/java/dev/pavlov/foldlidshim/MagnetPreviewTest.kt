package dev.pavlov.foldlidshim

import org.junit.Assert.*
import org.junit.Test

class MagnetPreviewTest {
    @Test fun delayedHingeDeliveryConfirmsUsingSensorTimestampBeforeExpire() {
        for (closed in listOf(false, true)) {
            val p = MagnetPreview()
            val t0 = 5_000_000_000L
            val timeout = if (closed) 1_500_000_000L else 800_000_000L
            val receivedNs = t0 + timeout + 200_000_000L
            assertTrue(p.start(closed, t0))
            // The queued sample is processed after the window, before the watchdog runs.
            assertEquals(250L, p.hinge(t0 + 250_000_000L, if (closed) 0f else 90f))
            assertNull(p.pending)
            assertNull(p.expire(receivedNs))
            assertEquals(0, p.falseCount)
            assertEquals(Long.MIN_VALUE, p.blockedUntilNs)
        }
    }

    @Test fun missingHingeExpiresAtWindowAndBlocksPreviewFor30Seconds() {
        for (closed in listOf(false, true)) {
            val p = MagnetPreview()
            val t0 = 5_000_000_000L
            val timeout = if (closed) 1_500_000_000L else 800_000_000L
            assertEquals(timeout, p.timeoutNs(closed))
            assertTrue(p.start(closed, t0))
            val pending = p.pending
            assertNull(p.expire(t0 + timeout - 1))
            assertEquals(pending, p.pending)
            assertEquals(0, p.falseCount)
            val nowNs = t0 + timeout + 200_000_000L
            assertEquals(pending, p.expire(nowNs))
            assertNull(p.pending)
            assertEquals(1, p.falseCount)
            assertEquals(nowNs + 30_000_000_000L, p.blockedUntilNs)
            assertNull(p.expire(nowNs + 1))
            assertEquals(1, p.falseCount)
            assertFalse(p.start(closed, p.blockedUntilNs - 1))
            assertTrue(p.start(closed, p.blockedUntilNs))
        }
    }

    @Test fun hingeRequiresMatchingAngleAndTimestampAtOrAfterPreview() {
        for (closed in listOf(false, true)) {
            val p = MagnetPreview()
            val t0 = 5_000_000_000L
            val angle = if (closed) 0f else 90f
            assertTrue(p.start(closed, t0))
            val pending = p.pending
            assertNull(p.hinge(t0 - 1, angle))
            assertNull(p.hinge(t0, 45f))
            assertEquals(pending, p.pending)
            assertEquals(0L, p.hinge(t0, angle))
            assertNull(p.pending)
            assertEquals(0, p.falseCount)
        }
    }
}
