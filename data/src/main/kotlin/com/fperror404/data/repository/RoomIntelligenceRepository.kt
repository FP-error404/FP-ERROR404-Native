package com.fperror404.data.repository

import androidx.room.withTransaction
import com.fperror404.data.local.FPError404Database
import com.fperror404.data.local.entity.ScanRunFindingCrossRef
import com.fperror404.data.local.mapper.toContributionEntities
import com.fperror404.data.local.mapper.toDomain
import com.fperror404.data.local.mapper.toEntity
import com.fperror404.data.local.mapper.toExcludedFindingEntities
import com.fperror404.data.local.mapper.updateFrom
import com.fperror404.domain.model.AssetReference
import com.fperror404.domain.model.AssetType
import com.fperror404.domain.model.Evidence
import com.fperror404.domain.model.Finding
import com.fperror404.domain.model.IpGeolocation
import com.fperror404.domain.model.IpLookupStatus
import com.fperror404.domain.model.RiskAssessment
import com.fperror404.domain.model.ScanResultBundle
import com.fperror404.domain.model.ScanRun
import com.fperror404.domain.repository.IntelligenceRepository
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class DuplicateNormalizedAssetException(
    val existingAssetId: String,
    type: AssetType,
    normalizedValue: String,
) : IllegalStateException(
    "An asset of type $type with normalized value '$normalizedValue' already exists as '$existingAssetId'.",
)

class AssetIdentityConflictException(assetId: String) : IllegalStateException(
    "Asset id '$assetId' already exists with a different type or normalized value.",
)

/** Room-backed implementation of the pure Kotlin IntelligenceRepository contract. */
class RoomIntelligenceRepository(
    private val database: FPError404Database,
    private val clock: Clock = Clock.systemUTC(),
) : IntelligenceRepository {

    /** Membuka database dan menjalankan PRAGMA quick_check; true hanya bila hasilnya "ok". */
    suspend fun isDatabaseHealthy(): Boolean = withContext(Dispatchers.IO) {
        try {
            database.query("PRAGMA quick_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }
    private val assetDao = database.assetDao()
    private val scanRunDao = database.scanRunDao()
    private val providerResultDao = database.providerResultDao()
    private val findingDao = database.findingDao()
    private val evidenceDao = database.evidenceDao()
    private val riskAssessmentDao = database.riskAssessmentDao()

    override suspend fun saveAsset(asset: AssetReference): AssetReference =
        database.withTransaction { saveAssetInsideTransaction(asset) }

    override suspend fun getAsset(assetId: String): AssetReference? =
        assetDao.getById(assetId)?.toDomain()

    override suspend fun findAsset(
        type: AssetType,
        normalizedValue: String,
    ): AssetReference? = assetDao
        .findByTypeAndNormalizedValue(type.name, normalizedValue)
        ?.toDomain()

    override suspend fun updateIpGeolocation(
        assetId: String,
        metadata: IpGeolocation?,
        checkedAt: java.time.Instant,
    ) {
        val updatedRows = assetDao.updateIpGeolocation(
            assetId = assetId,
            country = metadata?.country,
            city = metadata?.city,
            isp = metadata?.isp,
            timezone = metadata?.timezone,
            lookupStatus = if (metadata == null) {
                IpLookupStatus.UNAVAILABLE.name
            } else {
                IpLookupStatus.SUCCESS.name
            },
            checkedAtEpochMillis = checkedAt.toEpochMilli(),
        )
        check(updatedRows == 1) {
            "Cannot update IP lookup metadata: IP asset '$assetId' was not found."
        }
    }

    override fun observeAssets(): Flow<List<AssetReference>> =
        assetDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun saveScanResult(bundle: ScanResultBundle) {
        database.withTransaction {
            saveAssetInsideTransaction(bundle.asset)

            scanRunDao.insert(bundle.scanRun.toEntity())
            if (bundle.providerResults.isNotEmpty()) {
                providerResultDao.insertAll(bundle.providerResults.map { it.toEntity() })
            }
            if (bundle.findings.isNotEmpty()) {
                findingDao.insertAll(bundle.findings.map { it.toEntity() })
                scanRunDao.insertFindingLinks(
                    bundle.findings.mapIndexed { position, finding ->
                        ScanRunFindingCrossRef(
                            scanRunId = bundle.scanRun.id,
                            findingId = finding.id,
                            position = position,
                        )
                    },
                )
            }
            if (bundle.evidence.isNotEmpty()) {
                evidenceDao.insertAll(bundle.evidence.map { it.toEntity() })
            }
            bundle.riskAssessment?.let { assessment ->
                riskAssessmentDao.insertAssessment(assessment.toEntity(bundle.scanRun.id))
                val contributions = assessment.toContributionEntities()
                if (contributions.isNotEmpty()) {
                    riskAssessmentDao.insertContributions(contributions)
                }
                val exclusions = assessment.toExcludedFindingEntities()
                if (exclusions.isNotEmpty()) {
                    riskAssessmentDao.insertExclusions(exclusions)
                }
            }
        }
    }

    override suspend fun getScanResults(scanRunIds: List<String>): List<ScanResultBundle> =
        database.withTransaction { scanRunIds.mapNotNull { getScanResult(it) } }

    override suspend fun getScanResult(scanRunId: String): ScanResultBundle? =
        database.withTransaction {
            val scan = scanRunDao.getById(scanRunId) ?: return@withTransaction null
            val asset = assetDao.getById(scan.assetId)
                ?: error("Database integrity failure: scan '$scanRunId' has no asset.")
            val providerResults = providerResultDao.getForScan(scanRunId).map { it.toDomain() }
            val findingRows = findingDao.getForScan(scanRunId)
            val evidence = if (findingRows.isEmpty()) {
                emptyList()
            } else {
                evidenceDao.getForFindings(findingRows.map { it.id }).map { it.toDomain() }
            }
            val evidenceIdsByFinding = evidence.groupBy(Evidence::findingId)
                .mapValues { (_, records) -> records.map(Evidence::id).toSet() }
            val findings = findingRows.map { row ->
                row.toDomain(evidenceIdsByFinding[row.id].orEmpty())
            }
            val assessmentEntity = riskAssessmentDao.getForScan(scanRunId)
            val assessment = assessmentEntity?.let { row ->
                row.toDomain(
                    contributionRows = riskAssessmentDao.getContributions(row.id),
                    exclusionRows = riskAssessmentDao.getExclusions(row.id),
                )
            }

            ScanResultBundle(
                asset = asset.toDomain(),
                scanRun = scan.toDomain(),
                providerResults = providerResults,
                findings = findings,
                evidence = evidence,
                riskAssessment = assessment,
            )
        }

    override fun observeRecentScans(limit: Int): Flow<List<ScanRun>> {
        require(limit > 0) { "limit must be greater than zero." }
        return scanRunDao.observeRecent(limit).map { rows -> rows.map { it.toDomain() } }
    }

    override fun observeFindings(assetId: String): Flow<List<Finding>> =
        findingDao.observeForAsset(assetId).map { rows ->
            database.withTransaction {
                val evidence = if (rows.isEmpty()) {
                    emptyList()
                } else {
                    evidenceDao.getForFindings(rows.map { it.id }).map { it.toDomain() }
                }
                val evidenceIdsByFinding = evidence.groupBy(Evidence::findingId)
                    .mapValues { (_, records) -> records.map(Evidence::id).toSet() }
                rows.map { row -> row.toDomain(evidenceIdsByFinding[row.id].orEmpty()) }
            }
        }

    override suspend fun getRiskAssessment(scanRunId: String): RiskAssessment? =
        database.withTransaction {
            val entity = riskAssessmentDao.getForScan(scanRunId) ?: return@withTransaction null
            entity.toDomain(
                contributionRows = riskAssessmentDao.getContributions(entity.id),
                exclusionRows = riskAssessmentDao.getExclusions(entity.id),
            )
        }

    override suspend fun deleteAssetHistory(assetId: String): Boolean =
        assetDao.deleteById(assetId) > 0

    private suspend fun saveAssetInsideTransaction(asset: AssetReference): AssetReference {
        val existingById = assetDao.getById(asset.id)
        if (existingById != null) {
            if (existingById.type != asset.type.name ||
                existingById.normalizedValue != asset.normalizedValue
            ) {
                throw AssetIdentityConflictException(asset.id)
            }
            if (existingById.value != asset.value) {
                assetDao.update(existingById.updateFrom(asset, clock.millis()))
            }
            return asset
        }

        val existingByValue = assetDao.findByTypeAndNormalizedValue(
            type = asset.type.name,
            normalizedValue = asset.normalizedValue,
        )
        if (existingByValue != null) {
            throw DuplicateNormalizedAssetException(
                existingAssetId = existingByValue.id,
                type = asset.type,
                normalizedValue = asset.normalizedValue,
            )
        }

        val now = clock.millis()
        val insertedRowId = assetDao.insertIgnore(asset.toEntity(now))
        if (insertedRowId == -1L) {
            val conflictingId = assetDao.findByTypeAndNormalizedValue(
                asset.type.name,
                asset.normalizedValue,
            )?.id ?: assetDao.getById(asset.id)?.id
            if (conflictingId != null && conflictingId != asset.id) {
                throw DuplicateNormalizedAssetException(
                    existingAssetId = conflictingId,
                    type = asset.type,
                    normalizedValue = asset.normalizedValue,
                )
            }
            throw AssetIdentityConflictException(asset.id)
        }
        return asset
    }
}
