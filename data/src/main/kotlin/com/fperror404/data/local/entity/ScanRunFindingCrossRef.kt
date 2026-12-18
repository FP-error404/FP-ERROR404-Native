package com.fperror404.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "scan_run_findings",
    primaryKeys = ["scanRunId", "findingId"],
    foreignKeys = [
        ForeignKey(
            entity = ScanRunEntity::class,
            parentColumns = ["id"],
            childColumns = ["scanRunId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = FindingEntity::class,
            parentColumns = ["id"],
            childColumns = ["findingId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["findingId"]),
        Index(value = ["scanRunId", "position"], unique = true),
    ],
)
data class ScanRunFindingCrossRef(
    val scanRunId: String,
    val findingId: String,
    @ColumnInfo(defaultValue = "0") val position: Int,
)
