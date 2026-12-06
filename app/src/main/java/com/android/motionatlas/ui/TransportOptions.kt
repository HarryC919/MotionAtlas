package com.android.motionatlas.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.android.motionatlas.R
import com.android.motionatlas.domain.TransportMode

@get:StringRes
internal val TransportMode.label: Int
    get() = when (this) {
        TransportMode.ROAD -> R.string.mode_road
        TransportMode.RAIL -> R.string.mode_rail
        TransportMode.AIR -> R.string.mode_air
        TransportMode.WATER -> R.string.mode_water
    }

internal fun routeColor(modeId: String, darkTheme: Boolean = false): Color = when {
    modeId == TransportMode.ROAD.id -> if (darkTheme) Color(0xFF69D79A) else Color(0xFF16804B)
    modeId == TransportMode.RAIL.id -> if (darkTheme) Color(0xFF8FB5FF) else Color(0xFF2868D5)
    modeId == TransportMode.AIR.id -> if (darkTheme) Color(0xFFD2A4FF) else Color(0xFF8B4BCD)
    modeId == TransportMode.WATER.id -> if (darkTheme) Color(0xFFF0B45F) else Color(0xFFBC6B05)
    darkTheme -> Color(0xFFC6C6C6)
    else -> Color(0xFF6C727F)
}

internal data class TransportOption(
    val id: String,
    @param:StringRes @get:StringRes val label: Int,
    val gaugeScale: GaugeScale,
)

internal val transportOptions = mapOf(
    TransportMode.ROAD to listOf(
        TransportOption("walk", R.string.subtype_walk, GaugeScale(12.0, SpeedUnit.KMH)),
        TransportOption("run", R.string.subtype_run, GaugeScale(24.0, SpeedUnit.KMH)),
        TransportOption("bicycle", R.string.subtype_bicycle, GaugeScale(60.0, SpeedUnit.KMH)),
        TransportOption("car", R.string.subtype_car, GaugeScale(240.0, SpeedUnit.KMH)),
        TransportOption("bus", R.string.subtype_bus, GaugeScale(140.0, SpeedUnit.KMH)),
        TransportOption("other", R.string.subtype_other, GaugeScale(200.0, SpeedUnit.KMH)),
    ),
    TransportMode.RAIL to listOf(
        TransportOption("high_speed_rail", R.string.subtype_high_speed_rail, GaugeScale(400.0, SpeedUnit.KMH)),
        TransportOption("conventional_rail", R.string.subtype_conventional_rail, GaugeScale(200.0, SpeedUnit.KMH)),
        TransportOption("metro", R.string.subtype_metro, GaugeScale(120.0, SpeedUnit.KMH)),
        TransportOption("tram", R.string.subtype_tram, GaugeScale(100.0, SpeedUnit.KMH)),
        TransportOption("other", R.string.subtype_other, GaugeScale(240.0, SpeedUnit.KMH)),
    ),
    TransportMode.AIR to listOf(
        TransportOption("commercial_flight", R.string.subtype_commercial_flight, GaugeScale(1200.0, SpeedUnit.KMH)),
        TransportOption("general_aviation", R.string.subtype_general_aviation, GaugeScale(400.0, SpeedUnit.KMH)),
        TransportOption("other", R.string.subtype_other, GaugeScale(1200.0, SpeedUnit.KMH)),
    ),
    TransportMode.WATER to listOf(
        TransportOption("ferry", R.string.subtype_ferry, GaugeScale(40.0, SpeedUnit.KN)),
        TransportOption("boat", R.string.subtype_boat, GaugeScale(60.0, SpeedUnit.KN)),
        TransportOption("cruise", R.string.subtype_cruise, GaugeScale(30.0, SpeedUnit.KN)),
        TransportOption("other", R.string.subtype_other, GaugeScale(60.0, SpeedUnit.KN)),
    ),
)
