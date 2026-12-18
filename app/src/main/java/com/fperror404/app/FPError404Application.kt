package com.fperror404.app

import android.app.Application
import android.content.Context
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
}
