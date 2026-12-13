package com.fperror404.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fperror404.data.local.FPError404Database
import com.fperror404.data.local.entity.AssetEntity
import com.fperror404.data.local.entity.EvidenceEntity
import com.fperror404.domain.model.AssetReference
import com.fperror404.domain.model.Confidence
import com.fperror404.domain.model.Evidence
import com.fperror404.domain.model.EvidenceType
import com.fperror404.domain.model.Finding
import com.fperror404.domain.model.FindingCategory
import com.fperror404.domain.model.IpGeolocation
import com.fperror404.domain.model.IpLookupStatus
import com.fperror404.domain.model.ProviderExecutionStatus
import com.fperror404.domain.model.ProviderResult
import com.fperror404.domain.model.ScanResultBundle
import com.fperror404.domain.model.ScanRun
import com.fperror404.domain.model.ScanStatus
import com.fperror404.domain.model.Severity
import com.fperror404.domain.model.ValidationStatus
import com.fperror404.domain.risk.RiskAssessmentEngine
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomIntelligenceRepositoryTest {
    private val baseTime = Instant.parse("2026-12-12T04:00:00.123456789Z")
    private val fixedClock = Clock.fixed(baseTime, ZoneOffset.UTC)
    private lateinit var database: FPError404Database
    private lateinit var repository: RoomIntelligenceRepository

    @Before
    fun createInMemoryDatabase() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            FPError404Database::class.java,
        )
            .allowMainThreadQueries()
            .build()
        repository = RoomIntelligenceRepository(database, fixedClock)
    }

    @After
    fun closeDatabase() {
        if (::database.isInitialized) database.close()
    }

    @Test
    fun saveAsset_roundTripsAndFindsCanonicalIp() = runBlocking {
        val asset = AssetReference.ip("asset-ip", "2001:0DB8:0:0:0:0:0:1")

        val saved = repository.saveAsset(asset)
        val byId = repository.getAsset("asset-ip")
        val byNormalized = repository.findAsset(AssetReference.ip("other", "2001:db8::1").type, "2001:db8::1")

        assertEquals("2001:db8::1", saved.normalizedValue)
        assertEquals(asset, byId)
        assertEquals(asset, byNormalized)
    }

    @Test
    fun updateIpGeolocation_roundTripsProviderMetadata() = runBlocking {
        val asset = AssetReference.ip("asset-geo", "8.8.8.8")
        val checkedAt = baseTime.plusSeconds(42)
        val metadata = IpGeolocation(
            country = "United States",
            city = "San Jose",
            isp = "Google LLC",
            timezone = "America/Los_Angeles",
        )

        repository.saveAsset(asset)
        repository.updateIpGeolocation(asset.id, metadata, checkedAt)

        val stored = repository.getAsset(asset.id)!!
        assertEquals(metadata, stored.ipGeolocation)
        assertEquals(IpLookupStatus.SUCCESS, stored.ipLookupStatus)
        assertEquals(checkedAt.toEpochMilli(), stored.ipLookupAt!!.toEpochMilli())
        assertEquals(metadata, repository.observeAssets().first().single().ipGeolocation)
    }

    @Test
    fun updateIpGeolocation_nullResultMarksLookupUnavailable() = runBlocking {
        val asset = AssetReference.ip("asset-offline", "1.1.1.1")
        val checkedAt = baseTime.plusSeconds(60)
        repository.saveAsset(asset)

        repository.updateIpGeolocation(asset.id, metadata = null, checkedAt = checkedAt)

        val stored = repository.getAsset(asset.id)!!
        assertNull(stored.ipGeolocation)
        assertEquals(IpLookupStatus.UNAVAILABLE, stored.ipLookupStatus)
        assertEquals(checkedAt.toEpochMilli(), stored.ipLookupAt!!.toEpochMilli())
    }

    @Test
    fun assetUniqueIndex_enforcesTypeAndNormalizedValueInSqlite() = runBlocking {
        val first = AssetEntity(
            id = "db-asset-one",
            type = "IP_ADDRESS",
            value = "192.0.2.50",
            normalizedValue = "192.0.2.50",
            createdAtEpochMillis = fixedClock.millis(),
            updatedAtEpochMillis = fixedClock.millis(),
        )
        val duplicate = first.copy(
            id = "db-asset-two",
            value = "192.0.2.50",
        )

        assertTrue(database.assetDao().insertIgnore(first) > 0L)
        assertEquals(-1L, database.assetDao().insertIgnore(duplicate))
    }

    @Test
    fun saveAsset_rejectsSecondIdForSameNormalizedAsset() = runBlocking {
        repository.saveAsset(AssetReference.ip("asset-one", "192.0.2.10"))

        val failure = runCatching {
            repository.saveAsset(AssetReference.ip("asset-two", "192.0.2.10"))
        }.exceptionOrNull()

        assertTrue(failure is DuplicateNormalizedAssetException)
        assertEquals("asset-one", (failure as DuplicateNormalizedAssetException).existingAssetId)
    }

    @Test
    fun saveAsset_rejectsIdReuseForDifferentAssetIdentity() = runBlocking {
        repository.saveAsset(AssetReference.ip("same-id", "192.0.2.11"))

        val failure = runCatching {
            repository.saveAsset(AssetReference.ip("same-id", "192.0.2.12"))
        }.exceptionOrNull()

        assertTrue(failure is AssetIdentityConflictException)
    }

    @Test
    fun saveScanResult_roundTripsAllM02ModelsAndM03Records() = runBlocking {
        val bundle = sampleBundle(suffix = "roundtrip")

        repository.saveScanResult(bundle)
        val loaded = repository.getScanResult(bundle.scanRun.id)

        assertNotNull(loaded)
        assertEquals(bundle, loaded)
        assertEquals(bundle.riskAssessment, repository.getRiskAssessment(bundle.scanRun.id))
        assertEquals(123_456_789, loaded!!.scanRun.startedAt.nano)
        assertEquals(baseTime.plusNanos(987_654_321).nano, loaded.evidence.first().observedAt.nano)
    }

    @Test
    fun saveScanResult_isAtomicWhenChildInsertFails() = runBlocking {
        val first = sampleBundle(
            suffix = "first",
            providerResultId = "provider-result-collision",
        )
        repository.saveScanResult(first)

        val second = sampleBundle(
            suffix = "second",
            assetId = "asset-second",
            providerResultId = "provider-result-collision",
        )
        val failure = runCatching { repository.saveScanResult(second) }.exceptionOrNull()

        assertNotNull("The duplicate provider result primary key must fail.", failure)
        assertNull("Asset insert must roll back with the scan transaction.", repository.getAsset("asset-second"))
        assertNull("Scan run insert must roll back with the scan transaction.", repository.getScanResult("scan-second"))
        assertNotNull(repository.getAsset("asset-first"))
        assertNotNull(repository.getScanResult("scan-first"))
    }

    @Test
    fun observeRecentScans_emitsNewestFirst() = runBlocking {
        val older = sampleBundle("older", startedAt = baseTime)
        val newer = sampleBundle("newer", assetId = "asset-newer", startedAt = baseTime.plusSeconds(30))

        repository.saveScanResult(older)
        repository.saveScanResult(newer)
        val recent = repository.observeRecentScans(limit = 10).first()

        assertEquals(listOf("scan-newer", "scan-older"), recent.map { it.id })
    }

    @Test
    fun observeFindings_restoresEvidenceIdReferences() = runBlocking {
        val bundle = sampleBundle("findings")
        repository.saveScanResult(bundle)

        val findings = repository.observeFindings(bundle.asset.id).first()

        assertEquals(2, findings.size)
        assertEquals(setOf("evidence-findings"), findings.first { it.id == "finding-findings" }.evidenceIds)
        assertEquals(setOf("evidence-unverified-findings"), findings.first { it.id == "finding-unverified-findings" }.evidenceIds)
    }

    @Test
    fun deleteAssetHistory_cascadesAcrossScanFindingAndEvidenceTables() = runBlocking {
        val bundle = sampleBundle("cascade")
        repository.saveScanResult(bundle)

        assertTrue(repository.deleteAssetHistory(bundle.asset.id))
        assertFalse(repository.deleteAssetHistory(bundle.asset.id))
        assertNull(repository.getAsset(bundle.asset.id))
        assertNull(repository.getScanResult(bundle.scanRun.id))
        assertTrue(repository.observeFindings(bundle.asset.id).first().isEmpty())
    }

    @Test
    fun foreignKey_rejectsEvidenceForUnknownFinding() = runBlocking {
        val invalidEvidence = EvidenceEntity(
            id = "orphan-evidence",
            findingId = "missing-finding",
            sourceId = "test",
            type = EvidenceType.LOCAL_ANALYSIS.name,
            summary = "Orphan record for FK test",
            observedAtEpochSecond = baseTime.epochSecond,
            observedAtNano = baseTime.nano,
            validationStatus = ValidationStatus.VALIDATED.name,
            rawReference = null,
        )

        val failure = runCatching { database.evidenceDao().insert(invalidEvidence) }.exceptionOrNull()
        assertNotNull("SQLite foreign key constraint must reject orphan evidence.", failure)
    }

    @Test
    fun observeAssets_emitsPersistedAsset() = runBlocking {
        val asset = AssetReference.ip("asset-flow", "198.51.100.14")
        repository.saveAsset(asset)

        assertEquals(listOf(asset), repository.observeAssets().first())
    }

    @Test
    fun observeRecentScans_rejectsNonPositiveLimit() {
        val failure = runCatching { repository.observeRecentScans(0) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }

    private fun sampleBundle(
        suffix: String,
        assetId: String = "asset-$suffix",
        providerResultId: String = "provider-result-$suffix",
        startedAt: Instant = baseTime,
    ): ScanResultBundle {
        val asset = AssetReference.ip(assetId, "203.0.113.${suffixIpOctet(suffix)}")
        val finding = Finding(
            id = "finding-$suffix",
            assetId = asset.id,
            category = FindingCategory.REPUTATION,
            title = "Reputation signal",
            description = "Validated local test finding.",
            severity = Severity.HIGH,
            confidence = Confidence.of(0.8),
            evidenceIds = setOf("evidence-$suffix"),
            detectedAt = startedAt.plusNanos(123),
        )
        val unverifiedFinding = Finding(
            id = "finding-unverified-$suffix",
            assetId = asset.id,
            category = FindingCategory.NETWORK,
            title = "Unverified signal",
            description = "This evidence must not contribute to risk.",
            severity = Severity.MEDIUM,
            confidence = Confidence.of(0.5),
            evidenceIds = setOf("evidence-unverified-$suffix"),
            detectedAt = startedAt.plusNanos(456),
        )
        val evidence = listOf(
            Evidence(
                id = "evidence-$suffix",
                findingId = finding.id,
                sourceId = "local-validator",
                type = EvidenceType.LOCAL_ANALYSIS,
                summary = "Validated local evidence.",
                observedAt = startedAt.plusNanos(987_654_321),
                validationStatus = ValidationStatus.VALIDATED,
                rawReference = "local://validation/$suffix",
            ),
            Evidence(
                id = "evidence-unverified-$suffix",
                findingId = unverifiedFinding.id,
                sourceId = "manual-input",
                type = EvidenceType.USER_SUBMITTED,
                summary = "Unverified user-submitted evidence.",
                observedAt = startedAt.plusSeconds(1),
                validationStatus = ValidationStatus.UNVERIFIED,
            ),
        )
        val findings = listOf(finding, unverifiedFinding)
        val assessment = RiskAssessmentEngine().assess(
            assessmentId = "risk-$suffix",
            assetId = asset.id,
            findings = findings,
            evidence = evidence,
            assessedAt = startedAt.plusSeconds(2),
        )
        return ScanResultBundle(
            asset = asset,
            scanRun = ScanRun(
                id = "scan-$suffix",
                assetId = asset.id,
                status = ScanStatus.COMPLETED,
                startedAt = startedAt,
                finishedAt = startedAt.plusSeconds(5),
            ),
            providerResults = listOf(
                ProviderResult(
                    id = providerResultId,
                    scanRunId = "scan-$suffix",
                    providerId = "local-ip-validator",
                    status = ProviderExecutionStatus.SUCCESS,
                    observedAt = startedAt.plusMillis(250),
                    summary = "Local parser completed.",
                    durationMillis = 12,
                ),
            ),
            findings = findings,
            evidence = evidence,
            riskAssessment = assessment,
        )
    }

    private fun suffixIpOctet(suffix: String): Int {
        // Stable values within the documentation-only TEST-NET-3 address block.
        return (suffix.hashCode().toUInt().toLong() % 200L + 1L).toInt()
    }
}
