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

    /** Removes every capture older than [cutoffEpochMillis]. Returns the number of deleted rows. */
    @Query("DELETE FROM geo_location_history WHERE capturedAtEpochMillis < :cutoffEpochMillis")
    suspend fun deleteOlderThan(cutoffEpochMillis: Long): Int

    /** Keeps only the newest [keepCount] captures. Returns the number of deleted rows. */
    @Query(
        "DELETE FROM geo_location_history WHERE id NOT IN (" +
            "SELECT id FROM geo_location_history " +
            "ORDER BY capturedAtEpochMillis DESC, id DESC LIMIT :keepCount)",
    )
    suspend fun pruneToLatest(keepCount: Int): Int

    @Query("DELETE FROM geo_location_history")
    suspend fun deleteAll()
}
