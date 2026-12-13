package com.fperror404.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fperror404.data.local.FPError404Database
import com.fperror404.domain.model.GeoLocationRecord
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
class RoomGeoLocationHistoryRepositoryTest {
    private lateinit var database: FPError404Database
    private lateinit var repository: RoomGeoLocationHistoryRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            FPError404Database::class.java,
        )
            .allowMainThreadQueries()
            .build()
        repository = RoomGeoLocationHistoryRepository(database)
    }

    @After
    fun tearDown() {
        if (::database.isInitialized) database.close()
    }

    @Test
    fun save_persistsCoordinatesAndEmitsNewestFirst() = runBlocking {
        val older = repository.save(
            GeoLocationRecord(
                latitude = -5.1477,
                longitude = 119.4327,
                accuracyMeters = 12.5f,
                provider = "gps",
                capturedAtEpochMillis = 1_000L,
            ),
        )
        val newer = repository.save(
            GeoLocationRecord(
                latitude = -6.2000,
                longitude = 106.8166,
                accuracyMeters = null,
                provider = "network",
                capturedAtEpochMillis = 2_000L,
                deviceManufacturer = "Xiaomi",
                deviceModel = "Redmi Note 10",
                androidVersion = "Android 13 (API 33)",
                operatorName = "Telkomsel",
                networkType = "4G (LTE)",
                screenResolution = "1080 × 2400 px",
            ),
        )

        val history = repository.observeHistory().first()
        assertTrue(older.id > 0L)
        assertTrue(newer.id > older.id)
        assertEquals(listOf(newer, older), history)
        assertEquals("Xiaomi", history.first().deviceManufacturer)
        assertEquals("Redmi Note 10", history.first().deviceModel)
        assertEquals("Android 13 (API 33)", history.first().androidVersion)
        assertEquals("Telkomsel", history.first().operatorName)
        assertEquals("4G (LTE)", history.first().networkType)
        assertEquals("1080 × 2400 px", history.first().screenResolution)
    }

    @Test
    fun deleteAll_clearsOnlyGeoLocationHistory() = runBlocking {
        repository.save(
            GeoLocationRecord(
                latitude = 1.0,
                longitude = 2.0,
                accuracyMeters = 3f,
                provider = "gps",
                capturedAtEpochMillis = 4L,
            ),
        )

        repository.deleteAll()

        assertTrue(repository.observeHistory().first().isEmpty())
    }
}
