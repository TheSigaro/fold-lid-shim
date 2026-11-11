package dev.pavlov.foldlidshim

/** Serializes cancellation with the entire action, including its binder call. */
class ActionGate {
    enum class Outcome { EXECUTED, CANCELED, CANCELED_RELOCK }

    private val lock = Any()
    private var activeId: String? = null
    private var relockId: String? = null

    fun register(id: String) = synchronized(lock) {
        activeId = id
        relockId = null
    }

    fun abandon(id: String, relock: Boolean = false): Boolean = synchronized(lock) {
        if (activeId != id) return@synchronized false
        activeId = null
        if (relock) relockId = id
        true
    }

    /** Read the monotonic clock under the gate, immediately before execution. */
    fun execute(id: String?, deadline: Long, now: () -> Long, block: () -> Unit): Outcome =
        synchronized(lock) {
            if (id != null && relockId == id) {
                relockId = null
                return@synchronized Outcome.CANCELED_RELOCK
            }
            if (id == null || activeId != id) return@synchronized Outcome.CANCELED
            activeId = null
            if (now() >= deadline) return@synchronized Outcome.CANCELED
            block()
            Outcome.EXECUTED
        }
}
