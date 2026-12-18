package com.fperror404.app.ui.spamshield

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fperror404.app.security.SpamShieldStressScenario
import com.fperror404.app.security.SpamShieldStressState
import com.fperror404.app.security.SpamShieldStressTestEngine
import com.fperror404.domain.model.BlockedNotificationLog
import com.fperror404.domain.repository.SpamLogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** State of the "clear log" operation, so the UI never has to guess whether it worked. */
data class SpamHistoryUiState(
    val isClearing: Boolean = false,
    val errorMessage: String? = null,
    val clearCompleted: Boolean = false,
)

/**
 * Depends only on the domain [SpamLogRepository] contract; Room entities never reach this layer.
 */
class SpamShieldViewModel(
    private val repository: SpamLogRepository,
    private val stressTestEngine: SpamShieldStressTestEngine = SpamShieldStressTestEngine(),
) : ViewModel() {
    private var stressTestJob: Job? = null

    val logs: StateFlow<List<BlockedNotificationLog>> = repository.observeRecent()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
            initialValue = emptyList(),
        )

    private val _stressTestState = MutableStateFlow<SpamShieldStressState>(SpamShieldStressState.Idle)
    val stressTestState: StateFlow<SpamShieldStressState> = _stressTestState.asStateFlow()

    private val _historyState = MutableStateFlow(SpamHistoryUiState())
    val historyState: StateFlow<SpamHistoryUiState> = _historyState.asStateFlow()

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
        if (_historyState.value.isClearing) return
        _historyState.value = SpamHistoryUiState(isClearing = true)

        viewModelScope.launch {
            try {
                repository.clearAll()
                _historyState.value = SpamHistoryUiState(clearCompleted = true)
            } catch (cancelled: CancellationException) {
                _historyState.value = SpamHistoryUiState()
                throw cancelled
            } catch (exception: Exception) {
                _historyState.value = SpamHistoryUiState(
                    errorMessage = "Could not clear the log: ${exception.message ?: "storage error"}.",
                )
            }
        }
    }

    fun dismissHistoryMessage() {
        if (!_historyState.value.isClearing) {
            _historyState.value = SpamHistoryUiState()
        }
    }

    class Factory(
        private val repository: SpamLogRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (!modelClass.isAssignableFrom(SpamShieldViewModel::class.java)) {
                throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
            return SpamShieldViewModel(repository) as T
        }
    }
}
