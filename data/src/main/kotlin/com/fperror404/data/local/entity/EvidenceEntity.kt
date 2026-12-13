package com.fperror404.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "evidence",
    foreignKeys = [
        ForeignKey(
            entity = FindingEntity::class,
            parentColumns = ["id"],
            childColumns = ["findingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["findingId"]),
        Index(value = ["validationStatus"]),
        Index(value = ["observedAtEpochSecond", "observedAtNano"]),
    ],
)
data class EvidenceEntity(
    @PrimaryKey val id: String,
    val findingId: String,
    val sourceId: String,
    val type: String,
    val summary: String,
    val observedAtEpochSecond: Long,
    val observedAtNano: Int,
    val validationStatus: String,
    val rawReference: String?,
)
