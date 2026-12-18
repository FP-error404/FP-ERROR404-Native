package com.fperror404.app.ui.spamshield

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fperror404.app.FPError404Application
import com.fperror404.app.service.SpamShieldService

private const val WHATSAPP_PACKAGE = "com.whatsapp"

@Composable
fun SpamShieldRoute(
    spamShieldViewModel: SpamShieldViewModel = viewModel(
        factory = SpamShieldViewModel.Factory(
            (LocalContext.current.applicationContext as FPError404Application)
                .container.spamLogRepository,
        ),
    ),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val logs by spamShieldViewModel.logs.collectAsStateWithLifecycle()
    val stressTestState by spamShieldViewModel.stressTestState.collectAsStateWithLifecycle()
    val historyState by spamShieldViewModel.historyState.collectAsStateWithLifecycle()
    var notificationAccessEnabled by remember(context) {
        mutableStateOf(isSpamShieldListenerEnabled(context))
    }

    DisposableEffect(context, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationAccessEnabled = isSpamShieldListenerEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    SpamShieldScreen(
        notificationAccessEnabled = notificationAccessEnabled,
        logs = logs,
        stressTestState = stressTestState,
        historyState = historyState,
        onEnableProtection = {
            try {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(
                    context,
                    "Notification access settings are unavailable on this device.",
                    Toast.LENGTH_LONG,
                ).show()
            }
        },
        onOpenWhatsApp = {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(WHATSAPP_PACKAGE)
            if (launchIntent == null) {
                Toast.makeText(context, "WhatsApp is not installed.", Toast.LENGTH_SHORT).show()
            } else {
                try {
                    context.startActivity(launchIntent)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, "WhatsApp could not be opened.", Toast.LENGTH_SHORT).show()
                }
            }
        },
        onClearHistory = spamShieldViewModel::clearHistory,
        onDismissHistoryMessage = spamShieldViewModel::dismissHistoryMessage,
        onRunStressTest = spamShieldViewModel::runStressTest,
    )
}

private fun isSpamShieldListenerEnabled(context: Context): Boolean {
    val enabledListeners = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners",
    ) ?: return false
    val expectedComponent = ComponentName(context, SpamShieldService::class.java).flattenToString()
    return enabledListeners.split(':').any { component ->
        component.equals(expectedComponent, ignoreCase = true)
    }
}
