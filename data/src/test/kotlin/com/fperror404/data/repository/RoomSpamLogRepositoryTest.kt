package com.fperror404.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fperror404.data.local.FPError404Database
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomSpamLogRepositoryTest {
    private lateinit var database: FPError404Database
    private lateinit var repository: RoomSpamLogRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            FPError404Database::class.java,
        )
            .allowMainThreadQueries()
            .build()
        repository = RoomSpamLogRepository(database)
    }

    @After
    fun tearDown() {
        if (::database.isInitialized) database.close()
    }

    @Test
    fun recordBlocked_persistsAndEmitsNewestFirst() = runBlocking {
        repository.recordBlocked("Alice", "first blocked text", 1_000L)
        repository.recordBlocked("Bob", "second blocked text", 2_000L)

        val logs = repository.observeRecent().first()

        assertEquals(2, logs.size)
        assertEquals("Bob", logs.first().sender)
        assertEquals("second blocked text", logs.first().snippet)
        assertEquals(2_000L, logs.first().timestamp)
    }

    @Test
    fun clearAll_removesSpamLogs() = runBlocking {
        repository.recordBlocked("Alice", "blocked", 1_000L)

        repository.clearAll()

        assertTrue(repository.observeRecent().first().isEmpty())
    }

    @Test
    fun recordBlocked_boundsStoredFields() = runBlocking {
        repository.recordBlocked(
            sender = "S".repeat(150),
            snippet = "T".repeat(150),
            timestamp = 1_000L,
        )

        val log = repository.observeRecent().first().single()
        assertEquals(100, log.sender.length)
        assertEquals(100, log.snippet.length)
    }

    @Test
    fun recordBlocked_dropsEntriesOlderThanThirtyDays() = runBlocking {
        val day = 24L * 60L * 60L * 1000L
        repository.recordBlocked("Old", "old text", 1_000L)
        repository.recordBlocked("Recent", "recent text", 1_000L + 29 * day)
        repository.recordBlocked("Newest", "newest text", 1_000L + 31 * day)

        val senders = repository.observeRecent().first().map { it.sender }

        // "Old" is 31 days behind the newest entry and is physically deleted; "Recent" is 2 days behind.
        assertEquals(listOf("Newest", "Recent"), senders)
    }
}
