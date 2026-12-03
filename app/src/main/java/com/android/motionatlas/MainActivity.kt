package com.android.motionatlas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.android.motionatlas.ui.MotionAtlasApp
import com.android.motionatlas.ui.theme.MotionAtlasTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MotionAtlasTheme {
                MotionAtlasApp()
            }
        }
    }
}
