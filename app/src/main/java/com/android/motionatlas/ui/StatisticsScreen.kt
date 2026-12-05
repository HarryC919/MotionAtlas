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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.data.JourneyModeTotals
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.tracking.LiveRecording

@Composable
internal fun StatisticsScreen(live: LiveRecording) {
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { JourneyFilters(mode, period, onMode = { mode = it }, onPeriod = { period = it }) }
        when {
            result == null -> item { Text(stringResource(R.string.statistics_loading)) }
            result.isFailure -> item {
                Column {
                    Text(stringResource(R.string.statistics_load_failed))
                    TextButton(onClick = { retry++ }) { Text(stringResource(R.string.history_retry)) }
                }
            }
            totals.isEmpty() -> item { Text(stringResource(R.string.statistics_empty)) }
            else -> {
                item { StatisticsSummary(totals) }
                if (selectedMode == null) {
                    item {
                        Text(
                            text = stringResource(R.string.statistics_by_mode),
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    val largestDistance = totals.maxOf { it.measuredDistanceMeters ?: 0.0 }
                    items(ordered, key = { it.modeId }) { ModeSummary(it, largestDistance) }
                }
            }
        }
    }
}

@Composable
private fun StatisticsSummary(totals: List<JourneyModeTotals>) {
    val available = totals.mapNotNull { it.measuredDistanceMeters }
    val measured = available.takeIf { it.isNotEmpty() }?.sum()
    val journeys = totals.sumOf { it.journeyCount }
    val incomplete = totals.sumOf { it.incompleteCount }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.statistics_distance), style = MaterialTheme.typography.labelLarge)
            Text(statisticsDistance(measured), style = MaterialTheme.typography.headlineLarge)
            Text(journeyCount(journeys), style = MaterialTheme.typography.bodyLarge)
            if (incomplete > 0) {
                Text(
                    pluralStringResource(R.plurals.statistics_incomplete, pluralQuantity(incomplete), incomplete),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ModeSummary(totals: JourneyModeTotals, largestDistance: Double) {
    val mode = TransportMode.entries.firstOrNull { it.id == totals.modeId }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(mode?.let { stringResource(it.label) } ?: totals.modeId, style = MaterialTheme.typography.titleSmall)
                Text(journeyCount(totals.journeyCount), style = MaterialTheme.typography.bodySmall)
            }
            Text(statisticsDistance(totals.measuredDistanceMeters), style = MaterialTheme.typography.bodyMedium)
        }
        val distance = totals.measuredDistanceMeters
        if (distance != null && largestDistance > 0.0) {
            Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                val share = (distance / largestDistance).toFloat().coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth(share).height(5.dp).background(routeColor(totals.modeId)))
            }
        }
    }
}

@Composable
private fun statisticsDistance(meters: Double?): String = when {
    meters == null -> stringResource(R.string.statistics_distance_unavailable)
    meters < 1_000 -> stringResource(R.string.statistics_meters, meters)
    else -> stringResource(R.string.statistics_kilometers, meters / 1_000)
}

@Composable
private fun journeyCount(count: Long): String =
    pluralStringResource(R.plurals.statistics_journey_count, pluralQuantity(count), count)

private fun pluralQuantity(count: Long): Int = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
