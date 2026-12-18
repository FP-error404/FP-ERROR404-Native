package com.fperror404.app.prank

/**
 * Serialises "is the controller still alive?" with "change an effect". Every state mutation
 * (commands, watchdog expiry, panic stop) runs under the same lock, so a command that passed the
 * heartbeat check can never re-enable an effect after the watchdog has switched everything off.
 */
internal class M13HeartbeatGate(
    private val timeoutMillis: Long,
    private val clock: () -> Long,
) {
    sealed interface Outcome<out T> {
        data class Allowed<T>(val value: T) : Outcome<T>
        data object Stale : Outcome<Nothing>
        data object Closed : Outcome<Nothing>
    }

    private val lock = Any()
    private var lastHeartbeat = 0L
    private var closed = false

    /**
     * Records a heartbeat only while the previous heartbeat is still fresh. A late heartbeat
     * cannot race the periodic watchdog and revive an already-expired session.
     */
    fun beat(): Boolean = synchronized(lock) {
        if (closed) return@synchronized false
        val now = clock()
        if (lastHeartbeat > 0L && now - lastHeartbeat > timeoutMillis) {
            return@synchronized false
        }
        lastHeartbeat = now
        true
    }

    /** Runs [block] only when the gate is open and the heartbeat is fresh, atomically. */
    fun <T> runIfFresh(block: () -> T): Outcome<T> = synchronized(lock) {
        when {
            closed -> Outcome.Closed
            !isFresh() -> Outcome.Stale
            else -> Outcome.Allowed(block())
        }
    }

    /**
     * Watchdog entry point. Expiry permanently closes this pairing session before shutdown runs;
     * a new heartbeat can only be accepted after the server is restarted and a fresh code is issued.
     */
    fun expireIfStale(onExpired: () -> Unit): Boolean = synchronized(lock) {
        val last = lastHeartbeat
        if (!closed && last > 0L && clock() - last > timeoutMillis) {
            closed = true
            lastHeartbeat = 0L
            onExpired()
            true
        } else {
            false
        }
    }

    /** Runs [block] under the gate's lock without requiring a fresh heartbeat (stop / panic paths). */
    fun <T> withLock(block: () -> T): T = synchronized(lock) { block() }

    fun isClosed(): Boolean = synchronized(lock) { closed }

    fun close() = synchronized(lock) {
        closed = true
        lastHeartbeat = 0L
    }

    private fun isFresh(): Boolean {
        val last = lastHeartbeat
        return last > 0L && clock() - last <= timeoutMillis
    }
}

/**
 * Single writer for the torch hardware. A running effect loop carries the generation it was
 * started with; [invalidate] bumps the generation under the hardware lock, so once it returns the
 * old loop can no longer touch the torch and cannot undo what the caller does next.
 */
internal class TorchSequencer(
    private val hardware: (Boolean) -> Boolean,
) {
    private val lock = Any()
    private var generation = 0L

    /** Invalidates every running loop and returns the generation a new loop should use. */
    fun invalidate(): Long = synchronized(lock) {
        generation += 1
        generation
    }

    fun set(enabled: Boolean): Boolean = synchronized(lock) { hardware(enabled) }

    fun setIfCurrent(expectedGeneration: Long, enabled: Boolean): Boolean = synchronized(lock) {
        expectedGeneration == generation && hardware(enabled)
    }

    fun isCurrent(expectedGeneration: Long): Boolean = synchronized(lock) {
        expectedGeneration == generation
    }
}
