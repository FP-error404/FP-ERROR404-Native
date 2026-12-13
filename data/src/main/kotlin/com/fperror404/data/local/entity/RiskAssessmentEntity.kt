package com.fperror404.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "risk_assessments",
    foreignKeys = [
        ForeignKey(
            entity = AssetEntity::class,
            parentColumns = ["id"],
            childColumns = ["assetId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ScanRunEntity::class,
            parentColumns = ["id"],
            childColumns = ["scanRunId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["assetId"]),
        Index(value = ["scanRunId"], unique = true),
    ],
)
data class RiskAssessmentEntity(
    @PrimaryKey val id: String,
    val assetId: String,
    val scanRunId: String,
    val score: Int,
    val level: String,
    val algorithmVersion: String,
    val assessedAtEpochSecond: Long,
    val assessedAtNano: Int,
)
