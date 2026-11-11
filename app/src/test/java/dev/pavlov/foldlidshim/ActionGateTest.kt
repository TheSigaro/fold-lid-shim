package dev.pavlov.foldlidshim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ActionGateTest {
    @Test fun abandonBeforeExecutionPreventsBlock() {
        val gate = ActionGate()
        gate.register("a")
        assertTrue(gate.abandon("a"))
        assertFalse(gate.abandon("a"))
        assertEquals(ActionGate.Outcome.CANCELED, gate.execute("a", 10, { 0 }) {
            throw AssertionError("Canceled action executed")
        })
    }

    @Test fun abandonDuringAndAfterExecutionCannotRelockOrRepeat() {
        val gate = ActionGate()
        var calls = 0
        gate.register("a")
        assertEquals(ActionGate.Outcome.EXECUTED, gate.execute("a", 10, { 0 }) {
            calls++
            assertFalse(gate.abandon("a", relock = true))
        })
        assertFalse(gate.abandon("a", relock = true))
        assertEquals(ActionGate.Outcome.CANCELED, gate.execute("a", 10, { 0 }) { calls++ })
        assertEquals(1, calls)
    }

    @Test fun relockIsConsumedOnceEvenAfterDeadline() {
        val gate = ActionGate()
        gate.register("a")
        assertTrue(gate.abandon("a", relock = true))
        assertFalse(gate.abandon("a"))
        assertEquals(ActionGate.Outcome.CANCELED_RELOCK, gate.execute("a", 10, { 20 }) {
            throw AssertionError("Abandoned action executed")
        })
        assertEquals(ActionGate.Outcome.CANCELED, gate.execute("a", 10, { 20 }) {
            throw AssertionError("Abandoned action executed again")
        })
    }

    @Test fun registerClearsOldRelockWithoutLosingNewAction() {
        val gate = ActionGate()
        gate.register("a")
        assertTrue(gate.abandon("a", relock = true))
        gate.register("b")
        assertEquals(ActionGate.Outcome.CANCELED, gate.execute("a", 10, { 0 }) {
            throw AssertionError("Replaced action executed")
        })
        var calls = 0
        assertEquals(ActionGate.Outcome.EXECUTED, gate.execute("b", 10, { 0 }) { calls++ })
        assertEquals(1, calls)
    }

    @Test fun foreignMissingAndExpiredIdsDoNotExecute() {
        val gate = ActionGate()
        gate.register("a")
        assertFalse(gate.abandon("other", relock = true))
        for (id in listOf(null, "other")) {
            assertEquals(ActionGate.Outcome.CANCELED, gate.execute(id, 10, { 0 }) {
                throw AssertionError("Foreign action executed")
            })
        }
        assertEquals(ActionGate.Outcome.CANCELED, gate.execute("a", 10, { 10 }) {
            throw AssertionError("Expired action executed")
        })
        assertFalse(gate.abandon("a", relock = true))
        assertFalse(gate.abandon("a"))
        assertEquals(ActionGate.Outcome.CANCELED, gate.execute("a", 10, { 0 }) {
            throw AssertionError("Expired action resurrected")
        })
    }

    @Test fun abandonWaitsForRunningBlock() {
        val gate = ActionGate()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val abandoning = CountDownLatch(1)
        val abandoned = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        lateinit var cancelThread: Thread
        gate.register("a")
        try {
            val execution = executor.submit<ActionGate.Outcome> {
                gate.execute("a", 10, { 0 }) {
                    entered.countDown()
                    check(release.await(5, TimeUnit.SECONDS))
                }
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val cancellation = executor.submit<Boolean> {
                cancelThread = Thread.currentThread()
                abandoning.countDown()
                val result = gate.abandon("a", relock = true)
                abandoned.countDown()
                result
            }
            assertTrue(abandoning.await(5, TimeUnit.SECONDS))
            val waitUntil = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (cancelThread.state != Thread.State.BLOCKED && abandoned.count != 0L &&
                System.nanoTime() < waitUntil) Thread.yield()
            assertEquals(Thread.State.BLOCKED, cancelThread.state)
            assertEquals(1L, abandoned.count)
            release.countDown()
            assertEquals(ActionGate.Outcome.EXECUTED, execution.get(5, TimeUnit.SECONDS))
            assertFalse(cancellation.get(5, TimeUnit.SECONDS))
            assertEquals(ActionGate.Outcome.CANCELED, gate.execute("a", 10, { 0 }) {
                throw AssertionError("Completed action executed again")
            })
        } finally {
            release.countDown()
            executor.shutdownNow()
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS))
        }
    }
}
