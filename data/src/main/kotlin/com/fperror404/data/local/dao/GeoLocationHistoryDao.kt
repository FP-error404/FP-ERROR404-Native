package com.fperror404.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.fperror404.data.local.entity.GeoLocationHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GeoLocationHistoryDao {
    @Insert
    suspend fun insert(entity: GeoLocationHistoryEntity): Long

    @Query(
        "SELECT * FROM geo_location_history " +
            "ORDER BY capturedAtEpochMillis DESC, id DESC LIMIT :limit",
    )
    fun observeHistory(limit: Int): Flow<List<GeoLocationHistoryEntity>>

    @Query("DELETE FROM geo_location_history")
    suspend fun deleteAll()
}
