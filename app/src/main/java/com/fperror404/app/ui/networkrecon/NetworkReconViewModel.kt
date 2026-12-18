package com.fperror404.app.ui.networkrecon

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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NetworkReconUiState(
    val isScanning: Boolean = false,
    val progress: NetworkReconProgress? = null,
    val report: NetworkReconReport? = null,
    val errorMessage: String? = null,
    val saveStatus: SaveStatus = SaveStatus.NONE,
)

class NetworkReconViewModel(application: Application) : AndroidViewModel(application) {
    private val scanner = NetworkReconScanner(application.applicationContext)
    private val repository =
        (application as FPError404Application).container.intelligenceRepository

    private val _uiState = MutableStateFlow(NetworkReconUiState())
    val uiState: StateFlow<NetworkReconUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private val savedHosts = mutableSetOf<Any>()

    fun scan() {
        if (_uiState.value.isScanning) return

        savedHosts.clear()
        scanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(isScanning = true, report = null, errorMessage = null, saveStatus = SaveStatus.NONE, progress = null)
            }
            try {
                val report = scanner.scan { progress ->
                    _uiState.update { it.copy(progress = progress) }
                }
                _uiState.update { it.copy(isScanning = false, report = report) }

                save()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: NoLocalNetworkException) {
                _uiState.update {
                    it.copy(isScanning = false, errorMessage = exception.message ?: "No local network available.")
                }
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(isScanning = false, errorMessage = exception.message ?: "Network scan failed.")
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
                report.hosts.forEach { host ->
                    if (host !in savedHosts) {
                        ScanFindingFactory.saveNetworkHostFindings(repository, host)
                        savedHosts.add(host)
                    }
                }
            }
            _uiState.update { if (it.report === report) it.copy(saveStatus = status) else it }
        }
    }

    fun cancel() {
        scanJob?.cancel()
        _uiState.update { it.copy(isScanning = false) }
    }
}
