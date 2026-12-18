package com.fperror404.app.ui.common

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.fperror404.app.FPError404Application
import com.fperror404.domain.model.ScanResultBundle
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** Latest saved scans (M08, M12, M14, M15), read from the local database. */
@Composable
fun RecentActivityList() {
    val app = LocalContext.current.applicationContext as? FPError404Application
    val scans by produceState<List<ScanResultBundle>?>(initialValue = null, app) {
        val repository = app?.container?.intelligenceRepository ?: return@produceState
        repository.observeRecentScans(limit = 5)
            .map { runs -> runs.mapNotNull { repository.getScanResult(it.id) } }
            .catch { emit(emptyList()) }
            .collect { value = it }
    }
    val list = scans ?: return Text("Memuat aktivitas…", color = Color.White, fontSize = 13.sp)
    if (list.isEmpty()) {
        Text("Belum ada scan tersimpan", color = Color.White, fontSize = 13.sp)
    }
    val time = DateTimeFormatter.ofPattern("dd MMM HH:mm").withZone(ZoneId.systemDefault())
    list.forEach { scan ->
        val tool = scan.providerResults.firstOrNull()?.providerId ?: "Scan"
        Text(scan.asset.value, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(
            "$tool · ${time.format(scan.scanRun.startedAt)} · ${scan.findings.size} temuan",
            color = Color(0xFFCFC2E0),
            fontSize = 11.sp,
        )
    }
}
