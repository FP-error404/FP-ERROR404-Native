package com.fperror404.app.ui.portscanner

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fperror404.app.ui.common.SaveStatus
import com.fperror404.app.ui.common.ScanStatusBar
import com.fperror404.app.ui.design.ExpandableSection
import com.fperror404.app.ui.design.ScannerRadar
import com.fperror404.app.ui.design.ToolEmptyState
import com.fperror404.app.ui.design.ToolStatusStrip
import com.fperror404.app.ui.design.ToolTab
import com.fperror404.app.ui.design.ToolTabBar
import com.fperror404.domain.model.RiskLevel
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Sections of the Port Scanner mini-app. */
private enum class PortTab(val label: String) {
    SCANNER("Scanner"),
    RESULTS("Results"),
    HISTORY("History"),
}

@Composable
fun PortScannerRoute(
    scannerViewModel: PortScannerViewModel = viewModel(),
) {
    val state by scannerViewModel.uiState.collectAsStateWithLifecycle()
    val history by scannerViewModel.history.collectAsStateWithLifecycle()
    PortScannerScreen(
        state = state,
        history = history,
        onTargetChanged = scannerViewModel::onTargetChanged,
        onAuthorizationChanged = scannerViewModel::onAuthorizationChanged,
        onScan = scannerViewModel::scan,
        onSave = scannerViewModel::save,
        onCancel = scannerViewModel::cancel,
    )
}

@Composable
private fun PortScannerScreen(
    state: PortScannerUiState,
    history: PortHistoryUiState,
    onTargetChanged: (String) -> Unit,
    onAuthorizationChanged: (Boolean) -> Unit,
    onScan: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    var selectedName by rememberSaveable { mutableStateOf(PortTab.SCANNER.name) }
    val selectedTab = PortTab.entries.firstOrNull { it.name == selectedName } ?: PortTab.SCANNER
    val report = state.report
    val stateHolder = rememberSaveableStateHolder()

    // Open the results once, when a scan that was running finishes with a report. Re-entering the
    // screen or rotating the phone never forces a tab.
    var wasScanning by remember { mutableStateOf(state.isScanning) }
    LaunchedEffect(state.isScanning) {
        if (wasScanning && !state.isScanning && state.report != null) {
            selectedName = PortTab.RESULTS.name
        }
        wasScanning = state.isScanning
    }

    val openCount = report?.addresses.orEmpty().sumOf { address -> address.results.count { it.state == PortState.OPEN } }
    val historyCount = (history as? PortHistoryUiState.Loaded)?.entries?.size ?: 0
    val tabs = remember(openCount, historyCount) {
        listOf(
            ToolTab(PortTab.SCANNER.name, PortTab.SCANNER.label),
            ToolTab(PortTab.RESULTS.name, PortTab.RESULTS.label, badge = openCount.takeIf { it > 0 }?.toString()),
            ToolTab(PortTab.HISTORY.name, PortTab.HISTORY.label, badge = historyCount.takeIf { it > 0 }?.toString()),
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PortStatusStrip(state = state, openCount = openCount)
        ToolTabBar(tabs = tabs, selectedKey = selectedTab.name, onSelect = { selectedName = it })
        ScanStatusBar(
            saveStatus = if (report != null) state.saveStatus else SaveStatus.NONE,
            onRetry = onSave,
            onCancel = if (state.isScanning) onCancel else null,
        )

        // Keeps each tab's scroll position and one-shot animation flags while another tab is open.
        stateHolder.SaveableStateProvider(selectedTab.name) {
            when (selectedTab) {
                PortTab.SCANNER -> PortList {
                    item(key = "port-form", contentType = "form") {
                        PortForm(
                            state = state,
                            onTargetChanged = onTargetChanged,
                            onAuthorizationChanged = onAuthorizationChanged,
                            onScan = onScan,
                        )
                    }
                    state.errorMessage?.let { message ->
                        item(key = "port-error", contentType = "message") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = MaterialTheme.shapes.medium,
                            ) {
                                Text(
                                    text = message,
                                    modifier = Modifier.padding(14.dp),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                    if (report != null && !state.isScanning) {
                        item(key = "port-last-result", contentType = "message") {
                            LastScanCard(report = report, openCount = openCount, onOpen = { selectedName = PortTab.RESULTS.name })
                        }
                    }
                }

                PortTab.RESULTS -> PortList {
                    if (report == null) {
                        item(key = "port-empty-results") {
                            if (state.isScanning) {
                                ToolEmptyState(
                                    title = "Scan in progress",
                                    message = "Results appear here as soon as the scan finishes.",
                                )
                            } else {
                                ToolEmptyState(
                                    title = "No scan yet",
                                    message = "Run a scan from the Scanner tab to see the port results.",
                                    actionLabel = "GO TO SCANNER",
                                    onAction = { selectedName = PortTab.SCANNER.name },
                                )
                            }
                        }
                    } else {
                        resultItems(report)
                    }
                }

                PortTab.HISTORY -> PortList {
                    historyItems(history)
                }
            }
        }
    }
}

/** One lazy list per tab keeps long lists (history, many addresses) cheap to compose. */
@Composable
private fun PortList(content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** State of the whole mini-app in one line; every word comes from real state. */
@Composable
private fun PortStatusStrip(state: PortScannerUiState, openCount: Int) {
    val report = state.report
    when {
        state.isScanning -> ToolStatusStrip(
            state = "Scanning",
            color = MaterialTheme.colorScheme.primary,
            detail = state.target.trim().ifBlank { null },
        )
        report != null -> ToolStatusStrip(
            state = "Result",
            color = MaterialTheme.colorScheme.primary,
            detail = "${report.target} · " +
                (if (openCount == 0) "no open ports" else "$openCount open") +
                " · ${report.addresses.size} address(es)",
        )
        state.errorMessage != null -> ToolStatusStrip(
            state = "Error",
            color = MaterialTheme.colorScheme.error,
            detail = "see the Scanner tab",
        )
        else -> ToolStatusStrip(
            state = "Ready",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            detail = "5 common TCP ports",
        )
    }
}

@Composable
private fun PortForm(
    state: PortScannerUiState,
    onTargetChanged: (String) -> Unit,
    onAuthorizationChanged: (Boolean) -> Unit,
    onScan: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Check five common TCP ports on a host you are authorized to assess.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = state.target,
                onValueChange = onTargetChanged,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("IP address or domain") },
                placeholder = { Text("192.0.2.10 or example.com") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                enabled = !state.isScanning,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = state.authorizationConfirmed,
                    onCheckedChange = onAuthorizationChanged,
                    enabled = !state.isScanning,
                )
                Text(
                    text = "I own this system or have explicit permission to test it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = onScan,
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isScanning && state.target.isNotBlank() && state.authorizationConfirmed,
            ) {
                if (state.isScanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                    Text("Scanning…")
                } else {
                    Text("SCAN 5 PORTS")
                }
            }
            if (state.isScanning) {
                // The scanner reports no per-port progress, so the radar only shows "working":
                // no counter and no filling ring.
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    ScannerRadar(
                        active = true,
                        accent = MaterialTheme.colorScheme.primary,
                        description = "Checking ports",
                    )
                }
            }
            Text(
                text = "Ports: 21 · 22 · 80 · 443 · 8080  |  TCP only",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Shortcut to the finished scan when the user is back on the Scanner tab. */
@Composable
private fun LastScanCard(report: PortScanReport, openCount: Int, onOpen: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "LAST SCAN",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Text(report.target, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    text = if (openCount == 0) "No open ports among the 5 checked" else "$openCount open port(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "OPEN →",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private fun LazyListScope.resultItems(report: PortScanReport) {
    item(key = "port-summary", contentType = "summary") { ResultSummary(report) }
    report.addresses.forEach { addressReport ->
        item(key = "addr-${addressReport.address}", contentType = "address") {
            Text(
                text = addressReport.address,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        items(
            items = addressReport.results,
            key = { "${addressReport.address}-${it.definition.port}" },
            contentType = { "port" },
        ) { result ->
            PortResultRow(result = result)
        }
    }
    if (report.skippedAddressCount > 0) {
        item(key = "port-skipped") {
            Text(
                text = "${report.skippedAddressCount} more resolved address(es) were not scanned.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    item(key = "port-disclaimer") {
        Text(
            text = "A closed or non-responsive result is not proof that a service is absent; firewalls and network filtering may affect responses.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Counts of what the scan actually observed, across every scanned address. */
@Composable
private fun ResultSummary(report: PortScanReport) {
    val all = report.addresses.flatMap { it.results }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "SCAN RESULTS",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "${report.target} resolved to ${report.addresses.size} address(es)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CountTile("OPEN", all.count { it.state == PortState.OPEN }, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                CountTile("CLOSED", all.count { it.state == PortState.CLOSED }, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
                CountTile("NO REPLY", all.count { it.state == PortState.NO_RESPONSE }, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                CountTile("UNREACH.", all.count { it.state == PortState.UNREACHABLE }, MaterialTheme.colorScheme.error, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CountTile(label: String, count: Int, color: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
        Column(
            modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(count.toString(), style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun PortResultRow(result: PortScanResult) {
    var expanded by remember(result) { mutableStateOf(false) }
    val statusText = when (result.state) {
        PortState.OPEN -> "OPEN"
        PortState.CLOSED -> "CLOSED"
        PortState.NO_RESPONSE -> "NO RESPONSE"
        PortState.UNREACHABLE -> "UNREACHABLE"
    }
    val statusColor = when (result.state) {
        PortState.OPEN -> MaterialTheme.colorScheme.primary
        PortState.CLOSED -> MaterialTheme.colorScheme.onSurfaceVariant
        PortState.NO_RESPONSE -> MaterialTheme.colorScheme.tertiary
        PortState.UNREACHABLE -> MaterialTheme.colorScheme.error
    }
    val meaning = when (result.state) {
        PortState.OPEN ->
            "A TCP connection was accepted. This shows the port is reachable; it does not confirm which " +
                "service runs on it (${result.definition.service} is only the usual name for this port) " +
                "or that it is a risk."
        PortState.CLOSED ->
            "The connection attempt failed with a connection error, which usually means the host refused it."
        PortState.NO_RESPONSE ->
            "No answer arrived before the timeout. A firewall may be dropping packets, so this does not " +
                "prove the port is closed."
        PortState.UNREACHABLE ->
            "No route to the host, or the connection failed for another network reason."
    }

    Card(
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Port ${result.definition.port} · ${result.definition.service}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "TCP connection test",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                    )
                    Text(
                        text = if (expanded) "HIDE −" else "WHAT THIS MEANS +",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            ExpandableSection(expanded = expanded) {
                Text(
                    text = meaning,
                    modifier = Modifier.padding(top = 9.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun LazyListScope.historyItems(history: PortHistoryUiState) {
    when (history) {
        PortHistoryUiState.Loading -> item(key = "history-loading") {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
            }
        }
        is PortHistoryUiState.Failed -> item(key = "history-failed") {
            ToolEmptyState(
                title = "History unavailable",
                message = "The saved scans could not be read" +
                    (history.message?.let { " ($it)" } ?: "") + ". Scanning still works.",
            )
        }
        is PortHistoryUiState.Loaded -> {
            if (history.entries.isEmpty()) {
                item(key = "history-empty") {
                    ToolEmptyState(
                        title = "No saved scans yet",
                        message = "A scan is saved when it finds an open port, or when the address already had findings. " +
                            "A clean scan of a new address is not stored.",
                    )
                }
            } else {
                item(key = "history-note", contentType = "note") {
                    Text(
                        text = "Saved scans only, newest first. The same data feeds M18 Vulnerability Report.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(history.entries, key = { it.scanRunId }, contentType = { "history" }) { entry ->
                    HistoryRow(entry)
                }
            }
        }
    }
}

private val HistoryTimeFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm", Locale.getDefault()).withZone(ZoneId.systemDefault())

@Composable
private fun HistoryRow(entry: PortScanHistoryEntry) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = entry.address,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                if (entry.riskScore != null && entry.riskLevel != null) {
                    Text(
                        text = "${riskLabel(entry.riskLevel)} · ${entry.riskScore}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = HistoryTimeFormat.format(entry.scannedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (entry.openPorts.isEmpty()) {
                    "No open ports in this run"
                } else {
                    "Open: " + entry.openPorts.joinToString(" · ")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val checked = entry.determinedPorts
            Text(
                text = buildString {
                    if (checked != null) {
                        append("Determined: ")
                        append(if (checked.isEmpty()) "none" else checked.joinToString(" · "))
                    } else {
                        append("Determined ports not recorded")
                    }
                    if (!entry.complete) append("  ·  partial run")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun riskLabel(level: RiskLevel): String = when (level) {
    RiskLevel.LOW -> "LOW"
    RiskLevel.MEDIUM -> "MEDIUM"
    RiskLevel.HIGH -> "HIGH"
    RiskLevel.CRITICAL -> "CRITICAL"
}
