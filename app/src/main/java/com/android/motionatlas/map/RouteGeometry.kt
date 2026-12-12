package com.android.motionatlas.map

import com.android.motionatlas.data.TrackCoordinate
import kotlin.math.abs
import kotlin.math.cos

internal data class RouteCoordinate(val latitude: Double, val longitude: Double)

internal data class LongitudeExtent(val west: Double, val span: Double) {
    val center: Double get() = wrappedLongitude(west + span / 2 + 180.0) - 180.0
}

internal fun longitudeExtent(longitudes: List<Double>): LongitudeExtent {
    val ordered = longitudes.map(::wrappedLongitude).sorted()
    var largestGap = -1.0
    var west = ordered.first()
    for (index in ordered.indices) {
        val isWrap = index == ordered.lastIndex
        val next = if (isWrap) ordered.first() + 360.0 else ordered[index + 1]
        val gap = next - ordered[index]
        if (gap > largestGap) {
            largestGap = gap
            west = if (isWrap) ordered.first() else ordered[index + 1]
        }
    }
    return LongitudeExtent(west, (360.0 - largestGap).coerceAtLeast(0.0))
}

/** Keep each recorded segment independent and split lines at the display longitude seam. */
internal fun routePaths(
    points: List<TrackCoordinate>,
    transform: (RouteCoordinate) -> RouteCoordinate = { it },
): List<List<RouteCoordinate>> = buildList {
    var segment = 0
    var path = mutableListOf<RouteCoordinate>()
    for (sample in points) {
        val point = transform(RouteCoordinate(sample.latitudeDegrees, sample.longitudeDegrees))
        val previous = path.lastOrNull()
        when {
            previous == null -> Unit
            segment != sample.segmentOrdinal -> {
                add(path)
                path = mutableListOf()
            }
            abs(point.longitude - previous.longitude) > 180.0 -> {
                val seam = if (point.longitude < previous.longitude) 180.0 else -180.0
                val delta = point.longitude + 2 * seam - previous.longitude
                val fraction = if (delta == 0.0) 0.5 else (seam - previous.longitude) / delta
                val latitude = previous.latitude + (point.latitude - previous.latitude) * fraction
                val exit = RouteCoordinate(latitude, seam)
                val entry = RouteCoordinate(latitude, -seam)
                if (exit != previous) path.add(exit)
                add(path)
                path = if (entry == point) mutableListOf() else mutableListOf(entry)
            }
        }
        path.add(point)
        segment = sample.segmentOrdinal
    }
    if (path.isNotEmpty()) add(path)
}

internal class RouteProjection private constructor(
    private val west: Double,
    private val north: Double,
    private val longitudeScale: Double,
    val width: Double,
    val height: Double,
) {
    fun x(point: RouteCoordinate): Double {
        val raw = wrappedLongitude(point.longitude) - west
        val offset = if (raw < 0.0) raw + 360.0 else raw
        return offset * longitudeScale
    }
    fun y(point: RouteCoordinate): Double = north - point.latitude

    companion object {
        fun fit(paths: List<List<RouteCoordinate>>): RouteProjection? {
            val points = paths.flatten()
            if (points.isEmpty()) return null
            val south = points.minOf { it.latitude }
            val north = points.maxOf { it.latitude }
            val longitude = longitudeExtent(points.map { it.longitude })
            val scale = cos(Math.toRadians((north + south) / 2)).coerceAtLeast(0.01)
            return RouteProjection(longitude.west, north, scale, longitude.span * scale, north - south)
        }
    }
}

private fun wrappedLongitude(longitude: Double): Double {
    val remainder = longitude % 360.0
    return when {
        remainder < 0.0 -> {
            val shifted = remainder + 360.0
            if (shifted >= 360.0) 0.0 else shifted
        }
        remainder == 0.0 -> 0.0
        else -> remainder
    }
}
