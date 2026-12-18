package com.fperror404.domain.repository

import com.fperror404.domain.model.BlockedNotificationLog
import kotlinx.coroutines.flow.Flow

/** Local-only audit log of notifications dismissed by Spam Shield. Implemented in the data layer. */
interface SpamLogRepository {
    fun observeRecent(limit: Int = 50): Flow<List<BlockedNotificationLog>>

    suspend fun recordBlocked(sender: String, snippet: String, timestamp: Long)

    suspend fun clearAll()
}
