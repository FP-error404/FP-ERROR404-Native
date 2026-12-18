package com.fperror404.app.ui.portscanner

import com.fperror404.domain.model.RiskLevel
import com.fperror404.domain.model.ProviderExecutionStatus
import com.fperror404.domain.model.ScanResultBundle
import com.fperror404.domain.model.ScanStatus
import com.fperror404.domain.risk.ScanCoverage
import com.fperror404.domain.risk.ScanSources
import java.time.Instant

/**
 * One Port Scanner run that was saved to the shared scan history (the one M18 reads).
 *
 * Only runs that were stored appear here: a scan that found no open port is stored only when the
 * asset already had findings, so this is a history of saved results, not of every tap on SCAN.
 */
data class PortScanHistoryEntry(
    val scanRunId: String,
    /** The IP address that was scanned (the scanner stores one run per resolved address). */
    val address: String,
    val scannedAt: Instant,
    /** True only when the run finished and every provider step succeeded. */
    val complete: Boolean,
    /** Ports that were found open in this run, ascending. */
    val openPorts: List<Int>,
    /** Ports the run positively determined (open or refused); null when the run recorded none. */
    val determinedPorts: Set<Int>?,
    val riskScore: Int?,
    val riskLevel: RiskLevel?,
)

/** What the History tab is showing. */
sealed interface PortHistoryUiState {
    data object Loading : PortHistoryUiState
    data class Loaded(val entries: List<PortScanHistoryEntry>) : PortHistoryUiState
    data class Failed(val message: String?) : PortHistoryUiState
}

object PortScanHistory {
    /** Newest-first cap for the list shown on screen. */
    const val MAX_ENTRIES = 50

    /** How many of the most recent scans of any module are inspected to find Port Scanner runs. */
    const val SCAN_WINDOW = 200

    /** Keeps only Port Scanner runs from [bundles] and maps them to display entries, newest first. */
    fun from(bundles: List<ScanResultBundle>, limit: Int = MAX_ENTRIES): List<PortScanHistoryEntry> =
        bundles
            .mapNotNull { bundle ->
                val provider = bundle.providerResults
                    .firstOrNull { it.providerId == ScanSources.PORT_SCANNER }
                    ?: return@mapNotNull null
                val run = bundle.scanRun
                PortScanHistoryEntry(
                    scanRunId = run.id,
                    address = bundle.asset.value,
                    scannedAt = run.finishedAt ?: run.startedAt,
                    complete = run.status == ScanStatus.COMPLETED &&
                        provider.status == ProviderExecutionStatus.SUCCESS,
                    openPorts = bundle.findings
                        .mapNotNull { ScanCoverage.portOf(it.title) }
                        .distinct()
                        .sorted(),
                    determinedPorts = ScanCoverage.parsePorts(provider.summary),
                    riskScore = bundle.riskAssessment?.score,
                    riskLevel = bundle.riskAssessment?.level,
                )
            }
            .sortedByDescending { it.scannedAt }
            .take(limit)
}
