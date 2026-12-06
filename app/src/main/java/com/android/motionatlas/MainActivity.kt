package com.android.motionatlas

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.motionatlas.ui.MotionAtlasApp
import com.android.motionatlas.ui.theme.MotionAtlasTheme

class MainActivity : ComponentActivity() {
    private var liveRequest by mutableIntStateOf(0)
    private var stopRequested by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        val appearancePreferences = (application as MotionAtlasApplication).appearancePreferences
        setContent {
            val appearance by appearancePreferences.appearance.collectAsState()
            val dark = appearance.isDark(isSystemInDarkTheme())
            // System bar icons follow the app's appearance, not only the device setting.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
                onDispose {}
            }
            MotionAtlasTheme(darkTheme = dark) {
                MotionAtlasApp(
                    activity = this@MainActivity,
                    liveRequest = liveRequest,
                    stopRequested = stopRequested,
                    onStopRequestHandled = { stopRequested = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        when (intent?.action) {
            ACTION_SHOW_LIVE -> liveRequest++
            ACTION_CONFIRM_STOP -> {
                liveRequest++
                stopRequested = true
            }
        }
    }

    companion object {
        // The scrims enableEdgeToEdge() uses by default for three-button navigation.
        private val LIGHT_SCRIM = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
        private val DARK_SCRIM = Color.argb(0x80, 0x1B, 0x1B, 0x1B)

        internal const val ACTION_SHOW_LIVE = "com.android.motionatlas.action.SHOW_LIVE"

        /** The notification's Stop action opens Live and asks before ending the journey. */
        internal const val ACTION_CONFIRM_STOP = "com.android.motionatlas.action.CONFIRM_STOP"
    }
}
