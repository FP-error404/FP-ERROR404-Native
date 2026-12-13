package com.fperror404.domain.repository

import com.fperror404.domain.model.GeoLocationRecord
import kotlinx.coroutines.flow.Flow

/** Local-only history for location captures initiated from the Geo Lab screen. */
interface GeoLocationHistoryRepository {
    suspend fun save(record: GeoLocationRecord): GeoLocationRecord

    fun observeHistory(limit: Int = 50): Flow<List<GeoLocationRecord>>

    suspend fun deleteAll()
}
