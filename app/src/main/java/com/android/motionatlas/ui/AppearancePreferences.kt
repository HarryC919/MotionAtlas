package com.android.motionatlas.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.android.motionatlas.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The app's light or dark appearance. System follows the device setting and is the default. */
internal enum class Appearance(@get:StringRes val label: Int) {
    SYSTEM(R.string.appearance_system),
    LIGHT(R.string.appearance_light),
    DARK(R.string.appearance_dark),
    ;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }
}

internal class AppearancePreferences(context: Context, preferenceName: String = "motion_atlas_display") {
    private val preferences = context.applicationContext.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
    private val mutableAppearance = MutableStateFlow(read())
    val appearance: StateFlow<Appearance> = mutableAppearance.asStateFlow()

    fun setAppearance(appearance: Appearance) {
        mutableAppearance.value = appearance
        preferences.edit { putString(KEY, appearance.name) }
    }

    private fun read(): Appearance =
        preferences.getString(KEY, null)?.let { stored -> Appearance.entries.firstOrNull { it.name == stored } } ?: Appearance.SYSTEM

    private companion object {
        const val KEY = "appearance"
    }
}
