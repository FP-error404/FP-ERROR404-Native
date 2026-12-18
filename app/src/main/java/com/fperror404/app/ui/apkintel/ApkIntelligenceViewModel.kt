package com.fperror404.app.ui.apkintel

import kotlinx.coroutines.Job
import com.fperror404.app.ui.common.saveStatusOf
import com.fperror404.app.ui.common.SaveStatus
import android.app.Application
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fperror404.app.FPError404Application
import com.fperror404.app.security.ScanFindingFactory
import com.fperror404.domain.model.ApkIntelligenceReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ApkIntelligenceUiState(
    val isLoadingApps: Boolean = true,
    val includeSystemApps: Boolean = false,
    val apps: List<InstalledAppEntry> = emptyList(),
    val isAnalyzing: Boolean = false,
    val report: ApkIntelligenceReport? = null,
    val errorMessage: String? = null,
    val saveStatus: SaveStatus = SaveStatus.NONE,
)

class ApkIntelligenceViewModel(application: Application) : AndroidViewModel(application) {
    private val analyzer = ApkIntelligenceAnalyzer(application.applicationContext)
    private val repository = (application as FPError404Application).container.intelligenceRepository
    private val _uiState = MutableStateFlow(ApkIntelligenceUiState())
    val uiState: StateFlow<ApkIntelligenceUiState> = _uiState.asStateFlow()

    init {
        loadApps()
    }

    fun onIncludeSystemAppsChanged(include: Boolean) {
        _uiState.update { it.copy(includeSystemApps = include) }
        loadApps()
    }

    private var loadJob: Job? = null

    private fun loadApps() {
        loadJob?.cancel() // an older, slower load must not overwrite the newest setting
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            val includeSystemApps = _uiState.value.includeSystemApps
            try {
                val apps = withContext(Dispatchers.Default) { analyzer.listInstalledApps(includeSystemApps) }
                _uiState.update { it.copy(isLoadingApps = false, apps = apps) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(isLoadingApps = false, errorMessage = exception.message ?: "Could not list apps.")
                }
            }
        }
    }

    fun analyze(packageName: String) {
        if (_uiState.value.isAnalyzing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzing = true, report = null, errorMessage = null, saveStatus = SaveStatus.NONE) }
            try {
                val report = withContext(Dispatchers.Default) { analyzer.analyze(packageName) }
                _uiState.update { it.copy(isAnalyzing = false, report = report) }

                save()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: PackageManager.NameNotFoundException) {
                _uiState.update {
                    it.copy(isAnalyzing = false, errorMessage = "That app could not be read. It may have been uninstalled.")
                }
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(isAnalyzing = false, errorMessage = exception.message ?: "Could not analyze this app.")
                }
            }
        }
    }

    fun clearReport() {
        _uiState.update { it.copy(report = null, errorMessage = null, saveStatus = SaveStatus.NONE) }
    }

    fun save() {
        val report = _uiState.value.report ?: return
        if (_uiState.value.saveStatus == SaveStatus.SAVING) return
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
        viewModelScope.launch {
            val status = saveStatusOf {
                ScanFindingFactory.saveApkIntelligenceFindings(repository, report)
            }
            _uiState.update { if (it.report === report) it.copy(saveStatus = status) else it }
        }
    }
}
