package com.fperror404.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.fperror404.data.local.entity.ScanRunEntity
import com.fperror404.data.local.entity.ScanRunFindingCrossRef
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanRunDao {
    @Query("SELECT * FROM scan_runs WHERE id = :scanRunId LIMIT 1")
    suspend fun getById(scanRunId: String): ScanRunEntity?

    @Query("SELECT * FROM scan_runs ORDER BY startedAtEpochSecond DESC, startedAtNano DESC, id ASC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ScanRunEntity>>

    @Insert
    suspend fun insert(entity: ScanRunEntity)

    @Insert
    suspend fun insertFindingLinks(links: List<ScanRunFindingCrossRef>)
}
