package com.fperror404.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "geo_location_history",
    indices = [Index(value = ["capturedAtEpochMillis"])],
)
data class GeoLocationHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val provider: String,
    val capturedAtEpochMillis: Long,
    val deviceManufacturer: String? = null,
    val deviceModel: String? = null,
    val androidVersion: String? = null,
    val operatorName: String? = null,
    val networkType: String? = null,
    val screenResolution: String? = null,
)
