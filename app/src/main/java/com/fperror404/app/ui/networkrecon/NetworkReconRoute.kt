package com.fperror404.app.ui.networkrecon

import com.fperror404.app.ui.common.ScanStatusBar
import com.fperror404.app.ui.common.SaveStatus
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun NetworkReconRoute(
    viewModel: NetworkReconViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    androidx.compose.foundation.layout.Column {
    ScanStatusBar(
        saveStatus = if (state.report != null) state.saveStatus else SaveStatus.NONE,
        onRetry = viewModel::save,
        onCancel = if (state.isScanning) viewModel::cancel else null,
    )
    NetworkReconScreen(
        state = state,
        onScan = viewModel::scan,
    )
    }
}
