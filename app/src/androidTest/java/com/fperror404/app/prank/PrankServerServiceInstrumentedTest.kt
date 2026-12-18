package com.fperror404.app.prank

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Lifecycle tests for the M13 foreground service on a real device or emulator.
 *
 * They deliberately do not depend on a usable Wi-Fi network: whether or not the HTTPS listener
 * manages to start, the invariant under test is that STOP / PANIC STOP always leave no running
 * server, no pairing code, and every effect switched off.
 */
@RunWith(AndroidJUnit4::class)
class PrankServerServiceInstrumentedTest {
    private val context: Context =
        InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule
    val permissions: GrantPermissionRule = if (Build.VERSION.SDK_INT >= 33) {
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        GrantPermissionRule.grant()
    }

    private fun serviceIntent(action: String? = null) =
        Intent(context, PrankServerService::class.java).apply { this.action = action }

    private fun waitUntil(timeoutMillis: Long = 10_000L, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(100)
        }
        return condition()
    }

    private fun assertNothingIsRunning() {
        assertFalse("server must not be running", M13RuntimeState.serverRunning.value)
        assertEquals("pairing code must be revoked", "", M13RuntimeState.pairingCode.value)
        assertEquals("address must be cleared", "", M13RuntimeState.serverAddress.value)
        assertEquals("all effects must be off", PrankFlags(), M13RuntimeState.flags.value)
    }

    @Before
    fun resetSharedState() {
        M13RuntimeState.serverStopped("test reset")
    }

    @After
    fun stopServiceIfStillRunning() {
        context.startService(serviceIntent(PrankServerService.ACTION_PANIC_STOP))
        waitUntil { !M13RuntimeState.serverRunning.value }
    }

    @Test
    fun panicStopImmediatelyAfterStartLeavesNothingRunning() {
        ContextCompat.startForegroundService(context, serviceIntent(PrankServerService.ACTION_START))
        context.startService(serviceIntent(PrankServerService.ACTION_PANIC_STOP))

        assertTrue(
            "server still running after PANIC STOP",
            waitUntil { !M13RuntimeState.serverRunning.value },
        )
        assertNothingIsRunning()
    }

    @Test
    fun stopServerActionShutsDownAStartedService() {
        ContextCompat.startForegroundService(context, serviceIntent(PrankServerService.ACTION_START))
        // Give the service time to either open the listener or report why it could not.
        waitUntil(timeoutMillis = 5_000L) { M13RuntimeState.serverRunning.value }

        context.startService(serviceIntent(PrankServerService.ACTION_STOP_SERVER))

        assertTrue(
            "server still running after STOP_SERVER",
            waitUntil { !M13RuntimeState.serverRunning.value },
        )
        assertNothingIsRunning()
    }

    @Test
    fun stoppingTheServiceFromTheSystemRevokesThePairingCode() {
        ContextCompat.startForegroundService(context, serviceIntent(PrankServerService.ACTION_START))
        waitUntil(timeoutMillis = 5_000L) { M13RuntimeState.serverRunning.value }

        context.stopService(serviceIntent())

        assertTrue(
            "server still running after stopService",
            waitUntil { !M13RuntimeState.serverRunning.value },
        )
        assertEquals("", M13RuntimeState.pairingCode.value)
    }
}
