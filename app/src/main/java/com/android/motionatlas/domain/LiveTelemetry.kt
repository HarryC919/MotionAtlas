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
): Double? {
    val previousSpeed = previousSpeedMetersPerSecond?.takeIf { it in 0.0..MAX_SPEED_METERS_PER_SECOND } ?: return null
    val currentSpeed = currentSpeedMetersPerSecond?.takeIf { it in 0.0..MAX_SPEED_METERS_PER_SECOND } ?: return null
    val deltaNanos = currentElapsedNanos - previousElapsedNanos
    if (deltaNanos < MIN_ACCELERATION_INTERVAL_NANOS || deltaNanos >= FIX_GAP_NANOS) return null
    val acceleration = (currentSpeed - previousSpeed) / (deltaNanos / NANOS_PER_SECOND)
    return acceleration.takeIf { it.isFinite() && abs(it) <= MAX_PLAUSIBLE_ACCELERATION_MPS2 }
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
