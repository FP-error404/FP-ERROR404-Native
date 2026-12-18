package com.fperror404.app.ui.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable

/**
 * Vertical expand/collapse used for evidence panels. Short and functional (see
 * [MotionTokens.EXPAND_MS]); with reduced motion it just appears and disappears.
 */
@Composable
fun ExpandableSection(
    expanded: Boolean,
    content: @Composable () -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    AnimatedVisibility(
        visible = expanded,
        enter = if (reduceMotion) {
            EnterTransition.None
        } else {
            expandVertically(tween(MotionTokens.EXPAND_MS)) + fadeIn(tween(MotionTokens.EXPAND_MS))
        },
        exit = if (reduceMotion) {
            ExitTransition.None
        } else {
            shrinkVertically(tween(MotionTokens.EXPAND_MS)) + fadeOut(tween(MotionTokens.EXPAND_MS))
        },
        content = { content() },
    )
}
