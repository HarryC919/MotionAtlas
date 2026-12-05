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

internal fun routeColor(modeId: String): Color = when (modeId) {
    TransportMode.ROAD.id -> Color(0xFF16804B)
    TransportMode.RAIL.id -> Color(0xFF2868D5)
    TransportMode.AIR.id -> Color(0xFF8B4BCD)
    TransportMode.WATER.id -> Color(0xFFBC6B05)
    else -> Color(0xFF6C727F)
}

internal data class TransportOption(val id: String, @param:StringRes @get:StringRes val label: Int)

internal val transportOptions = mapOf(
    TransportMode.ROAD to listOf(
        TransportOption("walk", R.string.subtype_walk),
        TransportOption("run", R.string.subtype_run),
        TransportOption("bicycle", R.string.subtype_bicycle),
        TransportOption("car", R.string.subtype_car),
        TransportOption("bus", R.string.subtype_bus),
    ),
    TransportMode.RAIL to listOf(
        TransportOption("high_speed_rail", R.string.subtype_high_speed_rail),
        TransportOption("conventional_rail", R.string.subtype_conventional_rail),
        TransportOption("metro", R.string.subtype_metro),
        TransportOption("tram", R.string.subtype_tram),
    ),
    TransportMode.AIR to listOf(
        TransportOption("commercial_flight", R.string.subtype_commercial_flight),
        TransportOption("general_aviation", R.string.subtype_general_aviation),
    ),
    TransportMode.WATER to listOf(
        TransportOption("ferry", R.string.subtype_ferry),
        TransportOption("boat", R.string.subtype_boat),
        TransportOption("cruise", R.string.subtype_cruise),
    ),
).mapValues { (_, options) -> options + TransportOption("other", R.string.subtype_other) }
