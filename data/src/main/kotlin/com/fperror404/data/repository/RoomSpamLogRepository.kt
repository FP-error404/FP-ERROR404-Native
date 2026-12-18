package com.fperror404.data.repository

import androidx.room.withTransaction
import com.fperror404.data.local.FPError404Database
import com.fperror404.data.local.entity.SpamLogEntity
import com.fperror404.data.local.mapper.toDomain
import com.fperror404.domain.model.BlockedNotificationLog
import com.fperror404.domain.repository.SpamLogRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Stores notification-filter events locally for at most 30 days / 300 entries. Only bounded sender
 * labels and snippets are persisted.
 * Room entities never leave this class: callers receive [BlockedNotificationLog] domain models.
 */
class RoomSpamLogRepository(
    private val database: FPError404Database,
) : SpamLogRepository {
    private val dao = database.spamLogDao()

    override fun observeRecent(limit: Int): Flow<List<BlockedNotificationLog>> =
        dao.observeRecent(limit.coerceIn(1, MAX_RETAINED_LOGS))
            .map { entities -> entities.map { entity -> entity.toDomain() } }

    /** Insert and prune are one transaction, so a crash can never leave more than the retained limit. */
    override suspend fun recordBlocked(sender: String, snippet: String, timestamp: Long) {
        database.withTransaction {
            dao.insert(
                SpamLogEntity(
                    sender = sender.take(MAX_FIELD_LENGTH),
                    snippet = snippet.take(MAX_SNIPPET_LENGTH),
                    timestamp = timestamp,
                ),
            )
            dao.prune(MAX_RETAINED_LOGS)
            // Retention by age as well as by count: old message snippets do not linger just
            // because the phone has blocked few notifications since.
            dao.pruneOlderThan(timestamp - MAX_AGE_MILLIS)
        }
    }

    override suspend fun clearAll() {
        dao.deleteAll()
    }

    private companion object {
        const val MAX_RETAINED_LOGS = 300
        const val MAX_AGE_MILLIS = 30L * 24L * 60L * 60L * 1000L
        const val MAX_FIELD_LENGTH = 100
        const val MAX_SNIPPET_LENGTH = 100
    }
}
