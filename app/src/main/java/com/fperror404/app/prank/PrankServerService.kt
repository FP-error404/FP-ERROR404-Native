package com.fperror404.app.prank

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.fperror404.app.MainActivity
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Explicitly started local-Wi-Fi demo server (HTTPS, pinned self-signed certificate).
 * Commands require the per-run pairing token and a fresh heartbeat. The service never starts
 * itself and PANIC STOP tears down the listener as well as every effect.
 *
 * Concurrency model: all effect state changes go through [gate] (heartbeat check + command are
 * one atomic step, watchdog expiry takes the same lock) and all torch writes go through [torch].
 */
class PrankServerService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = M13HeartbeatGate(HEARTBEAT_TIMEOUT_MS) { SystemClock.elapsedRealtime() }
    private val torch = TorchSequencer { enabled -> setTorchHardware(enabled) }

    @Volatile private var server: NanoHTTPD? = null
    @Volatile private var serverStarting: Boolean = false
    @Volatile private var activeToken: String = ""
    @Volatile private var stopping: Boolean = false
    @Volatile private var cameraTypeActive: Boolean = false
    @Volatile private var notificationMessage: String = "Menyiapkan server lokal…"

    private var heartbeatWatchdog: Job? = null

    // discoJob and mediaPlayer are only touched while holding the gate's lock;
    // torchCameraId is only touched from inside the TorchSequencer's lock.
    private var discoJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var torchCameraId: String? = null
    private lateinit var cameraManager: CameraManager

    override fun onCreate() {
        super.onCreate()
        cameraManager = getSystemService(CameraManager::class.java)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PANIC_STOP, ACTION_STOP_SERVER -> {
                panicStop()
                return START_NOT_STICKY
            }
            else -> startLocalServer()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startLocalServer() {
        if (server != null || serverStarting) {
            // Already running. If CAMERA was granted after the first start, upgrade the foreground
            // service type so torch commands keep working with the screen off / app in background.
            if (!cameraTypeActive && hasCameraPermission()) startAsForeground()
            return
        }
        serverStarting = true
        startAsForeground()
        serviceScope.launch {
            try {
                val candidate = AndroidLocalNetworkResolver(applicationContext).resolve()
                if (candidate == null) {
                    M13RuntimeState.serverStopped("Wi-Fi IPv4 tidak ditemukan. Sambungkan kedua HP ke Wi-Fi yang sama.")
                    stopSelf()
                    return@launch
                }

                val identity = M13TlsIdentity.generate(candidate.address)
                val token = generatePairingToken()
                val pairing = M13PairingCode.create(token, identity.certificateDer)
                activeToken = token

                val address = candidate.address
                val localServer = object : NanoHTTPD(address, M13Protocol.PORT) {
                    override fun serve(session: IHTTPSession): Response = handleRequest(session)
                }
                localServer.makeSecure(
                    identity.sslContext.serverSocketFactory,
                    arrayOf(M13Protocol.TLS_PROTOCOL),
                )
                localServer.start(SOCKET_READ_TIMEOUT, false)
                if (!serviceScope.isActive || stopping) {
                    localServer.stop()
                    return@launch
                }
                server = localServer
                M13RuntimeState.serverStarted("$address:${M13Protocol.PORT}", pairing.code)
                if (!NotificationManagerCompat.from(this@PrankServerService).areNotificationsEnabled()) {
                    M13RuntimeState.setMessage(
                        "Notifikasi dimatikan · tombol PANIC STOP di notifikasi tidak terlihat. Pakai PANIC STOP di dalam aplikasi.",
                    )
                }
                updateNotification("HTTPS aktif di $address:${M13Protocol.PORT} (${candidate.interfaceName})")
                startHeartbeatWatchdog()
            } catch (error: Exception) {
                stopAllPranks()
                M13RuntimeState.serverStopped("Gagal membuka server: ${error.message ?: "port tidak tersedia"}")
                stopSelf()
            } finally {
                serverStarting = false
            }
        }
    }

    private fun handleRequest(session: IHTTPSession): Response {
        if (stopping || !serviceScope.isActive) {
            return respond(Response.Status.SERVICE_UNAVAILABLE, "Server stopping")
        }
        if (session.method != Method.POST) {
            return respond(Response.Status.METHOD_NOT_ALLOWED, "POST only")
        }
        val suppliedToken = session.headers[HEADER_TOKEN_LOWERCASE].orEmpty()
        if (!tokenMatches(suppliedToken)) {
            return respond(Response.Status.UNAUTHORIZED, "Pairing token tidak valid")
        }

        return when (session.uri) {
            "/heartbeat" ->
                if (gate.beat()) {
                    respond(Response.Status.OK, "heartbeat-ok")
                } else {
                    respond(Response.Status.SERVICE_UNAVAILABLE, "Server stopping")
                }
            // Stopping is always safe, so it does not need a fresh heartbeat.
            "/stopall" -> {
                stopAllPranks()
                respond(Response.Status.OK, "all-pranks-stopped")
            }
            "/flashlight" -> command(session) { enabled ->
                if (setFlashlight(enabled)) ok("flashlight") else permissionOrHardwareError()
            }
            "/disco" -> command(session) { enabled ->
                if (setDisco(enabled)) ok("disco") else permissionOrHardwareError()
            }
            "/sound" -> command(session) { enabled ->
                if (setSound(enabled)) {
                    ok("sound")
                } else {
                    respond(Response.Status.CONFLICT, "Letakkan ghost_prank.mp3 di app/src/main/res/raw/")
                }
            }
            "/strobe" -> command(session) { enabled ->
                updateFlags { it.copy(strobe = enabled) }
                ok("strobe")
            }
            "/fakelock" -> command(session) { enabled ->
                updateFlags { it.copy(fakeLock = enabled) }
                ok("fakelock")
            }
            else -> respond(Response.Status.NOT_FOUND, "Unknown endpoint")
        }
    }

    /** Heartbeat check and effect change happen as one step under the gate's lock. */
    private fun command(session: IHTTPSession, action: (Boolean) -> Response): Response {
        val enabled = readState(session) ?: return badState()
        return when (val outcome = gate.runIfFresh { action(enabled) }) {
            is M13HeartbeatGate.Outcome.Allowed -> outcome.value
            M13HeartbeatGate.Outcome.Stale ->
                respond(Response.Status.CONFLICT, "Heartbeat missing or expired")
            M13HeartbeatGate.Outcome.Closed ->
                respond(Response.Status.SERVICE_UNAVAILABLE, "Server stopping")
        }
    }

    private fun readState(session: IHTTPSession): Boolean? = when (
        session.parameters["state"]?.firstOrNull()?.lowercase()
    ) {
        "on" -> true
        "off" -> false
        else -> null
    }

    private fun updateFlags(transform: (PrankFlags) -> PrankFlags) {
        M13RuntimeState.setFlags(transform(M13RuntimeState.flags.value))
    }

    private fun setFlashlight(enabled: Boolean): Boolean = gate.withLock {
        if (stopping) return@withLock false
        invalidateDisco()
        val applied = if (enabled && !hasCameraPermission()) false else torch.set(enabled)
        if (!applied) torch.set(false) // fail closed: never leave the torch in an unknown state
        updateFlags { it.copy(flashlight = applied && enabled, disco = false) }
        applied
    }

    private fun setDisco(enabled: Boolean): Boolean = gate.withLock {
        if (stopping) return@withLock false
        val generation = invalidateDisco()
        if (!enabled) {
            val torchOff = torch.set(false)
            updateFlags { it.copy(disco = false, flashlight = false) }
            return@withLock torchOff || !hasCameraPermission()
        }
        if (!hasCameraPermission() || !torch.setIfCurrent(generation, true)) {
            torch.set(false)
            updateFlags { it.copy(disco = false, flashlight = false) }
            return@withLock false
        }
        updateFlags { it.copy(disco = true, flashlight = false) }
        startDiscoLoop(generation)
        true
    }

    /**
     * Cancels the running Disco loop and bumps the torch generation. After this returns the old
     * loop can no longer write to the torch, so the caller's next torch write is final.
     */
    private fun invalidateDisco(): Long {
        val generation = torch.invalidate()
        discoJob?.cancel()
        discoJob = null
        return generation
    }

    private fun startDiscoLoop(generation: Long) {
        discoJob = serviceScope.launch {
            var torchOn = true
            while (isActive) {
                delay(DISCO_INTERVAL_MS)
                torchOn = !torchOn
                if (!torch.setIfCurrent(generation, torchOn)) break
            }
            // Only reached when the loop ended by itself (hardware failure or stale generation);
            // cancellation exits through the CancellationException thrown by delay().
            gate.withLock {
                if (torch.isCurrent(generation)) {
                    torch.set(false)
                    updateFlags { it.copy(disco = false) }
                }
            }
        }
    }

    private fun setSound(enabled: Boolean): Boolean = gate.withLock {
        if (stopping && enabled) return@withLock false
        if (!enabled) {
            releaseMediaPlayer()
            updateFlags { it.copy(sound = false) }
            return@withLock true
        }
        if (mediaPlayer?.isPlaying == true) return@withLock true
        releaseMediaPlayer()
        val soundId = resources.getIdentifier("ghost_prank", "raw", packageName)
        if (soundId == 0) return@withLock false
        val player = try {
            MediaPlayer.create(this, soundId)
        } catch (_: RuntimeException) {
            null
        } ?: return@withLock false
        try {
            player.isLooping = true
            player.setVolume(0.5f, 0.5f)
            player.setOnErrorListener { failedPlayer, _, _ ->
                gate.withLock {
                    failedPlayer.release()
                    if (mediaPlayer === failedPlayer) mediaPlayer = null
                    updateFlags { it.copy(sound = false) }
                }
                true
            }
            player.start()
            mediaPlayer = player
            updateFlags { it.copy(sound = true) }
            true
        } catch (_: IllegalStateException) {
            player.release()
            false
        }
    }

    private fun releaseMediaPlayer() {
        mediaPlayer?.let { player ->
            try {
                if (player.isPlaying) player.stop()
            } catch (_: IllegalStateException) {
                // Player may already have entered an error state.
            } finally {
                player.release()
            }
        }
        mediaPlayer = null
    }

    @SuppressLint("MissingPermission") // Guarded by hasCameraPermission() immediately above camera access.
    private fun setTorchHardware(enabled: Boolean): Boolean {
        if (!hasCameraPermission()) return false
        return try {
            val cameraId = torchCameraId ?: cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }?.also { torchCameraId = it } ?: return false
            cameraManager.setTorchMode(cameraId, enabled)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: CameraAccessException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun permissionOrHardwareError(): Response = if (!hasCameraPermission()) {
        respond(Response.Status.FORBIDDEN, "CAMERA permission belum diberikan di HP B")
    } else {
        respond(Response.Status.CONFLICT, "Flashlight tidak tersedia atau sedang dipakai aplikasi lain")
    }

    private fun stopAllPranks() {
        gate.withLock {
            invalidateDisco()
            torch.set(false)
            releaseMediaPlayer()
            M13RuntimeState.setFlags(PrankFlags())
        }
    }

    private fun startHeartbeatWatchdog() {
        heartbeatWatchdog?.cancel()
        heartbeatWatchdog = serviceScope.launch {
            while (isActive) {
                // Expiry check and effect shutdown share the command lock, so no request that
                // passed the freshness check can switch an effect on again afterwards.
                val expired = gate.expireIfStale { stopAllPranks() }
                if (expired) {
                    // Expiry ends this pairing session, not merely the current effects. The code
                    // is revoked and the listener is closed; restarting generates a new token/key.
                    activeToken = ""
                    server?.stop()
                    server = null
                    M13RuntimeState.serverStopped(
                        "Session expired: heartbeat hilang lebih dari 5 detik. Start ulang dan pairing kembali.",
                    )
                    stopSelf()
                    return@launch
                }
                delay(WATCHDOG_INTERVAL_MS)
            }
        }
    }

    private fun tokenMatches(candidate: String): Boolean {
        val expected = activeToken
        if (candidate.isBlank() || expected.isBlank()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            candidate.toByteArray(Charsets.UTF_8),
        )
    }

    private fun respond(status: Response.IStatus, message: String): Response =
        NanoHTTPD.newFixedLengthResponse(status, NanoHTTPD.MIME_PLAINTEXT, message).apply {
            addHeader("Cache-Control", "no-store")
            addHeader("X-Content-Type-Options", "nosniff")
        }

    private fun ok(name: String): Response = respond(Response.Status.OK, "$name-ok")

    private fun badState(): Response = respond(Response.Status.BAD_REQUEST, "state must be on or off")

    private fun panicStop() {
        stopping = true
        gate.close() // from here on no command can pass the gate
        stopAllPranks()
        heartbeatWatchdog?.cancel()
        heartbeatWatchdog = null
        server?.stop()
        server = null
        serverStarting = false
        activeToken = ""
        M13RuntimeState.serverStopped("PANIC STOP · server dan semua prank sudah dihentikan")
        serviceScope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /**
     * The `camera` foreground-service type is only added when CAMERA is already granted: on
     * Android 14+ startForeground() throws SecurityException for a camera-type service without that
     * runtime permission, which would stop the whole server from starting just because the
     * optional flashlight feature has no permission yet.
     */
    private fun startAsForeground() {
        val notification = buildNotification(notificationMessage)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification)
            return
        }
        val baseTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasCameraPermission()) {
            try {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    baseTypes or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA,
                )
                cameraTypeActive = true
                return
            } catch (_: SecurityException) {
                // Camera type refused (for example the app is not visible). Fall back below.
            }
        }
        startForeground(NOTIFICATION_ID, notification, baseTypes)
        cameraTypeActive = false
    }

    private fun updateNotification(message: String) {
        notificationMessage = message
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun buildNotification(message: String): Notification {
        val panicIntent = Intent(this, PrankServerService::class.java).apply { action = ACTION_PANIC_STOP }
        val panicPendingIntent = PendingIntent.getService(
            this,
            PANIC_REQUEST_CODE,
            panicIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openIntent = Intent(this, MainActivity::class.java)
        val openPendingIntent = PendingIntent.getActivity(
            this,
            OPEN_REQUEST_CODE,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("M13 · Local Prank Server")
            .setContentText(message)
            .setContentIntent(openPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "PANIC STOP", panicPendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "M13 Local Prank Server",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Status server lokal dan tombol PANIC STOP"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun generatePairingToken(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    override fun onDestroy() {
        stopping = true
        gate.close()
        stopAllPranks()
        heartbeatWatchdog?.cancel()
        server?.stop()
        server = null
        activeToken = ""
        serviceScope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (M13RuntimeState.serverRunning.value) {
            M13RuntimeState.serverStopped("Server dihentikan")
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.fperror404.app.prank.START"
        const val ACTION_STOP_SERVER = "com.fperror404.app.prank.STOP_SERVER"
        const val ACTION_PANIC_STOP = "com.fperror404.app.prank.PANIC_STOP"
        private const val CHANNEL_ID = "m13_prank_server"
        private const val NOTIFICATION_ID = 1301
        private const val PANIC_REQUEST_CODE = 1302
        private const val OPEN_REQUEST_CODE = 1303
        private const val SOCKET_READ_TIMEOUT = 5_000
        private const val HEARTBEAT_TIMEOUT_MS = 5_000L
        private const val WATCHDOG_INTERVAL_MS = 250L
        private const val DISCO_INTERVAL_MS = 500L

        /** NanoHTTPD lower-cases incoming header names. */
        private val HEADER_TOKEN_LOWERCASE = M13Protocol.HEADER_TOKEN.lowercase()
    }
}
