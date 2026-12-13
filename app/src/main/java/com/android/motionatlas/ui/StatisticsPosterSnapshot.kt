package com.android.motionatlas.ui

import android.content.res.Resources
import android.os.Bundle
import androidx.compose.runtime.saveable.Saver
import com.android.motionatlas.R
import com.android.motionatlas.data.DayTotals
import com.android.motionatlas.data.JourneySpan
import com.android.motionatlas.domain.TransportMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Privacy-sanitized, immutable record entry for poster rendering.
 * Never carries journey IDs, custom names, notes, places, or coordinates.
 */
internal data class PosterRecordSnapshot(
    val modeId: String?,
    val distanceMeters: Double? = null,
    val speedMetersPerSecond: Double? = null,
    val speedUnit: SpeedUnit? = null,
    val durationNanos: Long? = null,
)

/** Privacy-sanitized, immutable mode aggregate row for the poster breakdown. */
internal data class PosterModeRowSnapshot(
    val modeId: String,
    val journeyCount: Long,
    val recordedDurationNanos: Long,
    val measuredDistanceMeters: Double?,
)

/** Privacy-sanitized, immutable monthly activity calendar snapshot. */
internal data class PosterCalendarSnapshot(
    val year: Int,
    val month: Int,
    val todayEpochDay: Long,
    val enabledEpochDays: Set<Long>,
    val dayJourneyCounts: Map<Long, Long>,
    val loaded: Boolean,
) {
    val yearMonth: YearMonth get() = YearMonth.of(year, month)
    val today: LocalDate get() = LocalDate.ofEpochDay(todayEpochDay)
}

/**
 * Immutable, privacy-sanitized snapshot of the Statistics screen at the moment Share is tapped.
 * Used as the single source of truth for preview rendering, gallery saving, and system sharing so
 * background database changes cannot cause drift between preview and exported image.
 */
internal data class StatisticsPosterSnapshot(
    val selectedMode: TransportMode?,
    val period: JourneyPeriod,
    val windowSinceUtcMillis: Long,
    val windowUntilUtcMillis: Long,
    val capturedAtUtcMillis: Long,
    val zoneId: String,
    val distanceUnit: DistanceUnit,
    val darkTheme: Boolean,
    val empty: Boolean,
    val sceneMode: TransportMode?,
    val measuredDistanceMeters: Double?,
    val journeyCount: Long,
    val incompleteCount: Long,
    val recordedDurationNanos: Long,
    val longestDistanceMeters: Double?,
    val highlight: HighlightSummary?,
    val earnedModeIds: Set<String>,
    val longestRecord: PosterRecordSnapshot,
    val fastestRecord: PosterRecordSnapshot,
    val durationRecord: PosterRecordSnapshot,
    val modeRows: List<PosterModeRowSnapshot>,
    val spanEarliestUtcMillis: Long?,
    val spanLatestUtcMillis: Long?,
    val calendar: PosterCalendarSnapshot,
) {
    val filtered: Boolean get() = selectedMode != null || period != JourneyPeriod.ALL
    val zone: ZoneId get() = ZoneId.of(zoneId)
    val window: JourneyWindow get() = JourneyWindow(windowSinceUtcMillis, windowUntilUtcMillis)
    val span: JourneySpan get() = JourneySpan(spanEarliestUtcMillis, spanLatestUtcMillis)
}

/** Builds a privacy-sanitized [StatisticsPosterSnapshot] from the live Statistics state. */
internal fun buildStatisticsPosterSnapshot(
    selection: StatisticsSelection,
    selectedMode: TransportMode?,
    period: JourneyPeriod,
    distanceUnit: DistanceUnit,
    speedUnitPreferences: SpeedUnitPreferences,
    unitOverrides: Map<String, SpeedUnit>,
    darkTheme: Boolean,
    visibleCalendarMonth: YearMonth? = null,
    visibleCalendarDays: Map<Long, DayTotals>? = null,
): StatisticsPosterSnapshot {
    val data = selection.snapshot
    val totals = data.totals
    val summary = summarizeStatisticsTotals(totals)
    val empty = totals.isEmpty()
    val sceneMode = selectedMode ?: distanceLeader(totals)?.let { transportModeOf(it.modeId) }
    val longestRecord = PosterRecordSnapshot(
        modeId = data.longest?.modeId,
        distanceMeters = if (empty) 0.0 else data.longest?.measuredDistanceMeters,
    )
    val resolvedSpeed = resolveTopSpeedValue(
        fastest = data.fastest,
        empty = empty,
        selectedMode = selectedMode,
        preferences = speedUnitPreferences,
        overrides = unitOverrides,
    )
    val fastestRecord = PosterRecordSnapshot(
        modeId = data.fastest?.modeId,
        speedMetersPerSecond = resolvedSpeed?.first,
        speedUnit = resolvedSpeed?.second,
    )
    val durationRecord = PosterRecordSnapshot(
        modeId = data.duration?.modeId,
        durationNanos = if (empty) 0L else data.duration?.recordedDurationNanos,
    )
    val modeRows = if (selectedMode == null) {
        displayModeTotals(totals).map { row ->
            PosterModeRowSnapshot(
                modeId = row.modeId,
                journeyCount = row.journeyCount,
                recordedDurationNanos = row.recordedDurationNanos,
                measuredDistanceMeters = row.measuredDistanceMeters,
            )
        }
    } else {
        emptyList()
    }
    val bounds = resolveCalendarMonthBounds(data.span, selection.now, selection.zone)
    val month = (visibleCalendarMonth ?: bounds.defaultMonth).coerceIn(bounds.first, bounds.last)
    val enabledRanges = monthRanges(month, selection.zone, selection.window, bounds.today)
    val calendarCounts = visibleCalendarDays
        ?.filterKeys { it in enabledRanges }
        ?.mapValues { it.value.count }
        .orEmpty()
    return StatisticsPosterSnapshot(
        selectedMode = selectedMode,
        period = period,
        windowSinceUtcMillis = selection.window.sinceUtcMillis,
        windowUntilUtcMillis = selection.window.untilUtcMillis,
        capturedAtUtcMillis = selection.now,
        zoneId = selection.zone.id,
        distanceUnit = distanceUnit,
        darkTheme = darkTheme,
        empty = empty,
        sceneMode = sceneMode,
        measuredDistanceMeters = summary.measuredDistanceMeters,
        journeyCount = summary.journeyCount,
        incompleteCount = summary.incompleteCount,
        recordedDurationNanos = summary.recordedDurationNanos,
        longestDistanceMeters = summary.longestDistanceMeters,
        highlight = resolveHighlight(data),
        earnedModeIds = data.stamps.mapTo(linkedSetOf()) { it.modeId },
        longestRecord = longestRecord,
        fastestRecord = fastestRecord,
        durationRecord = durationRecord,
        modeRows = modeRows,
        spanEarliestUtcMillis = data.span.earliest,
        spanLatestUtcMillis = data.span.latest,
        calendar = PosterCalendarSnapshot(
            year = month.year,
            month = month.monthValue,
            todayEpochDay = bounds.today.toEpochDay(),
            enabledEpochDays = enabledRanges.keys,
            dayJourneyCounts = calendarCounts,
            loaded = visibleCalendarDays != null,
        ),
    )
}

/** Formats a human-readable date range subtitle for the active Statistics filter. */
internal fun formatPosterDateRange(
    period: JourneyPeriod,
    window: JourneyWindow,
    span: JourneySpan,
    nowUtcMillis: Long,
    zone: ZoneId,
    locale: Locale = Locale.getDefault(),
): String? {
    fun toLocalDate(utcMillis: Long): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(zone).toLocalDate()
    val (start, end) = when (period) {
        JourneyPeriod.ALL -> {
            val earliest = span.earliest ?: return null
            val latest = span.latest ?: return null
            toLocalDate(earliest) to toLocalDate(latest)
        }
        JourneyPeriod.WEEK, JourneyPeriod.MONTH, JourneyPeriod.YEAR -> {
            val startDate = toLocalDate(window.sinceUtcMillis)
            val endDate = toLocalDate(nowUtcMillis)
            startDate to maxOf(startDate, endDate)
        }
    }
    return formatLocalDateRange(start, end, locale)
}

internal fun formatLocalDateRange(start: LocalDate, end: LocalDate, locale: Locale = Locale.getDefault()): String {
    val full = DateTimeFormatter.ofPattern("MMM d, yyyy", locale)
    val short = DateTimeFormatter.ofPattern("MMM d", locale)
    return when {
        start == end -> start.format(full)
        start.year == end.year -> "${start.format(short)} – ${end.format(full)}"
        else -> "${start.format(full)} – ${end.format(full)}"
    }
}

/** Shared non-Composable formatters backed by the same resource templates as StatisticsScreen. */
internal fun formatDistanceResource(
    resources: Resources,
    meters: Double?,
    unit: DistanceUnit,
    locale: Locale = Locale.getDefault(),
): String {
    if (meters == null) return resources.getString(R.string.statistics_distance_unavailable)
    val formatted = formatDistance(meters, unit, locale)
    return resources.getString(R.string.measurement_value, formatted.value, resources.getString(formatted.unit))
}

internal fun formatDurationResource(resources: Resources, nanos: Long): String {
    val seconds = TimeUnit.NANOSECONDS.toSeconds(nanos).coerceAtLeast(0L)
    return resources.getString(R.string.recording_clock, seconds / 3_600, seconds / 60 % 60, seconds % 60)
}

internal fun formatSpeedResource(resources: Resources, metersPerSecond: Double?, unit: SpeedUnit?): String {
    if (metersPerSecond == null || unit == null) {
        return resources.getString(R.string.statistics_distance_unavailable)
    }
    return resources.getString(
        R.string.location_speed_value,
        formatGaugeValue(metersPerSecond, unit),
        resources.getString(unit.shortLabel),
    )
}

internal fun formatJourneyCountResource(resources: Resources, count: Long): String =
    resources.getQuantityString(R.plurals.statistics_journey_count, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), count)

internal fun formatModeNameResource(resources: Resources, modeId: String): String =
    transportModeOf(modeId)?.let { resources.getString(it.label) } ?: modeId

internal fun formatHighlightResource(
    resources: Resources,
    highlight: HighlightSummary?,
    unit: DistanceUnit,
    locale: Locale = Locale.getDefault(),
): String? = when (highlight) {
    is HighlightSummary.Split -> resources.getString(
        R.string.stats_split,
        formatModeNameResource(resources, highlight.mostModeId),
        formatJourneyCountResource(resources, highlight.mostCount),
        formatModeNameResource(resources, highlight.farModeId),
        formatDistanceResource(resources, highlight.farDistanceMeters, unit, locale),
        formatDistanceResource(resources, highlight.totalDistanceMeters, unit, locale),
    )
    is HighlightSummary.Leader -> resources.getString(
        R.string.stats_leader,
        formatModeNameResource(resources, highlight.modeId),
        highlight.modeCount,
        formatJourneyCountResource(resources, highlight.totalCount),
        formatDistanceResource(resources, highlight.modeDistanceMeters, unit, locale),
    )
    is HighlightSummary.SingleMode -> resources.getString(
        R.string.stats_single,
        formatModeNameResource(resources, highlight.modeId).lowercase(locale),
        formatDistanceResource(resources, highlight.longestDistanceMeters, unit, locale),
        formatDistanceResource(resources, highlight.totalDistanceMeters, unit, locale),
    )
    is HighlightSummary.FirstJourney -> resources.getString(
        R.string.stats_first,
        formatModeNameResource(resources, highlight.modeId).lowercase(locale),
    )
    null -> null
}

/**
 * Saves and restores the frozen [StatisticsPosterSnapshot] across Activity recreation without
 * storing any Bitmap or re-querying Room.
 */
internal val StatisticsPosterSnapshotSaver: Saver<StatisticsPosterSnapshot?, Bundle> = Saver(
    save = { snapshot ->
        Bundle().apply {
            if (snapshot == null) {
                putBoolean("present", false)
                return@apply
            }
            putBoolean("present", true)
            putString("selectedMode", snapshot.selectedMode?.id)
            putString("period", snapshot.period.name)
            putLong("windowSince", snapshot.windowSinceUtcMillis)
            putLong("windowUntil", snapshot.windowUntilUtcMillis)
            putLong("capturedAt", snapshot.capturedAtUtcMillis)
            putString("zoneId", snapshot.zoneId)
            putString("distanceUnit", snapshot.distanceUnit.name)
            putBoolean("darkTheme", snapshot.darkTheme)
            putBoolean("empty", snapshot.empty)
            putString("sceneMode", snapshot.sceneMode?.id)
            putNullableDouble("measuredDistance", snapshot.measuredDistanceMeters)
            putLong("journeyCount", snapshot.journeyCount)
            putLong("incompleteCount", snapshot.incompleteCount)
            putLong("recordedDuration", snapshot.recordedDurationNanos)
            putNullableDouble("longestDistance", snapshot.longestDistanceMeters)
            putBundle("highlight", saveHighlight(snapshot.highlight))
            putStringArrayList("earnedModes", ArrayList(snapshot.earnedModeIds))
            putBundle("longestRecord", saveRecord(snapshot.longestRecord))
            putBundle("fastestRecord", saveRecord(snapshot.fastestRecord))
            putBundle("durationRecord", saveRecord(snapshot.durationRecord))
            putInt("modeRowsCount", snapshot.modeRows.size)
            snapshot.modeRows.forEachIndexed { index, row ->
                putBundle("modeRow_$index", saveModeRow(row))
            }
            putNullableLong("spanEarliest", snapshot.spanEarliestUtcMillis)
            putNullableLong("spanLatest", snapshot.spanLatestUtcMillis)
            putBundle("calendar", saveCalendar(snapshot.calendar))
        }
    },
    restore = { bundle ->
        if (!bundle.getBoolean("present", false)) return@Saver null
        val modeRowCount = bundle.getInt("modeRowsCount", 0).coerceAtLeast(0)
        val modeRows = buildList(modeRowCount) {
            for (index in 0 until modeRowCount) {
                bundle.getBundle("modeRow_$index")?.let { add(restoreModeRow(it)) }
            }
        }
        StatisticsPosterSnapshot(
            selectedMode = bundle.getString("selectedMode")?.let(::transportModeOf),
            period = bundle.getString("period")?.let { runCatching { JourneyPeriod.valueOf(it) }.getOrNull() } ?: JourneyPeriod.ALL,
            windowSinceUtcMillis = bundle.getLong("windowSince"),
            windowUntilUtcMillis = bundle.getLong("windowUntil"),
            capturedAtUtcMillis = bundle.getLong("capturedAt"),
            zoneId = bundle.getString("zoneId") ?: ZoneId.systemDefault().id,
            distanceUnit = bundle.getString("distanceUnit")?.let { runCatching { DistanceUnit.valueOf(it) }.getOrNull() } ?: DistanceUnit.KILOMETER,
            darkTheme = bundle.getBoolean("darkTheme"),
            empty = bundle.getBoolean("empty"),
            sceneMode = bundle.getString("sceneMode")?.let(::transportModeOf),
            measuredDistanceMeters = bundle.getNullableDouble("measuredDistance"),
            journeyCount = bundle.getLong("journeyCount"),
            incompleteCount = bundle.getLong("incompleteCount"),
            recordedDurationNanos = bundle.getLong("recordedDuration"),
            longestDistanceMeters = bundle.getNullableDouble("longestDistance"),
            highlight = restoreHighlight(bundle.getBundle("highlight")),
            earnedModeIds = bundle.getStringArrayList("earnedModes").orEmpty().toSet(),
            longestRecord = restoreRecord(bundle.getBundle("longestRecord")),
            fastestRecord = restoreRecord(bundle.getBundle("fastestRecord")),
            durationRecord = restoreRecord(bundle.getBundle("durationRecord")),
            modeRows = modeRows,
            spanEarliestUtcMillis = bundle.getNullableLong("spanEarliest"),
            spanLatestUtcMillis = bundle.getNullableLong("spanLatest"),
            calendar = restoreCalendar(bundle.getBundle("calendar")),
        )
    },
)

private fun Bundle.putNullableDouble(key: String, value: Double?) {
    putBoolean("${key}_set", value != null)
    if (value != null) putDouble(key, value)
}

private fun Bundle.getNullableDouble(key: String): Double? =
    if (getBoolean("${key}_set", false)) getDouble(key) else null

private fun Bundle.putNullableLong(key: String, value: Long?) {
    putBoolean("${key}_set", value != null)
    if (value != null) putLong(key, value)
}

private fun Bundle.getNullableLong(key: String): Long? =
    if (getBoolean("${key}_set", false)) getLong(key) else null

private fun saveHighlight(highlight: HighlightSummary?): Bundle = Bundle().apply {
    when (highlight) {
        is HighlightSummary.Split -> {
            putString("type", "split")
            putString("mostModeId", highlight.mostModeId)
            putLong("mostCount", highlight.mostCount)
            putString("farModeId", highlight.farModeId)
            putDouble("farDistance", highlight.farDistanceMeters)
            putDouble("totalDistance", highlight.totalDistanceMeters)
        }
        is HighlightSummary.Leader -> {
            putString("type", "leader")
            putString("modeId", highlight.modeId)
            putLong("modeCount", highlight.modeCount)
            putLong("totalCount", highlight.totalCount)
            putDouble("modeDistance", highlight.modeDistanceMeters)
        }
        is HighlightSummary.SingleMode -> {
            putString("type", "single")
            putString("modeId", highlight.modeId)
            putDouble("longestDistance", highlight.longestDistanceMeters)
            putDouble("totalDistance", highlight.totalDistanceMeters)
        }
        is HighlightSummary.FirstJourney -> {
            putString("type", "first")
            putString("modeId", highlight.modeId)
        }
        null -> putString("type", "none")
    }
}

private fun restoreHighlight(bundle: Bundle?): HighlightSummary? {
    if (bundle == null) return null
    return when (bundle.getString("type")) {
        "split" -> HighlightSummary.Split(
            mostModeId = bundle.getString("mostModeId").orEmpty(),
            mostCount = bundle.getLong("mostCount"),
            farModeId = bundle.getString("farModeId").orEmpty(),
            farDistanceMeters = bundle.getDouble("farDistance"),
            totalDistanceMeters = bundle.getDouble("totalDistance"),
        )
        "leader" -> HighlightSummary.Leader(
            modeId = bundle.getString("modeId").orEmpty(),
            modeCount = bundle.getLong("modeCount"),
            totalCount = bundle.getLong("totalCount"),
            modeDistanceMeters = bundle.getDouble("modeDistance"),
        )
        "single" -> HighlightSummary.SingleMode(
            modeId = bundle.getString("modeId").orEmpty(),
            longestDistanceMeters = bundle.getDouble("longestDistance"),
            totalDistanceMeters = bundle.getDouble("totalDistance"),
        )
        "first" -> HighlightSummary.FirstJourney(bundle.getString("modeId").orEmpty())
        else -> null
    }
}

private fun saveRecord(record: PosterRecordSnapshot): Bundle = Bundle().apply {
    putString("modeId", record.modeId)
    putNullableDouble("distance", record.distanceMeters)
    putNullableDouble("speed", record.speedMetersPerSecond)
    putString("speedUnit", record.speedUnit?.name)
    putNullableLong("duration", record.durationNanos)
}

private fun restoreRecord(bundle: Bundle?): PosterRecordSnapshot {
    if (bundle == null) return PosterRecordSnapshot(modeId = null)
    return PosterRecordSnapshot(
        modeId = bundle.getString("modeId"),
        distanceMeters = bundle.getNullableDouble("distance"),
        speedMetersPerSecond = bundle.getNullableDouble("speed"),
        speedUnit = bundle.getString("speedUnit")?.let { runCatching { SpeedUnit.valueOf(it) }.getOrNull() },
        durationNanos = bundle.getNullableLong("duration"),
    )
}

private fun saveModeRow(row: PosterModeRowSnapshot): Bundle = Bundle().apply {
    putString("modeId", row.modeId)
    putLong("count", row.journeyCount)
    putLong("duration", row.recordedDurationNanos)
    putNullableDouble("distance", row.measuredDistanceMeters)
}

private fun restoreModeRow(bundle: Bundle): PosterModeRowSnapshot = PosterModeRowSnapshot(
    modeId = bundle.getString("modeId").orEmpty(),
    journeyCount = bundle.getLong("count"),
    recordedDurationNanos = bundle.getLong("duration"),
    measuredDistanceMeters = bundle.getNullableDouble("distance"),
)

private fun saveCalendar(calendar: PosterCalendarSnapshot): Bundle = Bundle().apply {
    putInt("year", calendar.year)
    putInt("month", calendar.month)
    putLong("today", calendar.todayEpochDay)
    putLongArray("enabled", calendar.enabledEpochDays.toLongArray())
    putLongArray("countKeys", calendar.dayJourneyCounts.keys.toLongArray())
    putLongArray("countValues", calendar.dayJourneyCounts.values.toLongArray())
    putBoolean("loaded", calendar.loaded)
}

private fun restoreCalendar(bundle: Bundle?): PosterCalendarSnapshot {
    if (bundle == null) {
        val today = LocalDate.now()
        return PosterCalendarSnapshot(today.year, today.monthValue, today.toEpochDay(), emptySet(), emptyMap(), false)
    }
    val keys = bundle.getLongArray("countKeys") ?: LongArray(0)
    val values = bundle.getLongArray("countValues") ?: LongArray(0)
    val counts = buildMap(keys.size) {
        for (i in keys.indices) {
            if (i < values.size) put(keys[i], values[i])
        }
    }
    return PosterCalendarSnapshot(
        year = bundle.getInt("year"),
        month = bundle.getInt("month"),
        todayEpochDay = bundle.getLong("today"),
        enabledEpochDays = bundle.getLongArray("enabled")?.toSet().orEmpty(),
        dayJourneyCounts = counts,
        loaded = bundle.getBoolean("loaded", false),
    )
}
