package com.fperror404.app.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * A ring and number that settle on a result that already exists. It animates once, after the
 * result is available (never while a scan is still running), then stays put: [replayKey] marks
 * that this value has been shown, so a row scrolled back into a LazyColumn does not replay it.
 *
 * The animated number is only a presentation of [value]; the accessibility description always
 * carries the real value.
 */
@Composable
fun ScoreRing(
    value: Int,
    color: Color,
    replayKey: String,
    modifier: Modifier = Modifier,
    max: Int = 100,
    size: Dp = 64.dp,
    strokeWidth: Dp = 6.dp,
    numberSize: TextUnit = 18.sp,
    caption: String? = null,
) {
    val reduceMotion = rememberReduceMotion()
    val target = value.coerceIn(0, max).toFloat()
    var played by rememberSaveable(replayKey) { mutableStateOf(false) }
    val shown = remember(replayKey) { Animatable(if (played || reduceMotion) target else 0f) }

    LaunchedEffect(target, reduceMotion) {
        if (reduceMotion) {
            shown.snapTo(target)
        } else {
            shown.animateTo(target, tween(MotionTokens.SCORE_SETTLE_MS, easing = FastOutSlowInEasing))
        }
        played = true
    }

    val trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)
    val description = buildString {
        append("Score $value out of $max")
        if (caption != null) append(", $caption")
    }

    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke),
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * (shown.value / max),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Text(
            text = "${shown.value.roundToInt()}",
            color = color,
            fontSize = numberSize,
            fontWeight = FontWeight.Bold,
        )
    }
}
