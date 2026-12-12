package com.android.motionatlas.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val NANOS_PER_SECOND = 1_000_000_000.0
internal const val FIX_GAP_NANOS = 5_000_000_000L
internal const val NETWORK_FIX_GAP_NANOS = 15_000_000_000L
internal const val WEAK_GNSS_FIX_GAP_NANOS = 15_000_000_000L
private const val EARTH_RADIUS_METERS = 6_371_008.8
internal const val MAX_HORIZONTAL_ACCURACY_METERS = 25.0
internal const val WATER_MAX_GNSS_ACCURACY_METERS = 50.0
internal const val RAIL_MAX_GNSS_ACCURACY_METERS = 150.0
internal const val AIR_MAX_GNSS_ACCURACY_METERS = 250.0
internal const val MAX_NETWORK_HORIZONTAL_ACCURACY_METERS = 200.0
internal const val WATER_MAX_NETWORK_ACCURACY_METERS = 300.0
internal const val RAIL_MAX_NETWORK_ACCURACY_METERS = 1_000.0
internal const val AIR_MAX_NETWORK_ACCURACY_METERS = 1_500.0
internal const val MAX_SPEED_METERS_PER_SECOND = 400.0
private const val STATIONARY_SPEED_METERS_PER_SECOND = 0.5
private const val COARSE_DIRECT_STEP_MIN_SECONDS = 4.0
private const val MAX_COARSE_SPEED_WINDOW_CLUSTERS = 96
private const val MIN_DWELL_CLUSTER_RADIUS_METERS = 2.0
private const val DWELL_CLUSTER_ACCURACY_FRACTION = 0.02
private const val MIN_DWELL_NANOS = 15_000_000_000L

// A tighter circle entirely inside the old one refines the position without proving travel.
private fun refinesPosition(oldRadius: Double, newRadius: Double, distance: Double): Boolean =
    newRadius < oldRadius && distance + newRadius <= oldRadius

/**
 * Speed history for validated fixes in a single segment. Each cluster retains its actual fixes
 * so a change in accuracy never assigns one reading's uncertainty to another position.
 */
internal class CoarseSpeedWindow(private val maxClusters: Int = MAX_COARSE_SPEED_WINDOW_CLUSTERS) {
    private class Cluster(val first: LocationSample) {
        var best = first
        var latest = first
    }

    private val clusters = ArrayDeque<Cluster>(maxClusters)
    private var motionOrigin: Cluster? = null

    private val LocationSample.radius: Double get() = checkNotNull(horizontalAccuracyMeters)

    fun reset() {
        clusters.clear()
        motionOrigin = null
    }

    private fun outsideOrigin(sample: LocationSample, origin: Cluster): Boolean =
        greatCircleDistanceMeters(origin.best, sample) > maxOf(origin.best.radius, sample.radius)

    fun deriveSpeedMetersPerSecond(sample: LocationSample): Double? {
        val origin = motionOrigin ?: return null
        // Keep oscillations within the origin's uncertainty circle from producing a speed.
        if (!outsideOrigin(sample, origin)) return null

        var shortFallback: Double? = null
        // Retain the origin even when slow motion outlasts the bounded history.
        for (index in clusters.lastIndex downTo -1) {
            val candidate = if (index >= 0) clusters[index].latest else origin.latest
            val seconds = (sample.elapsedRealtimeNanos - candidate.elapsedRealtimeNanos) / NANOS_PER_SECOND
            if (seconds <= 0.0) continue
            val distance = greatCircleDistanceMeters(candidate, sample)
            if (distance <= maxOf(candidate.radius, sample.radius)) continue
            val speed = distance / seconds
            if (speed > MAX_SPEED_METERS_PER_SECOND) continue
            if (seconds >= COARSE_DIRECT_STEP_MIN_SECONDS) return speed
            if (shortFallback == null) shortFallback = speed
        }
        return shortFallback
    }

    fun recordSample(sample: LocationSample, providerSpeed: Double?, advanceOrigin: Boolean) {
        if (providerSpeed != null && providerSpeed <= STATIONARY_SPEED_METERS_PER_SECOND) {
            reset()
        }
        val current = appendOrUpdateCluster(sample)
        val origin = motionOrigin
        if (origin == null || advanceOrigin || (providerSpeed != null && outsideOrigin(sample, origin))) {
            motionOrigin = current
            return
        }
        if (clusters.size == 1) return
        val stopped = providerSpeed == null && isDwell(current)
        if (stopped || improvesOrigin(origin.best, sample)) {
            // A sustained stop or a tighter location replaces the old baseline. Do not
            // include pre-stop time or the correction itself in the next speed estimate.
            clusters.clear()
            clusters.addLast(current)
            motionOrigin = current
        }
    }

    private fun improvesOrigin(origin: LocationSample, sample: LocationSample): Boolean =
        sample.radius < origin.radius &&
            refinesPosition(origin.radius, sample.radius, greatCircleDistanceMeters(origin, sample))

    private fun isDwell(cluster: Cluster): Boolean {
        val duration = cluster.latest.elapsedRealtimeNanos - cluster.first.elapsedRealtimeNanos
        if (duration < MIN_DWELL_NANOS) return false
        // A large uncertainty radius can also contain steady travel. Check displacement over time.
        val distance = greatCircleDistanceMeters(cluster.first, cluster.latest)
        return distance <= STATIONARY_SPEED_METERS_PER_SECOND * (duration / NANOS_PER_SECOND)
    }

    private fun appendOrUpdateCluster(sample: LocationSample): Cluster {
        val tail = clusters.lastOrNull()
        if (tail != null) {
            val dwellRadius = maxOf(
                MIN_DWELL_CLUSTER_RADIUS_METERS,
                minOf(tail.best.radius, sample.radius) * DWELL_CLUSTER_ACCURACY_FRACTION,
            )
            if (greatCircleDistanceMeters(tail.first, sample) < dwellRadius) {
                if (sample.radius < tail.best.radius) tail.best = sample
                tail.latest = sample
                return tail
            }
        }
        if (clusters.size == maxClusters) clusters.removeFirst()
        return Cluster(sample).also { clusters.addLast(it) }
    }
}

internal fun maxAccuracyMetersFor(
    sourceKind: LocationSourceKind,
    mode: TransportMode = TransportMode.ROAD,
): Double = when (sourceKind) {
    LocationSourceKind.GNSS -> when (mode) {
        TransportMode.ROAD -> MAX_HORIZONTAL_ACCURACY_METERS
        TransportMode.WATER -> WATER_MAX_GNSS_ACCURACY_METERS
        TransportMode.RAIL -> RAIL_MAX_GNSS_ACCURACY_METERS
        TransportMode.AIR -> AIR_MAX_GNSS_ACCURACY_METERS
    }
    LocationSourceKind.NETWORK -> when (mode) {
        TransportMode.ROAD -> MAX_NETWORK_HORIZONTAL_ACCURACY_METERS
        TransportMode.WATER -> WATER_MAX_NETWORK_ACCURACY_METERS
        TransportMode.RAIL -> RAIL_MAX_NETWORK_ACCURACY_METERS
        TransportMode.AIR -> AIR_MAX_NETWORK_ACCURACY_METERS
    }
}

internal fun isAcceptedWeakGnss(sample: LocationSample, mode: TransportMode): Boolean {
    if (sample.sourceKind != LocationSourceKind.GNSS) return false
    val accuracy = sample.horizontalAccuracyMeters ?: return false
    val modeMax = maxAccuracyMetersFor(LocationSourceKind.GNSS, mode)
    return modeMax > MAX_HORIZONTAL_ACCURACY_METERS &&
        accuracy > MAX_HORIZONTAL_ACCURACY_METERS &&
        accuracy <= modeMax
}

internal fun isCoarseLocation(sample: LocationSample, mode: TransportMode): Boolean =
    sample.sourceKind == LocationSourceKind.NETWORK || isAcceptedWeakGnss(sample, mode)

internal fun maxGapNanosFor(
    sourceKind: LocationSourceKind,
    mode: TransportMode = TransportMode.ROAD,
    horizontalAccuracyMeters: Double? = null,
): Long = when {
    sourceKind == LocationSourceKind.NETWORK -> NETWORK_FIX_GAP_NANOS
    horizontalAccuracyMeters != null &&
        maxAccuracyMetersFor(LocationSourceKind.GNSS, mode) > MAX_HORIZONTAL_ACCURACY_METERS &&
        horizontalAccuracyMeters > MAX_HORIZONTAL_ACCURACY_METERS &&
        horizontalAccuracyMeters <= maxAccuracyMetersFor(LocationSourceKind.GNSS, mode) -> WEAK_GNSS_FIX_GAP_NANOS
    else -> FIX_GAP_NANOS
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
    private val coarseSpeedWindow = CoarseSpeedWindow()
    private var pendingBoundary: SegmentBoundary? = null
    private var latestAcceleration: Double? = null
    private var lastKnownSpeed: TrackSpeed? = null
    private var lastKnownSpeedNanos: Long? = null
    private var lastKnownSpeedValidUntilNanos: Long? = null

    val latestAccelerationMetersPerSecondSquared: Double?
        get() = latestAcceleration

    val latestSpeed: TrackSpeed?
        get() = lastKnownSpeed

    val latestSpeedElapsedRealtimeNanos: Long?
        get() = lastKnownSpeedNanos

    val latestSpeedValidUntilElapsedRealtimeNanos: Long?
        get() = lastKnownSpeedValidUntilNanos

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
        if (accuracyMeters > maxAccuracyMetersFor(sample.sourceKind, mode)) {
            return FixResult.Rejected(FixRejection.WEAK_ACCURACY)
        }

        val providerSpeed = sample.speedMetersPerSecond?.takeIf { it in 0.0..MAX_SPEED_METERS_PER_SECOND }
        val providerSpeedAccuracy = providerSpeed?.let {
            sample.speedAccuracyMetersPerSecond?.takeIf { it.isFinite() && it >= 0.0 }
        }
        var speed = providerSpeed?.let { TrackSpeed(it, SpeedSource.PROVIDER, providerSpeedAccuracy) }
        val sincePreviousNanos = previous?.let { fixTime - it.sample.elapsedRealtimeNanos } ?: 0L
        val gapLimitNanos = if (previous != null &&
            isCoarseLocation(previous.sample, mode) &&
            isCoarseLocation(sample, mode)
        ) {
            maxOf(
                maxGapNanosFor(previous.sample.sourceKind, mode, previous.sample.horizontalAccuracyMeters),
                maxGapNanosFor(sample.sourceKind, mode, accuracyMeters),
            )
        } else {
            FIX_GAP_NANOS
        }
        val boundary = pendingBoundary ?: if (sincePreviousNanos >= gapLimitNanos) SegmentBoundary.FIX_GAP else null
        if (previous == null || boundary != null) {
            coarseSpeedWindow.reset()
        }

        var advancedAnchor = false
        var derivedCoarseSpeed = false
        if (previous != null && boundary == null) {
            val previousAccuracy = checkNotNull(previous.sample.horizontalAccuracyMeters)
            val accuracyRadius = maxOf(previousAccuracy, accuracyMeters)
            val seconds = sincePreviousNanos / NANOS_PER_SECOND
            val distance = greatCircleDistanceMeters(previous.sample, sample)
            if (distance > MAX_SPEED_METERS_PER_SECOND * seconds + previousAccuracy + accuracyMeters) {
                return FixResult.Rejected(FixRejection.IMPLAUSIBLE_JUMP)
            }

            val usesCoarseAnchor = isCoarseLocation(previous.sample, mode) || isCoarseLocation(sample, mode)
            val previousSpeed = previous.sample.speedMetersPerSecond
            val stationary = previousSpeed != null && previousSpeed <= STATIONARY_SPEED_METERS_PER_SECOND &&
                providerSpeed != null && providerSpeed <= STATIONARY_SPEED_METERS_PER_SECOND
            if (usesCoarseAnchor) {
                // Anchor coarse network or weak-GNSS displacement to the last confirmed point so
                // indoor/cabin jitter stays suppressed while steady sub-radius steps accumulate distance.
                val anchor = distanceAnchor ?: previous
                val anchorAccuracy = checkNotNull(anchor.sample.horizontalAccuracyMeters)
                val anchorDistance = greatCircleDistanceMeters(anchor.sample, sample)
                if (anchorDistance > maxOf(anchorAccuracy, accuracyMeters)) {
                    distanceMeters += anchorDistance
                    advancedAnchor = true
                } else if (refinesPosition(anchorAccuracy, accuracyMeters, anchorDistance)) {
                    advancedAnchor = true
                }
                // Derive coarse speed through CoarseSpeedWindow independently of distanceAnchor so
                // an offset during a dwell never blocks or discards subsequent walking progress.
                if (speed == null) {
                    val derivedSpeed = coarseSpeedWindow.deriveSpeedMetersPerSecond(sample)
                    if (derivedSpeed != null && derivedSpeed <= MAX_SPEED_METERS_PER_SECOND) {
                        speed = TrackSpeed(derivedSpeed, SpeedSource.DERIVED)
                        derivedCoarseSpeed = true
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
                maxGapNanos = gapLimitNanos,
            )
        } else {
            null
        }
        val sampleValidityNanos = maxGapNanosFor(sample.sourceKind, mode, accuracyMeters)
        if (speed != null) {
            lastKnownSpeed = speed
            lastKnownSpeedNanos = fixTime
            lastKnownSpeedValidUntilNanos = fixTime + sampleValidityNanos
        } else if (boundary != null || !isCoarseLocation(sample, mode) ||
            (lastKnownSpeedValidUntilNanos != null && fixTime >= requireNotNull(lastKnownSpeedValidUntilNanos))
        ) {
            lastKnownSpeed = null
            lastKnownSpeedNanos = null
            lastKnownSpeedValidUntilNanos = null
        }
        coarseSpeedWindow.recordSample(
            sample,
            providerSpeed,
            advanceOrigin = derivedCoarseSpeed || !isCoarseLocation(sample, mode),
        )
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
        lastKnownSpeed = null
        lastKnownSpeedNanos = null
        lastKnownSpeedValidUntilNanos = null
        coarseSpeedWindow.reset()
    }

    fun resume() {
        check(activeSinceNanos == null && !finished) { "Resume requires a paused recording" }
        activeSinceNanos = elapsedRealtimeNanos()
    }

    fun breakContinuity(reason: SegmentBoundary) {
        if (activeSinceNanos != null && pendingBoundary == null) pendingBoundary = reason
        lastKnownSpeed = null
        lastKnownSpeedNanos = null
        lastKnownSpeedValidUntilNanos = null
        coarseSpeedWindow.reset()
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
