package dev.pavlov.foldlidshim

object DirectPolicy {
    enum class Command { NONE, CLOSED, CANCEL }
    fun decide(desiredClosed: Boolean, currentState: Int?, ownRequestActive: Boolean): Command = when {
        !desiredClosed -> if (ownRequestActive) Command.CANCEL else Command.NONE
        ownRequestActive || currentState == 0 -> Command.NONE
        else -> Command.CLOSED
    }

    fun applied(success: Boolean, closed: Boolean, hasRequest: Boolean, recovery: Boolean): Boolean =
        success || (closed && hasRequest) || (!closed && !recovery && !hasRequest)

    /** A closed decision keeps the own CLOSED request, but still needs the own OPENED one cancelled. */
    fun abandonCancel(desiredClosed: Boolean, ownState: Int?, stopping: Boolean, recovery: Boolean): Boolean =
        desiredClosed && ownState != 3 && !stopping && !recovery
}
