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
    // A real opening leaves CLOSED through TENT. Leaving it any other way is what the
    // lid sensor reports when it opens on its own.
    private var leftZeroViaTent = false
    private var previousObservedAtMs: Long? = null
    // Since when the inner screen has been the system's choice while the hinge says folded.
    private var falseOpenSinceMs: Long? = null
    private var systemResetLogPending = false
    private var openingLogged = false
    private var wakePending = false
    var closedDeadline: Long? = null
        private set
    /** When an opening that the hinge has not confirmed is taken for a false one. */
    var falseOpenDeadline: Long? = null
        private set
    // In the latest closure the lid sensor closed the device on its own and in time.
    private var hallTrusted = false
    private var closedSinceMs: Long? = null
    private var sensorLagMs: Long? = null

    /**
     * Observe before the activity gate so a pending CLOSED can be abandoned immediately.
     * The service reads the latest state, not every transition, so it also passes the
     * callback time of the last TENT.
     */
    fun observeSystem(systemState: Int?, ownState: Int?, now: Long, tentSeenAtMs: Long? = null): Boolean {
        if (previousOwnState == null && ownState != null) ownStartedAtMs = now
        if (previousOwnState != null && ownState == null) {
            ownEndedAtMs = now
            // A working lid sensor takes CLOSED over within a second of the fold. An own
            // request that lasted longer and was then taken away while the phone stayed
            // folded proves that CLOSED in this closure never comes from the sensor.
            val started = ownStartedAtMs
            if (previousOwnState == 0 && started != null && now - started >= HALL_MISSED_MS) {
                distrust()
                if (previousClosed == true) hallMissed = true
            }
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
        if (previous == 0 && systemState != null && systemState != 0) {
            leftZeroViaTent = systemState == 1 || (tentSeenAtMs != null &&
                previousObservedAtMs?.let { tentSeenAtMs >= it } == true)
        }
        previousObservedAtMs = now
        previousSystemState = systemState
        if (opened) {
            openedSince = null
            systemOpenedAtMs = now
            // CLOSED that the sensor took late would meet the own request half-way again.
            hallTrusted = sensorLagMs?.let { it <= TRUST_LAG_MS } == true
            systemResetLogPending = true
            closedDeadline = null
            wakePending = false
        }
        return opened
    }

    // A measurement taken before the sensor failed must not bring the trust back.
    private fun distrust() {
        hallTrusted = false
        sensorLagMs = null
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
             openConfirmed: Boolean = false, tentSeenAtMs: Long? = null): Decision {
        observeSystem(systemState, ownState, now, tentSeenAtMs)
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
            if (closed) {
                // A closure that starts with the system already CLOSED says nothing about
                // how fast the sensor is: the last measurement stays.
                if (systemState == 0 && ownState == null) closedSinceMs = null
                else {
                    closedSinceMs = now
                    sensorLagMs = null
                }
            }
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
        // With the screen on only a sensor that worked last time is waited for.
        val waiting = takeover || (systemState != 0 &&
            (!interactive || (hallTrusted && !foreignState)))
        if (!closed || ownState != null || staleClosed || foreign || !waiting) closedDeadline = null
        // The hinge confirms a real opening within a fraction of a second. Without it the
        // lid sensor opened on its own and the phone is still folded. The time counts only
        // while all of this holds without a break.
        val falseOpenCandidate = closed && staleClosed && ownState == null && !leftZeroViaTent &&
            systemState != null && systemState in 2..3
        if (!falseOpenCandidate) falseOpenSinceMs = null
        else if (falseOpenSinceMs == null) falseOpenSinceMs = now
        val falseOpenAt = falseOpenSinceMs?.plus(FALSE_OPEN_MS)
        falseOpenDeadline = falseOpenAt?.takeIf { it > now }
        if (systemResetLogPending) {
            systemResetLogPending = false
            return Decision(log = "system left CLOSED, decision reset")
        }
        if (closed) {
            if (ownState != null) return Decision(if (ownState == 3) Action.CANCEL else Action.NONE)
            if (systemState == 0 && !takeover) {
                if (sensorLagMs == null && !foreignClosed && !hallMissed)
                    sensorLagMs = closedSinceMs?.let { now - it }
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
            var falseOpen = false
            if (staleClosed) {
                if (falseOpenAt == null || now < falseOpenAt) return Decision()
                // The verdict stays until the service can actually send the request.
                if (requestsAllowed) {
                    systemOpenedAtMs = null
                    falseOpenSinceMs = null
                }
                falseOpen = true
            }
            // A sensor that closed the device in time is given time to do it again: a
            // request that arrives together with it stalls the cover screen for two seconds.
            val yielding = interactive && hallTrusted && !foreignState && !falseOpen
            if (!falseOpen && (takeover || !interactive || yielding)) {
                val deadline = closedDeadline
                if (deadline == null) {
                    closedDeadline = now + when {
                        takeover -> TAKEOVER_GRACE_MS
                        interactive -> AWAKE_CLOSED_GRACE_MS
                        else -> ASLEEP_CLOSED_GRACE_MS
                    }
                    return Decision(log = when {
                        takeover -> "another app holds CLOSED: waiting to take over"
                        interactive -> "closed while awake: waiting for the lid sensor"
                        else -> "closed while asleep: waiting for system"
                    })
                }
                if (now < deadline) return Decision()
            }
            // The service sends nothing while its activity gate is busy.
            if (requestsAllowed) {
                if (foreignState) foreignAttempted = true
                if (takeover) takeoverAttempts++
            }
            if (!takeover) distrust()
            return when {
                takeover -> Decision(Action.TAKE_OVER_CLOSED, "taking over CLOSED from another app")
                interactive -> Decision(Action.REQUEST_CLOSED, when {
                    falseOpen -> FALSE_OPEN_LOG
                    yielding -> "lid sensor did not close: request CLOSED"
                    else -> null
                })
                else -> Decision(Action.REQUEST_CLOSED_AND_RELOCK,
                    if (falseOpen) FALSE_OPEN_LOG else "closed while asleep: request CLOSED")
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
        const val AWAKE_CLOSED_GRACE_MS = 1500L
        const val TRUST_LAG_MS = 1200L
        const val FALSE_OPEN_MS = 2000L
        const val FALSE_OPEN_LOG = "system left CLOSED but the hinge stayed closed: request CLOSED"
        const val TAKEOVER_GRACE_MS = 1000L
        const val TAKEOVER_LASTED_MS = 3000L
        const val HALL_MISSED_MS = 2000L
        /** CONCURRENT_OUTER_DEFAULT on SM-F966B: both screens on, the cover screen is the default display. */
        const val REAR_DUAL_STATE = 5
    }
}
