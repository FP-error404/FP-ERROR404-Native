package com.fperror404.app.ui.traffic

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun TrafficShieldRoute(
    viewModel: TrafficShieldViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) viewModel.start()
    }

    TrafficShieldScreen(
        state = state,
        onToggle = {
            if (state.isRunning) {
                viewModel.stop()
            } else {
                val consentIntent = viewModel.prepareIntent()
                if (consentIntent != null) consentLauncher.launch(consentIntent) else viewModel.start()
            }
        },
    )
}
