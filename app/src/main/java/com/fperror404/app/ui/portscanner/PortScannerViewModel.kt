package com.fperror404.app.ui.portscanner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.UnknownHostException

data class PortScannerUiState(
    val target: String = "",
    val authorizationConfirmed: Boolean = false,
    val isScanning: Boolean = false,
    val report: PortScanReport? = null,
    val errorMessage: String? = null,
)

class PortScannerViewModel : ViewModel() {
    private val scanner = TcpPortScanner()
    private val _uiState = MutableStateFlow(PortScannerUiState())
    val uiState: StateFlow<PortScannerUiState> = _uiState.asStateFlow()

    fun onTargetChanged(value: String) {
        _uiState.update { it.copy(target = value, report = null, errorMessage = null) }
    }

    fun onAuthorizationChanged(confirmed: Boolean) {
        _uiState.update { it.copy(authorizationConfirmed = confirmed, errorMessage = null) }
    }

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

        viewModelScope.launch {
            _uiState.update {
                it.copy(isScanning = true, report = null, errorMessage = null)
            }
            try {
                val report = scanner.scan(current.target)
                _uiState.update { it.copy(isScanning = false, report = report) }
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
}
