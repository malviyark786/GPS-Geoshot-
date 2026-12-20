package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.ads.AdManager
import com.example.ui.GeoLensRoot
import com.example.ui.theme.GeoLensTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            GeoLensTheme {
                GeoLensRoot()
            }
        }
        // Defer UMP consent + background MobileAds SDK init until after the first frame renders
        window.decorView.post {
            if (!isFinishing && !isDestroyed) {
                AdManager.initializeForActivity(this)
            }
        }
    }
}
