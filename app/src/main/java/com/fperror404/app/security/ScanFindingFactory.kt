package com.fperror404.app.security

import com.fperror404.app.ui.portscanner.PortScanReport
import com.fperror404.app.ui.portscanner.PortState
import com.fperror404.app.ui.webaudit.WebAuditReport
import com.fperror404.app.ui.webaudit.WebAuditSeverity
import com.fperror404.app.ui.webaudit.WebCheckStatus
import com.fperror404.domain.model.ApkGuardStrength
import com.fperror404.domain.model.AssetReference
import com.fperror404.domain.model.AssetType
import com.fperror404.domain.model.Confidence
import com.fperror404.domain.model.Evidence
import com.fperror404.domain.model.EvidenceType
import com.fperror404.domain.model.Finding
import com.fperror404.domain.model.FindingCategory
import com.fperror404.domain.model.NetworkHost
import com.fperror404.domain.model.ProviderExecutionStatus
import com.fperror404.domain.model.ProviderResult
import com.fperror404.domain.model.ScanResultBundle
import com.fperror404.domain.model.ScanRun
import com.fperror404.domain.model.ScanStatus
import com.fperror404.domain.model.Severity
import com.fperror404.domain.model.ValidationStatus
import com.fperror404.domain.repository.IntelligenceRepository
import com.fperror404.domain.risk.ScanCoverage
import com.fperror404.domain.risk.ScanSources
import com.fperror404.domain.risk.RiskAssessmentEngine
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.first

/**
 * Turns each scanner's own result type into the shared [Finding]/[Evidence]/[RiskAssessment]
 * shape (M18 Vulnerability Report), then persists it through [IntelligenceRepository].
 *
 * Every finding here comes from a scan this app ran itself against a target the user entered or
 * their own network/device — so evidence is always [EvidenceType.LOCAL_ANALYSIS] with
 * [ValidationStatus.VALIDATED]: the observation itself is real. How much that observation proves
 * about actual risk is a separate question, expressed as [Confidence] per kind of evidence:
 * a connected TCP port does not prove which service runs on it, and a granted permission does not
 * make an app malicious.
 *
 * A scan that finds nothing is saved too (as a completed run with no findings) when the asset has
 * findings from earlier scans: without it an old finding could never be recognised as fixed. An
 * asset that has never had a finding is not stored just for being clean. Each run records which
 * module produced it ([ScanSources]) and, for port scans, which ports it positively determined
 * ([ScanCoverage]).
 */
object ScanFindingFactory {
    private val riskAssessmentEngine = RiskAssessmentEngine()

    // Confidence by kind of evidence, on the engine's 0..1 scale.
    /** Inferred from metadata only; says little about real risk on its own. */
    private val CONFIDENCE_PRELIMINARY = Confidence.of(0.40)

    /** One direct observation; what it implies (service identity, exploitability) is not proven. */
    private val CONFIDENCE_OBSERVED = Confidence.of(0.70)

    /** The exact condition reported was observed directly in the response or manifest. */
    private val CONFIDENCE_HIGH = Confidence.of(0.90)

    suspend fun saveWebAuditFindings(repository: IntelligenceRepository, report: WebAuditReport) {
        val asset = urlAsset(report.targetUrl)
        val now = Instant.now()
        val findings = mutableListOf<Finding>()
        val evidence = mutableListOf<Evidence>()

        report.checks.forEach { check ->
            if (check.status != WebCheckStatus.FAIL && check.status != WebCheckStatus.WARNING) return@forEach
            if (!check.scored) return@forEach // heuristic/optional observations are not findings
            val severity = when (check.severity) {
                WebAuditSeverity.HIGH -> Severity.HIGH
                WebAuditSeverity.MEDIUM -> Severity.MEDIUM
                WebAuditSeverity.LOW,
                WebAuditSeverity.INFO -> when (check.name) {
                    "HTTPS" -> Severity.HIGH
                    "Content-Security-Policy", "HSTS" -> Severity.MEDIUM
                    else -> Severity.LOW
                }
            }
            val statusLabel = if (check.status == WebCheckStatus.WARNING) "needs review" else "failed"
            val description = buildString {
                append(check.impact)
                append(" Recommended remediation: ")
                append(check.remediation)
                append(" Observed value: ")
                append(check.value)
            }
            val (finding, findingEvidence) = buildFinding(
                assetId = asset.id,
                category = FindingCategory.EXPOSURE,
                title = "${check.name} $statusLabel",
                description = description,
                severity = severity,
                detectedAt = now,
                evidenceSummary = "Website Audit (M12.1) observed this directly for ${report.targetUrl}.",
                confidence = CONFIDENCE_HIGH,
                sourceId = ScanSources.WEB_AUDIT,
            )
            findings += finding
            evidence += findingEvidence
        }

        // A check that was not run (NOT_CHECKED) cannot show that an earlier failure is fixed.
        val complete = report.checks.none { it.status == WebCheckStatus.NOT_CHECKED }
        saveBundle(
            repository, asset, findings, evidence, now,
            source = ScanSources.WEB_AUDIT,
            complete = complete,
        )
    }

    suspend fun savePortScanFindings(repository: IntelligenceRepository, report: PortScanReport) {
        val now = Instant.now()
        report.addresses.forEach { address ->
            val asset = ipAssetOrNull(address.address) ?: return@forEach
            val findings = mutableListOf<Finding>()
            val evidence = mutableListOf<Evidence>()

            address.results.filter { it.state == PortState.OPEN }.forEach { result ->
                val severity = riskForPort(result.definition.port)
                val (finding, findingEvidence) = buildFinding(
                    assetId = asset.id,
                    category = FindingCategory.NETWORK,
                    title = "Open port ${result.definition.port} (${result.definition.service})",
                    description = "A TCP connect scan found port ${result.definition.port} " +
                        "open on ${address.address}. The service name (${result.definition.service}) " +
                        "is the usual one for that port, not something the scan confirmed.",
                    severity = severity,
                    detectedAt = now,
                    evidenceSummary = "Port Scanner (M08) connected successfully to this port.",
                    confidence = CONFIDENCE_OBSERVED,
                    sourceId = ScanSources.PORT_SCANNER,
                )
                findings += finding
                evidence += findingEvidence
            }

            // Only ports that answered (open) or actively refused count as determined; a timeout
            // proves nothing about whether a port is still open.
            val determinedPorts = address.results
                .filter { it.state == PortState.OPEN || it.state == PortState.CLOSED }
                .map { it.definition.port }
            saveBundle(
                repository, asset, findings, evidence, now,
                source = ScanSources.PORT_SCANNER,
                coverage = ScanCoverage.portsSummary(determinedPorts),
            )
        }
    }

    suspend fun saveApkIntelligenceFindings(
        repository: IntelligenceRepository,
        report: com.fperror404.domain.model.ApkIntelligenceReport,
    ) {
        val asset = applicationAsset(report.packageName)
        val now = Instant.now()
        val findings = mutableListOf<Finding>()
        val evidence = mutableListOf<Evidence>()

        report.permissions.filter { it.isDangerous && it.isGranted }.forEach { permission ->
            val (finding, findingEvidence) = buildFinding(
                assetId = asset.id,
                category = FindingCategory.POLICY,
                title = "Dangerous permission granted: ${permission.name.substringAfterLast('.')}",
                description = "${report.appLabel} (${report.packageName}) holds the dangerous permission " +
                    "${permission.name}, which is currently granted.",
                // Permission inventory: a granted camera, location or contacts permission is normal for
                // many apps, and the user may have granted it on purpose. It is listed so it can be
                // reviewed, and it must not raise the risk score by itself.
                severity = Severity.INFORMATIONAL,
                detectedAt = now,
                evidenceSummary = "APK Intelligence (M15) read this from PackageManager for ${report.packageName}.",
                confidence = CONFIDENCE_PRELIMINARY,
                sourceId = ScanSources.APK_INTELLIGENCE,
            )
            findings += finding
            evidence += findingEvidence
        }

        report.exportedComponents.filter { !it.hasPermissionGuard }.forEach { component ->
            val (finding, findingEvidence) = buildFinding(
                assetId = asset.id,
                category = FindingCategory.EXPOSURE,
                title = "Unguarded exported ${component.type.name.lowercase()}: ${component.name.substringAfterLast('.')}",
                description = "${report.appLabel} (${report.packageName}) exports ${component.name} with " +
                    unguardedScope(component) +
                    ", so any other app on the device can reach it. Whether that can actually be " +
                    "abused depends on what the component does; this scan did not test that." +
                    componentNotes(component) + entryPointNote(component),
                severity = exposureSeverity(component, whenReviewable = Severity.MEDIUM),
                detectedAt = now,
                evidenceSummary = "APK Intelligence (M15) read this from PackageManager for ${report.packageName}.",
                confidence = CONFIDENCE_OBSERVED,
                sourceId = ScanSources.APK_INTELLIGENCE,
            )
            findings += finding
            evidence += findingEvidence
        }

        // A "normal" permission is granted to any app that asks, so it barely protects a component.
        report.exportedComponents
            .filter { it.hasPermissionGuard && it.guardStrength == ApkGuardStrength.WEAK_PERMISSION }
            .forEach { component ->
                val (finding, findingEvidence) = buildFinding(
                    assetId = asset.id,
                    category = FindingCategory.EXPOSURE,
                    title = "Weakly protected exported ${component.type.name.lowercase()}: ${component.name.substringAfterLast('.')}",
                    description = "${report.appLabel} (${report.packageName}) exports ${component.name} behind a " +
                        "normal-level permission that any app can request. This scan did not test whether it can be abused." +
                        componentNotes(component) + entryPointNote(component),
                    severity = exposureSeverity(component, whenReviewable = Severity.LOW),
                    detectedAt = now,
                    evidenceSummary = "APK Intelligence (M15) read this from PackageManager for ${report.packageName}.",
                    confidence = CONFIDENCE_OBSERVED,
                    sourceId = ScanSources.APK_INTELLIGENCE,
                )
                findings += finding
                evidence += findingEvidence
            }

        saveBundle(repository, asset, findings, evidence, now, source = ScanSources.APK_INTELLIGENCE)
    }

    /**
     * Exposure is not a vulnerability. Activities and broadcast receivers are exported on purpose in
     * most apps (the launcher screen, deep links, system broadcasts such as boot completed), and this
     * scan does not read intent filters to tell the intended ones apart. They are listed as
     * informational and stay out of the risk score; services and providers keep [whenReviewable].
     */
    internal fun exposureSeverity(
        component: com.fperror404.domain.model.ApkExportedComponent,
        whenReviewable: Severity,
    ): Severity = when (component.type) {
        com.fperror404.domain.model.ApkComponentType.ACTIVITY,
        com.fperror404.domain.model.ApkComponentType.RECEIVER,
        -> Severity.INFORMATIONAL
        com.fperror404.domain.model.ApkComponentType.SERVICE,
        com.fperror404.domain.model.ApkComponentType.PROVIDER,
        -> whenReviewable
    }

    private fun entryPointNote(component: com.fperror404.domain.model.ApkExportedComponent): String =
        if (exposureSeverity(component, Severity.LOW) == Severity.INFORMATIONAL) {
            " Activities and receivers are often exported on purpose (launcher screen, deep links, " +
                "system broadcasts), so this is listed for review and does not raise the risk score."
        } else {
            ""
        }

    /** Caveats the scan saw but did not evaluate (provider path permissions, URI grants). */
    private fun componentNotes(component: com.fperror404.domain.model.ApkExportedComponent): String =
        if (component.notes.isEmpty()) "" else " Note: " + component.notes.joinToString(" ")

    private fun unguardedScope(component: com.fperror404.domain.model.ApkExportedComponent): String =
        if (component.unguardedOperations.isEmpty()) {
            "no `android:permission` guard"
        } else {
            "no permission guard for ${component.unguardedOperations.joinToString(" and ")} access"
        }

    suspend fun saveNetworkHostFindings(repository: IntelligenceRepository, host: NetworkHost) {
        val asset = ipAssetOrNull(host.ipAddress) ?: return
        val now = Instant.now()
        val findings = mutableListOf<Finding>()
        val evidence = mutableListOf<Evidence>()

        host.openPorts.forEach { port ->
            val (finding, findingEvidence) = buildFinding(
                assetId = asset.id,
                category = FindingCategory.NETWORK,
                title = "Open port ${port.port} (${port.serviceName}) on local network",
                description = "Network Recon (M14) found port ${port.port} open on ${host.ipAddress}, " +
                    "a device on your local network. The service name (${port.serviceName}) is the " +
                    "usual one for that port, not something the scan confirmed.",
                severity = riskForPort(port.port),
                detectedAt = now,
                evidenceSummary = "Network Recon (M14) connected successfully to this port.",
                confidence = CONFIDENCE_OBSERVED,
                sourceId = ScanSources.NETWORK_RECON,
            )
            findings += finding
            evidence += findingEvidence
        }

        val determinedPorts = host.openPorts.map { it.port } + host.verifiedClosedPorts
        saveBundle(
            repository, asset, findings, evidence, now,
            source = ScanSources.NETWORK_RECON,
            coverage = ScanCoverage.portsSummary(determinedPorts),
        )
    }

    // A completed TCP connect shows exposure, not a vulnerability: score only ports worth reviewing.
    private fun riskForPort(port: Int): Severity = when (port) {
        23, 21, 3389, 445 -> Severity.MEDIUM // cleartext or frequently attacked services
        else -> Severity.INFORMATIONAL
    }

    private fun buildFinding(
        assetId: String,
        category: FindingCategory,
        title: String,
        description: String,
        severity: Severity,
        detectedAt: Instant,
        evidenceSummary: String,
        confidence: Confidence,
        sourceId: String,
    ): Pair<Finding, Evidence> {
        val findingId = UUID.randomUUID().toString()
        val evidenceId = UUID.randomUUID().toString()
        val evidence = Evidence(
            id = evidenceId,
            findingId = findingId,
            sourceId = sourceId,
            type = EvidenceType.LOCAL_ANALYSIS,
            summary = evidenceSummary,
            observedAt = detectedAt,
            validationStatus = ValidationStatus.VALIDATED,
        )
        val finding = Finding(
            id = findingId,
            assetId = assetId,
            category = category,
            title = title,
            description = description,
            severity = severity,
            confidence = confidence,
            evidenceIds = setOf(evidenceId),
            detectedAt = detectedAt,
        )
        return finding to evidence
    }

    /**
     * Persists one scan run. A run that found nothing is kept only where it can resolve
     * something (the asset already has findings); it is what lets an earlier finding be recognised
     * as fixed. [complete] is false when the scan could not check everything, so its silence is
     * never read as "resolved".
     */
    private suspend fun saveBundle(
        repository: IntelligenceRepository,
        asset: AssetReference,
        findings: List<Finding>,
        evidence: List<Evidence>,
        now: Instant,
        source: String,
        coverage: String? = null,
        complete: Boolean = true,
    ) {
        val existing = repository.findAsset(asset.type, asset.normalizedValue)
        if (findings.isEmpty()) {
            // A clean scan of something that never had a finding has nothing to resolve.
            if (existing == null || repository.observeFindings(existing.id).first().isEmpty()) return
        }
        val saved = existing ?: repository.saveAsset(asset)

        val scanRunId = UUID.randomUUID().toString()
        val scanRun = ScanRun(
            id = scanRunId,
            assetId = saved.id,
            status = if (complete) ScanStatus.COMPLETED else ScanStatus.PARTIAL,
            startedAt = now,
            finishedAt = now,
        )
        val providerResult = ProviderResult(
            id = UUID.randomUUID().toString(),
            scanRunId = scanRunId,
            providerId = source,
            status = if (complete) ProviderExecutionStatus.SUCCESS else ProviderExecutionStatus.PARTIAL,
            observedAt = now,
            summary = coverage,
        )
        val findingsForAsset = findings.map { it.copy(assetId = saved.id) }
        val riskAssessment = if (findingsForAsset.isEmpty()) {
            null
        } else {
            riskAssessmentEngine.assess(
                assessmentId = UUID.randomUUID().toString(),
                assetId = saved.id,
                findings = findingsForAsset,
                evidence = evidence,
                assessedAt = now,
            )
        }
        val bundle = ScanResultBundle(
            asset = saved,
            scanRun = scanRun,
            providerResults = listOf(providerResult),
            findings = findingsForAsset,
            evidence = evidence,
            riskAssessment = riskAssessment,
        )
        repository.saveScanResult(bundle)
    }

    private fun urlAsset(rawUrl: String): AssetReference = AssetReference(
        id = UUID.randomUUID().toString(),
        type = AssetType.URL,
        value = rawUrl,
        normalizedValue = rawUrl,
    )

    private fun applicationAsset(packageName: String): AssetReference = AssetReference(
        id = UUID.randomUUID().toString(),
        type = AssetType.APPLICATION,
        value = packageName,
        normalizedValue = packageName,
    )

    /** Null for anything that is not a bare IPv4/IPv6 literal (a resolved DNS name, say). */
    private fun ipAssetOrNull(value: String): AssetReference? {
        val result = com.fperror404.domain.model.ip.IpAddressValidator.validate(value)
        if (result !is com.fperror404.domain.model.ip.IpValidationResult.Valid) return null
        return AssetReference.ip(id = UUID.randomUUID().toString(), input = value)
    }
}
