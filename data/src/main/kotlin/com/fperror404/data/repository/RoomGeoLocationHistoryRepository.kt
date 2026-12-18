package com.fperror404.data.repository

import androidx.room.withTransaction
import com.fperror404.data.local.FPError404Database
import com.fperror404.data.local.entity.GeoLocationHistoryEntity
import com.fperror404.domain.model.GeoLocationRecord
import com.fperror404.domain.model.GeoLocationRetention
import com.fperror404.domain.repository.GeoLocationHistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room-backed Geo Lab history with a real storage retention policy: captures older than
 * [GeoLocationRetention.MAX_AGE_DAYS] days and anything beyond the newest
 * [GeoLocationRetention.MAX_RECORDS] rows are deleted, not merely hidden from the list.
 *
 * [clock] returns the current time in epoch milliseconds and exists so tests can control time.
 */
class RoomGeoLocationHistoryRepository(
    private val database: FPError404Database,
    private val clock: () -> Long = System::currentTimeMillis,
) : GeoLocationHistoryRepository {
    private val dao = database.geoLocationHistoryDao()

    /** Insert and prune are one transaction, so the table never exceeds the retention limits. */
    override suspend fun save(record: GeoLocationRecord): GeoLocationRecord =
        database.withTransaction {
            val id = dao.insert(
                GeoLocationHistoryEntity(
                    latitude = record.latitude,
                    longitude = record.longitude,
                    accuracyMeters = record.accuracyMeters,
                    provider = record.provider,
                    capturedAtEpochMillis = record.capturedAtEpochMillis,
                    deviceManufacturer = record.deviceManufacturer,
                    deviceModel = record.deviceModel,
                    androidVersion = record.androidVersion,
                    operatorName = record.operatorName,
                    networkType = record.networkType,
                    screenResolution = record.screenResolution,
                ),
            )
            enforceRetention()
            record.copy(id = id)
        }

    override fun observeHistory(limit: Int): Flow<List<GeoLocationRecord>> =
        dao.observeHistory(limit.coerceIn(1, GeoLocationRetention.MAX_RECORDS)).map { entities ->
            entities.map { entity ->
                GeoLocationRecord(
                    id = entity.id,
                    latitude = entity.latitude,
                    longitude = entity.longitude,
                    accuracyMeters = entity.accuracyMeters,
                    provider = entity.provider,
                    capturedAtEpochMillis = entity.capturedAtEpochMillis,
                    deviceManufacturer = entity.deviceManufacturer,
                    deviceModel = entity.deviceModel,
                    androidVersion = entity.androidVersion,
                    operatorName = entity.operatorName,
                    networkType = entity.networkType,
                    screenResolution = entity.screenResolution,
                )
            }
        }

    override suspend fun purgeExpired(): Int = database.withTransaction { enforceRetention() }

    override suspend fun deleteAll() {
        dao.deleteAll()
    }

    private suspend fun enforceRetention(): Int {
        val cutoff = clock() - GeoLocationRetention.MAX_AGE_MILLIS
        val byAge = dao.deleteOlderThan(cutoff)
        val byCount = dao.pruneToLatest(GeoLocationRetention.MAX_RECORDS)
        return byAge + byCount
    }
}
