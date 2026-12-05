package com.android.motionatlas.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyRoute
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.map.RouteMap
import com.android.motionatlas.tracking.LiveRecording
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@Composable
internal fun JourneysScreen(
    live: LiveRecording,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    mapConsent: MapConsent,
) {
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    BackHandler(enabled = selectedId != null) { onSelect(null) }
    if (selectedId != null) {
        key(selectedId) {
            OpenJourney(live, selectedId, dateFormat, mapConsent, onBack = { onSelect(null) })
        }
        return
    }

    val result = observeHistory(live, request = live::recentJourneys)
    val journeys = result?.getOrNull().orEmpty()
    when {
        journeys.isNotEmpty() -> LazyColumn(
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(journeys, key = { it.id }) { journey ->
                OutlinedCard(onClick = { onSelect(journey.id) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(journeyTitle(journey), style = MaterialTheme.typography.titleMedium)
                        if (journey.name != null) Text(journeyTransport(journey), style = MaterialTheme.typography.bodySmall)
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
                result.isFailure -> R.string.journeys_load_failed
                else -> R.string.journeys_empty
            }
            Text(stringResource(message), modifier = Modifier.padding(24.dp))
        }
    }
}

@Composable
private fun OpenJourney(live: LiveRecording, id: String, dateFormat: DateFormat, mapConsent: MapConsent, onBack: () -> Unit) {
    val result = observeHistory(live, id) { live.journeyRoute(id) }
    val route = result?.getOrNull()
    var editOpen by rememberSaveable(id) { mutableStateOf(false) }
    var deleteOpen by remember(id) { mutableStateOf(false) }
    var saving by remember(id) { mutableStateOf(false) }
    var failed by remember(id, editOpen, deleteOpen) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun perform(request: suspend () -> Boolean, after: () -> Unit = {}) {
        if (saving) return
        saving = true
        failed = false
        scope.launch {
            try {
                if (runHistoryRequest(request).getOrDefault(false)) {
                    editOpen = false
                    deleteOpen = false
                    after()
                } else {
                    failed = true
                }
            } finally {
                saving = false
            }
        }
    }

    if (route == null) {
        if (result?.isSuccess == true) LaunchedEffect(id) { onBack() }
        Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            val message = when {
                result == null -> R.string.journeys_loading
                result.isFailure -> R.string.journeys_load_failed
                else -> R.string.journey_unavailable
            }
            Text(stringResource(message))
        }
        return
    }
    JourneyDetail(route, dateFormat, mapConsent, onBack, onEdit = { editOpen = true }, onDelete = { deleteOpen = true })
    if (editOpen) {
        EditJourneyDialog(route.journey, saving, failed, onDismiss = { editOpen = false }) { name, notes ->
            perform({ live.saveJourneyDetails(id, name, notes) })
        }
    } else if (deleteOpen) {
        ConfirmJourneyDeletion(
            title = R.string.journey_delete_title,
            message = R.string.journey_delete_message,
            failure = R.string.journey_delete_failed.takeIf { failed },
            busy = saving,
            onDismiss = { deleteOpen = false },
            onDelete = { perform({ live.deleteJourney(id) }, after = onBack) },
        )
    }
}

@Composable
private fun JourneyDetail(
    route: JourneyRoute,
    dateFormat: DateFormat,
    mapConsent: MapConsent,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val journey = route.journey
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
        Text(journeyTitle(journey), style = MaterialTheme.typography.headlineSmall)
        if (journey.name != null) Text(journeyTransport(journey), style = MaterialTheme.typography.titleSmall)
        val status = if (journey.status == JourneyStatus.INTERRUPTED) R.string.recording_interrupted else R.string.recording_saved
        Text(stringResource(status))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onEdit) {
                Text(stringResource(R.string.journey_edit))
            }
            TextButton(onClick = onDelete) {
                Text(stringResource(R.string.journey_delete), color = MaterialTheme.colorScheme.error)
            }
        }
        if (route.points.isNotEmpty()) {
            val mapRoutes = remember(route) { listOf(route.mapRoute()) }
            RouteMap(mapRoutes, mapConsent, Modifier.fillMaxWidth().height(272.dp))
            if (route.simplified) Text(stringResource(R.string.map_trace_simplified), style = MaterialTheme.typography.bodySmall)
        }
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
            if (journey.observedDurationNanos > 0) {
                journey.measuredDistanceMeters?.let { Text(stringResource(R.string.recording_distance, it)) }
            }
            val mode = TransportMode.entries.firstOrNull { it.id == journey.modeId }
            if (mode != null) {
                journey.maxSpeedMetersPerSecond?.let { Text(stringResource(R.string.recording_max_speed, speedLabel(mode, it))) }
            }
        }
        journey.notes?.let {
            Text(stringResource(R.string.journey_notes), style = MaterialTheme.typography.titleSmall)
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun journeyTitle(journey: JourneyEntity): String = journey.name ?: journeyTransport(journey)

@Composable
internal fun journeyTransport(journey: JourneyEntity): String {
    val mode = TransportMode.entries.firstOrNull { it.id == journey.modeId } ?: return journey.modeId
    val label = stringResource(mode.label)
    val subtype = transportOptions.getValue(mode).firstOrNull { it.id == journey.subtypeId } ?: return label
    return stringResource(R.string.journey_name, label, stringResource(subtype.label))
}
