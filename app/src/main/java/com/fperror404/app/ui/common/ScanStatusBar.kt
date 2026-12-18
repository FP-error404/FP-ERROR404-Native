package com.fperror404.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

enum class SaveStatus { NONE, SAVING, SAVED, FAILED }

suspend fun saveStatusOf(block: suspend () -> Unit): SaveStatus = try {
    block()
    SaveStatus.SAVED
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    SaveStatus.FAILED
}

@Composable
fun ScanStatusBar(saveStatus: SaveStatus, onRetry: () -> Unit, onCancel: (() -> Unit)? = null) {
    if (saveStatus == SaveStatus.NONE && onCancel == null) return
    Row(
        modifier = Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (saveStatus) {
            SaveStatus.NONE -> Unit
            SaveStatus.SAVING -> Text("Menyimpan ke M18…")
            SaveStatus.SAVED -> Text("Tersimpan di M18")
            SaveStatus.FAILED -> Text("Gagal simpan ke M18")
        }
        if (saveStatus == SaveStatus.FAILED) TextButton(onClick = onRetry) { Text("Coba lagi") }
        if (onCancel != null) TextButton(onClick = onCancel) { Text("Batalkan scan") }
    }
}
