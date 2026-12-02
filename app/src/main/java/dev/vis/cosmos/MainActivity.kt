package dev.vis.cosmos

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.vis.cosmos.ui.CosmosApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Draw behind the three-button navigation bar too, without the translucent scrim the system
        // would add: the app pads its own content and the sky should reach the bottom edge.
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        setContent { CosmosApp() }
    }
}
