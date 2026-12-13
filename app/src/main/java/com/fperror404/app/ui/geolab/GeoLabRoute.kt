package com.fperror404.app.ui.geolab

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fperror404.app.FPError404Application

@Composable
fun GeoLabRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    val application = context.applicationContext as FPError404Application
    val viewModel: GeoLabViewModel = viewModel(
        factory = remember(application) {
            GeoLabViewModel.Factory(
                repository = application.container.geoLocationHistoryRepository,
                locationClient = AndroidLocationClient(context.applicationContext),
            )
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (fineGranted) {
            // The helper reads only public device properties and the SIM/network name.
            // If READ_PHONE_STATE was denied, the helper records a clear unavailable status.
            viewModel.captureLocation(DeviceIntelClient(context).collect())
        } else {
            viewModel.onPermissionDenied()
        }
    }

    GeoLabScreen(
        state = state,
        onBack = onBack,
        onRequestLocation = {
            val requestedPermissions = buildList {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                val hasTelephony = context.packageManager.hasSystemFeature(
                    PackageManager.FEATURE_TELEPHONY,
                )
                if (hasTelephony) add(Manifest.permission.READ_PHONE_STATE)
            }.toTypedArray()
            // Always re-check/request at the explicit button tap. Android displays
            // dialogs only for permissions that are not already granted.
            permissionLauncher.launch(requestedPermissions)
        },
        onClearHistory = viewModel::clearHistory,
    )
}
