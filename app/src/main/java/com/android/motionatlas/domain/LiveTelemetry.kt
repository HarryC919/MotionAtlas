package com.android.motionatlas.domain

import java.util.Collections
import kotlin.math.abs

internal const val LIVE_TRAIL_POINT_LIMIT = 1_024
internal const val MIN_ACCELERATION_INTERVAL_NANOS = 500_000_000L
internal const val MAX_PLAUSIBLE_ACCELERATION_MPS2 = 50.0
private const val NANOS_PER_SECOND = 1_000_000_000.0

/** Immutable WGS84 point for the active recording's live map trail. */
internal data class TrailPoint(
    val segmentOrdinal: Int,
    val latitudeDegrees: Double,
    val longitudeDegrees: Double,
)

/**
 * GNSS-derived longitudinal acceleration (dv / dt, in m/s^2) between two continuous fixes.
 * Returns null across gaps, short noisy intervals, invalid speeds or implausible spikes.
 */
internal fun computeLongitudinalAcceleration(
    previousSpeedMetersPerSecond: Double?,
    previousElapsedNanos: Long,
    currentSpeedMetersPerSecond: Double?,
    currentElapsedNanos: Long,
    maxGapNanos: Long = FIX_GAP_NANOS,
): Double? {
    val previousSpeed = previousSpeedMetersPerSecond?.takeIf { it in 0.0..MAX_SPEED_METERS_PER_SECOND } ?: return null
    val currentSpeed = currentSpeedMetersPerSecond?.takeIf { it in 0.0..MAX_SPEED_METERS_PER_SECOND } ?: return null
    val deltaNanos = currentElapsedNanos - previousElapsedNanos
    if (deltaNanos < MIN_ACCELERATION_INTERVAL_NANOS || deltaNanos >= maxGapNanos) return null
    val acceleration = (currentSpeed - previousSpeed) / (deltaNanos / NANOS_PER_SECOND)
    return acceleration.takeIf { it.isFinite() && abs(it) <= MAX_PLAUSIBLE_ACCELERATION_MPS2 }
}

/** Immutable preview telemetry derived from visible-screen fixes without creating a journey. */
internal data class PreviewTelemetry(
    val fix: LocationSample? = null,
    val accepted: Boolean = false,
    val directSpeed: TrackSpeed? = null,
    val latestSpeed: TrackSpeed? = null,
    val latestSpeedElapsedRealtimeNanos: Long? = null,
    val latestSpeedValidUntilElapsedRealtimeNanos: Long? = null,
    val accelerationMetersPerSecondSquared: Double? = null,
)

/**
 * Mode-aware speed and acceleration estimator for Live preview (idle or paused).
 * Mirrors [JourneyAccumulator] validation and anchor-based coarse speed derivation so weak GNSS
 * and network fallback behave consistently before and during recording.
 */
internal class LivePreviewTracker(private val mode: TransportMode) {
    private var previousSample: LocationSample? = null
    private var previousSpeed: TrackSpeed? = null
    private val coarseSpeedWindow = CoarseSpeedWindow()
    private var latestSpeed: TrackSpeed? = null
    private var latestSpeedNanos: Long? = null
    private var latestSpeedValidUntilNanos: Long? = null

    fun onSample(sample: LocationSample?): PreviewTelemetry {
        if (sample == null) {
            reset()
            return PreviewTelemetry()
        }
        val providerLost = sample.followsProviderLoss
        if (providerLost) {
            reset()
        }
        if (sample.latitudeDegrees !in -90.0..90.0 || sample.longitudeDegrees !in -180.0..180.0) {
            return PreviewTelemetry(fix = sample, accepted = false)
        }
        val accuracyMeters = sample.horizontalAccuracyMeters?.takeIf { it.isFinite() && it >= 0.0 }
            ?: return PreviewTelemetry(fix = sample, accepted = false)
        if (accuracyMeters > maxAccuracyMetersFor(sample.sourceKind, mode)) {
            return PreviewTelemetry(fix = sample, accepted = false)
        }
        val fixTime = sample.elapsedRealtimeNanos
        val previous = previousSample
        if (previous != null && fixTime <= previous.elapsedRealtimeNanos) {
            return PreviewTelemetry(fix = sample, accepted = false)
        }

        val providerSpeed = sample.speedMetersPerSecond?.takeIf { it in 0.0..MAX_SPEED_METERS_PER_SECOND }
        val providerSpeedAccuracy = providerSpeed?.let {
            sample.speedAccuracyMetersPerSecond?.takeIf { it.isFinite() && it >= 0.0 }
        }
        var speed = providerSpeed?.let { TrackSpeed(it, SpeedSource.PROVIDER, providerSpeedAccuracy) }
        val sincePreviousNanos = previous?.let { fixTime - it.elapsedRealtimeNanos } ?: 0L
        val gapLimitNanos = if (previous != null &&
            isCoarseLocation(previous, mode) &&
            isCoarseLocation(sample, mode)
        ) {
            maxOf(
                maxGapNanosFor(previous.sourceKind, mode, previous.horizontalAccuracyMeters),
                maxGapNanosFor(sample.sourceKind, mode, accuracyMeters),
            )
        } else {
            FIX_GAP_NANOS
        }
        val broken = providerLost || (previous != null && sincePreviousNanos >= gapLimitNanos)
        if (previous == null || broken) {
            coarseSpeedWindow.reset()
        }

        var derivedCoarseSpeed = false
        if (previous != null && !broken) {
            val previousAccuracy = checkNotNull(previous.horizontalAccuracyMeters)
            val accuracyRadius = maxOf(previousAccuracy, accuracyMeters)
            val seconds = sincePreviousNanos / NANOS_PER_SECOND
            val distance = greatCircleDistanceMeters(
                previous.latitudeDegrees,
                previous.longitudeDegrees,
                sample.latitudeDegrees,
                sample.longitudeDegrees,
            )
            if (distance > MAX_SPEED_METERS_PER_SECOND * seconds + previousAccuracy + accuracyMeters) {
                return PreviewTelemetry(fix = sample, accepted = false)
            }

            val usesCoarseAnchor = isCoarseLocation(previous, mode) || isCoarseLocation(sample, mode)
            if (usesCoarseAnchor) {
                if (speed == null) {
                    val derivedSpeed = coarseSpeedWindow.deriveSpeedMetersPerSecond(sample)
                    if (derivedSpeed != null && derivedSpeed <= MAX_SPEED_METERS_PER_SECOND) {
                        speed = TrackSpeed(derivedSpeed, SpeedSource.DERIVED)
                        derivedCoarseSpeed = true
                    }
                }
            } else {
                if (speed == null && distance > accuracyRadius) {
                    val derivedSpeed = distance / seconds
                    if (derivedSpeed <= MAX_SPEED_METERS_PER_SECOND) {
                        speed = TrackSpeed(derivedSpeed, SpeedSource.DERIVED)
                    }
                }
            }
        }

        val acceleration = if (previous != null && !broken) {
            computeLongitudinalAcceleration(
                previousSpeedMetersPerSecond = previousSpeed?.metersPerSecond,
                previousElapsedNanos = previous.elapsedRealtimeNanos,
                currentSpeedMetersPerSecond = speed?.metersPerSecond,
                currentElapsedNanos = fixTime,
                maxGapNanos = gapLimitNanos,
            )
        } else {
            null
        }
        val sampleValidityNanos = maxGapNanosFor(sample.sourceKind, mode, accuracyMeters)
        if (speed != null) {
            latestSpeed = speed
            latestSpeedNanos = fixTime
            latestSpeedValidUntilNanos = fixTime + sampleValidityNanos
        } else if (broken || !isCoarseLocation(sample, mode) ||
            (latestSpeedValidUntilNanos != null && fixTime >= requireNotNull(latestSpeedValidUntilNanos))
        ) {
            latestSpeed = null
            latestSpeedNanos = null
            latestSpeedValidUntilNanos = null
        }
        coarseSpeedWindow.recordSample(
            sample,
            providerSpeed,
            advanceOrigin = derivedCoarseSpeed || !isCoarseLocation(sample, mode),
        )
        previousSample = sample
        previousSpeed = speed
        return PreviewTelemetry(
            fix = sample,
            accepted = true,
            directSpeed = speed,
            latestSpeed = latestSpeed,
            latestSpeedElapsedRealtimeNanos = latestSpeedNanos,
            latestSpeedValidUntilElapsedRealtimeNanos = latestSpeedValidUntilNanos,
            accelerationMetersPerSecondSquared = acceleration,
        )
    }

    private fun reset() {
        previousSample = null
        previousSpeed = null
        coarseSpeedWindow.reset()
        latestSpeed = null
        latestSpeedNanos = null
        latestSpeedValidUntilNanos = null
    }
}

/**
 * Resolves the live speed to display for either preview or recording.
 * Keeps the most recent derived/provider speed across intermediate coarse ticks only within the
 * original speed reading's own validity window, preventing expired strong-GPS readings from
 * reappearing after switching to weak GNSS or network fallback.
 */
internal fun resolveLiveTrackSpeed(
    fix: LocationSample?,
    mode: TransportMode,
    accepted: Boolean,
    directSpeed: TrackSpeed?,
    heldSpeed: TrackSpeed?,
    heldSpeedElapsedRealtimeNanos: Long?,
    heldSpeedValidUntilElapsedRealtimeNanos: Long?,
    nowElapsedRealtimeNanos: Long,
): TrackSpeed? {
    if (fix == null || !accepted) return null
    val fixAgeNanos = nowElapsedRealtimeNanos - fix.elapsedRealtimeNanos
    val maxGapNanos = maxGapNanosFor(fix.sourceKind, mode, fix.horizontalAccuracyMeters)
    if (fixAgeNanos !in 0L until maxGapNanos) return null
    if (directSpeed != null && directSpeed.metersPerSecond in 0.0..MAX_SPEED_METERS_PER_SECOND) {
        return directSpeed
    }
    if (heldSpeed == null || heldSpeedElapsedRealtimeNanos == null ||
        heldSpeedValidUntilElapsedRealtimeNanos == null || !isCoarseLocation(fix, mode)
    ) {
        return null
    }
    if (nowElapsedRealtimeNanos !in heldSpeedElapsedRealtimeNanos until heldSpeedValidUntilElapsedRealtimeNanos) {
        return null
    }
    val heldAgeNanos = nowElapsedRealtimeNanos - heldSpeedElapsedRealtimeNanos
    if (heldAgeNanos !in 0L until maxGapNanos) return null
    return heldSpeed.takeIf { it.metersPerSecond in 0.0..MAX_SPEED_METERS_PER_SECOND }
}

/**
 * Bounded in-memory trail owned by the processing worker for one active recording.
 * Retains segment breaks and the latest accepted point while never exceeding [maxPoints].
 */
internal class LiveTrailBuffer(private val maxPoints: Int = LIVE_TRAIL_POINT_LIMIT) {
    init {
        require(maxPoints >= 4) { "Live trail limit must allow at least four points" }
    }

    private val points = ArrayList<TrailPoint>()
    private var stride = 1
    private var skippedSinceCommit = 0
    private var hasPendingTip = false

    fun add(point: TrailPoint) {
        val last = points.lastOrNull()
        if (last == null || last.segmentOrdinal != point.segmentOrdinal) {
            points.add(point)
            skippedSinceCommit = 0
            hasPendingTip = false
        } else if (stride == 1) {
            points.add(point)
        } else if (skippedSinceCommit < stride - 1) {
            if (hasPendingTip) {
                points[points.lastIndex] = point
            } else {
                points.add(point)
                hasPendingTip = true
            }
            skippedSinceCommit++
        } else {
            if (hasPendingTip) {
                points[points.lastIndex] = point
                hasPendingTip = false
            } else {
                points.add(point)
            }
            skippedSinceCommit = 0
        }

        if (points.size > maxPoints) compact()
    }

    fun snapshot(): List<TrailPoint> =
        if (points.isEmpty()) emptyList() else Collections.unmodifiableList(ArrayList(points))

    private fun compact() {
        val reduced = ArrayList<TrailPoint>(points.size / 2 + 16)
        var segmentRunIndex = 0
        for (index in points.indices) {
            val point = points[index]
            val startsSegment = index == 0 || points[index - 1].segmentOrdinal != point.segmentOrdinal
            val endsSegment = index == points.lastIndex || points[index + 1].segmentOrdinal != point.segmentOrdinal
            if (startsSegment) segmentRunIndex = 0 else segmentRunIndex++
            if (startsSegment || endsSegment || segmentRunIndex % 2 == 0) {
                reduced.add(point)
            }
        }
        points.clear()
        if (reduced.size <= maxPoints) {
            points.addAll(reduced)
        } else {
            // Degenerate case with hundreds of tiny segments: retain the most recent window.
            points.addAll(reduced.subList(reduced.size - maxPoints, reduced.size))
        }
        if (stride < Int.MAX_VALUE / 2) stride *= 2
        skippedSinceCommit = 0
        hasPendingTip = false
    }
}
