package com.fperror404.app.ui.spamshield

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fperror404.app.FPError404Application
import com.fperror404.app.security.SpamShieldStressScenario
import com.fperror404.app.security.SpamShieldStressState
import com.fperror404.app.security.SpamShieldStressTestEngine
import com.fperror404.data.local.entity.SpamLogEntity
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SpamShieldViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val repository =
        (application as FPError404Application).container.spamLogRepository
    private val stressTestEngine = SpamShieldStressTestEngine()
    private var stressTestJob: Job? = null

    val logs: StateFlow<List<SpamLogEntity>> = repository.observeRecent()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = emptyList(),
        )

    private val _stressTestState = MutableStateFlow<SpamShieldStressState>(SpamShieldStressState.Idle)
    val stressTestState: StateFlow<SpamShieldStressState> = _stressTestState.asStateFlow()

    fun runStressTest(scenario: SpamShieldStressScenario) {
        if (stressTestJob?.isActive == true) return

        stressTestJob = viewModelScope.launch {
            stressTestEngine.run(scenario)
                .catch { throwable ->
                    _stressTestState.value = SpamShieldStressState.Failed(
                        message = throwable.message ?: "Stress test failed unexpectedly.",
                    )
                }
                .collect { state ->
                    _stressTestState.value = state
                }
        }
    }

    fun clearStressTestResult() {
        if (stressTestJob?.isActive != true) {
            _stressTestState.value = SpamShieldStressState.Idle
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            runCatching { repository.clearAll() }
        }
    }
}
