package com.android.motionatlas.data

internal const val ATLAS_ROUTE_LIMIT = 40
internal const val JOURNEY_PAGE_SIZE = 50
internal const val ATLAS_POINT_LIMIT = 256
internal const val DETAIL_POINT_LIMIT = 1_024
internal const val PROFILE_POINT_LIMIT = 512
private const val PROFILE_PAGE_SIZE = 512
private const val MAX_ROWS_PER_PROFILE_BUCKET = 10

internal data class JourneyRoute(
    val journey: JourneyEntity,
    val points: List<TrackCoordinate>,
    val profile: List<ProfileSample> = emptyList(),
) {
    val simplified: Boolean get() = points.size < journey.acceptedPoints
}

internal data class AtlasRoutes(val routes: List<JourneyRoute>, val hasMore: Boolean)

internal data class JourneyPage(val journeys: List<JourneyEntity>, val hasMore: Boolean)

internal fun JourneyDao.route(journey: JourneyEntity, pointLimit: Int, includeProfile: Boolean = false): JourneyRoute {
    val total = journey.acceptedPoints
    if (total == 0L) return JourneyRoute(journey, emptyList())
    // Leave room for gap edges. The query always reserves the last slot for the final fix.
    val sampleBudget = (pointLimit - 2L * journey.segmentCount).coerceAtLeast(pointLimit / 2L)
    val step = if (total <= pointLimit) 1L else (total - 1) / sampleBudget + 1
    val coords = routeCoordinates(journey.id, total, step, prefixLimit = pointLimit - 1)
    val profile = if (includeProfile) {
        downsampleProfile(totalPoints = total, limit = PROFILE_POINT_LIMIT) { emit ->
            var cursor = 0L
            while (true) {
                val page = profileSamplesPage(journey.id, afterSequence = cursor, limit = PROFILE_PAGE_SIZE)
                if (page.isEmpty()) break
                emit(page)
                cursor = page.last().sequence
            }
        }
    } else {
        emptyList()
    }
    return JourneyRoute(journey, coords, profile)
}

/**
 * Downsamples ordered profile rows into at most [limit] samples with strict O(limit) intermediate
 * memory. Each emitted sample carries per-channel continuity run IDs computed over the full raw
 * stream, so downsampled charts never bridge across a segment boundary or any missing reading.
 */
internal fun downsampleProfile(
    totalPoints: Long,
    limit: Int = PROFILE_POINT_LIMIT,
    onRetainedCount: ((Int) -> Unit)? = null,
    forEachPage: ((List<ProfileRow>) -> Unit) -> Unit,
): List<ProfileSample> {
    if (totalPoints <= 0L || limit <= 0) return emptyList()

    val tracker = ContinuityRunTracker()
    if (totalPoints <= limit.toLong()) {
        val all = ArrayList<ProfileSample>(totalPoints.toInt())
        forEachPage { page ->
            for (row in page) all.add(tracker.tag(row).toSample())
            onRetainedCount?.invoke(all.size)
        }
        return all
    }

    val bucketCount = (limit / MAX_ROWS_PER_PROFILE_BUCKET).coerceAtLeast(1)
    val selected = ArrayList<TaggedProfileRow>(limit)
    var seen = 0L
    var activeBucketIndex = -1
    var activeBucket: ProfileBucket? = null

    fun flushBucket() {
        activeBucket?.appendTo(selected)
        activeBucket = null
    }

    forEachPage { page ->
        for (row in page) {
            val tagged = tracker.tag(row)
            val bucketIndex = ((seen * bucketCount) / totalPoints).toInt().coerceIn(0, bucketCount - 1)
            seen++
            if (activeBucket == null || bucketIndex != activeBucketIndex) {
                flushBucket()
                activeBucketIndex = bucketIndex
                activeBucket = ProfileBucket(tagged)
            } else {
                activeBucket?.add(tagged)
            }
        }
        onRetainedCount?.invoke(selected.size)
    }
    flushBucket()

    val bounded = if (selected.size <= limit) selected else compactProfileRows(selected, limit)
    return bounded.map(TaggedProfileRow::toSample)
}

private class ContinuityRunTracker {
    private var lastSegment = Int.MIN_VALUE
    private var speedRun = 0
    private var inSpeedRun = false
    private var altitudeRun = 0
    private var inAltitudeRun = false

    fun tag(row: ProfileRow): TaggedProfileRow {
        if (row.segmentOrdinal != lastSegment) {
            inSpeedRun = false
            inAltitudeRun = false
            lastSegment = row.segmentOrdinal
        }
        val rowSpeedRun = if (row.speedMetersPerSecond?.isFinite() == true) {
            if (!inSpeedRun) {
                speedRun++
                inSpeedRun = true
            }
            speedRun
        } else {
            inSpeedRun = false
            0
        }
        val rowAltitudeRun = if (row.altitudeMeters?.isFinite() == true) {
            if (!inAltitudeRun) {
                altitudeRun++
                inAltitudeRun = true
            }
            altitudeRun
        } else {
            inAltitudeRun = false
            0
        }
        return TaggedProfileRow(row, rowSpeedRun, rowAltitudeRun)
    }
}

private data class TaggedProfileRow(
    val row: ProfileRow,
    val speedContinuousRun: Int,
    val altitudeContinuousRun: Int,
) {
    val sequence: Long get() = row.sequence
    val segmentOrdinal: Int get() = row.segmentOrdinal
    val speedMetersPerSecond: Double? get() = row.speedMetersPerSecond
    val altitudeMeters: Double? get() = row.altitudeMeters

    fun toSample(): ProfileSample = row.toSample(
        speedContinuousRun = speedContinuousRun,
        altitudeContinuousRun = altitudeContinuousRun,
    )
}

private class ProfileBucket(firstRow: TaggedProfileRow) {
    private val first: TaggedProfileRow = firstRow
    private var last: TaggedProfileRow = firstRow
    private var firstSegmentEnd: TaggedProfileRow = firstRow
    private var firstSegmentNextStart: TaggedProfileRow? = null
    private var minSpeed: TaggedProfileRow? = null
    private var maxSpeed: TaggedProfileRow? = null
    private var minAltitude: TaggedProfileRow? = null
    private var maxAltitude: TaggedProfileRow? = null
    private var firstNullSpeed: TaggedProfileRow? = null
    private var firstNullAltitude: TaggedProfileRow? = null

    init {
        recordValues(firstRow)
    }

    fun add(entry: TaggedProfileRow) {
        if (firstSegmentNextStart == null) {
            if (entry.segmentOrdinal == first.segmentOrdinal) {
                firstSegmentEnd = entry
            } else {
                firstSegmentNextStart = entry
            }
        }
        last = entry
        recordValues(entry)
    }

    private fun recordValues(entry: TaggedProfileRow) {
        val speed = entry.speedMetersPerSecond?.takeIf { it.isFinite() }
        if (speed == null) {
            if (firstNullSpeed == null) firstNullSpeed = entry
        } else {
            val currentMin = minSpeed?.speedMetersPerSecond
            if (currentMin == null || speed < currentMin) minSpeed = entry
            val currentMax = maxSpeed?.speedMetersPerSecond
            if (currentMax == null || speed > currentMax) maxSpeed = entry
        }

        val altitude = entry.altitudeMeters?.takeIf { it.isFinite() }
        if (altitude == null) {
            if (firstNullAltitude == null) firstNullAltitude = entry
        } else {
            val currentMin = minAltitude?.altitudeMeters
            if (currentMin == null || altitude < currentMin) minAltitude = entry
            val currentMax = maxAltitude?.altitudeMeters
            if (currentMax == null || altitude > currentMax) maxAltitude = entry
        }
    }

    fun appendTo(target: MutableList<TaggedProfileRow>) {
        val unique = ArrayList<TaggedProfileRow>(MAX_ROWS_PER_PROFILE_BUCKET)
        fun addUnique(candidate: TaggedProfileRow?) {
            if (candidate == null) return
            if (unique.none { it.sequence == candidate.sequence }) unique.add(candidate)
        }
        addUnique(first)
        if (firstSegmentNextStart != null) {
            addUnique(firstSegmentEnd)
            addUnique(firstSegmentNextStart)
        }
        addUnique(minSpeed)
        addUnique(maxSpeed)
        addUnique(minAltitude)
        addUnique(maxAltitude)
        addUnique(firstNullSpeed)
        addUnique(firstNullAltitude)
        addUnique(last)
        unique.sortBy(TaggedProfileRow::sequence)
        target.addAll(unique)
    }
}

private fun compactProfileRows(rows: List<TaggedProfileRow>, limit: Int): List<TaggedProfileRow> {
    if (rows.size <= limit) return rows
    val pinned = LinkedHashSet<Int>()
    pinned.add(0)
    if (limit > 1) pinned.add(rows.lastIndex)

    var maxSpeedIndex = -1
    var maxSpeedValue = Double.NEGATIVE_INFINITY
    var minAltIndex = -1
    var minAltValue = Double.POSITIVE_INFINITY
    var maxAltIndex = -1
    var maxAltValue = Double.NEGATIVE_INFINITY
    var firstNullSpeedIndex = -1
    var firstNullAltIndex = -1

    for (index in rows.indices) {
        val entry = rows[index]
        val speed = entry.speedMetersPerSecond?.takeIf { it.isFinite() }
        if (speed == null) {
            if (firstNullSpeedIndex < 0) firstNullSpeedIndex = index
        } else if (speed > maxSpeedValue) {
            maxSpeedValue = speed
            maxSpeedIndex = index
        }
        val altitude = entry.altitudeMeters?.takeIf { it.isFinite() }
        if (altitude == null) {
            if (firstNullAltIndex < 0) firstNullAltIndex = index
        } else {
            if (altitude < minAltValue) {
                minAltValue = altitude
                minAltIndex = index
            }
            if (altitude > maxAltValue) {
                maxAltValue = altitude
                maxAltIndex = index
            }
        }
    }

    listOf(maxSpeedIndex, minAltIndex, maxAltIndex, firstNullSpeedIndex, firstNullAltIndex)
        .filter { it >= 0 }
        .forEach { if (pinned.size < limit) pinned.add(it) }

    val remaining = limit - pinned.size
    if (remaining > 0) {
        val candidates = rows.indices.filter { it !in pinned }
        for (slot in 0 until remaining) {
            val pick = ((slot.toLong() * candidates.size) / remaining).toInt().coerceIn(0, candidates.lastIndex)
            pinned.add(candidates[pick])
        }
    }
    return pinned.sorted().map(rows::get)
}
