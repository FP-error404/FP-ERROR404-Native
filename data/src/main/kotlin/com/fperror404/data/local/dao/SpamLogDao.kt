package com.fperror404.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.fperror404.data.local.entity.SpamLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SpamLogDao {
    @Insert
    suspend fun insert(entity: SpamLogEntity): Long

    @Query(
        "SELECT * FROM spam_logs " +
            "ORDER BY timestamp DESC, id DESC LIMIT :limit",
    )
    fun observeRecent(limit: Int): Flow<List<SpamLogEntity>>

    @Query(
        "DELETE FROM spam_logs WHERE id NOT IN (" +
            "SELECT id FROM spam_logs ORDER BY timestamp DESC, id DESC LIMIT :keepCount)",
    )
    suspend fun prune(keepCount: Int)

    /** Age-based retention: removes entries older than [cutoffMillis] (epoch millis). */
    @Query("DELETE FROM spam_logs WHERE timestamp < :cutoffMillis")
    suspend fun pruneOlderThan(cutoffMillis: Long)

    @Query("DELETE FROM spam_logs")
    suspend fun deleteAll()
}
