package com.fperror404.app.ui.crash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun CrashHubScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090614))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("CRASH · COMING SOON", color = Color(0xFFFF65D9), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
        Text("Alert & Alarm", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Modul Crash berdiri sendiri dan tidak digabungkan dengan RPC.",
            color = Color(0xFFB9AEC9),
            fontSize = 13.sp,
        )
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1B122B)),
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("CONSENT REQUIRED", color = Color(0xFFFF65D9), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("Crash session belum tersedia di build ini", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Rancangan sesi alarm hanya boleh mengirim pemberitahuan ke penerima yang sudah memasang FP-ERROR404, menyetujui sesi secara eksplisit, dan dapat menghentikannya kapan saja. Tidak ada fitur untuk membuat perangkat penerima macet, terkunci, atau tidak dapat digunakan.",
                    color = Color(0xFFB9AEC9),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
        }
    }
}
