package com.fperror404.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.fperror404.app.ui.FPError404App
import com.fperror404.app.ui.shell.SystemBarsHost
import com.fperror404.app.ui.theme.FPError404Theme

class MainActivity : ComponentActivity(), SystemBarsHost {
    // Immersive by default; a tool screen asks for the bars through [SystemBarsHost].
    private var systemBarsVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The whole app is dark, so the bars always get light icons whatever the system theme is.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        applySystemBars()

        setContent {
            FPError404Theme {
                FPError404App()
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applySystemBars()
    }

    override fun setSystemBarsVisible(visible: Boolean) {
        if (systemBarsVisible == visible) return
        systemBarsVisible = visible
        applySystemBars()
    }

    /**
     * Primary tabs stay immersive so Android's navigation area cannot cover the Sakura bottom
     * navigation. Inside a tool the bars are shown. When hidden, a swipe from an edge still
     * reveals them temporarily.
     */
    private fun applySystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (systemBarsVisible) {
                show(WindowInsetsCompat.Type.systemBars())
            } else {
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
}
