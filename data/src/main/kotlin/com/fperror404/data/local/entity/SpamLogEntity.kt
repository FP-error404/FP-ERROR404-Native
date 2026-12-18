package com.fperror404.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "spam_logs",
    indices = [Index(value = ["timestamp"])],
)
data class SpamLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val sender: String,
    val snippet: String,
    val timestamp: Long,
)
