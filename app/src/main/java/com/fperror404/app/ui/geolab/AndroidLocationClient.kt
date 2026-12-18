package com.fperror404.app.ui.geolab

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Criteria
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Requests one foreground location fix. It never starts background tracking. */
class AndroidLocationClient(context: Context) : LocationClient {
    private val appContext = context.applicationContext
    private val locationManager =
        appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    @SuppressLint("MissingPermission")
    override suspend fun getCurrentFineLocation(): Location {
        val fineGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted) {
            throw SecurityException("Precise location permission has not been granted.")
        }

        val provider = chooseProvider()
        val location = withTimeoutOrNull(LOCATION_TIMEOUT_MILLIS) {
            requestSingleUpdate(provider)
        }
        return location ?: throw IllegalStateException(
            "Location was not available. Check that Location is enabled and try again.",
        )
    }

    private fun chooseProvider(): String {
        val enabled = locationManager.getProviders(true)
        return sequenceOf(
            // Precise request: fused (API 31+), then GPS, then the coarser network provider.
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                LocationManager.FUSED_PROVIDER
            } else {
                LocationManager.GPS_PROVIDER
            },
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
        ).firstOrNull(enabled::contains)
            ?: locationManager.getBestProvider(
                Criteria().apply { accuracy = Criteria.ACCURACY_FINE },
                true,
            )
            ?: throw IllegalStateException("No location provider is enabled on this device.")
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private suspend fun requestSingleUpdate(provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            val listener = SingleFixListener(locationManager, continuation)
            continuation.invokeOnCancellation { listener.cancel() }
            try {
                locationManager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            } catch (exception: Exception) {
                listener.fail(exception)
            }
        }

    /**
     * Completes the continuation at most once, whichever callback, failure or cancellation comes
     * first, and always unregisters itself from the LocationManager.
     */
    @Suppress("DEPRECATION")
    private class SingleFixListener(
        private val locationManager: LocationManager,
        private val continuation: CancellableContinuation<Location?>,
    ) : LocationListener {
        private val completed = AtomicBoolean(false)

        override fun onLocationChanged(location: Location) {
            finish { continuation.resume(location) }
        }

        override fun onProviderDisabled(provider: String) {
            finish { continuation.resume(null) }
        }

        override fun onProviderEnabled(provider: String) = Unit

        override fun onStatusChanged(
            provider: String?,
            status: Int,
            extras: android.os.Bundle?,
        ) = Unit

        fun fail(error: Throwable) {
            finish { continuation.resumeWithException(error) }
        }

        /** Called when the coroutine was cancelled: nothing to resume, only clean up. */
        fun cancel() {
            completed.set(true)
            removeUpdates()
        }

        private inline fun finish(deliver: () -> Unit) {
            if (!completed.compareAndSet(false, true)) return
            removeUpdates()
            deliver()
        }

        private fun removeUpdates() {
            try {
                locationManager.removeUpdates(this)
            } catch (_: RuntimeException) {
                // The manager may already have dropped the listener.
            }
        }
    }

    private companion object {
        const val LOCATION_TIMEOUT_MILLIS = 25_000L
    }
}
