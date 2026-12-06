package com.android.motionatlas.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.android.motionatlas.R
import com.android.motionatlas.domain.FIX_GAP_NANOS
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.MAX_HORIZONTAL_ACCURACY_METERS
import com.android.motionatlas.domain.MAX_SPEED_METERS_PER_SECOND
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.tracking.LiveCommand
import com.android.motionatlas.tracking.LiveRecording
import com.android.motionatlas.tracking.LiveRecordingState
import com.android.motionatlas.tracking.LocationAccess
import com.android.motionatlas.tracking.RecordingPhase
import com.android.motionatlas.tracking.RecordingSpec
import com.android.motionatlas.tracking.StartProblem
import com.android.motionatlas.tracking.locationAccess
import com.android.motionatlas.ui.theme.LocalDarkTheme
import com.android.motionatlas.tracking.providerEnabled
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun LiveScreen(
    activity: ComponentActivity,
    live: LiveRecording,
    speedUnitPreferences: SpeedUnitPreferences,
    stopRequested: Boolean = false,
    onStopRequestHandled: () -> Unit = {},
    onOpenJourney: (String) -> Unit = {},
) {
    val unitOverrides by speedUnitPreferences.units.collectAsState()
    var device by remember(activity) { mutableStateOf(activity.locationSettings()) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    var state by remember(live) { mutableStateOf(live.state.value) }
    var preview by remember(live) { mutableStateOf<LocationSample?>(null) }
    val selection = remember(activity) { activity.getSharedPreferences(LIVE_SELECTION_PREFERENCES, Context.MODE_PRIVATE) }
    var mode by rememberSaveable { mutableStateOf(selection.savedMode()) }
    var subtypeId by rememberSaveable { mutableStateOf(selection.savedSubtype(mode)) }
    var confirmStop by rememberSaveable { mutableStateOf(false) }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        device = activity.locationSettings()
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        device = activity.locationSettings()
    }

    LaunchedEffect(activity, live) {
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { live.state.collect { state = it } }
            launch { live.previewFix.collect { preview = it } }
            while (true) {
                device = activity.locationSettings()
                now = SystemClock.elapsedRealtimeNanos()
                delay(1_000)
            }
        }
    }
    LaunchedEffect(activity, live, device.access) {
        val provider = device.access.previewProvider ?: return@LaunchedEffect
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            live.preview(provider).use { awaitCancellation() }
        }
    }
    LaunchedEffect(stopRequested) {
        if (stopRequested) {
            if (live.state.value.occupied) confirmStop = true
            onStopRequestHandled()
        }
    }
    LaunchedEffect(state.occupied) {
        if (!state.occupied) confirmStop = false
    }

    val snapshot = state.snapshot
    val spec = snapshot.journey?.spec?.takeIf { state.occupied }
    val activeMode = spec?.mode ?: mode
    val activeSubtype = spec?.subtypeId ?: subtypeId
    val activeOption = transportOptions.getValue(activeMode).firstOrNull { it.id == activeSubtype }
        ?: transportOptions.getValue(activeMode).last()
    val activeUnit = speedUnitPreferences.unitFor(activeMode, activeOption.id, unitOverrides)
    val paused = state.occupied && snapshot.phase == RecordingPhase.PAUSED
    // While idle or paused the engine holds no GPS listener, so the visible preview supplies readings.
    val usePreview = !state.occupied || paused
    val fix = if (usePreview) preview else snapshot.latestFix
    val asOf = maxOf(now, SystemClock.elapsedRealtimeNanos())
    val canStart = device.access == LocationAccess.PRECISE && device.providerEnabled

    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TravelModePicker(activeMode, activeSubtype, enabled = !state.occupied, onMode = { newMode ->
                mode = newMode
                subtypeId = transportOptions.getValue(newMode).first().id
                selection.saveSelection(mode, subtypeId)
            }, onSubtype = {
                subtypeId = it
                selection.saveSelection(mode, subtypeId)
            })
            val accepted = snapshot.latestPoint?.takeIf { it.sample.elapsedRealtimeNanos == fix?.elapsedRealtimeNanos }
            val readingAccepted = usePreview || accepted != null
            // Session and GPS status share one line, wrapping only when the text cannot fit.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SessionStatusBadge(state, Modifier.testTag("live_session_status"))
                GpsStatusBadge(device, fix, readingAccepted, asOf, Modifier.testTag("live_gps_status"))
            }

            if (!state.occupied && device.access != LocationAccess.PRECISE) {
                ContextualActions(
                    actionLabel = stringResource(if (device.access == LocationAccess.NONE) R.string.location_allow else R.string.location_allow_precise),
                    onAction = {
                        locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    },
                    secondaryLabel = stringResource(R.string.location_settings),
                    onSecondary = {
                        activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
                    },
                )
            } else if (!state.occupied && !device.providerEnabled) {
                ContextualActions(
                    actionLabel = stringResource(R.string.location_enable),
                    onAction = { activity.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                )
            }

            if (!state.occupied) {
                FinishedJourneySummary(
                    state = state,
                    speedUnitPreferences = speedUnitPreferences,
                    unitOverrides = unitOverrides,
                    onView = { id ->
                        live.dismissOutcome()
                        onOpenJourney(id)
                    },
                    onDone = live::dismissOutcome,
                )
            }

            val speed = if (usePreview) fix?.speedMetersPerSecond else accepted?.speed?.metersPerSecond
            LiveReadings(
                activeMode, device, fix, speed, readingAccepted, asOf, activeOption.gaugeScale, activeUnit, paused,
                showGpsStatus = false,
            )

            if (state.occupied) RecordingMetrics(state, now, activeUnit, usesPace(activeMode, activeOption.id))

            if (Build.VERSION.SDK_INT >= 33 && canStart && !device.notificationsEnabled) {
                ContextualActions(
                    actionLabel = stringResource(R.string.recording_enable_notifications),
                    onAction = { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
                )
            }
        }

        // Controls stay pinned above the navigation bar so they never scroll out of reach.
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!state.occupied && !canStart) {
                    Text(
                        stringResource(startBlockedReason(device)),
                        modifier = Modifier.testTag("start_blocked_reason"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RecordingControls(state, canStart, onStart = {
                    live.requestStart(activity, RecordingSpec(mode, subtypeId, JourneySource.LIVE))
                }, onCommand = { command ->
                    if (command == LiveCommand.STOP) {
                        confirmStop = true
                    } else {
                        state.requestedJourneyId?.let { live.command(it, command) }
                    }
                })
            }
        }
    }

    if (confirmStop) {
        ConfirmStopDialog(
            onDismiss = { confirmStop = false },
            onConfirm = {
                confirmStop = false
                state.requestedJourneyId?.let { live.command(it, LiveCommand.STOP) }
            },
        )
    }
}

@Composable
private fun ConfirmStopDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.recording_stop_confirm_title)) },
        text = { Text(stringResource(R.string.recording_stop_confirm_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("confirm_stop")) {
                Text(stringResource(R.string.recording_stop))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.recording_keep)) }
        },
    )
}

private fun startBlockedReason(device: DeviceLocationSettings): Int = when {
    device.access == LocationAccess.NONE -> R.string.recording_start_needs_permission
    device.access == LocationAccess.APPROXIMATE -> R.string.recording_start_needs_precise
    else -> R.string.recording_start_needs_gps
}

@Composable
private fun TravelModePicker(
    mode: TransportMode,
    subtypeId: String,
    enabled: Boolean,
    onMode: (TransportMode) -> Unit,
    onSubtype: (String) -> Unit,
) {
    val options = transportOptions.getValue(mode)
    val selected = options.firstOrNull { it.id == subtypeId } ?: options.first()
    if (!enabled) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(mode.icon(), contentDescription = null, tint = routeColor(mode.id, LocalDarkTheme.current))
                Text(stringResource(R.string.journey_name, stringResource(mode.label), stringResource(selected.label)))
            }
        }
        return
    }
    ModeSelector(mode, onMode)
    ResourceDropdown(
        selected = selected.label,
        options = options.map { it.id to it.label },
        onSelect = onSubtype,
        modifier = Modifier.fillMaxWidth(),
        testTag = "live_subtype",
    )
}

/**
 * Four equal tiles on one row; the icon sits above the label so every mode fits a phone width.
 * Only when large fonts leave a tile too narrow for its label does it fall back to a 2 × 2 grid.
 */
@Composable
private fun ModeSelector(mode: TransportMode, onMode: (TransportMode) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val tileWidth = (maxWidth - MODE_TILE_SPACING * 3) / 4
        val columns = if (tileWidth / fontScale >= MODE_TILE_MIN_WIDTH) 4 else 2
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(MODE_TILE_SPACING)) {
            for (row in TransportMode.entries.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MODE_TILE_SPACING)) {
                    for (option in row) {
                        ModeTile(option, selected = option == mode, onClick = { if (mode != option) onMode(option) }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeTile(option: TransportMode, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier.heightIn(min = 64.dp).semantics { role = Role.RadioButton }.testTag("live_mode_${option.id}"),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) scheme.secondaryContainer else scheme.surface,
        contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
        border = if (selected) BorderStroke(1.dp, scheme.secondary) else BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(
            Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Icon(option.icon(), contentDescription = null, modifier = Modifier.size(22.dp))
            Text(
                stringResource(option.label),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val MODE_TILE_SPACING = 8.dp

/** Fits the longest mode label ("Water") with its padding at the default font size. */
private val MODE_TILE_MIN_WIDTH = 56.dp

@Composable
private fun SessionStatusBadge(state: LiveRecordingState, modifier: Modifier = Modifier) {
    val status = when (state.problem) {
        StartProblem.LOCATION -> R.string.recording_location_unavailable
        StartProblem.SERVICE -> R.string.recording_start_failed
        StartProblem.STORAGE -> R.string.recording_storage_failed
        null -> when (state.snapshot.phase) {
            RecordingPhase.IDLE, RecordingPhase.CLOSED, RecordingPhase.SAVED, RecordingPhase.INTERRUPTED ->
                if (state.occupied) R.string.recording_starting else R.string.recording_ready
            RecordingPhase.STARTING -> R.string.recording_starting
            RecordingPhase.RECORDING -> R.string.recording_active
            RecordingPhase.PAUSED -> R.string.recording_paused
            RecordingPhase.STOPPING -> R.string.recording_saving
            RecordingPhase.ERROR -> R.string.recording_failed
        }
    }
    val tone = when {
        state.problem != null || state.snapshot.phase == RecordingPhase.ERROR -> StatusTone.ERROR
        !state.occupied -> StatusTone.NEUTRAL
        state.snapshot.phase == RecordingPhase.PAUSED -> StatusTone.WARNING
        else -> StatusTone.ACTIVE
    }
    StatusBadge(stringResource(status), tone, modifier)
}

@Composable
private fun FinishedJourneySummary(
    state: LiveRecordingState,
    speedUnitPreferences: SpeedUnitPreferences,
    unitOverrides: Map<String, SpeedUnit>,
    onView: (String) -> Unit,
    onDone: () -> Unit,
) {
    val snapshot = state.snapshot
    val id = state.finishedJourneyId ?: return
    val interrupted = snapshot.phase == RecordingPhase.INTERRUPTED
    if (snapshot.phase != RecordingPhase.SAVED && !interrupted) return
    val metrics = snapshot.metrics
    val spec = snapshot.journey?.spec
    val unit = spec?.let { speedUnitPreferences.unitFor(it.mode, it.subtypeId, unitOverrides) }
        ?: defaultSpeedUnit(metrics?.mode ?: TransportMode.ROAD)
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("finished_journey"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (interrupted) AppIcons.warning else AppIcons.success,
                    contentDescription = null,
                    tint = if (interrupted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(if (interrupted) R.string.recording_interrupted_title else R.string.recording_saved_title),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (interrupted) {
                Text(
                    stringResource(R.string.recording_interrupted_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (metrics != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetricPanel(
                        label = stringResource(R.string.recording_distance_label),
                        value = measuredDistanceLabel(metrics.measuredDistanceMeters, metrics.observedDurationNanos, distanceUnitFor(unit)),
                        modifier = Modifier.weight(1f),
                    )
                    MetricPanel(
                        label = stringResource(R.string.recording_duration_label),
                        value = durationLabel(metrics.recordedDurationNanos),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (metrics.acceptedPoints == 0L) {
                    Text(stringResource(R.string.recording_no_fixes), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { onView(id.toString()) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.recording_view_journey))
                }
                TextButton(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.recording_done))
                }
            }
        }
    }
}

private fun gpsFixIsFresh(fix: LocationSample?, now: Long): Boolean =
    fix != null && now - fix.elapsedRealtimeNanos in 0L until FIX_GAP_NANOS

private fun gpsFixHasValidCoordinates(fix: LocationSample?): Boolean =
    fix != null && fix.latitudeDegrees in -90.0..90.0 && fix.longitudeDegrees in -180.0..180.0

private fun gpsFixIsGood(fix: LocationSample?, now: Long): Boolean {
    val accuracy = fix?.horizontalAccuracyMeters
    return gpsFixIsFresh(fix, now) && gpsFixHasValidCoordinates(fix) &&
        accuracy != null && accuracy in 0.0..MAX_HORIZONTAL_ACCURACY_METERS
}

/** GPS quality as a status badge; Live shows it beside the session badge. */
@Composable
internal fun GpsStatusBadge(
    device: DeviceLocationSettings,
    fix: LocationSample?,
    accepted: Boolean,
    now: Long,
    modifier: Modifier = Modifier,
) {
    val fresh = gpsFixIsFresh(fix, now)
    val accuracy = fix?.horizontalAccuracyMeters
    val validCoordinates = gpsFixHasValidCoordinates(fix)
    val good = gpsFixIsGood(fix, now)
    val approximateFix = fix?.takeIf {
        device.access == LocationAccess.APPROXIMATE && device.providerEnabled && fresh && validCoordinates
    }
    val message = when (device.access) {
        LocationAccess.NONE -> stringResource(R.string.location_permission_missing)
        LocationAccess.APPROXIMATE -> when {
            !device.providerEnabled -> stringResource(R.string.location_approximate_unavailable)
            approximateFix == null -> stringResource(R.string.location_approximate_waiting)
            else -> stringResource(R.string.location_approximate_available)
        }
        LocationAccess.PRECISE -> when {
            !device.providerEnabled -> stringResource(R.string.location_unavailable)
            fix == null -> stringResource(R.string.location_waiting)
            !fresh -> stringResource(R.string.location_stale)
            !good -> stringResource(R.string.location_weak)
            !accepted -> stringResource(R.string.location_rejected)
            else -> stringResource(R.string.location_accuracy, requireNotNull(accuracy))
        }
    }
    val tone = when {
        device.access == LocationAccess.NONE || !device.providerEnabled -> StatusTone.ERROR
        device.access == LocationAccess.APPROXIMATE || fix == null || !fresh || !good -> StatusTone.WARNING
        !accepted -> StatusTone.WARNING
        else -> StatusTone.SUCCESS
    }
    StatusBadge(message, tone, modifier)
}

@Composable
internal fun LiveReadings(
    mode: TransportMode,
    device: DeviceLocationSettings,
    fix: LocationSample?,
    speed: Double?,
    accepted: Boolean,
    now: Long,
    scale: GaugeScale,
    unit: SpeedUnit,
    paused: Boolean = false,
    showGpsStatus: Boolean = true,
) {
    val good = gpsFixIsGood(fix, now)
    if (showGpsStatus) GpsStatusBadge(device, fix, accepted, now)
    val availableSpeed = speed?.takeIf {
        device.access == LocationAccess.PRECISE && good && accepted && device.providerEnabled && it in 0.0..MAX_SPEED_METERS_PER_SECOND
    }
    SpeedGauge(availableSpeed, scale, unit)
    if (mode == TransportMode.AIR || mode == TransportMode.WATER) {
        Text(
            stringResource(if (mode == TransportMode.AIR) R.string.location_ground_speed else R.string.location_speed_over_ground),
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (paused) {
        Text(
            stringResource(R.string.location_paused_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (device.access == LocationAccess.APPROXIMATE) {
        Text(stringResource(R.string.location_permission_approximate), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (device.access == LocationAccess.PRECISE) {
        val readingsAvailable = device.providerEnabled && good && accepted
        val unavailable = stringResource(R.string.location_value_unavailable)
        val course = fix?.courseDegrees?.takeIf { readingsAvailable && it in 0.0..<360.0 }
        val altitude = fix?.altitude?.meters?.takeIf { readingsAvailable && it.isFinite() }
        var explainAltitude by rememberSaveable { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            SecondaryReading(
                label = stringResource(R.string.location_course_label),
                value = course?.let { stringResource(R.string.location_course_value, it, stringResource(cardinalDirection(it))) } ?: unavailable,
                valueTag = "live_course_value",
                modifier = Modifier.weight(1f),
            )
            SecondaryReading(
                label = stringResource(R.string.location_altitude_label),
                value = altitude?.let { distanceAltitude(it) } ?: unavailable,
                valueTag = "live_altitude_value",
                modifier = Modifier.weight(1f),
                trailing = {
                    IconButton(onClick = { explainAltitude = !explainAltitude }) {
                        Icon(AppIcons.info, contentDescription = stringResource(R.string.location_altitude_info))
                    }
                },
            )
        }
        if (explainAltitude) {
            Text(
                stringResource(R.string.location_altitude_explanation),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun distanceAltitude(meters: Double): String =
    stringResource(R.string.measurement_value, String.format(java.util.Locale.getDefault(), "%,.0f", meters), stringResource(R.string.unit_m_short))

@Composable
private fun SecondaryReading(
    label: String,
    value: String,
    valueTag: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, modifier = Modifier.testTag(valueTag), style = MaterialTheme.typography.titleMedium)
        }
        trailing?.invoke()
    }
}

@Composable
private fun RecordingMetrics(state: LiveRecordingState, now: Long, unit: SpeedUnit, pace: Boolean) {
    val snapshot = state.snapshot
    val phase = snapshot.phase
    val metrics = snapshot.metrics ?: return
    if (phase == RecordingPhase.ERROR) return
    val distanceUnit = distanceUnitFor(unit)
    val unavailable = stringResource(R.string.location_value_unavailable)
    val sinceUpdate = remember(snapshot) { SystemClock.elapsedRealtimeNanos() }
    val running = if (phase == RecordingPhase.RECORDING) (now - sinceUpdate).coerceAtLeast(0L) else 0L
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetricPanel(
            label = stringResource(R.string.recording_distance_label),
            value = measuredDistanceLabel(metrics.measuredDistanceMeters, metrics.observedDurationNanos, distanceUnit),
            modifier = Modifier.weight(1f),
            valueTestTag = "live_metric_distance",
        )
        MetricPanel(
            label = stringResource(R.string.recording_duration_label),
            value = durationLabel(metrics.recordedDurationNanos + running),
            modifier = Modifier.weight(1f),
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val average = metrics.observedAverageSpeedMetersPerSecond
        MetricPanel(
            label = stringResource(if (pace) R.string.recording_average_pace_label else R.string.recording_average_speed_label),
            value = if (pace) {
                formatPace(average, distanceUnit)?.let { measurementText(it) } ?: unavailable
            } else {
                average?.let { speedLabel(it, unit) } ?: unavailable
            },
            modifier = Modifier.weight(1f),
        )
        MetricPanel(
            label = stringResource(R.string.recording_top_speed_label),
            value = metrics.maxSpeedMetersPerSecond?.let { speedLabel(it, unit) } ?: unavailable,
            modifier = Modifier.weight(1f),
        )
    }
    Text(
        trackCounts(metrics.acceptedPoints, metrics.segmentCount),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val skipped = snapshot.diagnostics.acquisitionDrops + snapshot.diagnostics.storageBackpressureDrops
    if (skipped > 0L) {
        Text(
            skippedReadings(skipped),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun RecordingControls(
    state: LiveRecordingState,
    canStart: Boolean,
    onStart: () -> Unit,
    onCommand: (LiveCommand) -> Unit,
) {
    if (!state.occupied) {
        Button(onClick = onStart, enabled = canStart, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(stringResource(R.string.recording_start))
        }
        return
    }
    val phase = state.snapshot.phase
    val pending = state.pendingCommand
    val stop: @Composable (Modifier) -> Unit = { buttonModifier ->
        Button(
            onClick = { onCommand(LiveCommand.STOP) },
            enabled = pending != LiveCommand.STOP,
            modifier = buttonModifier,
        ) {
            Text(stringResource(if (pending == LiveCommand.STOP) R.string.recording_saving else R.string.recording_stop))
        }
    }
    if (phase == RecordingPhase.RECORDING || phase == RecordingPhase.PAUSED) {
        val paused = phase == RecordingPhase.PAUSED
        val toggle: @Composable (Modifier) -> Unit = { buttonModifier ->
            if (paused) {
                Button(
                    onClick = { onCommand(LiveCommand.RESUME) },
                    enabled = pending == null,
                    modifier = buttonModifier,
                ) { Text(stringResource(R.string.recording_resume)) }
            } else {
                OutlinedButton(
                    onClick = { onCommand(LiveCommand.PAUSE) },
                    enabled = pending == null,
                    modifier = buttonModifier,
                ) { Text(stringResource(R.string.recording_pause)) }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Side by side on ordinary phones; stacked when large fonts would squeeze the labels.
            val sideBySide = maxWidth / LocalDensity.current.fontScale >= 300.dp
            if (sideBySide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    toggle(Modifier.weight(1f).heightIn(min = 52.dp))
                    stop(Modifier.weight(1f).heightIn(min = 52.dp))
                }
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    toggle(Modifier.fillMaxWidth().heightIn(min = 52.dp))
                    stop(Modifier.fillMaxWidth().heightIn(min = 52.dp))
                }
            }
        }
    } else if (phase == RecordingPhase.STARTING || phase == RecordingPhase.STOPPING) {
        stop(Modifier.fillMaxWidth().heightIn(min = 52.dp))
    }
}

@Composable
internal fun measuredDistanceLabel(meters: Double?, observedDurationNanos: Long, unit: DistanceUnit): String =
    if (meters != null && observedDurationNanos > 0) {
        distanceText(meters, unit)
    } else {
        stringResource(R.string.statistics_distance_unavailable)
    }

@Composable
internal fun durationLabel(nanos: Long): String {
    val seconds = TimeUnit.NANOSECONDS.toSeconds(nanos)
    return stringResource(R.string.recording_clock, seconds / 3_600, seconds / 60 % 60, seconds % 60)
}

@Composable
internal fun trackCounts(points: Long, segments: Int): String {
    val pointCount = pluralStringResource(R.plurals.recording_points, points.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), points)
    val segmentCount = pluralStringResource(R.plurals.recording_segments, segments, segments)
    return stringResource(R.string.recording_path_counts, pointCount, segmentCount)
}

@Composable
internal fun skippedReadings(count: Long): String =
    pluralStringResource(R.plurals.recording_skipped, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), count)

@Composable
internal fun speedLabel(metersPerSecond: Double, unit: SpeedUnit): String =
    stringResource(R.string.location_speed_value, formatGaugeValue(metersPerSecond, unit), stringResource(unit.shortLabel))

internal data class DeviceLocationSettings(
    val access: LocationAccess,
    val providerEnabled: Boolean,
    val notificationsEnabled: Boolean,
)

private fun ComponentActivity.locationSettings(): DeviceLocationSettings {
    val access = locationAccess()
    val enabled = access.previewProvider?.let(::providerEnabled) == true
    return DeviceLocationSettings(access, enabled, NotificationManagerCompat.from(this).areNotificationsEnabled())
}

private const val LIVE_SELECTION_PREFERENCES = "live_selection"
private const val KEY_MODE = "mode"
private const val KEY_SUBTYPE = "subtype"

private fun SharedPreferences.savedMode(): TransportMode =
    getString(KEY_MODE, null)?.let(::transportModeOf) ?: TransportMode.ROAD

private fun SharedPreferences.savedSubtype(mode: TransportMode): String {
    val options = transportOptions.getValue(mode)
    return getString(KEY_SUBTYPE, null)?.takeIf { id -> options.any { it.id == id } } ?: options.first().id
}

private fun SharedPreferences.saveSelection(mode: TransportMode, subtypeId: String) {
    edit {
        putString(KEY_MODE, mode.id)
        putString(KEY_SUBTYPE, subtypeId)
    }
}
