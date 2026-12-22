package dev.pavlov.foldlidshim

/** Holds only hinge opening decisions, never magnetic opening decisions. */
class HingeBounce {
    private var sentAt: Long? = null
    private var openingAt: Long? = null
    private var openingAngle = 0f
    // The hinge was last seen closed and no magnetic opening has started since.
    private var jumpArmed = false
    private var jumpHold = false
    var ignoredAngle = 0f
        private set
    var ignoredAfterMs: Long? = null
        private set
    /** Length of a hold that started in the last call, otherwise null. */
    var startedHoldMs: Long? = null
        private set
    private val holdMs: Long get() = if (jumpHold) JUMP_HOLD_MS else BOUNCE_HOLD_MS
    val deadline: Long? get() = openingAt?.plus(holdMs)

    fun release() {
        sentAt = null
        openingAt = null
        ignoredAfterMs = null
        startedHoldMs = null
        jumpArmed = false
        jumpHold = false
    }

    /** A new CLOSED request restarts the bounce window but never shortens a jump hold. */
    fun requested(now: Long) {
        sentAt = now
        if (!jumpHold) openingAt = null
    }

    fun closed(now: Long, desired: Boolean, angle: Float, inClosedZone: Boolean,
               magneticOpening: Boolean): Boolean {
        ignoredAfterMs = null
        startedHoldMs = null
        if (desired || magneticOpening) {
            val start = openingAt
            if (inClosedZone && start != null && now - start < holdMs) {
                ignoredAngle = openingAngle
                ignoredAfterMs = now - start
            }
            openingAt = null
            jumpHold = false
            if (magneticOpening) {
                sentAt = null
                jumpArmed = false
            } else if (inClosedZone) jumpArmed = true
            return desired
        }
        val start = openingAt
        if (start != null) {
            // A lower open angle after a jump is a second open sample: real motion.
            if (now - start < holdMs && !(jumpHold && angle < JUMP_ANGLE)) return true
            release()
            return false
        }
        // A real opening passes through the middle zone. A closed hinge that reports
        // fully open in one step is a sensor glitch unless it lasts.
        val jump = jumpArmed && angle >= JUMP_ANGLE
        jumpArmed = false
        if (!jump && sentAt?.let { now - it in 0 until 1500L } != true) return false
        openingAt = now
        openingAngle = angle
        jumpHold = jump
        startedHoldMs = holdMs
        return true
    }

    companion object {
        const val BOUNCE_HOLD_MS = 300L
        const val JUMP_HOLD_MS = 900L
        const val JUMP_ANGLE = 135f
    }
}
