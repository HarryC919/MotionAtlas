package com.android.motionatlas

import android.app.Application
import com.android.motionatlas.tracking.LiveRecording

class MotionAtlasApplication : Application() {
    internal val liveRecording by lazy(LazyThreadSafetyMode.NONE) { LiveRecording(this) }
}
