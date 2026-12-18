package com.fperror404.app.ui.shell

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext

/** Implemented by the Activity that owns the window, so Compose can ask it to show or hide system bars. */
interface SystemBarsHost {
    fun setSystemBarsVisible(visible: Boolean)
}

/**
 * Keeps the Android status and navigation bars in step with the screen: hidden (immersive) on the
 * primary tabs, which draw their own bottom navigation, and visible inside a tool, which has its own
 * toolbar and gets the clock, battery and system navigation like any other app.
 */
@Composable
fun SystemBarsEffect(visible: Boolean) {
    val context = LocalContext.current
    LaunchedEffect(visible, context) {
        context.findSystemBarsHost()?.setSystemBarsVisible(visible)
    }
}

private tailrec fun Context.findSystemBarsHost(): SystemBarsHost? = when (this) {
    is SystemBarsHost -> this
    is ContextWrapper -> baseContext.findSystemBarsHost()
    else -> null
}
