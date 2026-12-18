package com.fperror404.app.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private val Indonesia = Locale.forLanguageTag("id-ID")
private val DateFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Indonesia)
private val TimeFormat = DateTimeFormatter.ofPattern("HH:mm:ss", Indonesia)
private val NeonPink = Color(0xFFFF10F0)
private val NeonCyan = Color(0xFF00FFFF)

/** Only this widget recomposes on each tick; the clock stops while the screen is not resumed. */
@Composable
fun RealtimeClockWidget(modifier: Modifier = Modifier) {
    val owner = LocalLifecycleOwner.current
    val now by produceState(initialValue = ZonedDateTime.now(), owner) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = ZonedDateTime.now() // picks up time zone changes too
                delay(1000L - System.currentTimeMillis() % 1000L) // align to the next second
            }
        }
    }
    // Follow the system font size, capped at 1.3x so the time never gets cut off.
    val fontScale = LocalDensity.current.fontScale
    val cap = if (fontScale > 1.3f) 1.3f / fontScale else 1f

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0x99140D24)),
        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.4f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(
                text = "${TimeFormat.format(now)} ${zoneLabel(now)}",
                color = NeonPink,
                fontSize = (22f * cap).sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = DateFormat.format(now),
                color = NeonCyan,
                fontSize = (12f * cap).sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
            )
        }
    }
}

private fun zoneLabel(time: ZonedDateTime): String = when (time.zone.id) {
    "Asia/Jakarta", "Asia/Pontianak" -> "WIB"
    "Asia/Makassar", "Asia/Ujung_Pandang" -> "WITA"
    "Asia/Jayapura" -> "WIT"
    else -> "GMT" + time.offset.id.replace("Z", "+00:00")
}
