package com.android.motionatlas.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.android.motionatlas.R
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.tracking.LiveRecording
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
internal fun JourneysScreen(activity: ComponentActivity, live: LiveRecording) {
    var result by remember(live) { mutableStateOf<Result<List<JourneyEntity>>?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    LaunchedEffect(activity, live) {
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            live.state.map { it.occupied }.distinctUntilChanged().collectLatest {
                result = try {
                    Result.success(live.recentJourneys())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Result.failure(failure)
                }
            }
        }
    }

    val journeys = result?.getOrNull().orEmpty()
    val selected = journeys.firstOrNull { it.id == selectedId }
    BackHandler(enabled = selected != null) { selectedId = null }
    when {
        selected != null -> JourneyDetail(selected, dateFormat, onBack = { selectedId = null })
        journeys.isNotEmpty() -> LazyColumn(
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(journeys, key = { it.id }) { journey ->
                OutlinedCard(onClick = { selectedId = journey.id }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(journeyTitle(journey), style = MaterialTheme.typography.titleMedium)
                        Text(dateFormat.format(Date(journey.startedAtUtcMillis)))
                        val detail = if (journey.acceptedPoints == 0L) stringResource(R.string.recording_no_fixes)
                            else trackCounts(journey.acceptedPoints, journey.segmentCount)
                        Text(detail)
                        if (journey.status == JourneyStatus.INTERRUPTED) {
                            Text(stringResource(R.string.recording_interrupted))
                        }
                    }
                }
            }
        }
        else -> {
            val message = when {
                result == null -> R.string.journeys_loading
                result?.isFailure == true -> R.string.journeys_load_failed
                else -> R.string.journeys_empty
            }
            Text(stringResource(message), modifier = Modifier.padding(24.dp))
        }
    }
}

@Composable
private fun JourneyDetail(journey: JourneyEntity, dateFormat: DateFormat, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
        Text(journeyTitle(journey), style = MaterialTheme.typography.headlineSmall)
        val status = if (journey.status == JourneyStatus.INTERRUPTED) R.string.recording_interrupted else R.string.recording_saved
        Text(stringResource(status))
        Text(stringResource(R.string.journey_started, dateFormat.format(Date(journey.startedAtUtcMillis))))
        journey.endedAtUtcMillis?.let { Text(stringResource(R.string.journey_ended, dateFormat.format(Date(it)))) }
        Text(stringResource(R.string.recording_elapsed, durationLabel(journey.recordedDurationNanos)))
        val dropped = journey.acquisitionDrops + journey.storageBackpressureDrops
        if (dropped > 0L) Text(stringResource(R.string.recording_dropped, dropped))
        if (journey.acceptedPoints == 0L) {
            Text(stringResource(R.string.recording_no_fixes))
        } else {
            Text(trackCounts(journey.acceptedPoints, journey.segmentCount))
            Text(stringResource(R.string.recording_observed, durationLabel(journey.observedDurationNanos)))
            journey.measuredDistanceMeters?.let { Text(stringResource(R.string.recording_distance, it)) }
            val mode = TransportMode.entries.firstOrNull { it.id == journey.modeId }
            if (mode != null) {
                journey.maxSpeedMetersPerSecond?.let { Text(stringResource(R.string.recording_max_speed, speedLabel(mode, it))) }
            }
        }
    }
}

@Composable
private fun journeyTitle(journey: JourneyEntity): String {
    val mode = TransportMode.entries.firstOrNull { it.id == journey.modeId } ?: return journey.modeId
    val label = stringResource(mode.label)
    val subtype = transportOptions.getValue(mode).firstOrNull { it.id == journey.subtypeId } ?: return label
    return stringResource(R.string.journey_name, label, stringResource(subtype.label))
}
