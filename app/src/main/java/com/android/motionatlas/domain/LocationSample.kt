package com.android.motionatlas.domain

internal enum class LocationSourceKind { GNSS, NETWORK }

/** An immutable WGS84 fix. Optional fields are unavailable when null. */
internal data class LocationSample(
    val utcTimeMillis: Long,
    val elapsedRealtimeNanos: Long,
    val latitudeDegrees: Double,
    val longitudeDegrees: Double,
    val horizontalAccuracyMeters: Double?,
    val speedMetersPerSecond: Double? = null,
    val speedAccuracyMetersPerSecond: Double? = null,
    val courseDegrees: Double? = null,
    val altitude: Altitude? = null,
    val followsProviderLoss: Boolean = false,
    val sourceKind: LocationSourceKind = LocationSourceKind.GNSS,
)

internal data class Altitude(val meters: Double, val datum: AltitudeDatum)

internal enum class AltitudeDatum(val id: String) {
    WGS84_ELLIPSOID("wgs84_ellipsoid"),
    MEAN_SEA_LEVEL("mean_sea_level"),
}
