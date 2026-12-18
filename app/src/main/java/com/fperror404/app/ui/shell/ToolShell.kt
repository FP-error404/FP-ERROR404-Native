package com.fperror404.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fperror404.app.ui.design.ToolPalette

private val ShellBarBackground = Color(0xFF0A0714)
private val ShellOnAccent = Color(0xFF0B0914)

/**
 * Frame that turns a tool screen into its own mini-app: dedicated toolbar with a Back
 * button, the tool's accent colour applied to the whole subtree, and a static accent glow
 * behind the content. Nothing here animates continuously.
 */
@Composable
fun ToolShell(
    palette: ToolPalette,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // Re-colour Material components (buttons, checkboxes, labels that use `primary`) so each
    // tool picks up its own accent without every screen having to know about palettes.
    val toolColors = MaterialTheme.colorScheme.copy(
        primary = palette.accent,
        onPrimary = ShellOnAccent,
    )
    MaterialTheme(colorScheme = toolColors) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            ToolTopBar(palette = palette, onBack = onBack)
            scopeNote(palette.code)?.let { note ->
                Text(
                    text = note,
                    color = palette.accent,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .drawBehind {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(palette.accent.copy(alpha = 0.10f), Color.Transparent),
                                startY = 0f,
                                endY = 180.dp.toPx(),
                            ),
                            size = Size(size.width, 180.dp.toPx()),
                        )
                    }
                    // Inside a tool the system navigation bar is visible; keep content above it.
                    .navigationBarsPadding(),
            ) {
                content()
            }
        }
    }
}

/** Batas cakupan tiap tool, supaya hasilnya tidak dibaca berlebihan. */
private fun scopeNote(code: String): String? = when (code) {
    "M04.2" -> "Lookup mengirim IP ke ipwho.is; lokasi hanya perkiraan."
    "M08" -> "Hanya port terpilih; tanpa respons belum tentu tertutup."
    "M10.1" -> "Menyaring notifikasi, tidak memblokir pesan di aplikasi asal."
    "M12" -> "Audit pasif, bukan vulnerability scan penuh. Hostname publik dikirim ke DNS Cloudflare."
    "M14" -> "Host yang tidak merespons probe tidak akan terlihat."
    "M15" -> "Hanya aplikasi yang terlihat oleh Android, bukan semua paket."
    "M17" -> "Eksperimental: hanya DNS IPv4, bukan proteksi semua trafik."
    else -> null
}

@Composable
private fun ToolTopBar(palette: ToolPalette, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ShellBarBackground)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 4.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = "Back" }
                    .clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "←",
                    color = palette.accent,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(
                modifier = Modifier
                    .padding(start = 2.dp, end = 12.dp)
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(palette.accentDim)
                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = palette.symbol,
                    color = palette.accent,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = palette.title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${palette.code} · ${palette.tagline}",
                    color = palette.accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.1.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(palette.accent.copy(alpha = 0.85f), palette.accent.copy(alpha = 0.05f)),
                    ),
                ),
        )
    }
}
