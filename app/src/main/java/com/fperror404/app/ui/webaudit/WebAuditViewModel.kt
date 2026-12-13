package com.fperror404.app.ui.webaudit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.UnknownHostException

data class WebAuditUiState(
    val target: String = "https://example.com",
    val isAuditing: Boolean = false,
    val report: WebAuditReport? = null,
    val errorMessage: String? = null,
)

class WebAuditViewModel : ViewModel() {
    private val scanner = WebAuditScanner()
    private val _uiState = MutableStateFlow(WebAuditUiState())
    val uiState: StateFlow<WebAuditUiState> = _uiState.asStateFlow()

    fun onTargetChanged(value: String) {
        _uiState.update {
            it.copy(target = value, report = null, errorMessage = null)
        }
    }

    fun audit() {
        val target = _uiState.value.target
        if (target.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter a website URL.") }
            return
        }
        if (_uiState.value.isAuditing) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(isAuditing = true, report = null, errorMessage = null)
            }
            try {
                val report = withContext(Dispatchers.IO) {
                    scanner.audit(target)
                }
                _uiState.update { it.copy(isAuditing = false, report = report) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: IllegalArgumentException) {
                _uiState.update {
                    it.copy(
                        isAuditing = false,
                        errorMessage = exception.message ?: "Invalid website URL.",
                    )
                }
            } catch (_: UnknownHostException) {
                _uiState.update {
                    it.copy(
                        isAuditing = false,
                        errorMessage = "The domain could not be resolved. Check the URL and network connection.",
                    )
                }
            } catch (exception: IOException) {
                _uiState.update {
                    it.copy(
                        isAuditing = false,
                        errorMessage = "Connection failed: ${exception.message ?: "network error"}",
                    )
                }
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isAuditing = false,
                        errorMessage = "Audit failed: ${exception.message ?: "unexpected error"}",
                    )
                }
            }
        }
    }
}
