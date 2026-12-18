package com.fperror404.app.traffic

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TrafficShieldQueryOutcome { ALLOWED, BLOCKED }

data class TrafficShieldQueryLog(
    val domain: String,
    val outcome: TrafficShieldQueryOutcome,
    val atEpochMillis: Long,
)

/** In-process state shared by [TrafficShieldVpnService] and the Compose UI. Not persisted. */
object TrafficShieldRuntimeState {
    private const val MAX_LOG_ENTRIES = 100

    private val _isRunning = MutableStateFlow(false)
    val isRunning = _isRunning.asStateFlow()

    private val _recentQueries = MutableStateFlow<List<TrafficShieldQueryLog>>(emptyList())
    val recentQueries = _recentQueries.asStateFlow()

    private val _blockedCount = MutableStateFlow(0)
    val blockedCount = _blockedCount.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError = _lastError.asStateFlow()

    internal fun started() {
        _isRunning.value = true
        _lastError.value = null
    }

    internal fun stopped(error: String? = null) {
        _isRunning.value = false
        _lastError.value = error
    }

    internal fun recordQuery(domain: String, outcome: TrafficShieldQueryOutcome) {
        if (outcome == TrafficShieldQueryOutcome.BLOCKED) _blockedCount.value += 1
        _recentQueries.value = (listOf(TrafficShieldQueryLog(domain, outcome, System.currentTimeMillis())) +
            _recentQueries.value).take(MAX_LOG_ENTRIES)
    }

    internal fun resetCounters() {
        _blockedCount.value = 0
        _recentQueries.value = emptyList()
    }
}
