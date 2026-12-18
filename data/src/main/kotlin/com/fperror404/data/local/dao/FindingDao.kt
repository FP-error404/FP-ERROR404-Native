package com.fperror404.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.fperror404.data.local.entity.FindingEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FindingDao {
    // A scan result is a persisted snapshot, so retain its original bundle order.
    @Query("""
        SELECT findings.*
        FROM findings
        INNER JOIN scan_run_findings ON findings.id = scan_run_findings.findingId
        WHERE scan_run_findings.scanRunId = :scanRunId
        ORDER BY scan_run_findings.position ASC
    """)
    suspend fun getForScan(scanRunId: String): List<FindingEntity>

    @Query("SELECT DISTINCT findings.* FROM findings LEFT JOIN evidence ON findings.id = evidence.findingId WHERE findings.assetId = :assetId ORDER BY findings.detectedAtEpochSecond DESC, findings.detectedAtNano DESC, findings.id ASC")
    fun observeForAsset(assetId: String): Flow<List<FindingEntity>>

    @Insert
    suspend fun insertAll(entities: List<FindingEntity>)
}
