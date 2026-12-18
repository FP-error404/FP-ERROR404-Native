package com.fperror404.app.ui.traffic

import android.app.Application
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fperror404.app.traffic.TrafficShieldPolicy
import com.fperror404.app.traffic.TrafficShieldQueryLog
import com.fperror404.app.traffic.TrafficShieldRuntimeState
import com.fperror404.app.traffic.TrafficShieldVpnService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TrafficShieldUiState(
    val isRunning: Boolean = false,
    val blockedCount: Int = 0,
    val recentQueries: List<TrafficShieldQueryLog> = emptyList(),
    val lastError: String? = null,
    val blockedDomains: List<String> = emptyList(),
)

class TrafficShieldViewModel(application: Application) : AndroidViewModel(application) {
    // The very instance the running VPN service reads, so the list shown here is the list enforced.
    private val displayBlocklist = TrafficShieldPolicy.blocklist

    private val _customState = MutableStateFlow(TrafficShieldUiState(blockedDomains = displayBlocklist.currentList().sorted()))

    val uiState: StateFlow<TrafficShieldUiState> = combine(
        TrafficShieldRuntimeState.isRunning,
        TrafficShieldRuntimeState.blockedCount,
        TrafficShieldRuntimeState.recentQueries,
        TrafficShieldRuntimeState.lastError,
        _customState,
    ) { isRunning, blockedCount, recentQueries, lastError, custom ->
        custom.copy(
            isRunning = isRunning,
            blockedCount = blockedCount,
            recentQueries = recentQueries,
            lastError = lastError,
        )
    }.stateIn(
        scope = viewModelScope,
        started = kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5_000),
        initialValue = TrafficShieldUiState(blockedDomains = displayBlocklist.currentList().sorted()),
    )

    /** Returns the system VPN-consent intent to launch, or null if consent is already granted. */
    fun prepareIntent(): Intent? = VpnService.prepare(getApplication())

    fun start() {
        val context = getApplication<Application>()
        // The service promotes itself to a foreground service with a STOP VPN notification.
        ContextCompat.startForegroundService(context, Intent(context, TrafficShieldVpnService::class.java))
    }

    fun stop() {
        val context = getApplication<Application>()
        context.startService(
            Intent(context, TrafficShieldVpnService::class.java).setAction(TrafficShieldVpnService.ACTION_STOP),
        )
    }
}
