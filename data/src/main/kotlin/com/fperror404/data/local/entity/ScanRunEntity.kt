package com.fperror404.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "scan_runs",
    foreignKeys = [
        ForeignKey(
            entity = AssetEntity::class,
            parentColumns = ["id"],
            childColumns = ["assetId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["assetId"]),
        Index(value = ["startedAtEpochSecond", "startedAtNano"]),
    ],
)
data class ScanRunEntity(
    @PrimaryKey val id: String,
    val assetId: String,
    val status: String,
    val startedAtEpochSecond: Long,
    val startedAtNano: Int,
    val finishedAtEpochSecond: Long?,
    val finishedAtNano: Int?,
    val errorSummary: String?,
)
