package com.fperror404.domain.risk

import com.fperror404.domain.model.Finding
import com.fperror404.domain.model.ProviderExecutionStatus
import com.fperror404.domain.model.ScanResultBundle
import com.fperror404.domain.model.ScanStatus
import java.time.Instant

/**
 * Where a finding stands against the newest comparable scan of the same asset.
 *
 * Declaration order is the sort / merge priority: an issue that is still active outranks one that
 * could not be re-verified, which outranks one that is gone.
 */
enum class FindingLifecycleStatus {
    /** The newest scan from the module that found it detected the same issue again. */
    ACTIVE,

    /** The newest scan did not report it, but that scan cannot prove the issue is gone. */
    NEEDS_RECHECK,

    /** The newest complete scan from the same module covered the check and no longer detects it. */
    RESOLVED,
}

/** One distinct issue on one asset, with its history folded into a single record. */
data class TrackedFinding(
    /** The most recently detected instance of this issue. */
    val finding: Finding,
    val status: FindingLifecycleStatus,
    val firstSeenAt: Instant,
    val lastSeenAt: Instant,
    val timesSeen: Int,
    val sourceId: String,
) {
    val fingerprint: String get() = FindingLifecycleResolver.fingerprint(finding)
}

/** Stable identifiers for the module that produced a scan run. */
object ScanSources {
    const val PORT_SCANNER = "m08-port-scanner"
    const val WEB_AUDIT = "m12-web-audit"
    const val NETWORK_RECON = "m14-network-recon"
    const val APK_INTELLIGENCE = "m15-apk-intelligence"
    const val LEGACY_UNKNOWN = "legacy-unknown"

    private val moduleTag = Regex("\\((M\\d{2})\\)")
    private val legacyModules = mapOf(
        "M08" to PORT_SCANNER,
        "M12" to WEB_AUDIT,
        "M14" to NETWORK_RECON,
        "M15" to APK_INTELLIGENCE,
    )

    /**
     * New scans record their module as a provider result. Scans saved before that existed carry
     * the module only in their evidence text ("Network Recon (M14) ..."), so fall back to that.
     */
    fun of(bundle: ScanResultBundle): String {
        bundle.providerResults.firstOrNull()?.let { return it.providerId }
        val fromEvidence = bundle.evidence.firstNotNullOfOrNull { record ->
            moduleTag.find(record.summary)?.groupValues?.get(1)?.let { legacyModules[it] }
        }
        return fromEvidence ?: LEGACY_UNKNOWN
    }
}

/**
 * Which TCP ports a scan positively determined (open, or actively refused). A port that merely
 * timed out is not "verified closed", so a finding about it can never be marked resolved by it.
 */
object ScanCoverage {
    private const val PORTS_PREFIX = "ports="
    private val openPortTitle = Regex("^Open port (\\d{1,5})\\b")

    fun portsSummary(verifiedPorts: Collection<Int>): String =
        PORTS_PREFIX + verifiedPorts.toSortedSet().joinToString(",")

    /** Null when the summary carries no port coverage at all. */
    fun parsePorts(summary: String?): Set<Int>? {
        if (summary == null || !summary.startsWith(PORTS_PREFIX)) return null
        return summary.removePrefix(PORTS_PREFIX)
            .split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .toSet()
    }

    /** The port a finding is about, or null for findings that are not about a single port. */
    fun portOf(findingTitle: String): Int? =
        openPortTitle.find(findingTitle)?.groupValues?.get(1)?.toIntOrNull()
}

/**
 * Folds every scan of ONE asset into per-issue lifecycle records.
 *
 * Findings are compared only against the newest scan of the SAME module, never another module's:
 * a clean Website Audit says nothing about an open port found by Port Scanner. An issue is
 * [FindingLifecycleStatus.RESOLVED] only when that newest scan completed fully, every provider
 * succeeded, and (for port findings) the scan actually determined that port. Anything weaker is
 * [FindingLifecycleStatus.NEEDS_RECHECK], so a timeout or a narrower scan never reads as "fixed".
 *
 * Pure function of its input: nothing is stored back.
 */
object FindingLifecycleResolver {
    /** Same category and title means the same issue, regardless of which scan reported it. */
    fun fingerprint(finding: Finding): String = "${finding.category.name}|${finding.title}"

    fun resolve(bundles: List<ScanResultBundle>): List<TrackedFinding> {
        if (bundles.isEmpty()) return emptyList()

        val merged = bundles
            .groupBy { ScanSources.of(it) }
            .flatMap { (source, runs) -> resolveSource(source, runs) }
            .groupBy { it.fingerprint }
            .values
            .map { mergeAcrossSources(it) }

        return merged.sortedWith(
            compareBy<TrackedFinding> { it.status.ordinal }
                .thenByDescending { it.finding.severity.riskWeight }
                .thenBy { it.finding.title },
        )
    }

    private fun resolveSource(source: String, runs: List<ScanResultBundle>): List<TrackedFinding> {
        val ordered = runs.sortedBy { runTime(it) }
        val latest = ordered.last()
        val latestFingerprints = latest.findings.map { fingerprint(it) }.toSet()

        val occurrences = LinkedHashMap<String, MutableList<Pair<ScanResultBundle, Finding>>>()
        ordered.forEach { bundle ->
            bundle.findings.forEach { finding ->
                occurrences.getOrPut(fingerprint(finding)) { mutableListOf() }.add(bundle to finding)
            }
        }

        return occurrences.map { (fingerprint, seen) ->
            val newest = seen.maxBy { it.second.detectedAt }.second
            val status = when {
                fingerprint in latestFingerprints -> FindingLifecycleStatus.ACTIVE
                isValidComparator(latest) && covers(latest, newest) -> FindingLifecycleStatus.RESOLVED
                else -> FindingLifecycleStatus.NEEDS_RECHECK
            }
            TrackedFinding(
                finding = newest,
                status = status,
                firstSeenAt = seen.minOf { it.second.detectedAt },
                lastSeenAt = seen.maxOf { it.second.detectedAt },
                timesSeen = seen.map { it.first.scanRun.id }.distinct().size,
                sourceId = source,
            )
        }
    }

    private fun mergeAcrossSources(parts: List<TrackedFinding>): TrackedFinding {
        if (parts.size == 1) return parts.first()
        val newest = parts.maxBy { it.finding.detectedAt }
        return newest.copy(
            status = parts.map { it.status }.minBy { it.ordinal },
            firstSeenAt = parts.minOf { it.firstSeenAt },
            lastSeenAt = parts.maxOf { it.lastSeenAt },
            timesSeen = parts.sumOf { it.timesSeen },
        )
    }

    private fun runTime(bundle: ScanResultBundle): Instant =
        bundle.scanRun.finishedAt ?: bundle.scanRun.startedAt

    /** A run can prove an issue gone only if it finished fully and no provider failed or was partial. */
    private fun isValidComparator(bundle: ScanResultBundle): Boolean =
        bundle.scanRun.status == ScanStatus.COMPLETED &&
            bundle.providerResults.none { it.status != ProviderExecutionStatus.SUCCESS }

    /** Port findings need the run to have positively determined that exact port. */
    private fun covers(bundle: ScanResultBundle, finding: Finding): Boolean {
        val port = ScanCoverage.portOf(finding.title) ?: return true
        val coverage = bundle.providerResults
            .firstNotNullOfOrNull { ScanCoverage.parsePorts(it.summary) }
            ?: return false
        return port in coverage
    }
}
