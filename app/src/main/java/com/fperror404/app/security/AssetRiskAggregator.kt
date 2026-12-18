package com.fperror404.app.security

import com.fperror404.domain.model.AssetReference
import com.fperror404.domain.model.Evidence
import com.fperror404.domain.model.Finding
import com.fperror404.domain.model.RiskAssessment
import com.fperror404.domain.model.ScanRun
import com.fperror404.domain.repository.IntelligenceRepository
import com.fperror404.domain.risk.FindingLifecycleResolver
import com.fperror404.domain.risk.FindingLifecycleStatus
import com.fperror404.domain.risk.RiskAssessmentEngine
import com.fperror404.domain.risk.TrackedFinding
import java.time.Instant
import java.util.UUID

/** One asset's current risk picture, built from every module's scans of it. */
data class AssetRiskReport(
    val asset: AssetReference,
    val riskAssessment: RiskAssessment?,
    /** The findings the score is built from: still active, or not yet re-verified. */
    val findings: List<Finding>,
    val scanCount: Int,
    val lastScanAt: Instant,
    /** Every distinct issue ever seen on the asset, with its lifecycle status and first/last seen. */
    val trackedFindings: List<TrackedFinding> = emptyList(),
    /** Evidence records behind the current findings, keyed by finding id. */
    val evidenceByFindingId: Map<String, List<Evidence>> = emptyMap(),
) {
    val resolvedCount: Int
        get() = trackedFindings.count { it.status == FindingLifecycleStatus.RESOLVED }

    val needsRecheckCount: Int
        get() = trackedFindings.count { it.status == FindingLifecycleStatus.NEEDS_RECHECK }
}

/**
 * Combines every [ScanRun] recorded for the same asset — regardless of which module (Port
 * Scanner, Website Audit, Network Recon, APK Intelligence) produced it — into one report per
 * asset, instead of M18 showing one disconnected score per individual scan run.
 *
 * It describes the asset's CURRENT state, not a pile of history. [FindingLifecycleResolver] folds
 * repeated detections of the same issue into one record and compares it with the newest scan of
 * the module that found it:
 * - still detected  -> ACTIVE, counted in the score;
 * - not detected by a complete scan that covered it -> RESOLVED, dropped from the score;
 * - not detected, but the newest scan cannot prove it is gone (partial scan, timed-out probe,
 *   narrower port list, scan saved before module tracking existed) -> NEEDS_RECHECK, still counted,
 *   because "unknown" must never read as "fixed".
 *
 * Nothing here is persisted back to storage — it is a read-only view recomputed from what
 * [ScanFindingFactory] already saved.
 */
object AssetRiskAggregator {
    private val riskAssessmentEngine = RiskAssessmentEngine()

    suspend fun aggregate(
        repository: IntelligenceRepository,
        scanRuns: List<ScanRun>,
    ): List<AssetRiskReport> {
        val runsByAsset = scanRuns.groupBy { it.assetId }

        val bundlesByRun = repository.getScanResults(scanRuns.map { it.id }).associateBy { it.scanRun.id }

        return runsByAsset.mapNotNull { (assetId, runs) ->
            val bundles = runs.mapNotNull { run -> bundlesByRun[run.id] }
            val asset = bundles.firstOrNull()?.asset ?: return@mapNotNull null
            if (bundles.isEmpty()) return@mapNotNull null

            val tracked = FindingLifecycleResolver.resolve(bundles)
            val current = tracked.filter { it.status != FindingLifecycleStatus.RESOLVED }
            val currentFindings = current.map { it.finding }

            val currentIds = currentFindings.map { it.id }.toSet()
            val evidenceForCurrentFindings = bundles
                .flatMap { it.evidence }
                .filter { it.findingId in currentIds }

            val assessment = if (currentFindings.isEmpty()) {
                null
            } else {
                riskAssessmentEngine.assess(
                    assessmentId = UUID.randomUUID().toString(),
                    assetId = assetId,
                    findings = currentFindings,
                    evidence = evidenceForCurrentFindings,
                    assessedAt = Instant.now(),
                )
            }

            AssetRiskReport(
                asset = asset,
                riskAssessment = assessment,
                findings = currentFindings,
                scanCount = bundles.size,
                lastScanAt = runs.maxOf { it.finishedAt ?: it.startedAt },
                trackedFindings = tracked,
                evidenceByFindingId = evidenceForCurrentFindings.groupBy { it.findingId },
            )
        }
    }
}
