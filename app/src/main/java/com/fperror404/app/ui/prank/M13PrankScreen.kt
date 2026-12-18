package com.fperror404.app.ui.prank

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fperror404.app.prank.M13PairingCode
import com.fperror404.app.prank.M13RemoteClient
import com.fperror404.app.prank.M13RuntimeState
import com.fperror404.app.prank.PrankServerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun M13PrankScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val remoteClient = remember { M13RemoteClient() }

    val serverRunning by M13RuntimeState.serverRunning.collectAsStateWithLifecycle()
    val serverAddress by M13RuntimeState.serverAddress.collectAsStateWithLifecycle()
    val pairingCode by M13RuntimeState.pairingCode.collectAsStateWithLifecycle()
    val serverMessage by M13RuntimeState.serverMessage.collectAsStateWithLifecycle()

    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    // The user can revoke notification access at any time (also while the server runs).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    var targetIp by remember { mutableStateOf("") }
    var targetCode by remember { mutableStateOf("") }
    var connectedIp by remember { mutableStateOf("") }
    var connectedCode by remember { mutableStateOf("") }
    var connected by remember { mutableStateOf(false) }
    var connectionMessage by remember { mutableStateOf("Disconnected") }
    var busy by remember { mutableStateOf(false) }
    var flashlightOn by remember { mutableStateOf(false) }
    var discoOn by remember { mutableStateOf(false) }
    var soundOn by remember { mutableStateOf(false) }
    var strobeOn by remember { mutableStateOf(false) }
    var fakeLockOn by remember { mutableStateOf(false) }
    var showStrobeWarning by remember { mutableStateOf(false) }

    fun startServer() {
        val intent = Intent(context, PrankServerService::class.java).apply {
            action = PrankServerService.ACTION_START
        }
        ContextCompat.startForegroundService(context, intent)
    }

    // In-app PANIC STOP: does not depend on the notification shade being visible.
    fun panicStopServer() {
        val intent = Intent(context, PrankServerService::class.java).apply {
            action = PrankServerService.ACTION_PANIC_STOP
        }
        context.startService(intent)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startServer() else {
            M13RuntimeState.setMessage("Izin notifikasi dibutuhkan agar tombol PANIC STOP terlihat di notification shade.")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        M13RuntimeState.setMessage(
            if (granted) "Izin kamera diberikan · flashlight/disco siap digunakan"
            else "Izin kamera ditolak · flashlight/disco akan ditolak dengan aman",
        )
    }

    fun requestStartServer() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startServer()
        }
    }

    LaunchedEffect(connected, connectedIp, connectedCode) {
        if (connected) {
            while (isActive) {
                val tickStarted = SystemClock.elapsedRealtime()
                val heartbeatOk = withContext(Dispatchers.IO) {
                    remoteClient.heartbeat(connectedIp, connectedCode)
                }
                if (!heartbeatOk) {
                    connected = false
                    flashlightOn = false
                    discoOn = false
                    soundOn = false
                    strobeOn = false
                    fakeLockOn = false
                    connectionMessage = "Disconnected · target heartbeat gagal"
                    break
                }
                val elapsed = SystemClock.elapsedRealtime() - tickStarted
                delay((2_000L - elapsed).coerceAtLeast(100L))
            }
        }
    }

    fun sendToggle(endpoint: String, enabled: Boolean, update: (Boolean) -> Unit) {
        if (!connected || busy) return
        scope.launch {
            busy = true
            val success = withContext(Dispatchers.IO) {
                remoteClient.setPrank(connectedIp, connectedCode, endpoint, enabled)
            }
            busy = false
            if (success) {
                update(enabled)
                connectionMessage = "Connected · $endpoint ${if (enabled) "ON" else "OFF"}"
            } else {
                connectionMessage = when (endpoint) {
                    "flashlight", "disco" -> "Perintah ditolak · cek izin CAMERA di HP B"
                    "sound" -> "Audio belum tersedia atau perintah ditolak"
                    else -> "Perintah gagal · cek koneksi dan heartbeat"
                }
            }
        }
    }

    fun requestStrobeToggle(enabled: Boolean) {
        if (enabled) {
            showStrobeWarning = true
        } else {
            sendToggle("strobe", false) { strobeOn = it }
        }
    }

    fun stopAllRemotePranks() {
        if (!connected || busy) return
        scope.launch {
            busy = true
            val success = withContext(Dispatchers.IO) {
                remoteClient.stopAll(connectedIp, connectedCode)
            }
            busy = false
            if (success) {
                flashlightOn = false
                discoOn = false
                soundOn = false
                strobeOn = false
                fakeLockOn = false
                connectionMessage = "STOP ALL berhasil · semua efek target dimatikan"
            } else {
                connectionMessage = "STOP ALL gagal · heartbeat atau koneksi terputus"
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (serverRunning) {
            PanicStopBar(
                notificationsEnabled = notificationsEnabled,
                onPanicStop = ::panicStopServer,
            )
        }
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "M13 · REMOTE PRANK CONTROLLER",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "LOCAL WI-FI ONLY · HTTPS + PAIRING CODE · AUTO STOP 5s",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )

        TargetServerCard(
            running = serverRunning,
            address = serverAddress,
            pairingCode = pairingCode,
            message = serverMessage,
            onStart = ::requestStartServer,
            onStop = {
                context.stopService(Intent(context, PrankServerService::class.java))
            },
            onCopyCode = { copyToClipboard(context, pairingCode) },
            onGrantCamera = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    M13RuntimeState.setMessage("Izin kamera sudah aktif")
                } else {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            },
        )

        RemoteClientCard(
            targetIp = targetIp,
            onTargetIpChange = { targetIp = it },
            targetCode = targetCode,
            onTargetCodeChange = { targetCode = it },
            connected = connected,
            connectionMessage = connectionMessage,
            busy = busy,
            onConnect = {
                val ip = targetIp.trim()
                val code = targetCode.trim()
                if (!M13RemoteClient.isPrivateIpv4(ip)) {
                    connectionMessage = "Masukkan IPv4 privat target (10.x, 172.16-31.x, atau 192.168.x)"
                } else if (M13PairingCode.parse(code) == null) {
                    connectionMessage = "Pairing code tidak valid · salin ulang dari HP B (format token.sidikjari)"
                } else {
                    scope.launch {
                        busy = true
                        val success = withContext(Dispatchers.IO) { remoteClient.heartbeat(ip, code) }
                        busy = false
                        if (success) {
                            connectedIp = ip
                            connectedCode = code
                            connected = true
                            connectionMessage = "Connected · heartbeat setiap 2 detik"
                        } else {
                            connectionMessage = "Connect gagal · cek IP, pairing code, Wi-Fi yang sama, dan server HP B"
                        }
                    }
                }
            },
            onDisconnect = {
                stopAllRemotePranks()
                connected = false
                connectionMessage = "Disconnected · server akan menghentikan sesi setelah timeout 5 detik"
                flashlightOn = false
                discoOn = false
                soundOn = false
                strobeOn = false
                fakeLockOn = false
            },
            flashlightOn = flashlightOn,
            discoOn = discoOn,
            soundOn = soundOn,
            strobeOn = strobeOn,
            fakeLockOn = fakeLockOn,
            onFlashlight = { sendToggle("flashlight", it) { flashlightOn = it } },
            onDisco = { sendToggle("disco", it) { discoOn = it } },
            onSound = { sendToggle("sound", it) { soundOn = it } },
            onStrobe = ::requestStrobeToggle,
            onFakeLock = { sendToggle("fakelock", it) { fakeLockOn = it } },
            onStopAll = ::stopAllRemotePranks,
        )

        Text(
            text = "Safety: komunikasi HTTPS dengan sertifikat yang dikunci lewat pairing code. Efek hanya aktif pada HP B setelah pairing. Jika heartbeat berhenti >5 detik, semua efek dihentikan, sesi ditutup, dan pairing ulang diwajibkan. Tombol PANIC STOP ada di bagian atas layar ini dan di notifikasi HP B.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
        if (showStrobeWarning) {
            AlertDialog(
                onDismissRequest = { showStrobeWarning = false },
                title = { Text("Peringatan efek berkedip") },
                text = {
                    Text(
                        "Perubahan warna berkala dapat menyebabkan ketidaknyamanan atau memicu kejang " +
                            "pada orang yang sensitif terhadap cahaya. Jangan aktifkan pada orang yang " +
                            "tidak menyetujuinya. Efek ini dibuat lebih lambat (600 ms per perubahan), " +
                            "tetapi tetap merupakan efek berkedip."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showStrobeWarning = false
                            sendToggle("strobe", true) { strobeOn = it }
                        },
                    ) { Text("SAYA PAHAM · AKTIFKAN") }
                },
                dismissButton = {
                    TextButton(onClick = { showStrobeWarning = false }) { Text("BATAL") }
                },
            )
        }
    }
}

@Composable
private fun PanicStopBar(
    notificationsEnabled: Boolean,
    onPanicStop: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Button(
            onClick = onPanicStop,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text("PANIC STOP · HENTIKAN SERVER & SEMUA EFEK", fontWeight = FontWeight.ExtraBold)
        }
        if (!notificationsEnabled) {
            Text(
                text = "Notifikasi aplikasi dimatikan, jadi tombol PANIC STOP di notification shade tidak muncul. Gunakan tombol di atas.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun TargetServerCard(
    running: Boolean,
    address: String,
    pairingCode: String,
    message: String,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onCopyCode: () -> Unit,
    onGrantCamera: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Text("HP B · TARGET / SERVER", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (running) {
                Text("https://$address", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Text("PAIRING CODE (token.sidik jari sertifikat)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                Text(pairingCode, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onCopyCode, modifier = Modifier.weight(1f)) { Text("COPY CODE") }
                    Button(
                        onClick = onStop,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) { Text("STOP SERVER") }
                }
            } else {
                Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("START TARGET SERVER") }
            }
            OutlinedButton(onClick = onGrantCamera, modifier = Modifier.fillMaxWidth()) {
                Text("GRANT CAMERA PERMISSION (FLASH / DISCO)")
            }
            Text(
                "Server HTTPS hanya bind ke IPv4 Wi-Fi lokal pada port 8443. Sertifikat dan token dibuat baru setiap service dimulai.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RemoteClientCard(
    targetIp: String,
    onTargetIpChange: (String) -> Unit,
    targetCode: String,
    onTargetCodeChange: (String) -> Unit,
    connected: Boolean,
    connectionMessage: String,
    busy: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    flashlightOn: Boolean,
    discoOn: Boolean,
    soundOn: Boolean,
    strobeOn: Boolean,
    fakeLockOn: Boolean,
    onFlashlight: (Boolean) -> Unit,
    onDisco: (Boolean) -> Unit,
    onSound: (Boolean) -> Unit,
    onStrobe: (Boolean) -> Unit,
    onFakeLock: (Boolean) -> Unit,
    onStopAll: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("HP A · REMOTE / CLIENT", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(
                text = if (connected) "● CONNECTED" else "○ DISCONNECTED",
                color = if (connected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Bold,
            )
            Text(connectionMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = targetIp,
                onValueChange = onTargetIpChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !connected && !busy,
                label = { Text("IP target HP B") },
                placeholder = { Text("192.168.1.20") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            )
            OutlinedTextField(
                value = targetCode,
                onValueChange = onTargetCodeChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !connected && !busy,
                label = { Text("Pairing code dari HP B") },
                visualTransformation = PasswordVisualTransformation(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onConnect,
                    enabled = !connected && !busy,
                    modifier = Modifier.weight(1f),
                ) { Text(if (busy) "CONNECTING…" else "CONNECT") }
                OutlinedButton(
                    onClick = onDisconnect,
                    enabled = connected && !busy,
                    modifier = Modifier.weight(1f),
                ) { Text("DISCONNECT") }
            }

            Spacer(Modifier.height(2.dp))
            Text("REMOTE EFFECTS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
            PrankSwitchRow("Flashlight", "Nyalakan / matikan senter HP B", flashlightOn, connected && !busy, onFlashlight)
            PrankSwitchRow("Disco", "Flashlight HP B berkedip 500 ms ON / 500 ms OFF", discoOn, connected && !busy, onDisco)
            PrankSwitchRow("Ghost Sound", "Audio loop · volume maksimal 0.5", soundOn, connected && !busy, onSound)
            PrankSwitchRow("Strobe Screen", "Warna berubah setiap 600 ms · perlu konfirmasi dan hindari bila sensitif cahaya", strobeOn, connected && !busy, onStrobe)
            PrankSwitchRow("Fake Lock", "Layar in-app SYSTEM LOCKED · bisa ditutup", fakeLockOn, connected && !busy, onFakeLock)

            Button(
                onClick = onStopAll,
                enabled = connected && !busy,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("STOP ALL PRANKS", fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

@Composable
private fun PrankSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

private fun copyToClipboard(context: Context, text: String) {
    if (text.isBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("M13 pairing code", text))
}
