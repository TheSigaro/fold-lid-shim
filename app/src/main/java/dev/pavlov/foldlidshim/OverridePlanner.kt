package dev.pavlov.foldlidshim

/** Stateful decisions using monotonic milliseconds, with no platform dependencies. */
class OverridePlanner {
    enum class Action { NONE, REQUEST_CLOSED, REQUEST_CLOSED_AND_RELOCK, TAKE_OVER_CLOSED, REQUEST_OPENED, CANCEL, WAKE }
    data class Decision(val action: Action = Action.NONE, val log: String? = null)

    private var previousSystemState: Int? = null
    private var previousOwnState: Int? = null
    private var ownEndedAtMs: Long? = null
    var systemOpenedAtMs: Long? = null
        private set
    private var systemResetLogPending = false
    private var openingLogged = false
    private var wakePending = false
    var closedDeadline: Long? = null
        private set

    /** Observe before the activity gate so a pending CLOSED can be abandoned immediately. */
    fun observeSystem(systemState: Int?, ownState: Int?, now: Long): Boolean {
        if (previousOwnState == null && ownState != null) ownStartedAtMs = now
        if (previousOwnState != null && ownState == null) {
            ownEndedAtMs = now
            // A working lid sensor takes CLOSED over within a second of the fold. An own
            // request that lasted longer and was then taken away while the phone stayed
            // folded proves that CLOSED in this closure never comes from the sensor.
            val started = ownStartedAtMs
            if (previousOwnState == 0 && previousClosed == true && started != null &&
                now - started >= HALL_MISSED_MS) hallMissed = true
            if (started != null && now - started > TAKEOVER_LASTED_MS) takeoverAttempts = 0
        }
        previousOwnState = ownState
        val ownEndSettling = ownEndedAtMs?.let { now - it <= OWN_END_SETTLE_MS } == true
        val previous = previousSystemState
        // CLOSED held by another app is not the lid sensor: when it ends, the phone is still
        // folded. It is recognised by the display mode of that app right before it.
        val foreignRelease = foreignClosed || hallMissed
        foreignClosed = ownState == null && systemState == 0 &&
            (foreignClosed || (previous != null && previous !in 0..3))
        val opened = previous == 0 && systemState != null && systemState in 1..3 &&
            ownState == null && !ownEndSettling && !foreignRelease
        previousSystemState = systemState
        if (opened) {
            openedSince = null
            systemOpenedAtMs = now
            systemResetLogPending = true
            closedDeadline = null
            wakePending = false
        }
        return opened
    }

    private var previousClosed: Boolean? = null
    private var ownStartedAtMs: Long? = null
    private var hallMissed = false
    private var foreignClosed = false
    private var foreignAttempted = false
    private var foreignLogged: Int? = null
    private var takeoverAttempts = 0
    private var closedLogged = false
    private var openedAttempted = false
    private var openedSince: Long? = null
    var openedDeadline: Long? = null
        private set

    fun plan(closed: Boolean, systemState: Int?, ownState: Int?, interactive: Boolean,
             now: Long, openZone: Boolean = !closed, recoveryPending: Boolean = false, requestsAllowed: Boolean = true,
             openedZone: Boolean = openZone, closedEvidenceMs: Long? = null,
             openConfirmed: Boolean = false): Decision {
        observeSystem(systemState, ownState, now)
        val staleClosed = systemOpenedAtMs?.let { closedEvidenceMs == null || closedEvidenceMs <= it } == true
        val changed = previousClosed != closed
        if (previousClosed == true && !closed && !interactive && ownState == null && !staleClosed)
            wakePending = true
        if (closed || interactive || ownState != null || staleClosed) wakePending = false
        if (changed) {
            openingLogged = false
            closedLogged = false
            openedAttempted = false
            openedSince = null
            foreignAttempted = false
            takeoverAttempts = 0
            hallMissed = false
        }
        previousClosed = closed
        // Another app holds a display mode of its own. In rear dual the cover screen is
        // already the default display. Any other mode gets one CLOSED per closure: a second
        // one would only make the two apps cancel each other in a loop.
        val foreignState = ownState == null && systemState != null && systemState !in 0..3
        val foreign = closed && foreignState &&
            (systemState == REAR_DUAL_STATE || foreignAttempted)
        if (!foreign) foreignLogged = null
        // Another app's CLOSED is cancelled when the phone falls asleep, and the system then
        // wakes on the inner screen. Replace it with the own request, which survives sleep.
        // Two takeovers in a row that did not last are not repeated.
        val takeover = closed && interactive && ownState == null && systemState == 0 &&
            (foreignClosed || hallMissed) && takeoverAttempts < 2
        openedDeadline = null
        if (!closed || ownState != null || staleClosed || foreign ||
            (!takeover && (interactive || systemState == 0))) closedDeadline = null
        if (systemResetLogPending) {
            systemResetLogPending = false
            return Decision(log = "system left CLOSED, decision reset")
        }
        if (closed) {
            if (ownState != null) return Decision(if (ownState == 3) Action.CANCEL else Action.NONE)
            if (systemState == 0 && !takeover) {
                val log = if (!closedLogged) "system already CLOSED, no request" else null
                closedLogged = true
                return Decision(log = log)
            }
            if (foreign) {
                val log = if (foreignLogged != systemState)
                    "another app holds device state $systemState, no request" else null
                foreignLogged = systemState
                return Decision(log = log)
            }
            if (staleClosed) return Decision()
            if (takeover || !interactive) {
                val deadline = closedDeadline
                if (deadline == null) {
                    closedDeadline = now + if (takeover) TAKEOVER_GRACE_MS else ASLEEP_CLOSED_GRACE_MS
                    return Decision(log = if (takeover) "another app holds CLOSED: waiting to take over"
                        else "closed while asleep: waiting for system")
                }
                if (now < deadline) return Decision()
            }
            // The service sends nothing while its activity gate is busy.
            if (requestsAllowed) {
                if (foreignState) foreignAttempted = true
                if (takeover) takeoverAttempts++
            }
            return when {
                takeover -> Decision(Action.TAKE_OVER_CLOSED, "taking over CLOSED from another app")
                interactive -> Decision(Action.REQUEST_CLOSED)
                else -> Decision(Action.REQUEST_CLOSED_AND_RELOCK, "closed while asleep: request CLOSED")
            }
        }
        if (!interactive && !openConfirmed) {
            val log = if (!openingLogged) "opening unconfirmed: waiting" else null
            openingLogged = true
            return Decision(log = log)
        }
        if (ownState != null) return Decision(if (ownState == 0 && openZone) Action.CANCEL else Action.NONE)
        if (!openedZone || systemState != 0) openedSince = null
        else if (!openedAttempted) {
            val since = openedSince ?: now.also { openedSince = it }
            if (!recoveryPending) {
                if (now - since >= OPENED_GRACE_MS && requestsAllowed) {
                    openedAttempted = true
                    return Decision(Action.REQUEST_OPENED, "lid stuck closed: request OPENED")
                }
                if (now - since < OPENED_GRACE_MS) openedDeadline = since + OPENED_GRACE_MS
            }
        }
        if (wakePending) {
            wakePending = false
            return Decision(Action.WAKE, "wake on open")
        }
        return Decision()
    }

    companion object {
        const val OWN_END_SETTLE_MS = 250L
        const val OPENED_GRACE_MS = 700L
        const val ASLEEP_CLOSED_GRACE_MS = 1000L
        const val TAKEOVER_GRACE_MS = 1000L
        const val TAKEOVER_LASTED_MS = 3000L
        const val HALL_MISSED_MS = 2000L
        /** CONCURRENT_OUTER_DEFAULT on SM-F966B: both screens on, the cover screen is the default display. */
        const val REAR_DUAL_STATE = 5
    }
}
