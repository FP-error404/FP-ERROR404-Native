package com.fperror404.app.security

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpamShieldStressTestEngineTest {
    @Test
    fun longMessageScenarioProcessesAndBlocksAllOneHundredEvents() = runBlocking {
        val result = SpamShieldStressTestEngine()
            .run(SpamShieldStressScenario.LONG_MESSAGES)
            .toList()
            .filterIsInstance<SpamShieldStressState.Completed>()
            .single()

        assertEquals(100, result.processed)
        assertEquals(100, result.blocked)
        assertEquals(100, result.blockedByReason[SpamDetectionReason.LONG_MESSAGE])
    }

    @Test
    fun rapidFireScenarioBlocksFromFifthSameSenderEvent() = runBlocking {
        val result = SpamShieldStressTestEngine()
            .run(SpamShieldStressScenario.RAPID_FIRE_MESSAGES)
            .toList()
            .filterIsInstance<SpamShieldStressState.Completed>()
            .single()

        assertEquals(50, result.processed)
        assertEquals(46, result.blocked)
        assertEquals(46, result.blockedByReason[SpamDetectionReason.RATE_LIMIT])
    }

    @Test
    fun zalgoScenarioProcessesAndBlocksAllOneHundredEvents() = runBlocking {
        val result = SpamShieldStressTestEngine()
            .run(SpamShieldStressScenario.ZALGO_TEXTS)
            .toList()
            .filterIsInstance<SpamShieldStressState.Completed>()
            .single()

        assertEquals(100, result.processed)
        assertEquals(100, result.blocked)
        assertEquals(100, result.blockedByReason[SpamDetectionReason.ZALGO_TEXT])
    }

    @Test
    fun fiveHundredRapidFireEventsFitOneSimulatedSecondWindow() = runBlocking {
        val result = SpamShieldStressTestEngine()
            .runRapidFireBurst(eventCount = 500, windowMillis = 1_000L)
            .toList()
            .filterIsInstance<SpamShieldStressState.Completed>()
            .single()

        assertEquals(500, result.processed)
        assertEquals(496, result.blocked)
        assertTrue(result.elapsedMillis >= 0L)
    }
}
