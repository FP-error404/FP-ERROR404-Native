package com.fperror404.domain.repository

import com.fperror404.domain.model.GeoLocationRecord
import kotlinx.coroutines.flow.Flow

/**
 * Local-only history for location captures initiated from the Geo Lab screen.
 *
 * Retention is enforced on storage (see [com.fperror404.domain.model.GeoLocationRetention]):
 * [save] prunes in the same transaction and [purgeExpired] removes stale rows even when the user
 * does not capture a new location.
 */
interface GeoLocationHistoryRepository {
    suspend fun save(record: GeoLocationRecord): GeoLocationRecord

    fun observeHistory(limit: Int = 50): Flow<List<GeoLocationRecord>>

    /** Deletes rows older than the retention age or beyond the retention count. Returns rows removed. */
    suspend fun purgeExpired(): Int

    suspend fun deleteAll()
}
