package com.fperror404.app.ui.networkrecon

import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fperror404.app.ui.design.ScannerRadar

@Composable
fun NetworkReconScreen(
    state: NetworkReconUiState,
    onScan: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = "Network Recon",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "M14 · LOCAL SUBNET ONLY",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Finds devices on the Wi-Fi network this phone is connected to right now, and checks a " +
                    "handful of well-known ports on each one. There is no field for another network — this " +
                    "only ever looks at your own current subnet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onScan,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isScanning,
                ) {
                    if (state.isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                        Text("SCANNING…")
                    } else {
                        Text("SCAN MY NETWORK")
                    }
                }
                if (state.isScanning) {
                    val progress = state.progress
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        ScannerRadar(
                            active = true,
                            accent = MaterialTheme.colorScheme.primary,
                            // Only real work moves the ring: addresses actually probed so far.
                            progress = progress?.let { if (it.total == 0) 0f else it.scanned / it.total.toFloat() },
                            centerText = progress?.let { "${it.scanned}/${it.total}" },
                            description = "Scanning the local network",
                        )
                    }
                }
                state.progress?.let { progress ->
                    Text(
                        text = "Probed ${progress.scanned} / ${progress.total} addresses",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "A quiet host that drops every probe will not appear here — this is a limitation of " +
                        "every Android LAN scanner, not just this one. MAC address and vendor lookup are not " +
                        "available on modern Android.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        state.errorMessage?.let { message ->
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

        state.report?.let { report ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${report.hosts.size} host(s) found on ${report.subnetCidr}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (report.completion == NetworkReconCompletion.TIMED_OUT) {
                    Text(
                        text = "Scan timed out: ${report.scannedAddressCount} of " +
                            "${report.totalAddressCount} addresses were checked. This is a PARTIAL " +
                            "result — a device that is not listed may simply not have been checked yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (report.truncated) {
                    Text(
                        text = "This subnet has more addresses than this scan covers — only a window around this device: " +
                            "${report.totalAddressCount} were selected for probing.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (report.hosts.isEmpty()) {
                    Text(
                        text = if (report.completion == NetworkReconCompletion.TIMED_OUT) {
                            "No responsive host was found before the scan timed out. That does not mean " +
                                "the network is empty; try again."
                        } else {
                            "No responsive hosts found on the probed ports."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        } }
        // Keys must be unique or Compose crashes; the scan should never repeat an IP, but a
        // duplicate would be fatal here, so drop repeats defensively.
        items(
            items = state.report?.hosts.orEmpty().distinctBy { it.ipAddress },
            key = { it.ipAddress },
        ) { host -> NetworkHostCard(host) }
    }
}

@Composable
private fun NetworkHostCard(host: com.fperror404.domain.model.NetworkHost) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = host.ipAddress,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            if (host.openPorts.isEmpty()) {
                Text(
                    text = "Responded, but none of the probed ports are open",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                host.openPorts.forEach { port ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${port.port} · ${port.serviceName}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "OPEN",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}
