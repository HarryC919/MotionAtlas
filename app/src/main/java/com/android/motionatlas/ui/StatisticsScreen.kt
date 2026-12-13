package com.android.motionatlas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.data.DayTotals
import com.android.motionatlas.data.JourneyModeTotals
import com.android.motionatlas.data.StatisticsSnapshot
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.tracking.LiveRecording
import com.android.motionatlas.ui.theme.LocalDarkTheme
import java.time.YearMonth
import java.time.ZoneId

internal data class StatisticsSelection(
    val snapshot: StatisticsSnapshot,
    val window: JourneyWindow,
    val zone: ZoneId,
    val now: Long,
)

@Composable
internal fun StatisticsScreen(
    live: LiveRecording,
    speedUnitPreferences: SpeedUnitPreferences,
    onOpenJourney: (String) -> Unit,
    onGoLive: () -> Unit = {},
    onPosterSnapshotChanged: (StatisticsPosterSnapshot?) -> Unit = {},
) {
    val unitOverrides by speedUnitPreferences.units.collectAsState()
    val darkTheme = LocalDarkTheme.current
    var mode by rememberSaveable { mutableStateOf<TransportMode?>(null) }
    var period by rememberSaveable { mutableStateOf(JourneyPeriod.ALL) }
    var retry by remember { mutableIntStateOf(0) }
    val selectedMode = mode
    val result = observeHistory(live, Triple(period, selectedMode, retry)) {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val window = period.window(now, zone)
        val snapshot = live.statistics(selectedMode?.id, window.sinceUtcMillis, window.untilUtcMillis)
        StatisticsSelection(snapshot, window, zone, now)
    }
    val selection = result?.getOrNull()
    val totals = selection?.snapshot?.totals.orEmpty()
    val ordered = remember(totals) { orderedModeTotals(totals) }
    val summaryUnit = speedUnitPreferences.statisticsDistanceUnit(totals, unitOverrides)
    val filtered = mode != null || period != JourneyPeriod.ALL
    var visibleCalendarMonth by remember(selection, selectedMode) { mutableStateOf<YearMonth?>(null) }
    var visibleCalendarDays by remember(selection, selectedMode) { mutableStateOf<Map<Long, DayTotals>?>(null) }

    LaunchedEffect(
        selection,
        selectedMode,
        period,
        summaryUnit,
        unitOverrides,
        darkTheme,
        visibleCalendarMonth,
        visibleCalendarDays,
    ) {
        val current = selection
        onPosterSnapshotChanged(
            if (current == null) {
                null
            } else {
                buildStatisticsPosterSnapshot(
                    selection = current,
                    selectedMode = selectedMode,
                    period = period,
                    distanceUnit = summaryUnit,
                    speedUnitPreferences = speedUnitPreferences,
                    unitOverrides = unitOverrides,
                    darkTheme = darkTheme,
                    visibleCalendarMonth = visibleCalendarMonth,
                    visibleCalendarDays = visibleCalendarDays,
                )
            },
        )
    }
    DisposableEffect(Unit) {
        onDispose { onPosterSnapshotChanged(null) }
    }

    // Keep restored scroll offsets away from the temporary two-item loading list.
    val listState = rememberLazyListState()
    val placeholder = rememberLazyListState()
    LazyColumn(
        state = if (selection == null) placeholder else listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { JourneyFilters(mode, period, onMode = { mode = it }, onPeriod = { period = it }) }
        when {
            result == null -> item { StateMessage(stringResource(R.string.statistics_loading), icon = AppIcons.statistics) }
            result.isFailure -> item {
                StateMessage(
                    title = stringResource(R.string.statistics_load_failed),
                    icon = AppIcons.warning,
                    actionLabel = stringResource(R.string.history_retry),
                    onAction = { retry++ },
                )
            }
            else -> {
                val data = requireNotNull(selection).snapshot
                item {
                    StatisticsSummary(totals, summaryUnit, selectedMode)
                    if (totals.isEmpty()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(if (filtered) R.string.statistics_empty else R.string.statistics_empty_all),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (filtered) {
                                TextButton(onClick = { mode = null; period = JourneyPeriod.ALL }) {
                                    Text(stringResource(R.string.history_clear_filters))
                                }
                            } else {
                                TextButton(onClick = onGoLive) { Text(stringResource(R.string.journeys_go_live)) }
                            }
                        }
                    } else {
                        Highlights(data, summaryUnit)
                    }
                }
                item { Passport(data.stamps, filtered, selection.zone, onOpenJourney) }
                item {
                    PersonalRecords(data, filtered, selectedMode, summaryUnit, speedUnitPreferences, unitOverrides, onOpenJourney)
                }
                item(key = "calendar-${selectedMode?.id}-$period") {
                    TravelCalendar(
                        live = live,
                        selection = selection,
                        mode = selectedMode?.id,
                        unit = summaryUnit,
                        open = onOpenJourney,
                        onMonthSnapshot = { month, days ->
                            visibleCalendarMonth = month
                            visibleCalendarDays = days
                        },
                    )
                }
                if (selectedMode == null) {
                    item { SectionHeader(stringResource(R.string.statistics_by_mode)) }
                    val rows = displayModeTotals(ordered)
                    val largestDistance = rows.maxOf { it.measuredDistanceMeters ?: 0.0 }
                    items(rows, key = { it.modeId }) { row ->
                        ModeSummary(row, largestDistance, summaryUnit)
                    }
                }
            }
        }
    }
}

internal fun SpeedUnitPreferences.statisticsDistanceUnit(
    totals: Iterable<JourneyModeTotals>,
    overrides: Map<String, SpeedUnit>,
): DistanceUnit = commonDistanceUnit(
    totals.flatMap { row ->
        val mode = transportModeOf(row.modeId)
        row.measuredSubtypeIds?.split(',').orEmpty().map { subtypeId ->
            if (mode == null) SpeedUnit.KMH else unitFor(mode, subtypeId, overrides)
        }
    },
)

@Composable
internal fun StatisticsSummary(totals: List<JourneyModeTotals>, unit: DistanceUnit, mode: TransportMode?) {
    val summary = summarizeStatisticsTotals(totals)
    val measured = summary.measuredDistanceMeters
    val journeys = summary.journeyCount
    val incomplete = summary.incompleteCount
    val time = summary.recordedDurationNanos
    val longest = summary.longestDistanceMeters
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            BoxWithConstraints {
                val showScene = maxWidth >= 310.dp && LocalDensity.current.fontScale <= 1.15f
                if (showScene) {
                    JourneyScene(
                        mode ?: distanceLeader(totals)?.let { transportModeOf(it.modeId) },
                        Modifier.align(Alignment.BottomEnd).fillMaxWidth(.46f),
                    )
                }
                val width = if (showScene) .54f else 1f
                Column(
                    Modifier.fillMaxWidth(width).padding(start = 20.dp, top = 20.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(stringResource(R.string.statistics_distance), style = MaterialTheme.typography.labelLarge)
                    Text(
                        statisticsDistance(measured, unit),
                        modifier = Modifier.testTag("statistics_total_distance"),
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    Text(journeyCount(journeys), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stack = maxWidth < 320.dp || LocalDensity.current.fontScale > 1.2f
            FlowRow(
                maxItemsInEachRow = if (stack) 1 else 2,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricPanel(stringResource(R.string.statistics_total_time), durationLabel(time), Modifier.weight(1f))
                MetricPanel(stringResource(R.string.statistics_longest), statisticsDistance(longest, unit), Modifier.weight(1f))
            }
        }
        if (incomplete > 0) {
            Text(
                pluralStringResource(R.plurals.statistics_incomplete, pluralQuantity(incomplete), incomplete),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ModeSummary(totals: JourneyModeTotals, largestDistance: Double, unit: DistanceUnit) {
    val mode = transportModeOf(totals.modeId)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                mode?.icon() ?: AppIcons.statistics,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = routeColor(totals.modeId, LocalDarkTheme.current),
            )
            Column(Modifier.weight(1f)) {
                Text(mode?.let { stringResource(it.label) } ?: totals.modeId, style = MaterialTheme.typography.titleSmall)
                Text(
                    listOf(journeyCount(totals.journeyCount), durationLabel(totals.recordedDurationNanos)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(statisticsDistance(totals.measuredDistanceMeters, unit), style = MaterialTheme.typography.bodyMedium)
        }
        val distance = totals.measuredDistanceMeters
        if (distance != null && largestDistance > 0.0) {
            Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                val share = (distance / largestDistance).toFloat().coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth(share).height(5.dp).background(routeColor(totals.modeId, LocalDarkTheme.current)))
            }
        }
    }
}

@Composable
internal fun statisticsDistance(meters: Double?, unit: DistanceUnit): String =
    meters?.let { distanceText(it, unit) } ?: stringResource(R.string.statistics_distance_unavailable)

@Composable
internal fun journeyCount(count: Long): String =
    pluralStringResource(R.plurals.statistics_journey_count, pluralQuantity(count), count)

private fun pluralQuantity(count: Long): Int = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
