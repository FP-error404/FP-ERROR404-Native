package com.fperror404.domain.repository

import com.fperror404.domain.model.AssetReference
import com.fperror404.domain.model.AssetType
import com.fperror404.domain.model.Finding
import com.fperror404.domain.model.IpGeolocation
import com.fperror404.domain.model.RiskAssessment
import com.fperror404.domain.model.ScanResultBundle
import com.fperror404.domain.model.ScanRun
import java.time.Instant
import kotlinx.coroutines.flow.Flow

/** Persistence boundary. Implementations belong to the data layer. */
interface IntelligenceRepository {
    /** Saves an asset. A second ID for an existing type/normalizedValue is rejected. */
    suspend fun saveAsset(asset: AssetReference): AssetReference

    suspend fun getAsset(assetId: String): AssetReference?

    suspend fun findAsset(type: AssetType, normalizedValue: String): AssetReference?

    /** Stores a successful lookup, or a null value when the external provider is unavailable. */
    suspend fun updateIpGeolocation(assetId: String, metadata: IpGeolocation?, checkedAt: Instant)

    fun observeAssets(): Flow<List<AssetReference>>

    /** Persists the complete scan bundle atomically; partial writes are not allowed. */
    suspend fun saveScanResult(bundle: ScanResultBundle)

    suspend fun getScanResult(scanRunId: String): ScanResultBundle?

    /** Batch read for report screens; a database implementation can use a single transaction. */
    suspend fun getScanResults(scanRunIds: List<String>): List<ScanResultBundle> =
        scanRunIds.mapNotNull { getScanResult(it) }

    fun observeRecentScans(limit: Int = 50): Flow<List<ScanRun>>

    fun observeFindings(assetId: String): Flow<List<Finding>>

    suspend fun getRiskAssessment(scanRunId: String): RiskAssessment?

    /** Deletes the asset and its scan/finding/evidence history through FK cascades. */
    suspend fun deleteAssetHistory(assetId: String): Boolean
}
