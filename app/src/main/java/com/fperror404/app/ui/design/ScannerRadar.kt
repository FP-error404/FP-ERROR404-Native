package com.fperror404.app.ui.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/**
 * A radar shown only while a scan is genuinely running. The sweep says "work in progress" and
 * nothing more: it never encodes a number. When the scanner reports real progress, pass it as
 * [progress] (0..1) and the outer ring fills to match; when it does not, leave it null.
 *
 * The sweep draws on a Canvas and the angle is read in the draw phase, so each frame redraws
 * instead of recomposing. With [rememberReduceMotion] true the sweep is a static frame.
 */
@Composable
fun ScannerRadar(
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    size: Dp = 132.dp,
    progress: Float? = null,
    centerText: String? = null,
    description: String = "Scan in progress",
) {
    val reduceMotion = rememberReduceMotion()
    val angle: State<Float> = if (active && !reduceMotion) {
        rememberInfiniteTransition(label = "radar").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(MotionTokens.RADAR_PERIOD_MS, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "radarAngle",
        )
    } else {
        remember { mutableFloatStateOf(300f) }
    }
    val ringColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)

    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            drawRadar(
                angleDegrees = angle.value,
                accent = accent,
                ringColor = ringColor,
                sweepVisible = active,
                progress = progress,
            )
        }
        if (centerText != null) {
            Text(
                text = centerText,
                color = accent,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private fun DrawScope.drawRadar(
    angleDegrees: Float,
    accent: Color,
    ringColor: Color,
    sweepVisible: Boolean,
    progress: Float?,
) {
    val stroke = 2.dp.toPx()
    val inset = stroke * 2
    val radius = (this.size.minDimension / 2f) - inset
    val center = Offset(this.size.width / 2f, this.size.height / 2f)

    // Static rings and crosshair.
    listOf(1f, 0.66f, 0.33f).forEach { fraction ->
        drawCircle(color = ringColor, radius = radius * fraction, center = center, style = Stroke(1.dp.toPx()))
    }
    drawLine(ringColor, Offset(center.x - radius, center.y), Offset(center.x + radius, center.y), 1.dp.toPx())
    drawLine(ringColor, Offset(center.x, center.y - radius), Offset(center.x, center.y + radius), 1.dp.toPx())

    if (sweepVisible) {
        // Trailing wedge behind the leading edge.
        drawArc(
            color = accent.copy(alpha = 0.22f),
            startAngle = angleDegrees - 70f,
            sweepAngle = 70f,
            useCenter = true,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
        )
        val rad = Math.toRadians(angleDegrees.toDouble())
        drawLine(
            color = accent,
            start = center,
            end = Offset(center.x + (radius * cos(rad)).toFloat(), center.y + (radius * sin(rad)).toFloat()),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }

    // Real progress only: an arc around the outside, drawn only when the scanner reports one.
    if (progress != null) {
        val outer = radius + inset / 2f
        drawArc(
            color = accent,
            startAngle = -90f,
            sweepAngle = 360f * progress.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = Offset(center.x - outer, center.y - outer),
            size = Size(outer * 2, outer * 2),
            style = Stroke(width = stroke * 1.5f, cap = StrokeCap.Round),
        )
    }
}
