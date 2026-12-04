package com.android.motionatlas

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.android.motionatlas.ui.MotionAtlasApp
import com.android.motionatlas.ui.theme.MotionAtlasTheme

class MainActivity : ComponentActivity() {
    private var liveRequest by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null && intent.action == ACTION_SHOW_LIVE) liveRequest++
        setContent {
            MotionAtlasTheme {
                MotionAtlasApp(this@MainActivity, liveRequest)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_SHOW_LIVE) liveRequest++
    }

    companion object {
        internal const val ACTION_SHOW_LIVE = "com.android.motionatlas.action.SHOW_LIVE"
    }
}
