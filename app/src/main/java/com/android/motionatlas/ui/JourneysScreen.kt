package com.android.motionatlas.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R
import com.android.motionatlas.data.ExportFormat
import com.android.motionatlas.data.JOURNEY_PAGE_SIZE
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyExporter
import com.android.motionatlas.data.JourneyPage
import com.android.motionatlas.data.JourneyRoute
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.map.RouteMap
import com.android.motionatlas.tracking.LiveRecording
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import kotlinx.coroutines.launch
import com.android.motionatlas.ui.theme.LocalDarkTheme

@Composable
internal fun JourneysScreen(
    live: LiveRecording,
    speedUnitPreferences: SpeedUnitPreferences,
    onSelect: (String) -> Unit,
    onGoLive: () -> Unit,
) {
    val unitOverrides by speedUnitPreferences.units.collectAsState()
    var mode by rememberSaveable { mutableStateOf<TransportMode?>(null) }
    var period by rememberSaveable { mutableStateOf(JourneyPeriod.ALL) }
    var limit by rememberSaveable { mutableIntStateOf(JOURNEY_PAGE_SIZE) }
    var retry by remember { mutableIntStateOf(0) }
    val filterKey = mode to period
    val result = observeHistory(live, listOf(mode, period, limit, retry)) {
        val window = period.window(System.currentTimeMillis())
        live.recentJourneys(mode, window.sinceUtcMillis, window.untilUtcMillis, limit)
    }
    // Keep the loaded rows visible while a longer page loads so the list does not jump.
    var lastLoaded by remember { mutableStateOf<Pair<Any, Result<JourneyPage>>?>(null) }
    LaunchedEffect(result) { if (result != null) lastLoaded = filterKey to result }
    val shown = result ?: lastLoaded?.takeIf { it.first == filterKey }?.second

    JourneyHistoryContent(
        result = shown,
        onSelect = onSelect,
        onGoLive = onGoLive,
        onRetry = { retry++ },
        filtered = mode != null || period != JourneyPeriod.ALL,
        onClearFilters = {
            mode = null
            period = JourneyPeriod.ALL
            limit = JOURNEY_PAGE_SIZE
        },
        onShowMore = { limit += JOURNEY_PAGE_SIZE },
        distanceUnit = { journey -> journeyDistanceUnit(journey, speedUnitPreferences, unitOverrides) },
        filters = {
            JourneyFilters(mode, period, onMode = {
                mode = it
                limit = JOURNEY_PAGE_SIZE
            }, onPeriod = {
                period = it
                limit = JOURNEY_PAGE_SIZE
            })
        },
    )
}

internal fun journeyDistanceUnit(
    journey: JourneyEntity,
    preferences: SpeedUnitPreferences,
    overrides: Map<String, SpeedUnit>,
): DistanceUnit = transportModeOf(journey.modeId)?.let { distanceUnitFor(preferences.unitFor(it, journey.subtypeId, overrides)) }
    ?: DistanceUnit.KILOMETER

@Composable
internal fun JourneyHistoryContent(
    result: Result<JourneyPage>?,
    onSelect: (String) -> Unit,
    onGoLive: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    filtered: Boolean = false,
    onClearFilters: () -> Unit = {},
    onShowMore: () -> Unit = {},
    distanceUnit: (JourneyEntity) -> DistanceUnit = { DistanceUnit.KILOMETER },
    filters: @Composable () -> Unit = {},
) {
    val page = result?.getOrNull()
    val journeys = page?.journeys.orEmpty()
    val zone = remember { ZoneId.systemDefault() }
    val timeFormat = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }
    val groups = remember(journeys, zone) {
        journeys.groupBy { Instant.ofEpochMilli(it.startedAtUtcMillis).atZone(zone).toLocalDate() }
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "filters") { filters() }
        when {
            journeys.isNotEmpty() -> {
                for ((date, dayJourneys) in groups) {
                    item(key = "day-$date") { DateHeader(date, zone) }
                    items(dayJourneys, key = { it.id }) { journey ->
                        JourneyRow(journey, timeFormat, distanceUnit(journey), onClick = { onSelect(journey.id) })
                    }
                }
                if (page?.hasMore == true) {
                    item(key = "more") {
                        OutlinedButton(
                            onClick = onShowMore,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("journeys_show_more"),
                        ) { Text(stringResource(R.string.journeys_show_more)) }
                    }
                }
            }
            result == null -> item { StateMessage(stringResource(R.string.journeys_loading), icon = AppIcons.journeys) }
            result.isFailure -> item {
                StateMessage(
                    title = stringResource(R.string.journeys_load_failed),
                    icon = AppIcons.warning,
                    actionLabel = stringResource(R.string.history_retry),
                    onAction = onRetry,
                )
            }
            filtered -> item {
                StateMessage(
                    title = stringResource(R.string.journeys_no_match),
                    icon = AppIcons.journeys,
                    actionLabel = stringResource(R.string.history_clear_filters),
                    onAction = onClearFilters,
                )
            }
            else -> item {
                StateMessage(
                    title = stringResource(R.string.journeys_empty),
                    body = stringResource(R.string.journeys_empty_body),
                    icon = AppIcons.journeys,
                    actionLabel = stringResource(R.string.journeys_go_live),
                    onAction = onGoLive,
                )
            }
        }
    }
}

@Composable
private fun DateHeader(date: LocalDate, zone: ZoneId) {
    val today = LocalDate.now(zone)
    val label = when (date) {
        today -> stringResource(R.string.date_today)
        today.minusDays(1) -> stringResource(R.string.date_yesterday)
        else -> remember(date) { date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)) }
    }
    Text(
        label,
        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun JourneyRow(journey: JourneyEntity, timeFormat: DateFormat, distanceUnit: DistanceUnit, onClick: () -> Unit) {
    val mode = transportModeOf(journey.modeId)
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                mode?.icon() ?: AppIcons.journeys,
                contentDescription = mode?.let { stringResource(it.label) },
                tint = routeColor(journey.modeId, LocalDarkTheme.current),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    journeyShortTitle(journey),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val time = remember(journey.startedAtUtcMillis) { timeFormat.format(Date(journey.startedAtUtcMillis)) }
                val meta = buildList {
                    add(time)
                    add(durationLabel(journey.recordedDurationNanos))
                    if (journey.name != null) add(journeyTransport(journey))
                }.joinToString(" · ")
                Text(meta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                journeyPlaceSummary(journey.startPlace, journey.endPlace)?.let { places ->
                    PlaceSummaryRow(places)
                }
                if (journey.acceptedPoints == 0L) {
                    Text(
                        stringResource(R.string.recording_no_fixes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (journey.status == JourneyStatus.INTERRUPTED) {
                    StatusBadge(stringResource(R.string.recording_interrupted), StatusTone.WARNING)
                }
            }
            Text(
                measuredDistanceLabel(journey.measuredDistanceMeters, journey.observedDurationNanos, distanceUnit),
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

@Composable
internal fun JourneyDetailScreen(
    live: LiveRecording,
    id: String,
    mapConsent: MapConsent,
    speedUnitPreferences: SpeedUnitPreferences,
    onClose: () -> Unit,
) {
    key(id) { JourneyDetailPage(live, id, mapConsent, speedUnitPreferences, onClose) }
}

@Composable
private fun JourneyDetailPage(
    live: LiveRecording,
    id: String,
    mapConsent: MapConsent,
    speedUnitPreferences: SpeedUnitPreferences,
    onClose: () -> Unit,
) {
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    var retry by remember(id) { mutableIntStateOf(0) }
    val result = observeHistory(live, id to retry) { live.journeyRoute(id) }
    val route = result?.getOrNull()
    var editOpen by rememberSaveable(id) { mutableStateOf(false) }
    var deleteOpen by remember(id) { mutableStateOf(false) }
    var saving by remember(id) { mutableStateOf(false) }
    var failed by remember(id, editOpen, deleteOpen) { mutableStateOf(false) }
    var exporting by remember(id) { mutableStateOf(false) }
    var exportMessage by remember(id) { mutableStateOf<Pair<Int, Boolean>?>(null) }
    val scope = rememberCoroutineScope()

    fun runExport(format: ExportFormat, target: android.net.Uri?) {
        if (target == null || exporting) return
        exporting = true
        exportMessage = null
        scope.launch {
            try {
                val ok = runHistoryRequest { live.exportJourney(id, format, target) }.getOrDefault(false)
                exportMessage = if (ok) {
                    (if (format == ExportFormat.GPX) R.string.journey_exported_gpx else R.string.journey_exported_csv) to true
                } else {
                    R.string.journey_export_failed to false
                }
            } finally {
                exporting = false
            }
        }
    }

    val createGpx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.GPX.mimeType)) {
        runExport(ExportFormat.GPX, it)
    }
    val createCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.CSV.mimeType)) {
        runExport(ExportFormat.CSV, it)
    }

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
        if (result?.isSuccess == true) LaunchedEffect(id) { onClose() }
        when {
            result == null -> StateMessage(stringResource(R.string.journeys_loading))
            result.isFailure -> StateMessage(
                title = stringResource(R.string.journeys_load_failed),
                icon = AppIcons.warning,
                actionLabel = stringResource(R.string.history_retry),
                onAction = { retry++ },
            )
            else -> StateMessage(stringResource(R.string.journey_unavailable))
        }
        return
    }
    JourneyDetail(
        route = route,
        dateFormat = dateFormat,
        mapConsent = mapConsent,
        speedUnitPreferences = speedUnitPreferences,
        onEdit = { editOpen = true },
        onDelete = { deleteOpen = true },
        onExportGpx = { createGpx.launch(JourneyExporter.suggestedFilename(route.journey, ExportFormat.GPX)) },
        onExportCsv = { createCsv.launch(JourneyExporter.suggestedFilename(route.journey, ExportFormat.CSV)) },
        exporting = exporting,
        exportMessage = exportMessage,
    )
    if (editOpen) {
        EditJourneyDialog(
            journey = route.journey,
            busy = saving,
            failed = failed,
            onDismiss = { editOpen = false },
            onDetectPlaces = { live.detectJourneyPlaces(id) },
        ) { edit ->
            perform({
                live.saveJourneyDetails(
                    id = id,
                    name = edit.name,
                    notes = edit.notes,
                    startPlace = edit.startPlace,
                    endPlace = edit.endPlace,
                    updateStartPlace = edit.updateStartPlace,
                    updateEndPlace = edit.updateEndPlace,
                )
            })
        }
    } else if (deleteOpen) {
        ConfirmJourneyDeletion(
            title = R.string.journey_delete_title,
            message = R.string.journey_delete_message,
            failure = R.string.journey_delete_failed.takeIf { failed },
            busy = saving,
            onDismiss = { deleteOpen = false },
            onDelete = { perform({ live.deleteJourney(id) }, after = onClose) },
        )
    }
}

@Composable
internal fun JourneyDetail(
    route: JourneyRoute,
    dateFormat: DateFormat,
    mapConsent: MapConsent,
    speedUnitPreferences: SpeedUnitPreferences,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onExportGpx: (() -> Unit)? = null,
    onExportCsv: (() -> Unit)? = null,
    exporting: Boolean = false,
    exportMessage: Pair<Int, Boolean>? = null,
) {
    val journey = route.journey
    val unitOverrides by speedUnitPreferences.units.collectAsState()
    val unavailable = stringResource(R.string.statistics_distance_unavailable)
    val mode = transportModeOf(journey.modeId)
    val hasFixes = journey.acceptedPoints > 0L
    val speedUnit = mode?.let { speedUnitPreferences.unitFor(it, journey.subtypeId, unitOverrides) } ?: SpeedUnit.KMH
    val distanceUnit = distanceUnitFor(speedUnit)
    val topSpeed = journey.maxSpeedMetersPerSecond?.takeIf { hasFixes && mode != null }?.let { speedLabel(it, speedUnit) }
    val averageSpeed = journey.averageSpeedMetersPerSecond()?.takeIf { hasFixes }
    val pace = mode != null && usesPace(mode, journey.subtypeId)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(journeyShortTitle(journey), style = MaterialTheme.typography.headlineSmall)
        Text(
            listOf(journeyTransport(journey), dateFormat.format(Date(journey.startedAtUtcMillis))).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        journeyPlaceSummary(journey.startPlace, journey.endPlace)?.let { places ->
            PlaceSummaryRow(places, modifier = Modifier.testTag("journey_detail_places"))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val interrupted = journey.status == JourneyStatus.INTERRUPTED
            StatusBadge(
                stringResource(if (interrupted) R.string.recording_interrupted else R.string.recording_saved),
                if (interrupted) StatusTone.WARNING else StatusTone.SUCCESS,
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onEdit, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(AppIcons.edit, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.journey_edit))
            }
        }
        if (route.points.isNotEmpty()) {
            val darkTheme = LocalDarkTheme.current
            val mapRoutes = remember(route, darkTheme) { listOf(route.mapRoute(darkTheme)) }
            RouteMap(mapRoutes, mapConsent, Modifier.fillMaxWidth().height(300.dp))
            if (route.simplified) {
                Text(stringResource(R.string.map_trace_simplified), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            StateMessage(
                title = stringResource(R.string.recording_no_fixes),
                body = stringResource(R.string.journey_no_fixes_detail),
                icon = AppIcons.location,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricPanel(
                stringResource(R.string.recording_distance_label),
                if (hasFixes) measuredDistanceLabel(journey.measuredDistanceMeters, journey.observedDurationNanos, distanceUnit) else unavailable,
                Modifier.weight(1f),
                valueTestTag = "journey_metric_distance",
            )
            MetricPanel(
                stringResource(R.string.recording_duration_label),
                durationLabel(journey.recordedDurationNanos),
                Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricPanel(
                stringResource(if (pace) R.string.recording_average_pace_label else R.string.recording_average_speed_label),
                if (pace) {
                    formatPace(averageSpeed, distanceUnit)?.let { measurementText(it) } ?: unavailable
                } else {
                    averageSpeed?.let { speedLabel(it, speedUnit) } ?: unavailable
                },
                Modifier.weight(1f),
                valueTestTag = "journey_metric_average",
            )
            MetricPanel(
                stringResource(R.string.recording_top_speed_label),
                topSpeed ?: unavailable,
                Modifier.weight(1f),
                valueTestTag = "journey_metric_top_speed",
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricPanel(
                stringResource(R.string.recording_observed_label),
                if (hasFixes) durationLabel(journey.observedDurationNanos) else unavailable,
                Modifier.weight(1f),
            )
            if (pace) {
                MetricPanel(
                    stringResource(R.string.recording_average_speed_label),
                    averageSpeed?.let { speedLabel(it, speedUnit) } ?: unavailable,
                    Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
        }
        if (route.profile.isNotEmpty()) {
            JourneyProfileCharts(
                samples = route.profile,
                speedUnit = speedUnit,
                distanceUnit = distanceUnit,
                accentColor = routeColor(journey.modeId, LocalDarkTheme.current),
            )
        }
        SectionHeader(stringResource(R.string.journey_details))
        journey.startPlace?.takeIf { it.isNotBlank() }?.let {
            Text(stringResource(R.string.journey_start_place, it), modifier = Modifier.testTag("journey_detail_start_place"))
        }
        journey.endPlace?.takeIf { it.isNotBlank() }?.let {
            Text(stringResource(R.string.journey_end_place, it), modifier = Modifier.testTag("journey_detail_end_place"))
        }
        Text(stringResource(R.string.journey_started, dateFormat.format(Date(journey.startedAtUtcMillis))))
        journey.endedAtUtcMillis?.let { Text(stringResource(R.string.journey_ended, dateFormat.format(Date(it)))) }
        if (hasFixes) Text(trackCounts(journey.acceptedPoints, journey.segmentCount))
        val skipped = journey.acquisitionDrops + journey.storageBackpressureDrops
        if (skipped > 0L) Text(skippedReadings(skipped))
        journey.notes?.takeIf { it.isNotBlank() }?.let {
            SectionHeader(stringResource(R.string.journey_notes))
            Text(it, style = MaterialTheme.typography.bodyLarge)
        }
        if (hasFixes && onExportGpx != null && onExportCsv != null) {
            SectionHeader(stringResource(R.string.journey_export))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onExportGpx,
                    enabled = !exporting,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("journey_export_gpx"),
                ) { Text(stringResource(if (exporting) R.string.journey_exporting else R.string.journey_export_gpx)) }
                OutlinedButton(
                    onClick = onExportCsv,
                    enabled = !exporting,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("journey_export_csv"),
                ) { Text(stringResource(if (exporting) R.string.journey_exporting else R.string.journey_export_csv)) }
            }
            exportMessage?.let { (messageId, success) ->
                StatusBadge(
                    stringResource(messageId),
                    if (success) StatusTone.SUCCESS else StatusTone.ERROR,
                )
            }
        }
        OutlinedButton(
            onClick = onDelete,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
        ) { Text(stringResource(R.string.journey_delete)) }
    }
}

/** Same definition as the live metric: measured distance over time with usable fixes. */
internal fun JourneyEntity.averageSpeedMetersPerSecond(): Double? {
    val distance = measuredDistanceMeters ?: return null
    if (observedDurationNanos <= 0L) return null
    return distance / (observedDurationNanos / 1_000_000_000.0)
}

/** A journey's own name, or its subtype ("Car") when it has none. */
@Composable
internal fun journeyShortTitle(journey: JourneyEntity): String {
    journey.name?.let { return it }
    val mode = transportModeOf(journey.modeId) ?: return journey.modeId
    val subtype = transportOptions.getValue(mode).firstOrNull { it.id == journey.subtypeId }
    return stringResource(subtype?.label ?: mode.label)
}

@Composable
internal fun journeyTransport(journey: JourneyEntity): String {
    val mode = transportModeOf(journey.modeId) ?: return journey.modeId
    val label = stringResource(mode.label)
    val subtype = transportOptions.getValue(mode).firstOrNull { it.id == journey.subtypeId } ?: return label
    return stringResource(R.string.journey_name, label, stringResource(subtype.label))
}

@Composable
internal fun journeyPlaceSummary(startPlace: String?, endPlace: String?): String? {
    val start = startPlace?.trim()?.ifEmpty { null }
    val end = endPlace?.trim()?.ifEmpty { null }
    return when {
        start != null && end != null -> if (start.equals(end, ignoreCase = true)) {
            start
        } else {
            stringResource(R.string.journey_route_places, start, end)
        }
        start != null -> stringResource(R.string.journey_place_from, start)
        end != null -> stringResource(R.string.journey_place_to, end)
        else -> null
    }
}

@Composable
internal fun PlaceSummaryRow(
    summary: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 2,
) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            AppIcons.location,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            summary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
