package com.fperror404.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "provider_results",
    foreignKeys = [
        ForeignKey(
            entity = ScanRunEntity::class,
            parentColumns = ["id"],
            childColumns = ["scanRunId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["scanRunId"]), Index(value = ["providerId"])],
)
data class ProviderResultEntity(
    @PrimaryKey val id: String,
    val scanRunId: String,
    val providerId: String,
    val status: String,
    val observedAtEpochSecond: Long,
    val observedAtNano: Int,
    val summary: String?,
    val errorCode: String?,
    val durationMillis: Long?,
)
