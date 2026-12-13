package com.fperror404.data.repository

import androidx.room.withTransaction
import com.fperror404.data.local.FPError404Database
import com.fperror404.data.local.entity.SpamLogEntity
import kotlinx.coroutines.flow.Flow

/**
 * Stores notification-filter events locally. Only bounded sender labels and snippets are persisted.
 */
class RoomSpamLogRepository(
    private val database: FPError404Database,
) {
    private val dao = database.spamLogDao()

    fun observeRecent(limit: Int = DEFAULT_VISIBLE_LIMIT): Flow<List<SpamLogEntity>> =
        dao.observeRecent(limit.coerceIn(1, MAX_RETAINED_LOGS))

    /** Insert and prune are one transaction, so a crash can never leave more than the retained limit. */
    suspend fun recordBlocked(sender: String, snippet: String, timestamp: Long) {
        database.withTransaction {
            dao.insert(
                SpamLogEntity(
                    sender = sender.take(MAX_FIELD_LENGTH),
                    snippet = snippet.take(MAX_SNIPPET_LENGTH),
                    timestamp = timestamp,
                ),
            )
            dao.prune(MAX_RETAINED_LOGS)
        }
    }

    suspend fun clearAll() {
        dao.deleteAll()
    }

    private companion object {
        const val DEFAULT_VISIBLE_LIMIT = 50
        const val MAX_RETAINED_LOGS = 300
        const val MAX_FIELD_LENGTH = 100
        const val MAX_SNIPPET_LENGTH = 100
    }
}
