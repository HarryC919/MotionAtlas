package com.android.motionatlas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.data.JourneyModeTotals
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.tracking.LiveRecording
import com.android.motionatlas.ui.theme.LocalDarkTheme

@Composable
internal fun StatisticsScreen(
    live: LiveRecording,
    speedUnitPreferences: SpeedUnitPreferences,
    onGoLive: () -> Unit = {},
) {
    val unitOverrides by speedUnitPreferences.units.collectAsState()
    var mode by rememberSaveable { mutableStateOf<TransportMode?>(null) }
    var period by rememberSaveable { mutableStateOf(JourneyPeriod.ALL) }
    var retry by remember { mutableIntStateOf(0) }
    val result = observeHistory(live, period to retry) {
        val window = period.window(System.currentTimeMillis())
        live.journeyTotals(window.sinceUtcMillis, window.untilUtcMillis)
    }
    val selectedMode = mode
    val totals = result?.getOrNull().orEmpty().filter { selectedMode == null || it.modeId == selectedMode.id }
    val ordered = remember(totals) {
        totals.sortedBy { row -> TransportMode.entries.indexOfFirst { it.id == row.modeId }.let { if (it < 0) Int.MAX_VALUE else it } }
    }
    val summaryUnit = speedUnitPreferences.statisticsDistanceUnit(totals, unitOverrides)
    val filtered = mode != null || period != JourneyPeriod.ALL

    LazyColumn(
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
            totals.isEmpty() && filtered -> item {
                StateMessage(
                    title = stringResource(R.string.statistics_empty),
                    icon = AppIcons.statistics,
                    actionLabel = stringResource(R.string.history_clear_filters),
                    onAction = {
                        mode = null
                        period = JourneyPeriod.ALL
                    },
                )
            }
            totals.isEmpty() -> item {
                StateMessage(
                    title = stringResource(R.string.statistics_empty_all),
                    body = stringResource(R.string.journeys_empty_body),
                    icon = AppIcons.statistics,
                    actionLabel = stringResource(R.string.journeys_go_live),
                    onAction = onGoLive,
                )
            }
            else -> {
                item { StatisticsSummary(totals, summaryUnit) }
                if (selectedMode == null) {
                    item { SectionHeader(stringResource(R.string.statistics_by_mode)) }
                    val largestDistance = totals.maxOf { it.measuredDistanceMeters ?: 0.0 }
                    items(ordered, key = { it.modeId }) { row ->
                        val rowUnit = speedUnitPreferences.statisticsDistanceUnit(listOf(row), unitOverrides)
                        ModeSummary(row, largestDistance, rowUnit)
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
private fun StatisticsSummary(totals: List<JourneyModeTotals>, unit: DistanceUnit) {
    val available = totals.mapNotNull { it.measuredDistanceMeters }
    val measured = available.takeIf { it.isNotEmpty() }?.sum()
    val journeys = totals.sumOf { it.journeyCount }
    val incomplete = totals.sumOf { it.incompleteCount }
    val time = totals.sumOf { it.recordedDurationNanos }
    val longest = totals.mapNotNull { it.longestDistanceMeters }.maxOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.statistics_distance), style = MaterialTheme.typography.labelLarge)
                Text(
                    statisticsDistance(measured, unit),
                    modifier = Modifier.testTag("statistics_total_distance"),
                    style = MaterialTheme.typography.headlineLarge,
                )
                Text(journeyCount(journeys), style = MaterialTheme.typography.bodyLarge)
                if (incomplete > 0) {
                    Text(
                        pluralStringResource(R.plurals.statistics_incomplete, pluralQuantity(incomplete), incomplete),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricPanel(stringResource(R.string.statistics_total_time), durationLabel(time), Modifier.weight(1f))
            MetricPanel(stringResource(R.string.statistics_longest), statisticsDistance(longest, unit), Modifier.weight(1f))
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
private fun statisticsDistance(meters: Double?, unit: DistanceUnit): String =
    meters?.let { distanceText(it, unit) } ?: stringResource(R.string.statistics_distance_unavailable)

@Composable
private fun journeyCount(count: Long): String =
    pluralStringResource(R.plurals.statistics_journey_count, pluralQuantity(count), count)

private fun pluralQuantity(count: Long): Int = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
