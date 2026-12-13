package com.fperror404.domain.model

/** A single location capture explicitly requested by the device user. */
data class GeoLocationRecord(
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
