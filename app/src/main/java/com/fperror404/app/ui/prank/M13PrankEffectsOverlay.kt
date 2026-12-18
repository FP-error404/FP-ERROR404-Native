package com.fperror404.app.ui.prank

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.fperror404.app.prank.M13RuntimeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs

/** Visual effects stay inside this app's Compose window; no system-wide overlay is created. */
@Composable
fun M13PrankEffectsOverlay() {
    val flags by M13RuntimeState.flags.collectAsStateWithLifecycle()
    val colors = remember {
        listOf(
            Color(0xFFFF10F0),
            Color(0xFF00FFFF),
            Color(0xFFFFD740),
            Color(0xFF7C4DFF),
            Color(0xFF00E676),
        )
    }
    var colorIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(flags.strobe) {
        if (flags.strobe) {
            while (isActive) {
                colorIndex = (colorIndex + 1) % colors.size
                delay(600L)
            }
        } else {
            colorIndex = 0
        }
    }

    if (!flags.strobe && !flags.fakeLock) return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(50f)
            .background(if (flags.fakeLock) Color(0xFF080710) else colors[colorIndex])
            .pointerInput(flags.fakeLock) {
                var dragTotal = 0f
                detectHorizontalDragGestures(
                    onHorizontalDrag = { _, dragAmount -> dragTotal += dragAmount },
                    onDragEnd = {
                        if (abs(dragTotal) > 90f) M13RuntimeState.dismissFakeLock()
                        dragTotal = 0f
                    },
                    onDragCancel = { dragTotal = 0f },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (flags.fakeLock) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Text(
                    text = "SYSTEM LOCKED",
                    color = Color(0xFFFF10F0),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                )
                Text("SIMULATED PRANK SCREEN", color = Color.White, fontWeight = FontWeight.Bold)
                Surface(
                    modifier = Modifier
                        .size(54.dp)
                        .clickable { M13RuntimeState.dismissFakeLock() },
                    shape = CircleShape,
                    color = Color(0xFFFF10F0),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("X", color = Color.White, fontWeight = FontWeight.Black, fontSize = 22.sp)
                    }
                }
                Text("Tap X or swipe left / right to close", color = Color.LightGray)
            }
        } else {
            Text(
                text = "NEON STROBE PRANK",
                modifier = Modifier.padding(20.dp),
                color = Color.Black,
                fontWeight = FontWeight.Black,
                fontSize = 24.sp,
            )
        }
    }
}
