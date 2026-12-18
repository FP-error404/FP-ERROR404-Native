package com.fperror404.app.ui.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.random.Random

/** Neon Sakura particles rendered and invalidated only by this Canvas draw layer. */
@Composable
fun SakuraParticleEffect(
    modifier: Modifier = Modifier,
    isPaused: Boolean = false,
) {
    val particles = remember {
        List(PARTICLE_COUNT) {
            SakuraPetal(
                xFraction = Random.nextFloat(),
                yFraction = mutableFloatStateOf(Random.nextFloat()),
                rotationDegrees = mutableFloatStateOf(Random.nextFloat() * FULL_ROTATION),
                sizePx = Random.nextFloat() * 8f + 8f,
                speedFractionPerSecond = Random.nextFloat() * 0.15f + 0.08f,
                rotationSpeedDegrees = Random.nextFloat() * 90f - 45f,
                alpha = Random.nextFloat() * 0.20f + 0.52f,
                tint = PETAL_COLORS[Random.nextInt(PETAL_COLORS.size)],
            )
        }
    }

    val reduceMotion = com.fperror404.app.ui.design.rememberReduceMotion()

    LaunchedEffect(particles, isPaused, reduceMotion) {
        if (isPaused || reduceMotion) return@LaunchedEffect

        var lastUpdateNanos = 0L
        while (true) {
            val frameNanos = withFrameNanos { it }
            if (lastUpdateNanos == 0L) {
                lastUpdateNanos = frameNanos
                continue
            }
            if (frameNanos - lastUpdateNanos < FRAME_INTERVAL_NANOS) continue

            val deltaSeconds = (
                (frameNanos - lastUpdateNanos) / NANOS_PER_SECOND
                ).coerceIn(0f, MAX_FRAME_SECONDS)
            particles.forEach { petal ->
                val nextY = petal.yFraction.floatValue +
                    petal.speedFractionPerSecond * deltaSeconds
                petal.yFraction.floatValue = if (nextY > RESET_THRESHOLD) {
                    -Random.nextFloat() * RESET_DISTANCE
                } else {
                    nextY
                }
                petal.rotationDegrees.floatValue =
                    (petal.rotationDegrees.floatValue +
                        petal.rotationSpeedDegrees * deltaSeconds) % FULL_ROTATION
            }
            lastUpdateNanos = frameNanos
        }
    }

    Canvas(modifier = modifier) {
        val canvasWidth = size.width
        val canvasHeight = size.height
        particles.forEach { petal ->
            // State is intentionally read inside DrawScope, not by the composable parent.
            val center = Offset(
                x = petal.xFraction * canvasWidth,
                y = petal.yFraction.floatValue * canvasHeight,
            )
            val rotation = petal.rotationDegrees.floatValue
            val petalWidth = petal.sizePx * PETAL_WIDTH_RATIO

            rotate(degrees = rotation, pivot = center) {
                drawOval(
                    color = petal.tint.copy(alpha = petal.alpha),
                    topLeft = Offset(
                        x = center.x - petalWidth / 2f,
                        y = center.y - petal.sizePx / 2f,
                    ),
                    size = Size(width = petalWidth, height = petal.sizePx),
                )
                // One restrained highlight preserves the neon-petal look without stacked glow passes.
                drawOval(
                    color = Color.White.copy(alpha = petal.alpha * CORE_ALPHA),
                    topLeft = Offset(
                        x = center.x - petalWidth * CORE_WIDTH_RATIO / 2f,
                        y = center.y - petal.sizePx * CORE_HEIGHT_RATIO / 2f,
                    ),
                    size = Size(
                        width = petalWidth * CORE_WIDTH_RATIO,
                        height = petal.sizePx * CORE_HEIGHT_RATIO,
                    ),
                )
            }
        }
    }
}

private data class SakuraPetal(
    val xFraction: Float,
    val yFraction: MutableFloatState,
    val rotationDegrees: MutableFloatState,
    val sizePx: Float,
    val speedFractionPerSecond: Float,
    val rotationSpeedDegrees: Float,
    val alpha: Float,
    val tint: Color,
)

private val PETAL_COLORS = listOf(
    Color(0xFFFF10F0),
    Color(0xFFFF007F),
    Color(0xFF00FFFF),
)

private const val PARTICLE_COUNT = 14
private const val PETAL_WIDTH_RATIO = 0.68f
private const val CORE_WIDTH_RATIO = 0.28f
private const val CORE_HEIGHT_RATIO = 0.42f
private const val CORE_ALPHA = 0.72f
private const val NANOS_PER_SECOND = 1_000_000_000f
private const val FRAME_INTERVAL_NANOS = 33_333_333L // ~30 updates per second.
private const val MAX_FRAME_SECONDS = 0.05f
private const val RESET_THRESHOLD = 1.06f
private const val RESET_DISTANCE = 0.22f
private const val FULL_ROTATION = 360f
