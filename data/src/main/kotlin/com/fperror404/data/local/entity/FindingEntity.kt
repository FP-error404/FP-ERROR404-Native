package com.fperror404.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "findings",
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
        Index(value = ["category"]),
        Index(value = ["severity"]),
        Index(value = ["detectedAtEpochSecond", "detectedAtNano"]),
    ],
)
data class FindingEntity(
    @PrimaryKey val id: String,
    val assetId: String,
    val category: String,
    val title: String,
    val description: String,
    val severity: String,
    val confidence: Double,
    val detectedAtEpochSecond: Long,
    val detectedAtNano: Int,
)
