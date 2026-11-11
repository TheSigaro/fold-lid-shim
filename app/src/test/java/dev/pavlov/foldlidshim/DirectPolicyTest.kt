package dev.pavlov.foldlidshim

import org.junit.Assert.assertEquals
import org.junit.Test
import dev.pavlov.foldlidshim.DirectPolicy.Command

class DirectPolicyTest {
    @Test fun closedAlreadyCurrent() {
        assertEquals(Command.NONE, DirectPolicy.decide(true, 0, false))
    }

    @Test fun closedOwnRequestIsNotRepeated() {
        for (state in listOf(null, 0, 1, 2, 3, 4, 5))
            assertEquals(Command.NONE, DirectPolicy.decide(true, state, true))
    }

    @Test fun closingRequestsClosedUnlessAlreadyClosed() {
        for (state in listOf(null, 1, 2, 3, 4, 5))
            assertEquals(Command.CLOSED, DirectPolicy.decide(true, state, false))
    }

    @Test fun openingCancelsOwnClosedEvenIfCurrentIsOpenOrUnknown() {
        for (state in listOf(null, 0, 1, 2, 3, 4, 5))
            assertEquals(Command.CANCEL, DirectPolicy.decide(false, state, true))
    }

    @Test fun openingAlreadyOpen() {
        for (state in listOf(2, 3))
            assertEquals(Command.NONE, DirectPolicy.decide(false, state, false))
    }

    @Test fun openingNeverContestsForeignOverrides() {
        for (state in listOf(null, 0, 1, 4, 5))
            assertEquals(Command.NONE, DirectPolicy.decide(false, state, false))
    }

    @Test fun appliedMatchesFullTruthTable() {
        val values = listOf(false, true)
        for (success in values) for (closed in values) for (hasRequest in values) for (recovery in values) {
            val expected = success || (closed && hasRequest) || (!closed && !recovery && !hasRequest)
            assertEquals("success=$success closed=$closed hasRequest=$hasRequest recovery=$recovery",
                expected, DirectPolicy.applied(success, closed, hasRequest, recovery))
        }
    }

    @Test fun appliedRecognizesCompletedActionsAfterTimeout() {
        assertEquals(true, DirectPolicy.applied(false, false, false, false))
        assertEquals(false, DirectPolicy.applied(false, false, false, true))
        assertEquals(true, DirectPolicy.applied(false, true, true, false))
        assertEquals(false, DirectPolicy.applied(false, true, false, false))
    }

    @Test fun pendingCancelIsAbandonedOnlyWhenClosedDecisionNeedsNoCancellation() {
        for (own in listOf(null, 0)) assertEquals(true, DirectPolicy.abandonCancel(true, own, false, false))
        // Folding with the own OPENED request is the very reason for that cancellation.
        assertEquals(false, DirectPolicy.abandonCancel(true, 3, false, false))
        for (own in listOf(null, 0, 3)) {
            assertEquals(false, DirectPolicy.abandonCancel(false, own, false, false))
            assertEquals(false, DirectPolicy.abandonCancel(true, own, true, false))
            assertEquals(false, DirectPolicy.abandonCancel(true, own, false, true))
        }
    }

}
