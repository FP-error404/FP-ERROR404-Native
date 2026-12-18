package com.fperror404.app.ui.portscanner

import com.fperror404.app.ui.common.saveStatusOf
import com.fperror404.app.ui.common.SaveStatus
import kotlinx.coroutines.Job
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fperror404.app.FPError404Application
import com.fperror404.app.security.ScanFindingFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.UnknownHostException

data class PortScannerUiState(
    val target: String = "",
    val authorizationConfirmed: Boolean = false,
    val isScanning: Boolean = false,
    val report: PortScanReport? = null,
    val errorMessage: String? = null,
    val saveStatus: SaveStatus = SaveStatus.NONE,
) {
    /**
     * Changing the target drops the old result and the authorization tick: the confirmation was
     * given for the previous target, so it must be given again for the new one.
     */
    fun withTarget(value: String): PortScannerUiState =
        if (value == target) {
            this
        } else {
            copy(
                target = value,
                authorizationConfirmed = false,
                report = null,
                errorMessage = null,
                saveStatus = SaveStatus.NONE,
            )
        }
}

class PortScannerViewModel(application: Application) : AndroidViewModel(application) {
    private val scanner = TcpPortScanner()
    private val repository = (application as FPError404Application).container.intelligenceRepository
    private val _uiState = MutableStateFlow(PortScannerUiState())
    val uiState: StateFlow<PortScannerUiState> = _uiState.asStateFlow()

    /**
     * Saved Port Scanner runs. Room re-emits `observeRecentScans` when a run is stored, so a scan
     * that was just saved shows up here without any manual refresh. Only collected while the
     * History tab (or anything else) is observing it.
     */
    val history: StateFlow<PortHistoryUiState> = repository
        .observeRecentScans(PortScanHistory.SCAN_WINDOW)
        .map { runs ->
            val state: PortHistoryUiState = try {
                val bundles = repository.getScanResults(runs.map { it.id })
                PortHistoryUiState.Loaded(PortScanHistory.from(bundles))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                PortHistoryUiState.Failed(error.message)
            }
            state
        }
        .catch { error -> emit(PortHistoryUiState.Failed(error.message)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PortHistoryUiState.Loading)

    fun onTargetChanged(value: String) {
        _uiState.update { it.withTarget(value) }
    }

    fun onAuthorizationChanged(confirmed: Boolean) {
        _uiState.update { it.copy(authorizationConfirmed = confirmed, errorMessage = null) }
    }

    private var scanJob: Job? = null

    fun scan() {
        val current = _uiState.value
        if (current.isScanning) return
        if (!current.authorizationConfirmed) {
            _uiState.update {
                it.copy(errorMessage = "Confirm that you own this system or have permission to test it.")
            }
            return
        }
        if (current.target.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter an IP address or domain.") }
            return
        }

        scanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(isScanning = true, report = null, errorMessage = null, saveStatus = SaveStatus.NONE)
            }
            try {
                val report = scanner.scan(current.target)
                _uiState.update { it.copy(isScanning = false, report = report) }

                save()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: PortScanTimeoutException) {
                _uiState.update {
                    it.copy(isScanning = false, errorMessage = exception.message ?: "The scan timed out.")
                }
            } catch (_: UnknownHostException) {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        errorMessage = "Domain could not be resolved. Check the name and connection.",
                    )
                }
            } catch (exception: IllegalArgumentException) {
                _uiState.update {
                    it.copy(isScanning = false, errorMessage = exception.message ?: "Invalid target.")
                }
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        errorMessage = "Scan failed: ${exception.message ?: "network error"}",
                    )
                }
            }
        }
    }

    fun save() {
        val report = _uiState.value.report ?: return
        if (_uiState.value.saveStatus == SaveStatus.SAVING) return
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
        viewModelScope.launch {
            val status = saveStatusOf {
                ScanFindingFactory.savePortScanFindings(repository, report)
            }
            _uiState.update { if (it.report === report) it.copy(saveStatus = status) else it }
        }
    }

    fun cancel() {
        scanJob?.cancel()
        _uiState.update { it.copy(isScanning = false) }
    }
}
