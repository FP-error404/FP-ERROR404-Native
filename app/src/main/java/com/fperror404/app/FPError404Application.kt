package com.fperror404.app

import android.app.Application
import android.content.Context
import kotlinx.coroutines.launch
import com.fperror404.app.security.OtpFloodGuard
import com.fperror404.app.security.SpamDetectionEngine
import com.fperror404.app.security.SpamShieldEventProcessor
import com.fperror404.data.local.FPError404Database
import com.fperror404.data.remote.RetrofitIpGeolocationLookup
import com.fperror404.data.repository.RoomIntelligenceRepository
import com.fperror404.data.repository.RoomGeoLocationHistoryRepository
import com.fperror404.data.repository.RoomSpamLogRepository
import com.fperror404.domain.repository.GeoLocationHistoryRepository
import com.fperror404.domain.repository.SpamLogRepository

/** Application-level owner for persistent storage and repository instances. */
class FPError404Application : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
        // Cek kesehatan database sekali saat start; Dashboard membaca hasilnya.
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
        ).launch { container.checkDatabase() }
    }
}

class AppContainer(context: Context) {
    private val database by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        FPError404Database.create(context.applicationContext)
    }

    val intelligenceRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        RoomIntelligenceRepository(database)
    }

    val geoLocationHistoryRepository: GeoLocationHistoryRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        RoomGeoLocationHistoryRepository(database)
    }

    val spamLogRepository: SpamLogRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        RoomSpamLogRepository(database)
    }

    /** Shared decision pipeline for real WhatsApp notifications. */
    val spamShieldEventProcessor by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SpamShieldEventProcessor(SpamDetectionEngine())
    }

    /** Notification-burst guard for OTP-style SMS floods; keeps no message text. */
    val otpFloodGuard by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        OtpFloodGuard()
    }

    val ipGeolocationLookup by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        RetrofitIpGeolocationLookup.create()
    }

    private val _databaseHealthy = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(null)

    /** null = belum dicek, true = database terbuka dan PRAGMA quick_check "ok", false = gagal. */
    val databaseHealthy: kotlinx.coroutines.flow.StateFlow<Boolean?> = _databaseHealthy

    suspend fun checkDatabase() {
        _databaseHealthy.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                database.query("PRAGMA quick_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
            } catch (e: Exception) {
                false
            }
        }
    }
}
