package com.fperror404.app.ui.spamshield

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fperror404.app.security.SpamDetectionReason
import com.fperror404.app.security.SpamShieldStressScenario
import com.fperror404.app.security.SpamShieldStressState
import com.fperror404.domain.model.BlockedNotificationLog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SpamShieldScreen(
    notificationAccessEnabled: Boolean,
    logs: List<BlockedNotificationLog>,
    stressTestState: SpamShieldStressState,
    historyState: SpamHistoryUiState,
    onEnableProtection: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    onClearHistory: () -> Unit,
    onDismissHistoryMessage: () -> Unit,
    onRunStressTest: (SpamShieldStressScenario) -> Unit,
) {
    var showClearConfirmation by remember { mutableStateOf(false) }
    var showDeveloperTools by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "spam-shield-header") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SmsStrictModeRow()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "WA SPAM SHIELD",
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "M10.1 · NEON PINK CYBERPUNK",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Reads WhatsApp notifications on this phone and dismisses spam-like ones from the notification shade. It also watches your SMS app for an OTP flood; those notifications are hidden only when SMS strict mode is on. It does not block messages on WhatsApp's servers, cannot stop an SMS from arriving, and does not delete anything inside WhatsApp or your SMS app.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Notification Access",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Surface(
                                color = if (notificationAccessEnabled) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                                },
                                shape = RoundedCornerShape(50),
                            ) {
                                Text(
                                    text = if (notificationAccessEnabled) "ACCESS ENABLED" else "NOT ENABLED",
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    color = if (notificationAccessEnabled) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Text(
                            text = if (notificationAccessEnabled) {
                                "Android notification access is enabled. Android controls service binding; this implementation reads WhatsApp notifications, plus SMS-app notifications only to detect an OTP flood."
                            } else {
                                "Enable notification access in Android Settings to allow local WhatsApp notification filtering and OTP-flood detection."
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(
                            onClick = onEnableProtection,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (notificationAccessEnabled) {
                                    "OPEN NOTIFICATION SETTINGS"
                                } else {
                                    "AKTIFKAN PROTEKSI"
                                },
                            )
                        }
                    }
                }

                Text(
                    text = "PRIVACY: Android notification access is a powerful system permission. While enabled, Android may expose notification content from multiple apps to this service; this implementation ignores every package except com.whatsapp and the default SMS apps. SMS text is judged in memory and never stored. Blocked WhatsApp snippets are stored locally and are not uploaded.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "LOCAL FILTER RULES",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        RuleLine("Long notification text", "More than 500 Unicode characters")
                        RuleLine("Sender burst", "5 notifications from the same title label within 2 seconds")
                        RuleLine("Zalgo-like text", "Excessive stacked Unicode combining marks")
                        RuleLine("Invisible text", "Many zero-width, bidi-control or blank-filler characters")
                        RuleLine("Global burst", "20 notifications from any senders within 3 seconds")
                        RuleLine("OTP flood", "Several OTP-style SMS notifications from different senders (hidden only in SMS strict mode)")
                    }
                }

                OutlinedButton(
                    onClick = { showDeveloperTools = !showDeveloperTools },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (showDeveloperTools) "HIDE DEVELOPER TOOLS" else "DEVELOPER TOOLS")
                }

                if (showDeveloperTools) {
                    DeveloperToolsCard(
                        state = stressTestState,
                        onRunStressTest = onRunStressTest,
                    )
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "WHATSAPP BUILT-IN PROTECTION",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "WhatsApp also provides “Block unknown account messages” for high-volume messages from unknown accounts. Open WhatsApp, then look under Settings > Privacy > Advanced (wording can vary by version).",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedButton(
                            onClick = onOpenWhatsApp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("BUKA PRIVASI WHATSAPP")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "BLOCKED NOTIFICATION LOGS",
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${logs.size} recent entries · stored locally",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (logs.isNotEmpty()) {
                        TextButton(
                            onClick = { showClearConfirmation = true },
                            enabled = !historyState.isClearing,
                        ) {
                            Text(if (historyState.isClearing) "CLEARING…" else "CLEAR")
                        }
                    }
                }

                historyState.errorMessage?.let { message ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onDismissHistoryMessage),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            text = "$message Tap to dismiss.",
                            modifier = Modifier.padding(12.dp),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }

        if (logs.isEmpty()) {
            item(key = "spam-shield-empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = "No blocked notifications recorded yet.",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else {
            // Up to 300 history rows: only the visible cards are composed.
            items(items = logs, key = { it.id }) { log -> SpamLogCard(log) }
        }

        item(key = "spam-shield-footer") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "SENDER NOTE: the sender label comes from the notification title. Group notifications or hidden previews may show a group/generic label rather than the individual sender. " +
                        "LIMITATION: notifications are dismissed only after WhatsApp posts them; this cannot stop message delivery, cannot stop WhatsApp itself from crashing on a malicious message, and cannot stop OTP SMS from arriving. Keep WhatsApp updated from the official store and turn on two-step verification.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("Clear blocked notification history?") },
            text = { Text("This removes all locally stored Spam Shield logs.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmation = false
                        onClearHistory()
                    },
                ) {
                    Text("CLEAR HISTORY")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) {
                    Text("CANCEL")
                }
            },
        )
    }
}

@Composable
private fun DeveloperToolsCard(
    state: SpamShieldStressState,
    onRunStressTest: (SpamShieldStressScenario) -> Unit,
) {
    val isRunning = state is SpamShieldStressState.Running
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "LOCAL STRESS TEST · M10.1",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Synthetic events only. These tests do not send messages, open WhatsApp, or write to the production blocked-notification history.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            Button(
                onClick = { onRunStressTest(SpamShieldStressScenario.LONG_MESSAGES) },
                enabled = !isRunning,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("GENERATE 100 LONG MESSAGES")
            }
            Button(
                onClick = { onRunStressTest(SpamShieldStressScenario.RAPID_FIRE_MESSAGES) },
                enabled = !isRunning,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("GENERATE 50 RAPID FIRE MESSAGES")
            }
            Button(
                onClick = { onRunStressTest(SpamShieldStressScenario.ZALGO_TEXTS) },
                enabled = !isRunning,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("GENERATE 100 ZALGO TEXTS")
            }

            when (state) {
                SpamShieldStressState.Idle -> Unit
                is SpamShieldStressState.Running -> Text(
                    text = "Running ${state.scenario.title}…",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                is SpamShieldStressState.Completed -> StressTestResult(state)
                is SpamShieldStressState.Failed -> Text(
                    text = "Stress test failed: ${state.message}",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun StressTestResult(
    result: SpamShieldStressState.Completed,
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = "TEST COMPLETE · ${result.scenario.title.uppercase(Locale.ROOT)}",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "Berhasil memproses ${result.processed} event dalam ${result.elapsedMillis} milidetik.",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Berhasil diblokir: ${result.blocked} event.",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (result.blockedByReason.isNotEmpty()) {
            Text(
                text = result.blockedByReason.entries.joinToString(separator = " · ") { (reason, count) ->
                    "${reason.displayLabel()}: $count"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Text(
            text = "Hasil simulasi lokal; angka ini bukan bukti pesan WhatsApp sungguhan tertahan.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

private fun SpamDetectionReason.displayLabel(): String = when (this) {
    SpamDetectionReason.LONG_MESSAGE -> "Long"
    SpamDetectionReason.RATE_LIMIT -> "Rate limit"
    SpamDetectionReason.ZALGO_TEXT -> "Zalgo"
    SpamDetectionReason.INVISIBLE_TEXT -> "Invisible"
    SpamDetectionReason.GLOBAL_BURST -> "Global burst"
    SpamDetectionReason.OTP_FLOOD -> "OTP flood"
}

@Composable
private fun RuleLine(
    title: String,
    description: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = description,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun SpamLogCard(log: BlockedNotificationLog) {
    val timestampFormatter = remember {
        SimpleDateFormat("dd MMM yyyy · HH:mm:ss", Locale.getDefault())
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = log.sender,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = log.snippet,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = timestampFormatter.format(Date(log.timestamp)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@androidx.compose.runtime.Composable
private fun SmsStrictModeRow() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = androidx.compose.runtime.remember {
        context.getSharedPreferences(
            com.fperror404.app.service.SpamShieldService.PREFS_NAME,
            android.content.Context.MODE_PRIVATE,
        )
    }
    val key = com.fperror404.app.service.SpamShieldService.KEY_STRICT_SMS
    val strict = androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(prefs.getBoolean(key, false))
    }
    androidx.compose.foundation.layout.Row(
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Text(
            "SMS strict mode: sembunyikan notifikasi saat OTP flood (pesan tetap masuk)",
            modifier = androidx.compose.ui.Modifier.weight(1f),
        )
        androidx.compose.material3.Switch(
            checked = strict.value,
            onCheckedChange = {
                strict.value = it
                prefs.edit().putBoolean(key, it).apply()
            },
        )
    }
}
