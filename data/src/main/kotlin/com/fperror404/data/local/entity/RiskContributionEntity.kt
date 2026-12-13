package com.fperror404.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "risk_contributions",
    primaryKeys = ["assessmentId", "findingId"],
    foreignKeys = [
        ForeignKey(
            entity = RiskAssessmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["assessmentId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = FindingEntity::class,
            parentColumns = ["id"],
            childColumns = ["findingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["findingId"])],
)
data class RiskContributionEntity(
    val assessmentId: String,
    val findingId: String,
    val severity: String,
    val confidence: Double,
    val effectiveScore: Double,
)
