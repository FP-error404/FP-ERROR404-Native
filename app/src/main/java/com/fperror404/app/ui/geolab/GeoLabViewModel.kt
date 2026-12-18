package com.fperror404.app.ui.geolab

import android.location.Location
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fperror404.domain.model.GeoLocationRecord
import com.fperror404.domain.repository.GeoLocationHistoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GeoLabUiState(
    val isLoading: Boolean = false,
    val permissionDenied: Boolean = false,
    val prankRevealed: Boolean = false,
    val latestCapture: GeoLocationRecord? = null,
    val history: List<GeoLocationRecord> = emptyList(),
    val errorMessage: String? = null,
)

class GeoLabViewModel(
    private val repository: GeoLocationHistoryRepository,
    private val locationClient: LocationClient,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(GeoLabUiState())
    val uiState: StateFlow<GeoLabUiState> = mutableUiState.asStateFlow()

    init {
        // Enforce the storage retention policy even if the user never captures a new location.
        viewModelScope.launch {
            try {
                repository.purgeExpired()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Best effort: save() prunes inside its own transaction as well.
            }
        }
        viewModelScope.launch {
            repository.observeHistory().collect { records ->
                mutableUiState.update { current -> current.copy(history = records) }
            }
        }
    }

    fun onPermissionDenied() {
        mutableUiState.update {
            it.copy(
                isLoading = false,
                permissionDenied = true,
                errorMessage = "Precise location permission was not granted. No coordinates were collected.",
            )
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            try {
                repository.deleteAll()
                mutableUiState.update { it.copy(latestCapture = null, prankRevealed = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                mutableUiState.update {
                    it.copy(errorMessage = "Could not clear location history: ${exception.message ?: "storage error"}")
                }
            }
        }
    }

    fun captureLocation(deviceIntel: DeviceIntelSnapshot) {
        if (mutableUiState.value.isLoading) return
        viewModelScope.launch {
            mutableUiState.update {
                it.copy(
                    isLoading = true,
                    permissionDenied = false,
                    errorMessage = null,
                    prankRevealed = false,
                )
            }
            try {
                val location = locationClient.getCurrentFineLocation()
                val saved = repository.save(location.toDomainRecord(deviceIntel))
                mutableUiState.update {
                    it.copy(
                        isLoading = false,
                        latestCapture = saved,
                        prankRevealed = true,
                        errorMessage = null,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: SecurityException) {
                mutableUiState.update {
                    it.copy(
                        isLoading = false,
                        permissionDenied = true,
                        errorMessage = "Location permission is required. You can grant it and try again.",
                    )
                }
            } catch (exception: Exception) {
                mutableUiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = exception.message
                            ?: "Could not read the device location. Please try again.",
                    )
                }
            }
        }
    }

    private fun Location.toDomainRecord(deviceIntel: DeviceIntelSnapshot) = GeoLocationRecord(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = if (hasAccuracy()) accuracy else null,
        provider = provider ?: "unknown",
        capturedAtEpochMillis = System.currentTimeMillis(),
        deviceManufacturer = deviceIntel.manufacturer,
        deviceModel = deviceIntel.model,
        androidVersion = deviceIntel.androidVersion,
        operatorName = deviceIntel.operatorName,
        networkType = deviceIntel.networkType,
        screenResolution = deviceIntel.screenResolution,
    )

    class Factory(
        private val repository: GeoLocationHistoryRepository,
        private val locationClient: LocationClient,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (!modelClass.isAssignableFrom(GeoLabViewModel::class.java)) {
                throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
            return GeoLabViewModel(repository, locationClient) as T
        }
    }
}
