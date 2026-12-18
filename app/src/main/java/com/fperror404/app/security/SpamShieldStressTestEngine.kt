package com.fperror404.app.security

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** Scenarios available in the local-only Developer Tools panel. */
enum class SpamShieldStressScenario(
    val title: String,
    val eventCount: Int,
) {
    LONG_MESSAGES("100 Long Messages", 100),
    RAPID_FIRE_MESSAGES("50 Rapid Fire Messages", 50),
    ZALGO_TEXTS("100 Zalgo Texts", 100),
    RAPID_FIRE_LOAD_TEST("Rapid Fire Load Test", 500),
}

sealed interface SpamShieldStressState {
    data object Idle : SpamShieldStressState

    data class Running(
        val scenario: SpamShieldStressScenario,
    ) : SpamShieldStressState

    data class Completed(
        val scenario: SpamShieldStressScenario,
        val processed: Int,
        val elapsedMillis: Long,
        val blocked: Int,
        val blockedByReason: Map<SpamDetectionReason, Int>,
    ) : SpamShieldStressState

    data class Failed(
        val message: String,
    ) : SpamShieldStressState
}

/**
 * Produces synthetic event payloads and sends them through SpamShieldEventProcessor.
 * Each run receives a fresh detector so diagnostic traffic never changes the live
 * NotificationListenerService rate-limit state or creates production log entries.
 */
class SpamShieldStressTestEngine(
    private val processorFactory: () -> SpamShieldEventProcessor = {
        SpamShieldEventProcessor(SpamDetectionEngine())
    },
) {
    fun run(scenario: SpamShieldStressScenario): Flow<SpamShieldStressState> = flow {
        emit(SpamShieldStressState.Running(scenario))

        val processor = processorFactory()
        val events = createEvents(scenario)
        val blockedByReason = mutableMapOf<SpamDetectionReason, Int>()
        val startedAtNanos = System.nanoTime()
        var blocked = 0

        events.forEach { event ->
            val reason = processor.process(event)
            if (reason != null) {
                blocked += 1
                blockedByReason[reason] = (blockedByReason[reason] ?: 0) + 1
            }
        }

        val elapsedMillis = elapsedMillisSince(startedAtNanos)
        emit(
            SpamShieldStressState.Completed(
                scenario = scenario,
                processed = events.size,
                elapsedMillis = elapsedMillis,
                blocked = blocked,
                blockedByReason = blockedByReason.toMap(),
            ),
        )
    }.flowOn(Dispatchers.Default)

    /**
     * Optional high-load diagnostic entry point. Events are timestamped across a
     * simulated one-second window, but processing remains entirely local and synchronous
     * on Dispatchers.Default. The UI exposes the smaller 50-event preset.
     */
    fun runRapidFireBurst(
        eventCount: Int = MAX_RAPID_FIRE_EVENTS,
        windowMillis: Long = ONE_SECOND_MILLIS,
    ): Flow<SpamShieldStressState> {
        val safeCount = eventCount.coerceIn(1, MAX_RAPID_FIRE_EVENTS)
        val safeWindow = windowMillis.coerceIn(1L, MAX_RAPID_FIRE_WINDOW_MILLIS)
        return runCustomRapidFire(safeCount, safeWindow)
    }

    private fun runCustomRapidFire(
        eventCount: Int,
        windowMillis: Long,
    ): Flow<SpamShieldStressState> = flow {
        // Reuse the public rapid-fire result contract while allowing a 500-event profile.
        emit(SpamShieldStressState.Running(SpamShieldStressScenario.RAPID_FIRE_LOAD_TEST))
        val processor = processorFactory()
        val blockedByReason = mutableMapOf<SpamDetectionReason, Int>()
        val startedAtNanos = System.nanoTime()
        val intervalMillis = (windowMillis / eventCount).coerceAtLeast(1L)
        var blocked = 0

        repeat(eventCount) { index ->
            val event = MockNotificationEvent(
                senderLabel = RAPID_FIRE_SENDER,
                text = "Synthetic rapid-fire event ${index + 1}",
                elapsedRealtimeMillis = BASE_ELAPSED_TIME + (index * intervalMillis),
            )
            val reason = processor.process(event)
            if (reason != null) {
                blocked += 1
                blockedByReason[reason] = (blockedByReason[reason] ?: 0) + 1
            }
        }

        val elapsedMillis = elapsedMillisSince(startedAtNanos)
        emit(
            SpamShieldStressState.Completed(
                scenario = SpamShieldStressScenario.RAPID_FIRE_LOAD_TEST,
                processed = eventCount,
                elapsedMillis = elapsedMillis,
                blocked = blocked,
                blockedByReason = blockedByReason.toMap(),
            ),
        )
    }.flowOn(Dispatchers.Default)

    private fun elapsedMillisSince(startedAtNanos: Long): Long {
        val elapsedNanos = (System.nanoTime() - startedAtNanos).coerceAtLeast(0L)
        return ((elapsedNanos + NANOS_PER_MILLISECOND - 1L) / NANOS_PER_MILLISECOND)
            .coerceAtLeast(1L)
    }

    private fun createEvents(scenario: SpamShieldStressScenario): List<SpamShieldEvent> =
        when (scenario) {
            SpamShieldStressScenario.LONG_MESSAGES -> List(scenario.eventCount) { index ->
                MockNotificationEvent(
                    senderLabel = "Synthetic Long Message ${index + 1}",
                    text = "Long message test ${index + 1}: ${LONG_MESSAGE_BODY}",
                    elapsedRealtimeMillis = BASE_ELAPSED_TIME + index,
                )
            }

            SpamShieldStressScenario.RAPID_FIRE_MESSAGES -> List(scenario.eventCount) { index ->
                MockNotificationEvent(
                    senderLabel = RAPID_FIRE_SENDER,
                    text = "Synthetic rapid-fire event ${index + 1}",
                    elapsedRealtimeMillis = BASE_ELAPSED_TIME + (index * RAPID_FIRE_INTERVAL_MILLIS),
                )
            }

            SpamShieldStressScenario.ZALGO_TEXTS -> List(scenario.eventCount) { index ->
                MockNotificationEvent(
                    senderLabel = "Synthetic Zalgo ${index + 1}",
                    text = "Z${COMBINING_MARK.repeat(12)}",
                    elapsedRealtimeMillis = BASE_ELAPSED_TIME + index,
                )
            }

            SpamShieldStressScenario.RAPID_FIRE_LOAD_TEST -> List(scenario.eventCount) { index ->
                MockNotificationEvent(
                    senderLabel = RAPID_FIRE_SENDER,
                    text = "Synthetic rapid-fire load event ${index + 1}",
                    elapsedRealtimeMillis = BASE_ELAPSED_TIME + (index * 2L),
                )
            }
        }

    private companion object {
        const val NANOS_PER_MILLISECOND = 1_000_000L
        const val BASE_ELAPSED_TIME = 10_000L
        const val RAPID_FIRE_INTERVAL_MILLIS = 20L
        const val ONE_SECOND_MILLIS = 1_000L
        const val MAX_RAPID_FIRE_WINDOW_MILLIS = 10_000L
        const val MAX_RAPID_FIRE_EVENTS = 500
        const val RAPID_FIRE_SENDER = "synthetic-stress-test-sender"
        val LONG_MESSAGE_BODY = "X".repeat(520)
        const val COMBINING_MARK = "\u0301"
    }
}
