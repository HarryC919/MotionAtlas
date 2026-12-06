package com.android.motionatlas

import android.app.Application
import com.android.motionatlas.tracking.LiveRecording
import com.android.motionatlas.ui.AppearancePreferences
import com.android.motionatlas.ui.SpeedUnitPreferences

class MotionAtlasApplication : Application() {
    internal val liveRecording by lazy(LazyThreadSafetyMode.NONE) { LiveRecording(this) }
    internal val appearancePreferences by lazy(LazyThreadSafetyMode.NONE) { AppearancePreferences(this) }
    internal val speedUnitPreferences by lazy(LazyThreadSafetyMode.NONE) { SpeedUnitPreferences(this) }
}
