package com.fperror404.app.prank

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class M13SafetyPrimitivesTest {
    private val timeout = 5_000L

    private fun gate(clock: AtomicLong) = M13HeartbeatGate(timeout) { clock.get() }

    @Test
    fun commandsAreRejectedWithoutAHeartbeat() {
        val clock = AtomicLong(1_000L)
        val gate = gate(clock)

        assertEquals(M13HeartbeatGate.Outcome.Stale, gate.runIfFresh { "ran" })
    }

    @Test
    fun freshHeartbeatAllowsCommandsUntilItExpires() {
        val clock = AtomicLong(1_000L)
        val gate = gate(clock)
        assertTrue(gate.beat())

        assertEquals(M13HeartbeatGate.Outcome.Allowed("ran"), gate.runIfFresh { "ran" })

        clock.set(1_000L + timeout) // exactly at the limit: still fresh
        assertEquals(M13HeartbeatGate.Outcome.Allowed("ran"), gate.runIfFresh { "ran" })

        clock.set(1_000L + timeout + 1)
        assertEquals(M13HeartbeatGate.Outcome.Stale, gate.runIfFresh { "ran" })
    }

    @Test
    fun expiryRunsTheShutdownOnceAndBlocksFurtherCommands() {
        val clock = AtomicLong(1_000L)
        val gate = gate(clock)
        gate.beat()
        clock.set(1_000L + timeout + 1)
        val shutdowns = AtomicInteger()

        assertTrue(gate.expireIfStale { shutdowns.incrementAndGet() })
        assertFalse(gate.expireIfStale { shutdowns.incrementAndGet() })

        assertEquals(1, shutdowns.get())
        assertEquals(M13HeartbeatGate.Outcome.Closed, gate.runIfFresh { "ran" })
        assertFalse("expired session must reject a new heartbeat", gate.beat())
        assertTrue(gate.isClosed())
    }


    @Test
    fun lateHeartbeatCannotReviveSessionBeforeWatchdogRuns() {
        val clock = AtomicLong(1_000L)
        val gate = gate(clock)
        assertTrue(gate.beat())

        clock.set(1_000L + timeout + 1)
        assertFalse("late heartbeat must not refresh an expired session", gate.beat())
        assertEquals(M13HeartbeatGate.Outcome.Stale, gate.runIfFresh { "ran" })

        assertTrue(gate.expireIfStale { })
        assertEquals(M13HeartbeatGate.Outcome.Closed, gate.runIfFresh { "ran" })
    }

    @Test
    fun expiryDoesNothingWhileTheHeartbeatIsFresh() {
        val clock = AtomicLong(1_000L)
        val gate = gate(clock)
        gate.beat()
        clock.set(2_000L)

        assertFalse(gate.expireIfStale { error("must not run") })
    }

    @Test
    fun closedGateRejectsHeartbeatsAndCommands() {
        val clock = AtomicLong(1_000L)
        val gate = gate(clock)
        gate.beat()

        gate.close()

        assertFalse(gate.beat())
        assertEquals(M13HeartbeatGate.Outcome.Closed, gate.runIfFresh { "ran" })
        assertTrue(gate.isClosed())
    }

    /**
     * The scenario from the review: a request passes the heartbeat check, the watchdog expires
     * the heartbeat meanwhile, and the old request must not switch the effect back on afterwards.
     */
    @Test
    fun aRequestCannotReEnableAnEffectAfterTheWatchdogStoppedIt() {
        repeat(500) {
            val clock = AtomicLong(1_000L)
            val gate = gate(clock)
            gate.beat()
            val effectOn = AtomicBoolean(false)
            val start = CountDownLatch(1)

            val request = Thread {
                start.await()
                gate.runIfFresh { effectOn.set(true) }
            }
            val watchdog = Thread {
                start.await()
                clock.set(1_000L + timeout + 1)
                gate.expireIfStale { effectOn.set(false) }
            }
            request.start()
            watchdog.start()
            start.countDown()
            request.join(2_000)
            watchdog.join(2_000)

            assertFalse("effect left on after watchdog expiry", effectOn.get())
        }
    }

    @Test
    fun watchdogWaitsForACommandThatIsAlreadyRunning() {
        val clock = AtomicLong(1_000L)
        val gate = gate(clock)
        gate.beat()
        val inCommand = CountDownLatch(1)
        val releaseCommand = CountDownLatch(1)
        val order = mutableListOf<String>()

        val request = Thread {
            gate.runIfFresh {
                inCommand.countDown()
                releaseCommand.await()
                synchronized(order) { order += "command" }
            }
        }
        request.start()
        assertTrue(inCommand.await(2, TimeUnit.SECONDS))

        clock.set(1_000L + timeout + 1)
        val watchdog = Thread { gate.expireIfStale { synchronized(order) { order += "shutdown" } } }
        watchdog.start()
        Thread.sleep(100) // the watchdog must be blocked on the lock, not interleaved
        releaseCommand.countDown()
        request.join(2_000)
        watchdog.join(2_000)

        assertEquals(listOf("command", "shutdown"), synchronized(order) { order.toList() })
    }

    @Test
    fun staleDiscoLoopCannotWriteToTheTorchAfterInvalidate() {
        val state = AtomicBoolean(false)
        val sequencer = TorchSequencer { enabled -> state.set(enabled); true }
        val generation = sequencer.invalidate()
        assertTrue(sequencer.setIfCurrent(generation, true))

        sequencer.invalidate()

        assertFalse(sequencer.setIfCurrent(generation, false))
        assertTrue("stale write must not change hardware", state.get())
        assertFalse(sequencer.isCurrent(generation))
    }

    /** Disco -> Flashlight: the torch must end up ON no matter how the old loop is scheduled. */
    @Test
    fun switchingFromDiscoToFlashlightLeavesTheTorchOn() {
        repeat(50) {
            val state = AtomicBoolean(false)
            val sequencer = TorchSequencer { enabled -> state.set(enabled); true }
            val generation = sequencer.invalidate()
            val running = AtomicBoolean(true)
            val loop = Thread {
                var on = true
                while (running.get()) {
                    on = !on
                    if (!sequencer.setIfCurrent(generation, on)) break
                }
            }
            loop.start()
            Thread.sleep(5)

            sequencer.invalidate() // what setFlashlight() does first
            sequencer.set(true)
            running.set(false)
            loop.join(2_000)

            assertTrue("torch was turned off by the old disco loop", state.get())
        }
    }
}
