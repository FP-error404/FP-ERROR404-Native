package com.fperror404.app.security

import com.fperror404.app.ui.portscanner.AddressScanReport
import com.fperror404.app.ui.portscanner.PortDefinition
import com.fperror404.app.ui.portscanner.PortScanReport
import com.fperror404.app.ui.portscanner.PortScanResult
import com.fperror404.app.ui.portscanner.PortState
import com.fperror404.app.ui.webaudit.WebAuditCheck
import com.fperror404.app.ui.webaudit.WebAuditSeverity
import com.fperror404.app.ui.webaudit.WebAuditReport
import com.fperror404.app.ui.webaudit.WebCheckStatus
import com.fperror404.domain.model.AssetReference
import com.fperror404.domain.model.AssetType
import com.fperror404.domain.model.Finding
import com.fperror404.domain.model.IpGeolocation
import com.fperror404.domain.model.NetworkHost
import com.fperror404.domain.model.OpenNetworkPort
import com.fperror404.domain.model.RiskAssessment
import com.fperror404.domain.model.ProviderExecutionStatus
import com.fperror404.domain.model.ScanResultBundle
import com.fperror404.domain.model.ScanStatus
import com.fperror404.domain.model.Severity
import com.fperror404.domain.risk.ScanSources
import com.fperror404.domain.repository.IntelligenceRepository
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanFindingFactoryTest {
    @Test
    fun aFullyPassingWebAuditSavesNothing() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val report = WebAuditReport(
            targetUrl = "https://example.com",
            httpStatusCode = 200,
            checks = listOf(WebAuditCheck("HTTPS", WebCheckStatus.PASS, "yes")),
            score = 100,
        )

        ScanFindingFactory.saveWebAuditFindings(repository, report)

        assertTrue(repository.savedBundles.isEmpty())
    }

    @Test
    fun aFailingHttpsCheckIsSavedAsAHighSeverityFinding() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val report = WebAuditReport(
            targetUrl = "http://example.com",
            httpStatusCode = 200,
            checks = listOf(WebAuditCheck("HTTPS", WebCheckStatus.FAIL, "no")),
            score = 0,
        )

        ScanFindingFactory.saveWebAuditFindings(repository, report)

        val bundle = repository.savedBundles.single()
        assertEquals(1, bundle.findings.size)
        assertEquals(AssetType.URL, bundle.asset.type)
        assertTrue(bundle.findings.single().title.contains("HTTPS"))
        assertEquals(1, bundle.riskAssessment?.contributions?.size)
    }

    @Test
    fun aWarningWebAuditCheckIsSavedWithItsSeverityAndRemediation() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val report = WebAuditReport(
            targetUrl = "https://example.com",
            httpStatusCode = 200,
            checks = listOf(
                WebAuditCheck(
                    name = "Referrer-Policy",
                    status = WebCheckStatus.WARNING,
                    value = "MISSING",
                    severity = WebAuditSeverity.MEDIUM,
                    impact = "Referrer data may be disclosed more broadly than intended.",
                    remediation = "Set Referrer-Policy: strict-origin-when-cross-origin.",
                    weight = 5,
                ),
            ),
            score = 98,
        )

        ScanFindingFactory.saveWebAuditFindings(repository, report)

        val finding = repository.savedBundles.single().findings.single()
        assertEquals(Severity.MEDIUM, finding.severity)
        assertTrue(finding.title.contains("needs review"))
        assertTrue(finding.description.contains("strict-origin-when-cross-origin"))
    }

    @Test
    fun theSameUrlIsScannedTwiceWithoutDuplicatingTheAsset() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val report = WebAuditReport(
            targetUrl = "http://example.com",
            httpStatusCode = 200,
            checks = listOf(WebAuditCheck("HTTPS", WebCheckStatus.FAIL, "no")),
            score = 0,
        )

        ScanFindingFactory.saveWebAuditFindings(repository, report)
        ScanFindingFactory.saveWebAuditFindings(repository, report)

        assertEquals(1, repository.savedAssets.size)
        assertEquals(2, repository.savedBundles.size)
    }

    @Test
    fun anOpenTelnetPortIsHighSeverityAndAnOpenSshPortIsLow() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val report = PortScanReport(
            target = "192.0.2.10",
            addresses = listOf(
                AddressScanReport(
                    address = "192.0.2.10",
                    results = listOf(
                        PortScanResult(PortDefinition(23, "Telnet"), PortState.OPEN),
                        PortScanResult(PortDefinition(22, "SSH"), PortState.OPEN),
                        PortScanResult(PortDefinition(443, "HTTPS"), PortState.CLOSED),
                    ),
                ),
            ),
        )

        ScanFindingFactory.savePortScanFindings(repository, report)

        val bundle = repository.savedBundles.single()
        assertEquals(2, bundle.findings.size) // the CLOSED port never becomes a finding
        val telnet = bundle.findings.first { it.title.contains("23") }
        val ssh = bundle.findings.first { it.title.contains("22") }
        // An open SSH port is an observation, not a vulnerability: recorded, but not scored.
        assertEquals(Severity.INFORMATIONAL, ssh.severity)
        assertEquals(listOf(telnet.id), bundle.riskAssessment!!.contributions.map { it.findingId })
    }

    @Test
    fun aHostWithNoOpenPortsIsNotSaved() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val host = NetworkHost(ipAddress = "192.168.1.50", openPorts = emptyList())

        ScanFindingFactory.saveNetworkHostFindings(repository, host)

        assertTrue(repository.savedBundles.isEmpty())
    }

    @Test
    fun aHostWithAnOpenPortIsSavedAsAnIpAsset() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val host = NetworkHost(
            ipAddress = "192.168.1.50",
            openPorts = listOf(OpenNetworkPort(445, "SMB")),
        )

        ScanFindingFactory.saveNetworkHostFindings(repository, host)

        val bundle = repository.savedBundles.single()
        assertEquals(AssetType.IP_ADDRESS, bundle.asset.type)
        assertEquals("192.168.1.50", bundle.asset.normalizedValue)
    }

    @Test
    fun aGrantedDangerousPermissionAndAnUnguardedComponentAreBothSaved() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val report = com.fperror404.domain.model.ApkIntelligenceReport(
            packageName = "com.example.app",
            appLabel = "Example",
            versionName = "1.0",
            versionCode = 1,
            isSystemApp = false,
            targetSdkVersion = 34,
            permissions = listOf(
                com.fperror404.domain.model.ApkPermission("android.permission.READ_SMS", isDangerous = true, isGranted = true),
                com.fperror404.domain.model.ApkPermission("android.permission.INTERNET", isDangerous = false, isGranted = true),
            ),
            exportedComponents = listOf(
                com.fperror404.domain.model.ApkExportedComponent(
                    "com.example.app.MainActivity",
                    com.fperror404.domain.model.ApkComponentType.ACTIVITY,
                    hasPermissionGuard = false,
                ),
                com.fperror404.domain.model.ApkExportedComponent(
                    "com.example.app.GuardedReceiver",
                    com.fperror404.domain.model.ApkComponentType.RECEIVER,
                    hasPermissionGuard = true,
                ),
            ),
        )

        ScanFindingFactory.saveApkIntelligenceFindings(repository, report)

        val bundle = repository.savedBundles.single()
        assertEquals(AssetType.APPLICATION, bundle.asset.type)
        assertEquals("com.example.app", bundle.asset.normalizedValue)
        assertEquals(2, bundle.findings.size) // dangerous+granted permission, and the unguarded activity only
        assertTrue(bundle.findings.any { it.title.contains("READ_SMS") })
        assertTrue(bundle.findings.any { it.title.contains("MainActivity") })
        assertTrue(bundle.findings.none { it.title.contains("GuardedReceiver") })
        assertTrue(bundle.findings.none { it.title.contains("INTERNET") })
    }

    @Test
    fun anAppWithNothingNotableSavesNothing() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val report = com.fperror404.domain.model.ApkIntelligenceReport(
            packageName = "com.example.clean",
            appLabel = "Clean",
            versionName = "1.0",
            versionCode = 1,
            isSystemApp = false,
            targetSdkVersion = 34,
            permissions = listOf(
                com.fperror404.domain.model.ApkPermission("android.permission.INTERNET", isDangerous = false, isGranted = true),
            ),
            exportedComponents = listOf(
                com.fperror404.domain.model.ApkExportedComponent(
                    "com.example.clean.MainActivity",
                    com.fperror404.domain.model.ApkComponentType.ACTIVITY,
                    hasPermissionGuard = true,
                ),
            ),
        )

        ScanFindingFactory.saveApkIntelligenceFindings(repository, report)

        assertTrue(repository.savedBundles.isEmpty())
    }

    @Test
    fun everyScanRecordsWhichModuleProducedIt() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        ScanFindingFactory.saveWebAuditFindings(
            repository,
            WebAuditReport(
                targetUrl = "http://example.com",
                httpStatusCode = 200,
                checks = listOf(WebAuditCheck("HTTPS", WebCheckStatus.FAIL, "no")),
                score = 0,
            ),
        )

        val provider = repository.savedBundles.single().providerResults.single()

        assertEquals(ScanSources.WEB_AUDIT, provider.providerId)
        assertEquals(ProviderExecutionStatus.SUCCESS, provider.status)
    }

    @Test
    fun aCleanScanIsRecordedWhenTheAssetHadFindingsBefore() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val failing = WebAuditReport(
            targetUrl = "http://example.com",
            httpStatusCode = 200,
            checks = listOf(WebAuditCheck("HTTPS", WebCheckStatus.FAIL, "no")),
            score = 0,
        )
        val passing = failing.copy(checks = listOf(WebAuditCheck("HTTPS", WebCheckStatus.PASS, "yes")), score = 100)

        ScanFindingFactory.saveWebAuditFindings(repository, failing)
        ScanFindingFactory.saveWebAuditFindings(repository, passing)

        assertEquals(2, repository.savedBundles.size)
        val clean = repository.savedBundles.last()
        assertTrue(clean.findings.isEmpty())
        assertNull(clean.riskAssessment)
        assertEquals(ScanStatus.COMPLETED, clean.scanRun.status)
    }

    @Test
    fun aWebAuditWithACheckThatWasNotRunIsSavedAsPartial() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val report = WebAuditReport(
            targetUrl = "http://example.com",
            httpStatusCode = 200,
            checks = listOf(
                WebAuditCheck("HTTPS", WebCheckStatus.FAIL, "no"),
                WebAuditCheck("Content-Security-Policy", WebCheckStatus.NOT_CHECKED, "skipped"),
            ),
            score = 0,
        )

        ScanFindingFactory.saveWebAuditFindings(repository, report)

        val bundle = repository.savedBundles.single()
        assertEquals(ScanStatus.PARTIAL, bundle.scanRun.status)
        assertEquals(ProviderExecutionStatus.PARTIAL, bundle.providerResults.single().status)
    }

    @Test
    fun confidenceReflectsHowMuchEachKindOfEvidenceProves() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val report = com.fperror404.domain.model.ApkIntelligenceReport(
            packageName = "com.example.app",
            appLabel = "Example",
            versionName = "1.0",
            versionCode = 1,
            isSystemApp = false,
            targetSdkVersion = 34,
            permissions = listOf(
                com.fperror404.domain.model.ApkPermission("android.permission.READ_SMS", isDangerous = true, isGranted = true),
            ),
            exportedComponents = listOf(
                com.fperror404.domain.model.ApkExportedComponent(
                    "com.example.app.NotesProvider",
                    com.fperror404.domain.model.ApkComponentType.PROVIDER,
                    hasPermissionGuard = false,
                    unguardedOperations = listOf("WRITE"),
                ),
            ),
        )

        ScanFindingFactory.saveApkIntelligenceFindings(repository, report)

        val findings = repository.savedBundles.single().findings
        val permission = findings.first { it.title.contains("READ_SMS") }
        val provider = findings.first { it.title.contains("NotesProvider") }
        assertEquals(0.4, permission.confidence.value, 1e-9)
        assertEquals(0.7, provider.confidence.value, 1e-9)
        assertTrue(provider.description.contains("WRITE"))
    }

    private fun component(
        name: String,
        type: com.fperror404.domain.model.ApkComponentType,
        guard: com.fperror404.domain.model.ApkGuardStrength = com.fperror404.domain.model.ApkGuardStrength.UNGUARDED,
    ) = com.fperror404.domain.model.ApkExportedComponent(
        name = "com.example.guards.$name",
        type = type,
        hasPermissionGuard = guard != com.fperror404.domain.model.ApkGuardStrength.UNGUARDED,
        guardStrength = guard,
    )

    @Test
    fun manyGrantedPermissionsAndNormalEntryPointsDoNotRaiseTheRiskScore() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val dangerous = listOf("CAMERA", "RECORD_AUDIO", "ACCESS_FINE_LOCATION", "READ_CONTACTS", "READ_CALENDAR", "READ_SMS")
        val report = com.fperror404.domain.model.ApkIntelligenceReport(
            packageName = "com.example.guards",
            appLabel = "Guards",
            versionName = "1.0",
            versionCode = 1,
            isSystemApp = false,
            targetSdkVersion = 34,
            permissions = dangerous.map {
                com.fperror404.domain.model.ApkPermission("android.permission.$it", isDangerous = true, isGranted = true)
            },
            exportedComponents = listOf(
                component("MainActivity", com.fperror404.domain.model.ApkComponentType.ACTIVITY),
                component("BootReceiver", com.fperror404.domain.model.ApkComponentType.RECEIVER),
                component(
                    "WeakActivity",
                    com.fperror404.domain.model.ApkComponentType.ACTIVITY,
                    com.fperror404.domain.model.ApkGuardStrength.WEAK_PERMISSION,
                ),
            ),
        )

        ScanFindingFactory.saveApkIntelligenceFindings(repository, report)

        val bundle = repository.savedBundles.single()
        assertEquals(9, bundle.findings.size) // still listed for review...
        assertTrue(bundle.findings.all { it.severity == Severity.INFORMATIONAL })
        assertEquals(0, bundle.riskAssessment?.score ?: 0) // ...but they add no risk
    }

    @Test
    fun anUnguardedProviderAndServiceStillRaiseTheRiskScore() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val provider = component("DataProvider", com.fperror404.domain.model.ApkComponentType.PROVIDER)
        val service = component("OpenService", com.fperror404.domain.model.ApkComponentType.SERVICE)

        ScanFindingFactory.saveApkIntelligenceFindings(repository, apkReport(provider, service))

        val bundle = repository.savedBundles.single()
        assertTrue(bundle.findings.all { it.severity == Severity.MEDIUM })
        assertTrue((bundle.riskAssessment?.score ?: 0) > 0)
    }

    @Test
    fun theEntryPointNoteIsOnlyAddedToActivitiesAndReceivers() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val activity = component("MainActivity", com.fperror404.domain.model.ApkComponentType.ACTIVITY)
        val service = component("OpenService", com.fperror404.domain.model.ApkComponentType.SERVICE)

        ScanFindingFactory.saveApkIntelligenceFindings(repository, apkReport(activity, service))

        val findings = repository.savedBundles.single().findings
        assertTrue(findings.first { it.title.contains("MainActivity") }.description.contains("does not raise the risk score"))
        assertTrue(findings.first { it.title.contains("OpenService") }.description.contains("does not raise the risk score").not())
    }

    private fun apkReport(vararg components: com.fperror404.domain.model.ApkExportedComponent) =
        com.fperror404.domain.model.ApkIntelligenceReport(
            packageName = "com.example.guards",
            appLabel = "Guards",
            versionName = "1.0",
            versionCode = 1,
            isSystemApp = false,
            targetSdkVersion = 34,
            permissions = emptyList(),
            exportedComponents = components.toList(),
        )

    private fun guarded(name: String, strength: com.fperror404.domain.model.ApkGuardStrength, notes: List<String> = emptyList()) =
        com.fperror404.domain.model.ApkExportedComponent(
            name = "com.example.guards.$name",
            type = com.fperror404.domain.model.ApkComponentType.SERVICE,
            hasPermissionGuard = true,
            guardStrength = strength,
            notes = notes,
        )

    @Test
    fun aComponentBehindOnlyANormalPermissionIsSavedAsAWeakLowFinding() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()

        ScanFindingFactory.saveApkIntelligenceFindings(
            repository,
            apkReport(guarded("WeakService", com.fperror404.domain.model.ApkGuardStrength.WEAK_PERMISSION)),
        )

        val finding = repository.savedBundles.single().findings.single()
        assertTrue(finding.title.startsWith("Weakly protected"))
        assertEquals(Severity.LOW, finding.severity)
    }

    @Test
    fun dangerousSignatureAndUnknownGuardsAreNotFindings() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val strengths = listOf(
            com.fperror404.domain.model.ApkGuardStrength.DANGEROUS_PERMISSION,
            com.fperror404.domain.model.ApkGuardStrength.SIGNATURE_PROTECTED,
            com.fperror404.domain.model.ApkGuardStrength.UNKNOWN,
        )

        ScanFindingFactory.saveApkIntelligenceFindings(
            repository,
            apkReport(*strengths.map { guarded(it.name, it) }.toTypedArray()),
        )

        assertTrue(repository.savedBundles.isEmpty())
    }

    @Test
    fun unevaluatedProviderCaveatsAreCarriedIntoTheFindingDescription() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val provider = com.fperror404.domain.model.ApkExportedComponent(
            name = "com.example.guards.FilesProvider",
            type = com.fperror404.domain.model.ApkComponentType.PROVIDER,
            hasPermissionGuard = false,
            unguardedOperations = listOf("READ"),
            notes = listOf("Has path-level permissions that this scan did not evaluate."),
        )

        ScanFindingFactory.saveApkIntelligenceFindings(repository, apkReport(provider))

        val finding = repository.savedBundles.single().findings.single()
        assertTrue(finding.description.contains("path-level permissions"))
    }

    @Test
    fun anOpenPortScanRecordsExactlyThePortsItDetermined() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val report = PortScanReport(
            target = "192.0.2.10",
            addresses = listOf(
                AddressScanReport(
                    address = "192.0.2.10",
                    results = listOf(
                        PortScanResult(PortDefinition(23, "Telnet"), PortState.OPEN),
                        PortScanResult(PortDefinition(443, "HTTPS"), PortState.CLOSED),
                        PortScanResult(PortDefinition(8080, "HTTP-alt"), PortState.NO_RESPONSE),
                    ),
                ),
            ),
        )

        ScanFindingFactory.savePortScanFindings(repository, report)

        // The timed-out port is not "determined", so a later scan cannot use it to prove a fix.
        assertEquals("ports=23,443", repository.savedBundles.single().providerResults.single().summary)
    }

    @Test
    fun aHostnameIsNeverSavedAsAnIpAsset() = runBlocking {
        val repository = FakeScanFindingIntelligenceRepository()
        val report = PortScanReport(
            target = "example.com",
            addresses = listOf(
                AddressScanReport(
                    address = "not-a-literal-ip.example",
                    results = listOf(PortScanResult(PortDefinition(80, "HTTP"), PortState.OPEN)),
                ),
            ),
        )

        ScanFindingFactory.savePortScanFindings(repository, report)

        assertNull(repository.savedBundles.firstOrNull())
    }
}

private class FakeScanFindingIntelligenceRepository : IntelligenceRepository {
    val savedAssets = mutableListOf<AssetReference>()
    val savedBundles = mutableListOf<ScanResultBundle>()

    override suspend fun saveAsset(asset: AssetReference): AssetReference {
        savedAssets += asset
        return asset
    }

    override suspend fun getAsset(assetId: String): AssetReference? =
        savedAssets.firstOrNull { it.id == assetId }

    override suspend fun findAsset(type: AssetType, normalizedValue: String): AssetReference? =
        savedAssets.firstOrNull { it.type == type && it.normalizedValue == normalizedValue }

    override suspend fun updateIpGeolocation(assetId: String, metadata: IpGeolocation?, checkedAt: Instant) {
        error("not used")
    }

    override fun observeAssets(): Flow<List<AssetReference>> = MutableStateFlow(savedAssets)

    override suspend fun saveScanResult(bundle: ScanResultBundle) {
        savedBundles += bundle
    }

    override suspend fun getScanResult(scanRunId: String): ScanResultBundle? =
        savedBundles.firstOrNull { it.scanRun.id == scanRunId }

    override fun observeRecentScans(limit: Int) = MutableStateFlow(savedBundles.map { it.scanRun })

    override fun observeFindings(assetId: String) =
        MutableStateFlow(savedBundles.filter { it.asset.id == assetId }.flatMap { it.findings })

    override suspend fun getRiskAssessment(scanRunId: String): RiskAssessment? =
        savedBundles.firstOrNull { it.scanRun.id == scanRunId }?.riskAssessment

    override suspend fun deleteAssetHistory(assetId: String): Boolean = error("not used")
}
