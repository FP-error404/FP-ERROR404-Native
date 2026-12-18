package com.fperror404.app.ui.webaudit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fperror404.app.FPError404Application
import com.fperror404.app.security.ScanFindingFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.UnknownHostException

/** Whether the audit result made it into the local finding history. Independent of the audit itself. */
enum class WebAuditSaveStatus { NONE, SAVED, FAILED }

data class WebAuditUiState(
    val target: String = "https://example.com",
    val isAuditing: Boolean = false,
    /** Human-readable name of the step the running audit is on, or null when idle. */
    val stage: String? = null,
    val authorized: Boolean = false,
    val labMode: Boolean = false,
    val report: WebAuditReport? = null,
    val errorMessage: String? = null,
    val saveStatus: WebAuditSaveStatus = WebAuditSaveStatus.NONE,
    val saveError: String? = null,
) {
    /**
     * The authorization tick was given for one target in one scope. Changing the target drops it
     * together with the old result, so the confirmation has to be given again.
     */
    fun withTarget(value: String): WebAuditUiState =
        if (value == target) {
            this
        } else {
            copy(
                target = value,
                authorized = false,
                report = null,
                errorMessage = null,
                saveStatus = WebAuditSaveStatus.NONE,
                saveError = null,
            )
        }

    /** Lab mode widens the scope to private addresses, so switching it also drops the tick. */
    fun withLabMode(value: Boolean): WebAuditUiState =
        if (value == labMode) {
            this
        } else {
            copy(
                labMode = value,
                authorized = false,
                report = null,
                errorMessage = null,
                saveStatus = WebAuditSaveStatus.NONE,
                saveError = null,
            )
        }
}

class WebAuditViewModel(application: Application) : AndroidViewModel(application) {
    private val scanner = WebAuditSuiteScanner()
    private val repository = (application as FPError404Application).container.intelligenceRepository
    private val _uiState = MutableStateFlow(WebAuditUiState())
    val uiState: StateFlow<WebAuditUiState> = _uiState.asStateFlow()

    private var auditJob: Job? = null

    fun onTargetChanged(value: String) {
        _uiState.update { it.withTarget(value) }
    }

    fun onAuthorizationChanged(value: Boolean) {
        _uiState.update { it.copy(authorized = value, errorMessage = null) }
    }

    fun onLabModeChanged(value: Boolean) {
        _uiState.update { it.withLabMode(value) }
    }

    /** Stops a running audit; in-flight requests are cancelled and the TLS socket is closed. */
    fun cancelAudit() {
        auditJob?.cancel()
    }

    fun audit() {
        val current = _uiState.value
        val target = current.target
        if (target.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter a website URL.") }
            return
        }
        if (!current.authorized) {
            _uiState.update { it.copy(errorMessage = "Confirm ownership or explicit authorization before starting the audit.") }
            return
        }
        if (_uiState.value.isAuditing) return

        auditJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAuditing = true,
                    stage = null,
                    report = null,
                    errorMessage = null,
                    saveStatus = WebAuditSaveStatus.NONE,
                    saveError = null,
                )
            }
            try {
                val report = scanner.audit(
                    target,
                    authorized = current.authorized,
                    labMode = current.labMode,
                    onStage = { stage -> _uiState.update { it.copy(stage = stage) } },
                )
                _uiState.update { it.copy(isAuditing = false, stage = null, report = report) }
                // Preserve the existing M18/Room finding lifecycle; advanced metadata remains in
                // the report object and does not require a Room schema migration.
                persist(report)
            } catch (_: TimeoutCancellationException) {
                // Must be caught before CancellationException (its supertype): this is the audit's
                // own deadline, not the user leaving the screen.
                _uiState.update {
                    it.copy(isAuditing = false, stage = null, errorMessage = "The audit ran past its 45-second limit and was stopped. Try again, or audit a faster target.")
                }
            } catch (cancelled: CancellationException) {
                _uiState.update { it.copy(isAuditing = false, stage = null, errorMessage = "Audit cancelled.") }
                throw cancelled
            } catch (exception: IllegalArgumentException) {
                _uiState.update { it.copy(isAuditing = false, stage = null, errorMessage = exception.message ?: "Invalid website URL.") }
            } catch (_: UnknownHostException) {
                _uiState.update { it.copy(isAuditing = false, stage = null, errorMessage = "The domain could not be resolved. Check the URL and network connection.") }
            } catch (exception: IOException) {
                _uiState.update { it.copy(isAuditing = false, stage = null, errorMessage = "Connection failed: ${exception.message ?: "network error"}") }
            } catch (exception: Exception) {
                _uiState.update { it.copy(isAuditing = false, stage = null, errorMessage = "Audit failed: ${exception.message ?: "unexpected error"}") }
            }
        }
    }

    /** Tries again to store the report currently on screen; the report itself is never discarded. */
    fun retrySave() {
        val report = _uiState.value.report ?: return
        if (_uiState.value.isAuditing) return
        viewModelScope.launch { persist(report) }
    }

    private suspend fun persist(report: WebAuditReport) {
        try {
            ScanFindingFactory.saveWebAuditFindings(repository, report)
            _uiState.update { it.copy(saveStatus = WebAuditSaveStatus.SAVED, saveError = null) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // The audit result stays visible; the screen says it was not saved and offers a retry.
            _uiState.update {
                it.copy(saveStatus = WebAuditSaveStatus.FAILED, saveError = error.message ?: error.javaClass.simpleName)
            }
        }
    }
}
