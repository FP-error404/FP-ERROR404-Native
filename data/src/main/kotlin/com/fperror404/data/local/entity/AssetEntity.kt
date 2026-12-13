package com.fperror404.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "assets",
    indices = [
        Index(value = ["type", "normalizedValue"], unique = true),
        Index(value = ["updatedAtEpochMillis"]),
    ],
)
data class AssetEntity(
    @PrimaryKey val id: String,
    val type: String,
    val value: String,
    val normalizedValue: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val geoCountry: String? = null,
    val geoCity: String? = null,
    val geoIsp: String? = null,
    val geoTimezone: String? = null,
    @ColumnInfo(defaultValue = "'NOT_REQUESTED'")
    val ipLookupStatus: String = "NOT_REQUESTED",
    val ipLookupAtEpochMillis: Long? = null,
)
