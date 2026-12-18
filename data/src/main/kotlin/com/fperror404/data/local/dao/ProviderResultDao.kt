package com.fperror404.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.fperror404.data.local.entity.ProviderResultEntity

@Dao
interface ProviderResultDao {
    @Query("SELECT * FROM provider_results WHERE scanRunId = :scanRunId ORDER BY providerId ASC, id ASC")
    suspend fun getForScan(scanRunId: String): List<ProviderResultEntity>

    @Insert
    suspend fun insertAll(entities: List<ProviderResultEntity>)
}
