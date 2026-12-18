package com.fperror404.app.ui.apkintel

import com.fperror404.app.ui.common.ScanStatusBar
import com.fperror404.app.ui.common.SaveStatus
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun ApkIntelligenceRoute(
    viewModel: ApkIntelligenceViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    androidx.compose.foundation.layout.Column {
    ScanStatusBar(
        saveStatus = if (state.report != null) state.saveStatus else SaveStatus.NONE,
        onRetry = viewModel::save,
        onCancel = null,
    )
    ApkIntelligenceScreen(
        state = state,
        onIncludeSystemAppsChanged = viewModel::onIncludeSystemAppsChanged,
        onSelectApp = viewModel::analyze,
        onBackToList = viewModel::clearReport,
    )
    }
}
