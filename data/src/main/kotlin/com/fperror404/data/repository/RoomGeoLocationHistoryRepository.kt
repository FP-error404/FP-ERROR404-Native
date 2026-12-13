package com.fperror404.data.repository

import com.fperror404.data.local.FPError404Database
import com.fperror404.data.local.entity.GeoLocationHistoryEntity
import com.fperror404.domain.model.GeoLocationRecord
import com.fperror404.domain.repository.GeoLocationHistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomGeoLocationHistoryRepository(
    database: FPError404Database,
) : GeoLocationHistoryRepository {
    private val dao = database.geoLocationHistoryDao()

    override suspend fun save(record: GeoLocationRecord): GeoLocationRecord {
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
        return record.copy(id = id)
    }

    override fun observeHistory(limit: Int): Flow<List<GeoLocationRecord>> =
        dao.observeHistory(limit.coerceIn(1, 200)).map { entities ->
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

    override suspend fun deleteAll() {
        dao.deleteAll()
    }
}
