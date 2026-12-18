package com.fperror404.app.ui.intelligence

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fperror404.app.FPError404Application

@Composable
fun IpIntelligenceRoute() {
    val application = LocalContext.current.applicationContext as FPError404Application
    val viewModel: IpIntelligenceViewModel = viewModel(
        factory = IpIntelligenceViewModel.Factory(
            repository = application.container.intelligenceRepository,
            ipGeolocationLookup = application.container.ipGeolocationLookup,
        ),
    )
    IpIntelligenceScreen(viewModel = viewModel)
}
