package com.fperror404.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.fperror404.app.ui.FPError404App
import com.fperror404.app.ui.theme.FPError404Theme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            FPError404Theme {
                FPError404App()
            }
        }
    }
}
