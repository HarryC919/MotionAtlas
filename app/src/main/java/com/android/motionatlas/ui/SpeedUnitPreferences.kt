package com.android.motionatlas.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.android.motionatlas.domain.TransportMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class SpeedUnitPreferences(context: Context, preferenceName: String = "motion_atlas_speed_units") {
    private val preferences = context.applicationContext.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
    private val mutableUnits = MutableStateFlow(readUnits())
    val units: StateFlow<Map<String, SpeedUnit>> = mutableUnits.asStateFlow()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key?.startsWith(KEY_PREFIX) == true) mutableUnits.value = readUnits()
    }

    init {
        preferences.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unitFor(mode: TransportMode, subtypeId: String, overrides: Map<String, SpeedUnit> = units.value): SpeedUnit =
        overrides[key(mode, subtypeId)] ?: defaultSpeedUnit(mode)

    fun setUnit(mode: TransportMode, subtypeId: String, unit: SpeedUnit) {
        val key = key(mode, subtypeId)
        preferences.edit { putString(key, unit.name) }
        mutableUnits.value = readUnits()
    }

    private fun readUnits(): Map<String, SpeedUnit> = preferences.all.mapNotNull { (key, value) ->
        if (!key.startsWith(KEY_PREFIX) || value !is String) return@mapNotNull null
        val unit = SpeedUnit.entries.firstOrNull { it.name == value } ?: return@mapNotNull null
        key to unit
    }.toMap()

    private fun key(mode: TransportMode, subtypeId: String) = "$KEY_PREFIX${mode.id}.$subtypeId"

    private companion object {
        const val KEY_PREFIX = "speed_unit."
    }
}
