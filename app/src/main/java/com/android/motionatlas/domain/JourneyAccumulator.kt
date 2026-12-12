package com.android.motionatlas.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val NANOS_PER_SECOND = 1_000_000_000.0
internal const val FIX_GAP_NANOS = 5_000_000_000L
internal const val NETWORK_FIX_GAP_NANOS = 15_000_000_000L
private const val EARTH_RADIUS_METERS = 6_371_008.8
internal const val MAX_HORIZONTAL_ACCURACY_METERS = 25.0
internal const val MAX_NETWORK_HORIZONTAL_ACCURACY_METERS = 200.0
internal const val MAX_SPEED_METERS_PER_SECOND = 400.0
private const val STATIONARY_SPEED_METERS_PER_SECOND = 0.5

internal fun maxAccuracyMetersFor(sourceKind: LocationSourceKind): Double = when (sourceKind) {
    LocationSourceKind.GNSS -> MAX_HORIZONTAL_ACCURACY_METERS
    LocationSourceKind.NETWORK -> MAX_NETWORK_HORIZONTAL_ACCURACY_METERS
}

internal fun maxGapNanosFor(sourceKind: LocationSourceKind): Long = when (sourceKind) {
    LocationSourceKind.GNSS -> FIX_GAP_NANOS
    LocationSourceKind.NETWORK -> NETWORK_FIX_GAP_NANOS
}

internal enum class TransportMode(val id: String) {
    ROAD("road"),
    RAIL("rail"),
    AIR("air"),
    WATER("water"),
}

internal enum class SegmentBoundary { PAUSE, FIX_GAP, SOURCE_DROP, STORAGE_BACKPRESSURE, PROVIDER_LOST }

internal enum class SpeedSource { PROVIDER, DERIVED }

internal data class TrackSpeed(
    val metersPerSecond: Double,
    val source: SpeedSource,
    val accuracyMetersPerSecond: Double? = null,
)

internal data class TrackPoint(
    val sample: LocationSample,
    val sequence: Long,
    val segmentOrdinal: Int,
    val boundary: SegmentBoundary?,
    val speed: TrackSpeed?,
)

internal enum class FixRejection {
    NOT_RECORDING,
    OUTSIDE_RECORDING_WINDOW,
    NON_INCREASING_TIME,
    INVALID_COORDINATES,
    INVALID_ACCURACY,
    WEAK_ACCURACY,
    IMPLAUSIBLE_JUMP,
}

internal sealed interface FixResult {
    data class Accepted(val point: TrackPoint) : FixResult
    data class Rejected(val reason: FixRejection) : FixResult
}

internal data class JourneyMetrics(
    val mode: TransportMode,
    val acceptedPoints: Long,
    val segmentCount: Int,
    val recordedDurationNanos: Long,
    val observedDurationNanos: Long,
    val measuredDistanceMeters: Double?,
    val maxSpeedMetersPerSecond: Double?,
) {
    val observedAverageSpeedMetersPerSecond: Double?
        get() = if (observedDurationNanos > 0L && measuredDistanceMeters != null) {
            measuredDistanceMeters / (observedDurationNanos / NANOS_PER_SECOND)
        } else {
            null
        }
}

/** Measurements for one journey, owned by its processing worker. */
internal class JourneyAccumulator(
    private val mode: TransportMode,
    private val elapsedRealtimeNanos: () -> Long,
) {
    private var activeSinceNanos: Long? = elapsedRealtimeNanos()
    private var finished = false
    private var completedRecordingNanos = 0L
    private var observedNanos = 0L
    private var distanceMeters = 0.0
    private var maxSpeedMetersPerSecond: Double? = null
    private var lastPoint: TrackPoint? = null
    private var distanceAnchor: TrackPoint? = null
    private var pendingBoundary: SegmentBoundary? = null
    private var latestAcceleration: Double? = null

    val latestAccelerationMetersPerSecondSquared: Double?
        get() = latestAcceleration

    fun record(sample: LocationSample): FixResult {
        val activeSince = activeSinceNanos ?: return FixResult.Rejected(FixRejection.NOT_RECORDING)
        if (sample.followsProviderLoss) breakContinuity(SegmentBoundary.PROVIDER_LOST)
        val fixTime = sample.elapsedRealtimeNanos
        if (fixTime !in activeSince..elapsedRealtimeNanos()) {
            return FixResult.Rejected(FixRejection.OUTSIDE_RECORDING_WINDOW)
        }
        val previous = lastPoint
        if (previous != null && fixTime <= previous.sample.elapsedRealtimeNanos) {
            return FixResult.Rejected(FixRejection.NON_INCREASING_TIME)
        }
        if (sample.latitudeDegrees !in -90.0..90.0 || sample.longitudeDegrees !in -180.0..180.0) {
            return FixResult.Rejected(FixRejection.INVALID_COORDINATES)
        }
        val accuracyMeters = sample.horizontalAccuracyMeters?.takeIf { it.isFinite() && it >= 0.0 }
            ?: return FixResult.Rejected(FixRejection.INVALID_ACCURACY)
        if (accuracyMeters > maxAccuracyMetersFor(sample.sourceKind)) {
            return FixResult.Rejected(FixRejection.WEAK_ACCURACY)
        }

        val providerSpeed = sample.speedMetersPerSecond?.takeIf { it in 0.0..MAX_SPEED_METERS_PER_SECOND }
        val providerSpeedAccuracy = providerSpeed?.let {
            sample.speedAccuracyMetersPerSecond?.takeIf { it.isFinite() && it >= 0.0 }
        }
        var speed = providerSpeed?.let { TrackSpeed(it, SpeedSource.PROVIDER, providerSpeedAccuracy) }
        val sincePreviousNanos = previous?.let { fixTime - it.sample.elapsedRealtimeNanos } ?: 0L
        val gapLimitNanos = if (previous?.sample?.sourceKind == LocationSourceKind.NETWORK &&
            sample.sourceKind == LocationSourceKind.NETWORK
        ) {
            NETWORK_FIX_GAP_NANOS
        } else {
            FIX_GAP_NANOS
        }
        val boundary = pendingBoundary ?: if (sincePreviousNanos >= gapLimitNanos) SegmentBoundary.FIX_GAP else null

        var advancedAnchor = false
        if (previous != null && boundary == null) {
            val previousAccuracy = checkNotNull(previous.sample.horizontalAccuracyMeters)
            val accuracyRadius = maxOf(previousAccuracy, accuracyMeters)
            val seconds = sincePreviousNanos / NANOS_PER_SECOND
            val distance = greatCircleDistanceMeters(previous.sample, sample)
            if (distance > MAX_SPEED_METERS_PER_SECOND * seconds + previousAccuracy + accuracyMeters) {
                return FixResult.Rejected(FixRejection.IMPLAUSIBLE_JUMP)
            }

            val usesNetwork = previous.sample.sourceKind == LocationSourceKind.NETWORK ||
                sample.sourceKind == LocationSourceKind.NETWORK
            val previousSpeed = previous.sample.speedMetersPerSecond
            val stationary = previousSpeed != null && previousSpeed <= STATIONARY_SPEED_METERS_PER_SECOND &&
                providerSpeed != null && providerSpeed <= STATIONARY_SPEED_METERS_PER_SECOND
            if (usesNetwork) {
                // Anchor coarse network displacement to the last confirmed point so indoor jitter
                // stays suppressed while steady sub-radius steps still accumulate distance.
                val anchor = distanceAnchor ?: previous
                val anchorAccuracy = maxOf(checkNotNull(anchor.sample.horizontalAccuracyMeters), accuracyMeters)
                val anchorDistance = greatCircleDistanceMeters(anchor.sample, sample)
                if (anchorDistance > anchorAccuracy) {
                    distanceMeters += anchorDistance
                    advancedAnchor = true
                    if (speed == null) {
                        val derivedSpeed = if (distance > accuracyRadius) {
                            distance / seconds
                        } else {
                            val anchorSeconds = (fixTime - anchor.sample.elapsedRealtimeNanos) / NANOS_PER_SECOND
                            if (anchorSeconds > 0.0) anchorDistance / anchorSeconds else null
                        }
                        if (derivedSpeed != null && derivedSpeed <= MAX_SPEED_METERS_PER_SECOND) {
                            speed = TrackSpeed(derivedSpeed, SpeedSource.DERIVED)
                        }
                    }
                }
            } else {
                if (distance > accuracyRadius || !stationary) distanceMeters += distance
                advancedAnchor = true
                if (speed == null && distance > accuracyRadius) {
                    val derivedSpeed = distance / seconds
                    if (derivedSpeed <= MAX_SPEED_METERS_PER_SECOND) {
                        speed = TrackSpeed(derivedSpeed, SpeedSource.DERIVED)
                    }
                }
            }
            observedNanos += sincePreviousNanos
        }

        val point = TrackPoint(
            sample = sample.copy(
                speedMetersPerSecond = providerSpeed,
                speedAccuracyMetersPerSecond = providerSpeedAccuracy,
                courseDegrees = sample.courseDegrees?.takeIf { it >= 0.0 && it < 360.0 },
                altitude = sample.altitude?.takeIf { it.meters.isFinite() },
            ),
            sequence = (previous?.sequence ?: 0L) + 1L,
            segmentOrdinal = when {
                previous == null -> 1
                boundary != null -> previous.segmentOrdinal + 1
                else -> previous.segmentOrdinal
            },
            boundary = boundary,
            speed = speed,
        )
        speed?.metersPerSecond?.let { maxSpeedMetersPerSecond = maxOf(maxSpeedMetersPerSecond ?: it, it) }
        latestAcceleration = if (previous != null && boundary == null) {
            computeLongitudinalAcceleration(
                previousSpeedMetersPerSecond = previous.speed?.metersPerSecond,
                previousElapsedNanos = previous.sample.elapsedRealtimeNanos,
                currentSpeedMetersPerSecond = speed?.metersPerSecond,
                currentElapsedNanos = fixTime,
            )
        } else {
            null
        }
        lastPoint = point
        if (previous == null || boundary != null || advancedAnchor) {
            distanceAnchor = point
        }
        pendingBoundary = null
        return FixResult.Accepted(point)
    }

    fun pause() {
        check(activeSinceNanos != null) { "Pause requires an active recording" }
        closeActiveInterval()
        pendingBoundary = SegmentBoundary.PAUSE
        latestAcceleration = null
    }

    fun resume() {
        check(activeSinceNanos == null && !finished) { "Resume requires a paused recording" }
        activeSinceNanos = elapsedRealtimeNanos()
    }

    fun breakContinuity(reason: SegmentBoundary) {
        if (activeSinceNanos != null && pendingBoundary == null) pendingBoundary = reason
    }

    fun finish(): JourneyMetrics {
        closeActiveInterval()
        finished = true
        return snapshot()
    }

    fun snapshot(nowNanos: Long = elapsedRealtimeNanos()): JourneyMetrics {
        val activeNanos = activeSinceNanos?.let { nowNanos - it } ?: 0L
        return JourneyMetrics(
            mode = mode,
            acceptedPoints = lastPoint?.sequence ?: 0L,
            segmentCount = lastPoint?.segmentOrdinal ?: 0,
            recordedDurationNanos = completedRecordingNanos + activeNanos,
            observedDurationNanos = observedNanos,
            measuredDistanceMeters = lastPoint?.let { distanceMeters },
            maxSpeedMetersPerSecond = maxSpeedMetersPerSecond,
        )
    }

    private fun closeActiveInterval() {
        val startedAt = activeSinceNanos ?: return
        completedRecordingNanos += elapsedRealtimeNanos() - startedAt
        activeSinceNanos = null
    }
}

private fun greatCircleDistanceMeters(from: LocationSample, to: LocationSample): Double =
    greatCircleDistanceMeters(from.latitudeDegrees, from.longitudeDegrees, to.latitudeDegrees, to.longitudeDegrees)

internal fun greatCircleDistanceMeters(
    fromLatitudeDegrees: Double,
    fromLongitudeDegrees: Double,
    toLatitudeDegrees: Double,
    toLongitudeDegrees: Double,
): Double {
    val fromLatitude = Math.toRadians(fromLatitudeDegrees)
    val toLatitude = Math.toRadians(toLatitudeDegrees)
    val longitudeDelta = (toLongitudeDegrees - fromLongitudeDegrees + 540.0) % 360.0 - 180.0
    val latTerm = sin((toLatitude - fromLatitude) / 2.0)
    val lonTerm = sin(Math.toRadians(longitudeDelta) / 2.0)
    val haversine = latTerm * latTerm + cos(fromLatitude) * cos(toLatitude) * lonTerm * lonTerm
    return 2.0 * EARTH_RADIUS_METERS * asin(sqrt(haversine.coerceIn(0.0, 1.0)))
}
