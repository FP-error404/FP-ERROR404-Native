package com.fperror404.app.ui.dashboard

import com.fperror404.app.ui.common.RecentActivityList
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val HomeNight = Color(0xFF090614)
private val HomePanel = Color(0xFF18102B)
private val HomePink = Color(0xFFFF65D9)
private val HomeViolet = Color(0xFFB78AFF)
private val HomeMuted = Color(0xFFB9AEC9)

@Composable
fun HomeDashboardScreen(
    onOpenTools: () -> Unit,
    onOpenNetworkRecon: () -> Unit,
    onOpenApkIntelligence: () -> Unit,
    onOpenTrafficShield: () -> Unit,
    onOpenVulnerabilityReport: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HomeNight)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "SAKURA CYBER INTELLIGENCE",
                color = HomePink,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.8.sp,
            )
            Text(
                text = "FP-ERROR404 M14+",
                color = Color.White,
                fontSize = 27.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = "LOCAL SECURITY COMMAND CENTER",
                color = HomeMuted,
                fontSize = 10.sp,
                letterSpacing = 1.2.sp,
            )
        }

        RealtimeClockWidget()

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = HomePanel),
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF31164A), Color(0xFF171027), Color(0xFF102735)),
                        ),
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("SYSTEM OVERVIEW", color = HomePink, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("Your local security hub", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Pemindaian dan pemeriksaan berjalan di perangkat sesuai izin yang diberikan. Status di bawah adalah ringkasan modul, bukan klaim bahwa perangkat sedang dipantau secara menyeluruh.",
                    color = HomeMuted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill("LOCAL-FIRST", Color(0xFF62E6B4))
                    StatusPill("ANDROID 8.0+", HomeViolet)
                }
            }
        }

        Text("QUICK ACCESS", color = HomePink, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            QuickToolCard(
                modifier = Modifier.weight(1f),
                title = "Network Recon",
                code = "M14",
                detail = "Perangkat di jaringan lokal milik sendiri.",
                onClick = onOpenNetworkRecon,
            )
            QuickToolCard(
                modifier = Modifier.weight(1f),
                title = "APK Intelligence",
                code = "M15",
                detail = "Izin dan komponen aplikasi terpasang.",
                onClick = onOpenApkIntelligence,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            QuickToolCard(
                modifier = Modifier.weight(1f),
                title = "Traffic Shield",
                code = "M17 · EXPERIMENTAL",
                detail = "Filter DNS lokal; uji sebelum dipakai harian.",
                onClick = onOpenTrafficShield,
            )
            QuickToolCard(
                modifier = Modifier.weight(1f),
                title = "Risk Report",
                code = "M18",
                detail = "Ringkasan temuan keamanan per aset.",
                onClick = onOpenVulnerabilityReport,
            )
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenTools),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF231538)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("OPEN MODULE HUB", color = HomePink, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text("Lihat semua tools FP-ERROR404", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Text("→", color = HomePink, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            }
        }

        Text("RECENT ACTIVITY", color = HomePink, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = HomePanel),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RecentActivityList()
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun StatusPill(label: String, color: Color) {
    Card(shape = RoundedCornerShape(50), colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.13f))) {
        Text(label, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun QuickToolCard(
    modifier: Modifier,
    title: String,
    code: String,
    detail: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = HomePanel),
    ) {
        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(code, color = HomeViolet, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(detail, color = HomeMuted, fontSize = 10.sp, lineHeight = 14.sp)
        }
    }
}
