package com.fperror404.app.ui.deviceaudit

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class AuditStatus(val label: String, val color: Color) {
    OK("OK", Color(0xFF4ADE80)),
    REVIEW("REVIEW", Color(0xFFFFC857)),
    INFO("INFO", Color(0xFF5BA8FF)),
    UNKNOWN("UNKNOWN", Color(0xFFB0A8C0)),
}

data class AuditCheck(val title: String, val status: AuditStatus, val evidence: String)

/** Pemeriksaan kondisi perangkat dari API Android yang bisa dibaca tanpa izin khusus. */
object DeviceAuditor {
    private inline fun check(title: String, block: () -> Pair<AuditStatus, String>): AuditCheck =
        try {
            val (status, evidence) = block()
            AuditCheck(title, status, evidence)
        } catch (e: Exception) {
            AuditCheck(title, AuditStatus.UNKNOWN, "Tidak bisa dibaca (${e.javaClass.simpleName}).")
        }

    fun run(context: Context): List<AuditCheck> {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return listOf(
            check("Kunci layar") {
                val km = context.getSystemService(KeyguardManager::class.java)
                if (km == null) AuditStatus.UNKNOWN to "KeyguardManager tidak tersedia."
                else if (km.isDeviceSecure) AuditStatus.OK to "PIN, pola, atau sandi aktif."
                else AuditStatus.REVIEW to "Tidak ada PIN, pola, atau sandi."
            },
            check("Patch keamanan") {
                val raw = Build.VERSION.SECURITY_PATCH
                val date = runCatching { LocalDate.parse(raw) }.getOrNull()
                if (date == null) {
                    AuditStatus.UNKNOWN to "Format patch tidak dikenali: $raw"
                } else {
                    val age = ChronoUnit.DAYS.between(date, LocalDate.now())
                    val text = "Patch $raw ($age hari lalu, menurut jam perangkat)."
                    if (age > 180) AuditStatus.REVIEW to text else AuditStatus.OK to text
                }
            },
            check("USB debugging") {
                val on = Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
                if (on) AuditStatus.REVIEW to "USB debugging aktif." else AuditStatus.OK to "USB debugging mati."
            },
            check("Opsi pengembang") {
                val on = Settings.Global.getInt(
                    context.contentResolver,
                    Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                    0,
                ) == 1
                AuditStatus.INFO to if (on) "Opsi pengembang aktif." else "Opsi pengembang mati."
            },
            check("Layanan aksesibilitas") {
                val am = context.getSystemService(AccessibilityManager::class.java)
                if (am == null) {
                    AuditStatus.UNKNOWN to "AccessibilityManager tidak tersedia."
                } else {
                    val names = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                        .map { it.resolveInfo.serviceInfo.packageName }
                        .distinct()
                    if (names.isEmpty()) AuditStatus.OK to "Tidak ada layanan aksesibilitas aktif."
                    else AuditStatus.REVIEW to "Aktif: ${names.joinToString()}"
                }
            },
            check("Akses notifikasi") {
                val raw = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                if (raw == null) {
                    AuditStatus.UNKNOWN to "Pengaturan tidak bisa dibaca."
                } else {
                    val pkgs = raw.split(':').filter { it.isNotBlank() }
                        .map { it.substringBefore('/') }.distinct()
                    when {
                        pkgs.isEmpty() -> AuditStatus.OK to "Tidak ada aplikasi dengan akses notifikasi."
                        pkgs.all { it == context.packageName } ->
                            AuditStatus.INFO to "Hanya aplikasi ini (Spam Shield)."
                        else -> AuditStatus.REVIEW to "Akses notifikasi: ${pkgs.joinToString()}"
                    }
                }
            },
            check("Device admin") {
                val dpm = context.getSystemService(DevicePolicyManager::class.java)
                val admins = dpm?.activeAdmins.orEmpty().map { it.packageName }.distinct()
                if (admins.isEmpty()) AuditStatus.OK to "Tidak ada device admin aktif."
                else AuditStatus.REVIEW to "Aktif: ${admins.joinToString()}"
            },
            check("VPN") {
                val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
                if (caps == null) AuditStatus.UNKNOWN to "Tidak ada jaringan aktif."
                else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    AuditStatus.INFO to "Jaringan aktif melewati VPN."
                } else {
                    AuditStatus.INFO to "Jaringan aktif tanpa VPN."
                }
            },
            check("Private DNS") {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val lp = cm?.activeNetwork?.let { cm.getLinkProperties(it) }
                    if (lp == null) {
                        AuditStatus.UNKNOWN to "Tidak ada jaringan aktif."
                    } else if (lp.isPrivateDnsActive) {
                        val host = lp.privateDnsServerName?.let { " ($it)" }.orEmpty()
                        AuditStatus.INFO to "Private DNS aktif$host."
                    } else {
                        AuditStatus.INFO to "Private DNS tidak aktif."
                    }
                } else {
                    AuditStatus.UNKNOWN to "Perlu Android 9 atau lebih baru."
                }
            },
        )
    }
}

@Composable
fun DeviceAuditRoute() {
    val context = LocalContext.current
    var checks by remember { mutableStateOf<List<AuditCheck>>(emptyList()) }
    var checkedAt by remember { mutableStateOf<String?>(null) }
    val muted = Color(0xFFB0A8C0)

    fun runAudit() {
        checks = DeviceAuditor.run(context)
        checkedAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm:ss"))
    }
    LaunchedEffect(Unit) { runAudit() }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Hanya memeriksa pengaturan yang bisa dibaca Android tanpa izin khusus. " +
                "Hasilnya bukti kondisi perangkat, bukan skor keamanan.",
            color = muted,
            fontSize = 12.sp,
        )
        checkedAt?.let { Text("Diperiksa: $it", color = muted, fontSize = 12.sp) }
        checks.forEach { c ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row {
                    Text(
                        c.title,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(c.status.label, color = c.status.color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text(c.evidence, color = muted, fontSize = 12.sp)
            }
        }
        Button(onClick = { runAudit() }) { Text("Periksa ulang") }
    }
}
