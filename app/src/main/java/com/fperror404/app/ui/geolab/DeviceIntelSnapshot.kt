package com.fperror404.app.ui.geolab

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/** A small, local-only snapshot. It deliberately excludes phone numbers and SIM/device IDs. */
data class DeviceIntelSnapshot(
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val operatorName: String,
    val networkType: String,
    val screenResolution: String,
)

class DeviceIntelClient(private val context: Context) {
    fun collect(): DeviceIntelSnapshot {
        val displayMetrics = context.resources.displayMetrics
        val phoneStateGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED

        val telephonyManager = context.getSystemService(TelephonyManager::class.java)
        val hasTelephony = context.packageManager.hasSystemFeature(
            PackageManager.FEATURE_TELEPHONY,
        )

        return DeviceIntelSnapshot(
            manufacturer = Build.MANUFACTURER.ifBlank { "Unknown manufacturer" },
            model = Build.MODEL.ifBlank { "Unknown model" },
            androidVersion = "Android ${Build.VERSION.RELEASE ?: "Unknown"} (API ${Build.VERSION.SDK_INT})",
            operatorName = readOperatorName(
                telephonyManager = telephonyManager,
                hasTelephony = hasTelephony,
                phoneStateGranted = phoneStateGranted,
            ),
            networkType = readNetworkType(
                telephonyManager = telephonyManager,
                hasTelephony = hasTelephony,
                phoneStateGranted = phoneStateGranted,
            ),
            screenResolution = "${displayMetrics.widthPixels} × ${displayMetrics.heightPixels} px",
        )
    }

    @SuppressLint("MissingPermission")
    private fun readOperatorName(
        telephonyManager: TelephonyManager?,
        hasTelephony: Boolean,
        phoneStateGranted: Boolean,
    ): String {
        if (!hasTelephony || telephonyManager == null) return "No telephony / SIM unavailable"
        if (!phoneStateGranted) return "Permission denied"
        return try {
            val simName = try {
                if (telephonyManager.simState == TelephonyManager.SIM_STATE_READY) {
                    telephonyManager.simOperatorName.orEmpty()
                } else {
                    ""
                }
            } catch (_: UnsupportedOperationException) {
                ""
            }
            val networkName = try {
                telephonyManager.networkOperatorName.orEmpty()
            } catch (_: UnsupportedOperationException) {
                ""
            }
            (simName.ifBlank { networkName }).ifBlank { "Operator unavailable" }
        } catch (_: SecurityException) {
            "Permission denied"
        } catch (_: UnsupportedOperationException) {
            "Telephony unavailable"
        }
    }

    @SuppressLint("MissingPermission")
    private fun readNetworkType(
        telephonyManager: TelephonyManager?,
        hasTelephony: Boolean,
        phoneStateGranted: Boolean,
    ): String {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
            ?: return "Unknown"
        val activeNetwork = connectivityManager.activeNetwork ?: return "Offline"
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork)
            ?: return "Unknown"

        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi"
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
            if (!hasTelephony || telephonyManager == null) return "Cellular"
            if (!phoneStateGranted) return "Cellular · permission denied"
            return try {
                formatRadioType(telephonyManager.dataNetworkType)
            } catch (_: SecurityException) {
                "Cellular · permission denied"
            } catch (_: UnsupportedOperationException) {
                "Cellular · radio unavailable"
            }
        }
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "Ethernet"
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return "VPN"
        return "Other network"
    }

    @Suppress("DEPRECATION")
    private fun formatRadioType(networkType: Int): String = when (networkType) {
        NETWORK_TYPE_NR_VALUE -> "5G (NR)"
        TelephonyManager.NETWORK_TYPE_LTE -> "4G (LTE)"
        TelephonyManager.NETWORK_TYPE_HSPAP,
        TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_HSUPA,
        TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_UMTS,
        TelephonyManager.NETWORK_TYPE_EVDO_0,
        TelephonyManager.NETWORK_TYPE_EVDO_A,
        TelephonyManager.NETWORK_TYPE_EVDO_B,
        TelephonyManager.NETWORK_TYPE_EHRPD,
        TelephonyManager.NETWORK_TYPE_TD_SCDMA -> "3G"
        TelephonyManager.NETWORK_TYPE_GPRS,
        TelephonyManager.NETWORK_TYPE_EDGE,
        TelephonyManager.NETWORK_TYPE_CDMA,
        TelephonyManager.NETWORK_TYPE_1xRTT,
        TelephonyManager.NETWORK_TYPE_IDEN,
        TelephonyManager.NETWORK_TYPE_GSM -> "2G"
        TelephonyManager.NETWORK_TYPE_IWLAN -> "Wi-Fi (IWLAN)"
        else -> "Cellular · unknown radio"
    }

    private companion object {
        // TelephonyManager.NETWORK_TYPE_NR is 20 (introduced in API 29).
        // Keep the numeric platform value so minSdk 26 does not reference a newer field.
        const val NETWORK_TYPE_NR_VALUE = 20
    }
}
