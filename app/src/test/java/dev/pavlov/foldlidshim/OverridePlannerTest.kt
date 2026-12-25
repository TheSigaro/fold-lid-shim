package dev.pavlov.foldlidshim

import org.junit.Assert.*
import org.junit.Test
import dev.pavlov.foldlidshim.OverridePlanner.Action.*

class OverridePlannerTest {
    @Test fun workingHallNeedsNoRequestAndLogsOncePerClosure() {
        val p = OverridePlanner()
        val first = p.plan(true, 0, null, true, 0)
        assertEquals(NONE, first.action)
        assertEquals("system already CLOSED, no request", first.log)
        assertNull(p.plan(true, 0, null, false, 100).log)
        p.plan(false, 3, null, true, 200)
        assertEquals(first, p.plan(true, 0, null, false, 300))
    }

    @Test fun stuckOpenRequestsClosedImmediately() {
        val p = OverridePlanner()
        assertEquals(REQUEST_CLOSED, p.plan(true, 2, null, true, 0).action)
        assertEquals(NONE, p.plan(true, 2, 0, true, 1).action)
    }

    @Test fun sleepingFoldWaitsBeforeRequestingClosedWithRelockEvenWithoutScreenEvents() {
        val p = OverridePlanner()
        p.plan(false, 3, null, false, 0)
        val wait = p.plan(true, 2, null, false, 10)
        assertEquals(NONE, wait.action)
        assertEquals("closed while asleep: waiting for system", wait.log)
        assertEquals(1010L, p.closedDeadline)
        assertEquals(NONE, p.plan(true, 2, null, false, 1009).action)
        val close = p.plan(true, 2, null, false, 1010)
        assertEquals(REQUEST_CLOSED_AND_RELOCK, close.action)
        assertEquals("closed while asleep: request CLOSED", close.log)
        assertEquals(NONE, p.plan(true, 2, 0, true, 1020).action)
    }

    @Test fun confirmedOpeningOwnClosedCancelsEvenWhileAsleep() {
        val p = OverridePlanner()
        p.plan(true, 2, 0, false, 0)
        assertEquals(CANCEL, p.plan(false, 2, 0, false, 10, openConfirmed = true).action)
    }

    @Test fun stuckClosedWaitsExactly700AndRefusalWaitsForDirectionChange() {
        val p = OverridePlanner()
        assertEquals(NONE, p.plan(false, 0, null, true, 100).action)
        assertEquals(800L, p.openedDeadline)
        assertEquals(NONE, p.plan(false, 0, null, true, 799).action)
        val request = p.plan(false, 0, null, true, 800)
        assertEquals(REQUEST_OPENED, request.action)
        assertEquals("lid stuck closed: request OPENED", request.log)
        // Ownership remains absent after a refusal; elapsed time must not cause a retry.
        assertEquals(NONE, p.plan(false, 0, null, true, 10_000).action)
        p.plan(true, 0, null, true, 10_100)
        p.plan(false, 0, null, true, 10_200)
        assertEquals(REQUEST_OPENED, p.plan(false, 0, null, true, 10_900).action)
    }

    @Test fun recoveryMustFinishBeforeOpenedAndKeepsFirstSampleTime() {
        val p = OverridePlanner()
        p.plan(false, 0, null, true, 0, recoveryPending = true)
        assertEquals(NONE, p.plan(false, 0, null, true, 900, recoveryPending = true).action)
        assertEquals(REQUEST_OPENED, p.plan(false, 0, null, true, 1000).action)
    }

    @Test fun busyActivityDoesNotConsumeOpenedAttempt() {
        val p = OverridePlanner()
        p.plan(false, 0, null, true, 0)
        assertEquals(NONE, p.plan(false, 0, null, true, 700, requestsAllowed = false).action)
        assertEquals(REQUEST_OPENED, p.plan(false, 0, null, true, 800).action)
    }

    @Test fun graceRestartsWhenHingeLeavesOpenZoneOrSystemOpens() {
        val p = OverridePlanner()
        p.plan(false, 0, null, true, 0)
        p.plan(false, 0, null, true, 699, openZone = false)
        assertEquals(NONE, p.plan(false, 0, null, true, 700).action)
        p.plan(false, 3, null, true, 1399)
        assertEquals(NONE, p.plan(false, 0, null, true, 1400).action)
        assertEquals(REQUEST_OPENED, p.plan(false, 0, null, true, 2100).action)
    }

    @Test fun recoveredHallKeepsEitherOwnedRequestUntilOppositeDirection() {
        val p = OverridePlanner()
        assertEquals(NONE, p.plan(true, 0, 0, false, 0).action)
        assertEquals(CANCEL, p.plan(false, 3, 0, false, 10, openConfirmed = true).action)
        assertEquals(NONE, p.plan(false, 3, 3, false, 20).action)
        assertEquals(CANCEL, p.plan(true, 0, 3, false, 30).action)
    }

    @Test fun unownedSleepingOpeningWakesOnlyOnceAndInitialOpenDoesNotWake() {
        val p = OverridePlanner()
        assertEquals(NONE, p.plan(false, 2, null, false, 0).action)
        p.plan(true, 2, null, false, 10)
        assertEquals(WAKE, p.plan(false, 2, null, false, 20, openConfirmed = true).action)
        assertEquals(NONE, p.plan(false, 2, null, false, 30, openConfirmed = true).action)
    }
    @Test fun magnetOpeningCanCancelButCannotRequestOpenedBeforeRealHinge() {
        val p = OverridePlanner()
        assertEquals(CANCEL, p.plan(false, 0, 0, true, 0,
            openZone = true, openedZone = false).action)
        assertEquals(NONE, p.plan(false, 0, null, true, 100,
            openZone = true, openedZone = false).action)
        assertEquals(NONE, p.plan(false, 0, null, true, 1000,
            openZone = true, openedZone = false).action)
        assertNull(p.openedDeadline)
    }

    @Test fun systemOpeningInvalidatesStickyClosedForEveryOpenStateAndScreenMode() {
        for (system in 1..3) for (interactive in listOf(false, true)) {
            val p = OverridePlanner()
            p.plan(true, 0, null, interactive, 0, closedEvidenceMs = 0)
            val reset = p.plan(true, system, null, interactive, 100, closedEvidenceMs = 0)
            assertEquals(NONE, reset.action)
            assertEquals("system left CLOSED, decision reset", reset.log)
            assertEquals(100L, p.systemOpenedAtMs)
            for (evidence in listOf(null, 0L, 100L)) {
                val stale = p.plan(true, system, null, interactive, 200, closedEvidenceMs = evidence)
                assertEquals(NONE, stale.action)
                assertNull(stale.log)
                assertNull(p.closedDeadline)
                assertEquals(if (system == 1) null else 2100L, p.falseOpenDeadline)
            }
            assertEquals(REQUEST_CLOSED, p.plan(true, system, null, true, 300,
                closedEvidenceMs = 201).action)
            assertNull(p.falseOpenDeadline)
        }
    }

    @Test fun systemOpeningWithOwnedRequestDoesNotInvalidateDecision() {
        val p = OverridePlanner()
        p.plan(true, 0, 0, true, 0)
        assertNull(p.plan(true, 2, 0, true, 100).log)
        assertNull(p.systemOpenedAtMs)
        assertEquals(REQUEST_CLOSED, p.plan(true, 2, null, true, 200).action)
    }

    @Test fun sleepingFoldFollowsHallBeforeDeadlineWithoutLaunchingActivity() {
        val p = OverridePlanner()
        p.plan(true, 2, null, false, 10)
        assertNull(p.plan(true, 2, null, false, 100).log)
        assertEquals(1010L, p.closedDeadline)
        val hall = p.plan(true, 0, null, false, 146)
        assertEquals(NONE, hall.action)
        assertEquals("system already CLOSED, no request", hall.log)
        assertNull(p.closedDeadline)
        assertEquals(NONE, p.plan(true, 0, null, false, 1010).action)
    }

    @Test fun openingClearsSleepingClosedDeadlineAndNextClosureStartsNewGrace() {
        val p = OverridePlanner()
        p.plan(true, 2, null, false, 10)
        p.plan(false, 2, null, false, 100, openConfirmed = false)
        assertNull(p.closedDeadline)
        assertEquals(NONE, p.plan(true, 2, null, false, 200).action)
        assertEquals(1200L, p.closedDeadline)
    }

    @Test fun userWakingDuringGraceRequestsClosedImmediatelyWithoutRelock() {
        val p = OverridePlanner()
        p.plan(true, 2, null, false, 10)
        assertEquals(REQUEST_CLOSED, p.plan(true, 2, null, true, 100).action)
        assertNull(p.closedDeadline)
    }

    @Test fun sleepingOwnClosedWaitsForConfirmationAndFalseOpeningDoesNothing() {
        val p = OverridePlanner()
        p.plan(true, 2, 0, false, 0)
        val pending = p.plan(false, 2, 0, false, 10, openConfirmed = false)
        assertEquals(NONE, pending.action)
        assertEquals("opening unconfirmed: waiting", pending.log)
        assertNull(p.plan(false, 2, 0, false, 200, openConfirmed = false).log)
        assertEquals(NONE, p.plan(true, 2, 0, false, 810).action)
        assertEquals(NONE, p.plan(false, 2, 0, false, 1000, openConfirmed = false).action)
        assertEquals(CANCEL, p.plan(false, 2, 0, false, 1300, openConfirmed = true).action)
    }

    @Test fun sleepingUnownedOpeningKeepsWakeUntilConfirmation() {
        val p = OverridePlanner()
        p.plan(true, 2, null, false, 0)
        val pending = p.plan(false, 2, null, false, 10, openConfirmed = false)
        assertEquals(NONE, pending.action)
        assertEquals("opening unconfirmed: waiting", pending.log)
        assertNull(p.plan(false, 2, null, false, 100, openConfirmed = false).log)
        val confirmed = p.plan(false, 2, null, false, 310, openConfirmed = true)
        assertEquals(WAKE, confirmed.action)
        assertEquals("wake on open", confirmed.log)
        assertEquals(NONE, p.plan(false, 2, null, false, 320).action)
    }

    @Test fun falseUnownedOpeningAndUserWakeConsumeNoWakeAction() {
        for (falseOpening in listOf(false, true)) {
            val p = OverridePlanner()
            p.plan(true, 2, null, false, 0)
            p.plan(false, 2, null, false, 10, openConfirmed = false)
            if (falseOpening) {
                assertEquals(NONE, p.plan(true, 0, null, false, 810).action)
            } else {
                assertEquals(NONE, p.plan(false, 2, null, true, 300, openConfirmed = true).action)
                assertEquals(NONE, p.plan(false, 2, null, false, 400, openConfirmed = true).action)
            }
        }
    }

    @Test fun firmwareOpeningNeverWakesEvenWhenConfirmationArrivesLater() {
        for (closedAtTransition in listOf(false, true)) {
            val p = OverridePlanner()
            p.plan(true, 0, null, false, 0, closedEvidenceMs = 0)
            assertEquals(NONE, p.plan(closedAtTransition, 2, null, false, 100,
                closedEvidenceMs = 0, openConfirmed = false).action)
            assertEquals(NONE, p.plan(false, 2, null, false, 130,
                closedEvidenceMs = 0, openConfirmed = false).action)
            assertEquals(NONE, p.plan(false, 2, null, false, 400,
                closedEvidenceMs = 0, openConfirmed = true).action)
        }
    }

    @Test fun interactiveOpeningStillCancelsOnFirstUnconfirmedEvent() {
        val p = OverridePlanner()
        assertEquals(CANCEL, p.plan(false, 2, 0, true, 0, openConfirmed = false).action)
    }

    @Test fun freshSleepingCloseAfterSystemOpeningGetsFullGrace() {
        val p = OverridePlanner()
        p.plan(true, 0, null, false, 0, closedEvidenceMs = 0)
        p.plan(true, 2, null, false, 100, closedEvidenceMs = 0)
        assertEquals(NONE, p.plan(true, 2, null, false, 500, closedEvidenceMs = 500).action)
        assertEquals(1500L, p.closedDeadline)
        assertEquals(REQUEST_CLOSED_AND_RELOCK, p.plan(true, 2, null, false, 1500,
            closedEvidenceMs = 500).action)
        assertEquals(REQUEST_CLOSED_AND_RELOCK, p.plan(true, 2, null, false, 1501,
            closedEvidenceMs = 500).action)
    }

    @Test fun earlySystemObservationSignalsPendingClosedCancellationOnce() {
        val p = OverridePlanner()
        assertFalse(p.observeSystem(0, null, 0))
        assertTrue(p.observeSystem(2, null, 100))
        assertFalse(p.observeSystem(2, null, 101))
        val reset = p.plan(true, 2, null, false, 101, closedEvidenceMs = 0)
        assertEquals("system left CLOSED, decision reset", reset.log)
        assertEquals(NONE, reset.action)
        assertNull(p.plan(true, 2, null, false, 200, closedEvidenceMs = 0).log)
        p.observeSystem(0, null, 300)
        assertTrue(p.observeSystem(3, null, 400))
        assertEquals("system left CLOSED, decision reset",
            p.plan(true, 3, null, true, 400, closedEvidenceMs = 0).log)
    }

    @Test fun closingAfterOwnCancellationSurvivesBothSystemObservationOrders() {
        for (system in 1..3) for (interactive in listOf(false, true)) {
            val outcomes = mutableListOf<List<OverridePlanner.Decision>>()
            for (intermediateClosed in listOf(false, true)) {
                val p = OverridePlanner()
                val decisions = mutableListOf<OverridePlanner.Decision>()
                decisions += p.plan(true, null, 0, interactive, 0)
                val cancel = p.plan(false, null, 0, interactive, 100, openConfirmed = true)
                assertEquals(CANCEL, cancel.action)
                decisions += cancel
                val waitingForCancel = p.plan(true, null, 0, interactive, 300, closedEvidenceMs = 300)
                assertEquals(NONE, waitingForCancel.action)
                decisions += waitingForCancel
                if (intermediateClosed) {
                    assertFalse(p.observeSystem(0, null, 450))
                    val alreadyClosed = p.plan(true, 0, null, interactive, 450, closedEvidenceMs = 300)
                    assertEquals(NONE, alreadyClosed.action)
                    decisions += alreadyClosed
                }
                assertFalse(p.observeSystem(system, null, 455))
                assertFalse(p.observeSystem(system, null, 455))
                val close = p.plan(true, system, null, interactive, 455, closedEvidenceMs = 300)
                decisions += close
                val outcome = mutableListOf(close)
                if (interactive) {
                    assertEquals(REQUEST_CLOSED, close.action)
                } else {
                    assertEquals(NONE, close.action)
                    assertEquals("closed while asleep: waiting for system", close.log)
                    assertEquals(1455L, p.closedDeadline)
                    val beforeDeadline = p.plan(true, system, null, false, 1454, closedEvidenceMs = 300)
                    assertEquals(NONE, beforeDeadline.action)
                    val relock = p.plan(true, system, null, false, 1455, closedEvidenceMs = 300)
                    assertEquals(REQUEST_CLOSED_AND_RELOCK, relock.action)
                    decisions += beforeDeadline
                    decisions += relock
                    outcome += beforeDeadline
                    outcome += relock
                }
                assertNull(p.systemOpenedAtMs)
                assertTrue(decisions.none { it.log == "system left CLOSED, decision reset" })
                outcomes += outcome
            }
            assertEquals(outcomes[0], outcomes[1])
        }
    }

    @Test fun systemOpeningAfterOwnEndSettleStillInvalidatesOldClosedEvidence() {
        for (system in 1..3) {
            val p = OverridePlanner()
            p.plan(true, null, 0, true, 0)
            assertFalse(p.observeSystem(0, null, 100))
            p.plan(true, 0, null, true, 100, closedEvidenceMs = 100)
            assertTrue(p.observeSystem(system, null, 351))
            assertFalse(p.observeSystem(system, null, 351))
            assertEquals(351L, p.systemOpenedAtMs)
            val reset = p.plan(true, system, null, true, 351, closedEvidenceMs = 100)
            assertEquals(NONE, reset.action)
            assertEquals("system left CLOSED, decision reset", reset.log)
            for (evidence in listOf(null, 100L, 351L)) {
                val stale = p.plan(true, system, null, true, 352, closedEvidenceMs = evidence)
                assertEquals(NONE, stale.action)
                assertNull(stale.log)
            }
            assertEquals("closed while awake: waiting for the lid sensor",
                p.plan(true, system, null, true, 353, closedEvidenceMs = 352).log)
            assertEquals(REQUEST_CLOSED, p.plan(true, system, null, true, 1853,
                closedEvidenceMs = 352).action)
        }
    }

    @Test fun ownEndSettleIncludes250MillisecondsWithoutExtendingOnRepeatedObservation() {
        for (system in 1..3) for (elapsed in listOf(250L, 251L)) {
            val p = OverridePlanner()
            p.plan(true, null, 0, true, 0)
            assertFalse(p.observeSystem(0, null, 100))
            assertFalse(p.observeSystem(0, null, 100))
            p.plan(true, 0, null, true, 100)
            assertFalse(p.observeSystem(0, null, 200))
            assertEquals(elapsed > 250, p.observeSystem(system, null, 100 + elapsed))
            assertEquals(if (elapsed > 250) 351L else null, p.systemOpenedAtMs)
            val decision = p.plan(true, system, null, true, 100 + elapsed, closedEvidenceMs = 300)
            if (elapsed == 250L) {
                assertEquals(REQUEST_CLOSED, decision.action)
                assertNull(decision.log)
            } else {
                assertEquals(NONE, decision.action)
                assertEquals("system left CLOSED, decision reset", decision.log)
            }
        }
    }

    @Test fun oldSystemOpeningDoesNotInvalidateFreshCloseAfterOwnCancellation() {
        for (system in 1..3) for (intermediateClosed in listOf(false, true)) {
            val p = OverridePlanner()
            p.plan(true, 0, null, true, 0, closedEvidenceMs = 0)
            p.plan(false, system, null, true, 100)
            assertEquals(100L, p.systemOpenedAtMs)
            p.plan(true, null, 0, true, 200, closedEvidenceMs = 200)
            assertEquals(CANCEL, p.plan(false, null, 0, true, 300).action)
            p.plan(true, null, 0, true, 400, closedEvidenceMs = 400)
            if (intermediateClosed) {
                assertFalse(p.observeSystem(0, null, 450))
                p.plan(true, 0, null, true, 450, closedEvidenceMs = 400)
            }
            assertFalse(p.observeSystem(system, null, 455))
            val close = p.plan(true, system, null, true, 455, closedEvidenceMs = 400)
            assertEquals(REQUEST_CLOSED, close.action)
            assertNull(close.log)
            assertEquals(100L, p.systemOpenedAtMs)
        }
    }

    @Test fun rearDualHeldByAnotherAppIsNeverFought() {
        val p = OverridePlanner()
        assertEquals(NONE, p.plan(true, null, 0, true, 0).action)
        // The other app's request replaced the own one.
        assertEquals(NONE, p.plan(true, 0, null, true, 100).action)
        assertFalse(p.observeSystem(5, null, 101))
        val yielded = p.plan(true, 5, null, true, 101)
        assertEquals(NONE, yielded.action)
        assertEquals("another app holds device state 5, no request", yielded.log)
        val again = p.plan(true, 5, null, true, 1000)
        assertEquals(NONE, again.action)
        assertNull(again.log)
    }

    @Test fun rearDualIsNotFoughtOnFreshClosureOrWhileAsleep() {
        val p = OverridePlanner()
        p.plan(false, 3, null, true, 0)
        assertEquals(NONE, p.plan(true, 5, null, true, 100).action)
        assertEquals(NONE, p.plan(true, 5, null, false, 200).action)
        assertNull(p.closedDeadline)
        assertEquals(NONE, p.plan(true, 5, null, false, 5000).action)
    }

    @Test fun closedIsRequestedAgainWhenTheOtherAppReleasesRearDual() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0)
        p.plan(true, 5, null, true, 100)
        assertFalse(p.observeSystem(2, null, 5000))
        val close = p.plan(true, 2, null, true, 5000)
        assertEquals(REQUEST_CLOSED, close.action)
        assertNull(close.log)
        assertEquals(NONE, p.plan(true, null, 0, true, 5100).action)
        // The log line returns the next time the other app takes the screens.
        assertEquals("another app holds device state 5, no request",
            p.plan(true, 5, null, true, 9000).log)
    }

    @Test fun rearDualReleasedWhileAsleepGetsTheSleepingGrace() {
        val p = OverridePlanner()
        p.plan(true, 5, null, false, 0)
        val wait = p.plan(true, 2, null, false, 100)
        assertEquals("closed while asleep: waiting for system", wait.log)
        assertEquals(1100L, p.closedDeadline)
        assertEquals(REQUEST_CLOSED_AND_RELOCK, p.plan(true, 2, null, false, 1100).action)
    }

    @Test fun otherForeignStateGetsOneClosedRequestPerClosure() {
        val p = OverridePlanner()
        p.plan(false, 3, null, true, 0)
        assertEquals(REQUEST_CLOSED, p.plan(true, 4, null, true, 100).action)
        assertEquals(NONE, p.plan(true, null, 0, true, 200).action)
        val yielded = p.plan(true, 4, null, true, 300)
        assertEquals(NONE, yielded.action)
        assertEquals("another app holds device state 4, no request", yielded.log)
        assertEquals(NONE, p.plan(true, 4, null, true, 2000).action)
        p.plan(false, 4, null, true, 3000)
        assertEquals(REQUEST_CLOSED, p.plan(true, 4, null, true, 4000).action)
    }

    @Test fun otherForeignStateReplacingOwnRequestIsAnsweredOnceAndBusyGateDoesNotCount() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0)
        assertEquals(REQUEST_CLOSED, p.plan(true, 4, null, true, 100, requestsAllowed = false).action)
        assertEquals(REQUEST_CLOSED, p.plan(true, 4, null, true, 101).action)
        assertEquals(NONE, p.plan(true, 4, null, true, 102).action)
    }

    @Test fun closedLeftByAnotherAppAfterRearDualIsTakenOverAfterGrace() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0)
        p.plan(true, 5, null, true, 500)
        val wait = p.plan(true, 0, null, true, 1000)
        assertEquals(NONE, wait.action)
        assertEquals("another app holds CLOSED: waiting to take over", wait.log)
        assertEquals(2000L, p.closedDeadline)
        assertEquals(NONE, p.plan(true, 0, null, true, 1999).action)
        val take = p.plan(true, 0, null, true, 2000)
        assertEquals(TAKE_OVER_CLOSED, take.action)
        assertEquals("taking over CLOSED from another app", take.log)
        assertEquals(NONE, p.plan(true, null, 0, true, 2100).action)
        assertNull(p.closedDeadline)
    }

    @Test fun closedLeftByAnotherAppIsNotTakenOverWhileAsleep() {
        val p = OverridePlanner()
        p.plan(true, 5, null, true, 0)
        val asleep = p.plan(true, 0, null, false, 100)
        assertEquals(NONE, asleep.action)
        assertEquals("system already CLOSED, no request", asleep.log)
        assertNull(p.closedDeadline)
        // The grace starts when the user wakes the phone.
        assertEquals("another app holds CLOSED: waiting to take over",
            p.plan(true, 0, null, true, 5000).log)
        assertEquals(6000L, p.closedDeadline)
    }

    @Test fun endOfAnotherAppsClosedIsNotASystemOpening() {
        val p = OverridePlanner()
        p.plan(true, 5, null, true, 0)
        p.plan(true, 0, null, false, 100)
        // Sleep cancelled the other app's request and the system woke on the inner screen.
        assertFalse(p.observeSystem(3, null, 30_000))
        // The hinge gets a second to say that this was a real opening after all.
        val wait = p.plan(true, 3, null, true, 30_000)
        assertEquals(NONE, wait.action)
        assertEquals("CLOSED ended on its own: waiting for the hinge", wait.log)
        assertEquals(31_000L, p.closedDeadline)
        val still = p.plan(true, 3, null, true, 30_999)
        assertEquals(NONE, still.action)
        assertNull(still.log)
        val close = p.plan(true, 3, null, true, 31_000)
        assertEquals(REQUEST_CLOSED, close.action)
        assertNull(close.log)
    }

    @Test fun ownRequestTakenAwayAfterLongHoldMarksLaterClosedAsForeign() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0)
        // Another app requests CLOSED itself: the state never changes.
        assertEquals("another app holds CLOSED: waiting to take over",
            p.plan(true, 0, null, true, 60_000).log)
        assertFalse(p.observeSystem(3, null, 60_500))
        assertEquals(NONE, p.plan(true, 3, null, true, 60_500).action)
        assertEquals(REQUEST_CLOSED, p.plan(true, 3, null, true, 61_500).action)
    }

    @Test fun openingFromSleepThatSkipsTentIsLeftToTheHinge() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0, closedEvidenceMs = 0)
        // The system took the own request away while the phone slept: CLOSED looks foreign.
        p.plan(true, 0, null, false, 32_000, closedEvidenceMs = 0)
        // The phone is unfolded and the system commits HALF_OPENED right away, without TENT.
        assertFalse(p.observeSystem(2, null, 60_000))
        val wait = p.plan(true, 2, null, false, 60_001, closedEvidenceMs = 0)
        assertEquals(NONE, wait.action)
        assertEquals("CLOSED ended on its own: waiting for the hinge", wait.log)
        assertEquals(61_000L, p.closedDeadline)
        // The firmware wakes the phone: the wait is neither cut short nor started again.
        val awake = p.plan(true, 2, null, true, 60_082, closedEvidenceMs = 0)
        assertEquals(NONE, awake.action)
        assertNull(awake.log)
        assertEquals(61_000L, p.closedDeadline)
        // The hinge reports the opening 365 ms after the state: nothing is requested.
        assertEquals(NONE, p.plan(false, 2, null, true, 60_365).action)
        assertEquals(NONE, p.plan(false, 3, null, true, 60_387).action)
        assertNull(p.closedDeadline)
    }

    @Test fun closedThatEndedWhileAsleepIsRequestedWithRelockAfterTheSameGrace() {
        val p = OverridePlanner()
        p.plan(true, 5, null, true, 0)
        p.plan(true, 0, null, false, 100)
        assertFalse(p.observeSystem(3, null, 30_000))
        assertEquals("CLOSED ended on its own: waiting for the hinge",
            p.plan(true, 3, null, false, 30_000).log)
        assertEquals(NONE, p.plan(true, 3, null, false, 30_999).action)
        val close = p.plan(true, 3, null, false, 31_000)
        assertEquals(REQUEST_CLOSED_AND_RELOCK, close.action)
        assertEquals("closed while asleep: request CLOSED", close.log)
    }

    @Test fun hingeGraceIsNotPassedOnToATakeover() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0)
        p.plan(true, 0, null, false, 32_000)
        // The phone is lifted open for a moment and shut again.
        assertFalse(p.observeSystem(2, null, 60_000))
        p.plan(true, 2, null, true, 60_000)
        assertEquals(61_000L, p.closedDeadline)
        val back = p.plan(true, 0, null, true, 60_700)
        assertEquals("another app holds CLOSED: waiting to take over", back.log)
        assertEquals(61_700L, p.closedDeadline)
        assertEquals(NONE, p.plan(true, 0, null, true, 61_000).action)
        assertEquals(TAKE_OVER_CLOSED, p.plan(true, 0, null, true, 61_700).action)
    }

    @Test fun unfoldPromptEndsTheTakeoverOfClosedThatTheSensorHolds() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0)
        // The sensor closed the device under the own request and the system took it away.
        p.plan(true, 0, null, true, 60_000)
        assertEquals(TAKE_OVER_CLOSED, p.plan(true, 0, null, true, 61_000).action)
        p.plan(true, null, 0, true, 61_700)
        // The system answers with the unfold prompt and the request is declined.
        p.sensorHoldsClosed()
        val after = p.plan(true, 0, null, true, 61_800)
        assertEquals(NONE, after.action)
        assertEquals("system already CLOSED, no request", after.log)
        assertNull(p.closedDeadline)
        assertEquals(NONE, p.plan(true, 0, null, true, 70_000).action)
        // The next opening is the sensor's own.
        assertTrue(p.observeSystem(1, null, 80_000))
    }

    @Test fun requestDeclinedAfterALongWaitDoesNotMarkClosedAsForeignAgain() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0)
        p.plan(true, 0, null, true, 60_000)
        assertEquals(TAKE_OVER_CLOSED, p.plan(true, 0, null, true, 61_000).action)
        p.plan(true, null, 0, true, 61_700)
        // The prompt was declined only four seconds after the request.
        p.sensorHoldsClosed()
        assertEquals("system already CLOSED, no request", p.plan(true, 0, null, true, 65_700).log)
        assertNull(p.closedDeadline)
        assertTrue(p.observeSystem(1, null, 80_000))
    }

    @Test fun unfoldPromptForAPlainRequestLeavesTheSensorMeasured() {
        val p = OverridePlanner()
        assertEquals(REQUEST_CLOSED, p.plan(true, 2, null, true, 0, closedEvidenceMs = 0).action)
        // The sensor closed the device a moment before the request reached the system.
        p.plan(true, null, 0, true, 50, closedEvidenceMs = 0)
        p.sensorHoldsClosed()
        assertEquals("system already CLOSED, no request",
            p.plan(true, 0, null, true, 150, closedEvidenceMs = 0).log)
        // It was fast enough to be waited for at the next fold.
        assertTrue(p.observeSystem(1, null, 5000))
        p.plan(false, 3, null, true, 5300)
        assertEquals("closed while awake: waiting for the lid sensor",
            p.plan(true, 2, null, true, 9000, closedEvidenceMs = 9000).log)
    }

    @Test fun realOpeningThroughTentCountsBeforeTheUnfoldPromptWasEverShown() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0, closedEvidenceMs = 0)
        // The sensor closed the sleeping phone late and the system took the own request away.
        // The screen stays off: no takeover, so no prompt and no signal from it.
        assertEquals(NONE, p.plan(true, 0, null, false, 32_000, closedEvidenceMs = 0).action)
        // The phone is unfolded: CLOSED ends through TENT, as only a working sensor does it.
        assertTrue(p.observeSystem(1, null, 60_000))
        assertEquals(NONE, p.plan(true, 1, null, true, 60_000, closedEvidenceMs = 0).action)
    }

    @Test fun openingRightAfterTheDeclinedRequestEndedIsCounted() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0, closedEvidenceMs = 0)
        p.plan(true, 0, null, true, 60_000, closedEvidenceMs = 0)
        assertEquals(TAKE_OVER_CLOSED, p.plan(true, 0, null, true, 61_000, closedEvidenceMs = 0).action)
        p.plan(true, null, 0, true, 61_700, closedEvidenceMs = 0)
        p.sensorHoldsClosed()
        assertEquals(NONE, p.plan(true, 0, null, true, 61_800, closedEvidenceMs = 0).action)
        // The declined request never held CLOSED: there is no state left to settle after it.
        assertTrue(p.observeSystem(1, null, 62_000))
        assertEquals(NONE, p.plan(true, 1, null, true, 62_000, closedEvidenceMs = 0).action)
    }

    @Test fun openingSeenTogetherWithTheEndOfTheDeclinedRequestIsCounted() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0, closedEvidenceMs = 0)
        p.plan(true, 0, null, true, 60_000, closedEvidenceMs = 0)
        assertEquals(TAKE_OVER_CLOSED, p.plan(true, 0, null, true, 61_000, closedEvidenceMs = 0).action)
        p.plan(true, null, 0, true, 61_700, closedEvidenceMs = 0)
        // The service reads only the latest state: TENT and the end of the request come at once.
        p.sensorHoldsClosed()
        assertTrue(p.observeSystem(1, null, 61_800))
        assertEquals(NONE, p.plan(true, 1, null, true, 61_800, closedEvidenceMs = 0).action)
    }

    @Test fun decisionThatFlickeredUnderTheDeclinedRequestDoesNotMeasureTheSensor() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0, closedEvidenceMs = 0)
        // The sensor needed a minute to close the device.
        p.plan(true, 0, null, true, 60_000, closedEvidenceMs = 0)
        assertEquals(TAKE_OVER_CLOSED, p.plan(true, 0, null, true, 61_000, closedEvidenceMs = 0).action)
        p.plan(true, null, 0, true, 61_700, closedEvidenceMs = 0)
        p.plan(false, null, 0, true, 61_750)
        p.plan(true, null, 0, true, 61_800, closedEvidenceMs = 61_800)
        p.sensorHoldsClosed()
        p.plan(true, 0, null, true, 61_900, closedEvidenceMs = 61_800)
        assertTrue(p.observeSystem(1, null, 80_000))
        p.plan(false, 3, null, true, 80_300)
        // CLOSED was there before the decision came back: 100 ms is not the sensor's lag.
        assertEquals(REQUEST_CLOSED,
            p.plan(true, 3, null, true, 90_000, closedEvidenceMs = 90_000).action)
    }

    @Test fun foreignClosedThatEndsThroughTentIsUndoneWhenTheHingeNeverConfirms() {
        val p = OverridePlanner()
        p.plan(true, 5, null, true, 0, closedEvidenceMs = 0)
        p.plan(true, 0, null, false, 100, closedEvidenceMs = 0)
        // TENT makes it an opening, but the hinge stays closed and the system ends in OPENED.
        assertTrue(p.observeSystem(1, null, 30_000))
        assertEquals("system left CLOSED, decision reset",
            p.plan(true, 1, null, true, 30_000, closedEvidenceMs = 0).log)
        assertEquals(NONE, p.plan(true, 3, null, true, 30_300, closedEvidenceMs = 0).action)
        assertEquals(32_300L, p.falseOpenDeadline)
        val close = p.plan(true, 3, null, true, 32_300, closedEvidenceMs = 0)
        assertEquals(REQUEST_CLOSED, close.action)
        assertEquals(OverridePlanner.FALSE_OPEN_LOG, close.log)
    }

    @Test fun openingThroughTentEndsTheSuspicionThatClosedIsAnotherApps() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0, closedEvidenceMs = 0)
        p.plan(true, 0, null, false, 32_000, closedEvidenceMs = 0)
        // The phone is lifted open and shut again before the hinge reports anything.
        assertTrue(p.observeSystem(1, null, 60_000))
        p.plan(true, 1, null, true, 60_000, closedEvidenceMs = 0)
        p.plan(true, 2, null, true, 60_100, closedEvidenceMs = 0)
        val shut = p.plan(true, 0, null, true, 61_500, closedEvidenceMs = 61_400)
        assertEquals(NONE, shut.action)
        assertNull(shut.log)
        assertNull(p.closedDeadline)
    }

    @Test fun shortOwnRequestReplacedBySensorKeepsSystemOpeningMeaning() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0, closedEvidenceMs = 0)
        // The lid sensor took CLOSED over 300 ms after the own request.
        assertEquals("system already CLOSED, no request",
            p.plan(true, 0, null, true, 300, closedEvidenceMs = 0).log)
        assertTrue(p.observeSystem(2, null, 5000))
    }

    @Test fun takeoverUndoneTwiceInARowIsNotRepeated() {
        val p = OverridePlanner()
        p.plan(true, 5, null, true, 0)
        var t = 100L
        repeat(2) {
            p.plan(true, 0, null, true, t)
            assertEquals(TAKE_OVER_CLOSED, p.plan(true, 0, null, true, t + 1000).action)
            p.plan(true, null, 0, true, t + 1100)
            p.plan(true, 5, null, true, t + 1600)
            t += 2000
        }
        assertEquals(NONE, p.plan(true, 0, null, true, t).action)
        assertNull(p.closedDeadline)
        assertEquals(NONE, p.plan(true, 0, null, true, t + 5000).action)
    }

    @Test fun takeoverThatNeverGetsTheRequestStopsAfterTwoAttempts() {
        val p = OverridePlanner()
        p.plan(true, 5, null, true, 0)
        p.plan(true, 0, null, true, 100)
        assertEquals(TAKE_OVER_CLOSED, p.plan(true, 0, null, true, 1100).action)
        assertEquals(TAKE_OVER_CLOSED, p.plan(true, 0, null, true, 1200).action)
        assertEquals(NONE, p.plan(true, 0, null, true, 1300).action)
    }

    @Test fun takeoverThatLastedAllowsNewAttempts() {
        val p = OverridePlanner()
        p.plan(true, 5, null, true, 0)
        p.plan(true, 0, null, true, 100)
        p.plan(true, 0, null, true, 1100)
        p.plan(true, null, 0, true, 1200)
        p.plan(true, 5, null, true, 1700)
        p.plan(true, 0, null, true, 2100)
        p.plan(true, 0, null, true, 3100)
        p.plan(true, null, 0, true, 3200)
        // The second takeover lasted a minute, so the count starts again.
        p.plan(true, 5, null, true, 60_000)
        p.plan(true, 0, null, true, 60_100)
        assertEquals(TAKE_OVER_CLOSED, p.plan(true, 0, null, true, 61_100).action)
        p.plan(true, null, 0, true, 61_200)
        p.plan(true, 5, null, true, 61_700)
        assertEquals("another app holds CLOSED: waiting to take over",
            p.plan(true, 0, null, true, 62_000).log)
    }

    private fun trusted(): OverridePlanner {
        val p = OverridePlanner()
        p.plan(true, 3, null, true, 0, closedEvidenceMs = 0)
        p.plan(true, null, 0, true, 100, closedEvidenceMs = 0)
        // The lid sensor took CLOSED over 500 ms after the fold and opened the device itself.
        p.plan(true, 0, null, true, 500, closedEvidenceMs = 0)
        p.plan(false, 1, null, true, 1000)
        p.plan(false, 3, null, true, 1300)
        return p
    }

    @Test fun foldWaitsForALidSensorThatOpenedTheDeviceOnItsOwn() {
        val p = trusted()
        val wait = p.plan(true, 3, null, true, 5000, closedEvidenceMs = 5000)
        assertEquals(NONE, wait.action)
        assertEquals("closed while awake: waiting for the lid sensor", wait.log)
        assertEquals(6500L, p.closedDeadline)
        assertNull(p.plan(true, 2, null, true, 5300, closedEvidenceMs = 5000).log)
        // The sensor closed the device 600 ms after the decision: nothing is requested.
        val hall = p.plan(true, 0, null, true, 5600, closedEvidenceMs = 5000)
        assertEquals(NONE, hall.action)
        assertEquals("system already CLOSED, no request", hall.log)
        assertNull(p.closedDeadline)
        assertEquals(NONE, p.plan(true, 0, null, true, 6000, closedEvidenceMs = 5000).action)
    }

    @Test fun trustedLidSensorThatDoesNotCloseGetsTheRequestAfterTheGraceAndNoSecondWait() {
        val p = trusted()
        p.plan(true, 3, null, true, 5000, closedEvidenceMs = 5000)
        assertEquals(NONE, p.plan(true, 3, null, true, 6499, closedEvidenceMs = 5000).action)
        val request = p.plan(true, 3, null, true, 6500, closedEvidenceMs = 5000)
        assertEquals(REQUEST_CLOSED, request.action)
        assertEquals("lid sensor did not close: request CLOSED", request.log)
        p.plan(true, null, 0, true, 6600, closedEvidenceMs = 5000)
        assertEquals(CANCEL, p.plan(false, null, 0, true, 9000).action)
        p.plan(false, 3, null, true, 9100)
        // The sensor is stuck: the next fold is requested at once.
        val next = p.plan(true, 3, null, true, 12_000, closedEvidenceMs = 12_000)
        assertEquals(REQUEST_CLOSED, next.action)
        assertNull(next.log)
    }

    @Test fun openingThatTheHingeNeverConfirmsIsUndoneAfterTwoSeconds() {
        for (system in 2..3) {
            val p = OverridePlanner()
            p.plan(true, 0, null, false, 0, closedEvidenceMs = 0)
            // The lid sensor reported an opening and the system woke the folded phone.
            assertTrue(p.observeSystem(system, null, 10_000))
            assertEquals("system left CLOSED, decision reset",
                p.plan(true, system, null, true, 10_000, closedEvidenceMs = 0).log)
            assertEquals(12_000L, p.falseOpenDeadline)
            assertNull(p.closedDeadline)
            assertEquals(NONE, p.plan(true, system, null, true, 11_999, closedEvidenceMs = 0).action)
            val close = p.plan(true, system, null, true, 12_000, closedEvidenceMs = 0)
            assertEquals(REQUEST_CLOSED, close.action)
            assertEquals(OverridePlanner.FALSE_OPEN_LOG, close.log)
            assertNull(p.falseOpenDeadline)
            assertNull(p.systemOpenedAtMs)
            p.plan(true, null, 0, true, 12_100, closedEvidenceMs = 0)
            assertEquals(CANCEL, p.plan(false, null, 0, true, 20_000).action)
            p.plan(false, system, null, true, 20_100)
            // The sensor is no longer trusted: the next fold is requested at once.
            assertEquals(REQUEST_CLOSED,
                p.plan(true, system, null, true, 25_000, closedEvidenceMs = 25_000).action)
        }
    }

    @Test fun openingThroughTentOrEndingInTentIsLeftAlone() {
        val through = OverridePlanner()
        through.plan(true, 0, null, true, 0, closedEvidenceMs = 0)
        through.plan(true, 1, null, true, 10_000, closedEvidenceMs = 0)
        for (t in listOf(10_200L, 12_000L, 60_000L)) {
            assertEquals(NONE, through.plan(true, 2, null, true, t, closedEvidenceMs = 0).action)
            assertNull(through.falseOpenDeadline)
            assertNull(through.closedDeadline)
        }
        val back = OverridePlanner()
        back.plan(true, 0, null, true, 0, closedEvidenceMs = 0)
        back.plan(true, 2, null, true, 10_000, closedEvidenceMs = 0)
        back.plan(true, 1, null, true, 10_300, closedEvidenceMs = 0)
        assertNull(back.falseOpenDeadline)
        assertEquals(NONE, back.plan(true, 1, null, true, 12_000, closedEvidenceMs = 0).action)
    }

    @Test fun hingeConfirmationInTimeLeavesTheOpeningAlone() {
        val p = trusted()
        p.plan(true, 3, null, true, 5000, closedEvidenceMs = 5000)
        p.plan(true, 0, null, true, 5500, closedEvidenceMs = 5000)
        p.plan(true, 3, null, true, 10_000, closedEvidenceMs = 5000)
        assertEquals(12_000L, p.falseOpenDeadline)
        assertEquals(NONE, p.plan(false, 3, null, true, 10_400, closedEvidenceMs = 5000).action)
        assertNull(p.falseOpenDeadline)
        assertEquals(NONE, p.plan(false, 3, null, true, 12_000, closedEvidenceMs = 5000).action)
        // The sensor opened the device for real, so the next fold waits for it.
        assertEquals("closed while awake: waiting for the lid sensor",
            p.plan(true, 3, null, true, 20_000, closedEvidenceMs = 20_000).log)
    }

    @Test fun falseOpeningOfASleepingPhoneIsClosedWithRelock() {
        val p = OverridePlanner()
        p.plan(true, 0, null, false, 0, closedEvidenceMs = 0)
        p.plan(true, 2, null, false, 10_000, closedEvidenceMs = 0)
        assertEquals(NONE, p.plan(true, 2, null, false, 11_000, closedEvidenceMs = 0).action)
        val close = p.plan(true, 2, null, false, 12_000, closedEvidenceMs = 0)
        assertEquals(REQUEST_CLOSED_AND_RELOCK, close.action)
        assertEquals(OverridePlanner.FALSE_OPEN_LOG, close.log)
    }

    @Test fun trustedGraceIsNotExtendedWhenThePhoneFallsAsleep() {
        val p = trusted()
        val wait = p.plan(true, 3, null, true, 5000, closedEvidenceMs = 5000)
        assertEquals(NONE, wait.action)
        assertEquals("closed while awake: waiting for the lid sensor", wait.log)
        assertEquals(6500L, p.closedDeadline)
        assertEquals(NONE, p.plan(true, 3, null, false, 5400, closedEvidenceMs = 5000).action)
        assertEquals(6500L, p.closedDeadline)
        val request = p.plan(true, 3, null, false, 6500, closedEvidenceMs = 5000)
        assertEquals(REQUEST_CLOSED_AND_RELOCK, request.action)
        assertEquals("closed while asleep: request CLOSED", request.log)
    }

    @Test fun trustedGraceIsNeitherExtendedNorCutShortWhenTheUserWakesThePhone() {
        val p = trusted()
        val wait = p.plan(true, 3, null, false, 5000, closedEvidenceMs = 5000)
        assertEquals(NONE, wait.action)
        assertEquals("closed while asleep: waiting for system", wait.log)
        assertEquals(6000L, p.closedDeadline)
        assertEquals(NONE, p.plan(true, 3, null, true, 5200, closedEvidenceMs = 5000).action)
        assertEquals(6000L, p.closedDeadline)
        val request = p.plan(true, 3, null, true, 6000, closedEvidenceMs = 5000)
        assertEquals(REQUEST_CLOSED, request.action)
        assertEquals("lid sensor did not close: request CLOSED", request.log)
    }

    @Test fun ownClosedDropsTrustOnlyAfterTwoSeconds() {
        for (lasted in listOf(1999L, 2000L)) {
            val p = trusted()
            p.plan(true, null, 0, true, 5000, closedEvidenceMs = 5000)
            assertEquals(CANCEL, p.plan(false, null, 0, true, 5000 + lasted - 100).action)
            p.plan(false, 3, null, true, 5000 + lasted)
            val next = p.plan(true, 3, null, true, 9000, closedEvidenceMs = 9000)
            if (lasted == 2000L) {
                assertEquals(REQUEST_CLOSED, next.action)
                assertNull(next.log)
            } else {
                assertEquals(NONE, next.action)
                assertEquals("closed while awake: waiting for the lid sensor", next.log)
            }
        }
    }

    @Test fun sensorThatReplacedAShortOwnRequestAndThenOpenedIsTrusted() {
        val p = OverridePlanner()
        assertEquals(REQUEST_CLOSED, p.plan(true, 3, null, true, 0, closedEvidenceMs = 0).action)
        p.plan(true, null, 0, true, 100, closedEvidenceMs = 0)
        // The lid sensor took CLOSED over 400 ms after the own request.
        p.plan(true, 0, null, true, 500, closedEvidenceMs = 0)
        p.plan(false, 1, null, true, 8000)
        p.plan(false, 3, null, true, 8300)
        val next = p.plan(true, 3, null, true, 9000, closedEvidenceMs = 9000)
        assertEquals(NONE, next.action)
        assertEquals("closed while awake: waiting for the lid sensor", next.log)
    }

    @Test fun endOfAnUnrecognisedForeignClosedIsUndoneAsAFalseOpening() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0, closedEvidenceMs = 0)
        // Another app replaced the own CLOSED early: it looks like the lid sensor.
        p.plan(true, 0, null, true, 1000, closedEvidenceMs = 0)
        assertTrue(p.observeSystem(3, null, 30_000))
        p.plan(true, 3, null, true, 30_000, closedEvidenceMs = 0)
        assertEquals(32_000L, p.falseOpenDeadline)
        val close = p.plan(true, 3, null, true, 32_000, closedEvidenceMs = 0)
        assertEquals(REQUEST_CLOSED, close.action)
        assertEquals(OverridePlanner.FALSE_OPEN_LOG, close.log)
    }

    @Test fun trustedSensorIsNotWaitedForInAnotherAppsDisplayMode() {
        val p = trusted()
        assertEquals(REQUEST_CLOSED, p.plan(true, 4, null, true, 5000, closedEvidenceMs = 5000).action)
        assertNull(p.closedDeadline)
    }

    @Test fun takeoverOfForeignClosedKeepsItsOwnRuleWhenTheSensorIsTrusted() {
        val p = trusted()
        assertEquals("another app holds device state 5, no request",
            p.plan(true, 5, null, true, 5000, closedEvidenceMs = 5000).log)
        val wait = p.plan(true, 0, null, true, 5500, closedEvidenceMs = 5000)
        assertEquals(NONE, wait.action)
        assertEquals("another app holds CLOSED: waiting to take over", wait.log)
        assertEquals(6500L, p.closedDeadline)
        assertEquals(TAKE_OVER_CLOSED, p.plan(true, 0, null, true, 6500, closedEvidenceMs = 5000).action)
    }

    @Test fun openingWhileTheOwnRequestSettlesGivesNoTrust() {
        val p = OverridePlanner()
        p.plan(true, null, 0, true, 0)
        assertFalse(p.observeSystem(0, null, 100))
        p.plan(true, 0, null, true, 100)
        assertFalse(p.observeSystem(2, null, 300))
        val close = p.plan(true, 2, null, true, 300, closedEvidenceMs = 300)
        assertEquals(REQUEST_CLOSED, close.action)
        assertNull(close.log)
    }

    @Test fun falseOpeningClockRestartsAfterTheHingeConfirmedAnOpening() {
        val p = OverridePlanner()
        p.plan(true, 0, null, true, 0, closedEvidenceMs = 0)
        p.plan(true, 3, null, true, 10_000, closedEvidenceMs = 0)
        p.plan(false, 3, null, true, 10_400, closedEvidenceMs = 0)
        // Closed again without fresh evidence: the two seconds start anew.
        assertEquals(NONE, p.plan(true, 3, null, true, 60_000, closedEvidenceMs = 0).action)
        assertEquals(62_000L, p.falseOpenDeadline)
        assertEquals(NONE, p.plan(true, 3, null, true, 61_999, closedEvidenceMs = 0).action)
        assertEquals(REQUEST_CLOSED, p.plan(true, 3, null, true, 62_000, closedEvidenceMs = 0).action)
    }

    @Test fun falseOpeningThatDipsIntoTentRestartsTheClock() {
        val p = OverridePlanner()
        p.plan(true, 0, null, true, 0, closedEvidenceMs = 0)
        p.plan(true, 2, null, true, 10_000, closedEvidenceMs = 0)
        p.plan(true, 1, null, true, 10_300, closedEvidenceMs = 0)
        assertNull(p.falseOpenDeadline)
        // Back on the inner screen: the two seconds count from here.
        assertEquals(NONE, p.plan(true, 2, null, true, 150_000, closedEvidenceMs = 0).action)
        assertEquals(152_000L, p.falseOpenDeadline)
        assertEquals(REQUEST_CLOSED, p.plan(true, 2, null, true, 152_000, closedEvidenceMs = 0).action)
    }

    @Test fun sensorThatClosesLaterThan1200MsIsNotWaitedFor() {
        for (lag in listOf(1200L, 1201L)) {
            val p = OverridePlanner()
            assertEquals(REQUEST_CLOSED, p.plan(true, 3, null, true, 0, closedEvidenceMs = 0).action)
            p.plan(true, null, 0, true, 100, closedEvidenceMs = 0)
            p.plan(true, 0, null, true, lag, closedEvidenceMs = 0)
            p.plan(false, 1, null, true, 8000)
            p.plan(false, 3, null, true, 8300)
            val next = p.plan(true, 3, null, true, 9000, closedEvidenceMs = 9000)
            if (lag == 1200L) assertEquals("closed while awake: waiting for the lid sensor", next.log)
            else assertEquals(REQUEST_CLOSED, next.action)
        }
    }

    @Test fun sensorThatMissedTheGraceIsTrustedAgainOnlyAfterAFastClosure() {
        val p = trusted()
        p.plan(true, 3, null, true, 5000, closedEvidenceMs = 5000)
        assertEquals(REQUEST_CLOSED, p.plan(true, 3, null, true, 6500, closedEvidenceMs = 5000).action)
        p.plan(true, null, 0, true, 6600, closedEvidenceMs = 5000)
        // The sensor took CLOSED over 2000 ms after the fold: too slow to wait for.
        p.plan(true, 0, null, true, 7000, closedEvidenceMs = 5000)
        p.plan(false, 1, null, true, 9000)
        p.plan(false, 3, null, true, 9300)
        assertEquals(REQUEST_CLOSED, p.plan(true, 3, null, true, 12_000, closedEvidenceMs = 12_000).action)
        p.plan(true, null, 0, true, 12_100, closedEvidenceMs = 12_000)
        p.plan(true, 0, null, true, 12_400, closedEvidenceMs = 12_000)
        p.plan(false, 1, null, true, 15_000)
        p.plan(false, 3, null, true, 15_300)
        assertEquals("closed while awake: waiting for the lid sensor",
            p.plan(true, 3, null, true, 18_000, closedEvidenceMs = 18_000).log)
    }

    @Test fun lateStateAfterTheOwnCancelGivesNoTrustToAStuckSensor() {
        val p = OverridePlanner()
        p.plan(false, 3, null, true, 0)
        assertEquals(REQUEST_CLOSED, p.plan(true, 3, null, true, 1000, closedEvidenceMs = 1000).action)
        p.plan(true, null, 0, true, 1100, closedEvidenceMs = 1000)
        assertEquals(CANCEL, p.plan(false, null, 0, true, 50_000).action)
        p.plan(false, 0, null, true, 50_050)
        // The real state arrived 400 ms later, past the settling window.
        assertTrue(p.observeSystem(3, null, 50_450))
        p.plan(false, 3, null, true, 50_450)
        val next = p.plan(true, 3, null, true, 60_000, closedEvidenceMs = 60_000)
        assertEquals(REQUEST_CLOSED, next.action)
        assertNull(next.log)
    }

    @Test fun tentReportedByTheCallbackCountsWhenTheWorkerMissedIt() {
        val stale = OverridePlanner()
        stale.plan(true, 0, null, true, 0, closedEvidenceMs = 0)
        // This TENT is older than the previous observation of CLOSED.
        stale.plan(true, 0, null, true, 5000, closedEvidenceMs = 0, tentSeenAtMs = 4000)
        stale.plan(true, 2, null, true, 10_000, closedEvidenceMs = 0, tentSeenAtMs = 4000)
        assertEquals(12_000L, stale.falseOpenDeadline)
        val missed = OverridePlanner()
        missed.plan(true, 0, null, true, 0, closedEvidenceMs = 0)
        missed.plan(true, 2, null, true, 10_000, closedEvidenceMs = 0, tentSeenAtMs = 9900)
        assertNull(missed.falseOpenDeadline)
        assertEquals(NONE, missed.plan(true, 2, null, true, 12_000, closedEvidenceMs = 0,
            tentSeenAtMs = 9900).action)
    }

    @Test fun falseOpeningVerdictWaitsForABusyActivityGate() {
        val p = OverridePlanner()
        p.plan(true, 0, null, true, 0, closedEvidenceMs = 0)
        p.plan(true, 3, null, true, 10_000, closedEvidenceMs = 0)
        val busy = p.plan(true, 3, null, true, 12_000, closedEvidenceMs = 0, requestsAllowed = false)
        assertEquals(REQUEST_CLOSED, busy.action)
        assertEquals(10_000L, p.systemOpenedAtMs)
        val sent = p.plan(true, 3, null, true, 12_100, closedEvidenceMs = 0)
        assertEquals(REQUEST_CLOSED, sent.action)
        assertEquals(OverridePlanner.FALSE_OPEN_LOG, sent.log)
        assertNull(p.systemOpenedAtMs)
    }

    @Test fun closureThatStartsAlreadyClosedTellsNothingAboutTheSensor() {
        val unknown = OverridePlanner()
        unknown.plan(true, 0, null, true, 0, closedEvidenceMs = 0)
        unknown.plan(false, 1, null, true, 1000)
        unknown.plan(false, 3, null, true, 1300)
        assertEquals(REQUEST_CLOSED,
            unknown.plan(true, 3, null, true, 5000, closedEvidenceMs = 5000).action)
        val slow = OverridePlanner()
        assertEquals(REQUEST_CLOSED, slow.plan(true, 3, null, true, 0, closedEvidenceMs = 0).action)
        slow.plan(true, null, 0, true, 100, closedEvidenceMs = 0)
        slow.plan(true, 0, null, true, 1500, closedEvidenceMs = 0)
        // The decision flickered while the system stayed CLOSED: nothing new was measured.
        slow.plan(false, 0, null, true, 5000, openZone = false)
        slow.plan(true, 0, null, true, 5050, closedEvidenceMs = 5050)
        slow.plan(false, 1, null, true, 60_000)
        slow.plan(false, 3, null, true, 60_300)
        assertEquals(REQUEST_CLOSED,
            slow.plan(true, 3, null, true, 120_000, closedEvidenceMs = 120_000).action)
    }

    @Test fun measurementTakenBeforeAFalseOpeningDoesNotBringTheTrustBack() {
        val p = trusted()
        p.plan(true, 3, null, true, 5000, closedEvidenceMs = 5000)
        p.plan(true, 0, null, true, 5600, closedEvidenceMs = 5000)
        p.plan(true, 2, null, true, 100_000, closedEvidenceMs = 5000)
        assertEquals(REQUEST_CLOSED, p.plan(true, 2, null, true, 102_000, closedEvidenceMs = 5000).action)
        p.plan(true, null, 0, true, 102_200, closedEvidenceMs = 5000)
        assertEquals(CANCEL, p.plan(false, null, 0, true, 300_000).action)
        p.plan(false, 0, null, true, 300_050)
        // The real state arrived past the settling window and counts as an opening.
        assertTrue(p.observeSystem(3, null, 300_450))
        p.plan(false, 3, null, true, 300_450)
        assertEquals(REQUEST_CLOSED,
            p.plan(true, 3, null, true, 310_000, closedEvidenceMs = 310_000).action)
    }
}
