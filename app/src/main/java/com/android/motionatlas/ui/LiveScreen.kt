package com.android.motionatlas.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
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
import com.android.motionatlas.tracking.providerEnabled
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun LiveScreen(activity: ComponentActivity, live: LiveRecording) {
    var device by remember(activity) { mutableStateOf(activity.locationSettings()) }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    var state by remember(live) { mutableStateOf(live.state.value) }
    var preview by remember(live) { mutableStateOf<LocationSample?>(null) }
    var mode by rememberSaveable { mutableStateOf(TransportMode.ROAD) }
    var subtypeId by rememberSaveable { mutableStateOf(transportOptions.getValue(TransportMode.ROAD).first().id) }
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

    val snapshot = state.snapshot
    val spec = snapshot.journey?.spec?.takeIf { state.occupied }
    val activeMode = spec?.mode ?: mode
    val activeSubtype = spec?.subtypeId ?: subtypeId
    val fix = if (state.occupied) snapshot.latestFix else preview
    val asOf = maxOf(now, SystemClock.elapsedRealtimeNanos())
    val showReadings = !state.occupied || snapshot.phase == RecordingPhase.RECORDING
    val canStart = device.access == LocationAccess.PRECISE && device.providerEnabled

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TravelModePicker(activeMode, activeSubtype, enabled = !state.occupied, onMode = { newMode ->
            mode = newMode
            subtypeId = transportOptions.getValue(newMode).first().id
        }, onSubtype = { subtypeId = it })

        if (showReadings) {
            val accepted = snapshot.latestPoint?.takeIf { it.sample.elapsedRealtimeNanos == fix?.elapsedRealtimeNanos }
            val speed = if (state.occupied) accepted?.speed?.metersPerSecond else fix?.speedMetersPerSecond
            LiveReadings(activeMode, device, fix, speed, !state.occupied || accepted != null, asOf)
        }

        if (!state.occupied && device.access != LocationAccess.PRECISE) {
            TextButton(onClick = {
                locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }) {
                Text(stringResource(if (device.access == LocationAccess.NONE) R.string.location_allow else R.string.location_allow_precise))
            }
            TextButton(onClick = {
                activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
            }) { Text(stringResource(R.string.location_settings)) }
        } else if (!state.occupied && !device.providerEnabled) {
            TextButton(onClick = { activity.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) {
                Text(stringResource(R.string.location_enable))
            }
        }

        RecordingStatus(state, now)
        RecordingControls(state, canStart, onStart = {
            live.requestStart(activity, RecordingSpec(mode, subtypeId, JourneySource.LIVE))
        }, onCommand = { command ->
            state.requestedJourneyId?.let { live.command(it, command) }
        })

        if (Build.VERSION.SDK_INT >= 33 && canStart && !device.notificationsEnabled) {
            TextButton(onClick = {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }) { Text(stringResource(R.string.recording_enable_notifications)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TravelModePicker(
    mode: TransportMode,
    subtypeId: String,
    enabled: Boolean,
    onMode: (TransportMode) -> Unit,
    onSubtype: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in TransportMode.entries) {
            FilterChip(
                selected = option == mode,
                onClick = { if (mode != option) onMode(option) },
                label = { Text(stringResource(option.label)) },
                enabled = enabled,
            )
        }
    }
    val options = transportOptions.getValue(mode)
    val selected = options.firstOrNull { it.id == subtypeId } ?: options.first()
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled) { Text(stringResource(selected.label)) }
        DropdownMenu(expanded && enabled, onDismissRequest = { expanded = false }) {
            for (option in options) {
                DropdownMenuItem(text = { Text(stringResource(option.label)) }, onClick = {
                    onSubtype(option.id)
                    expanded = false
                })
            }
        }
    }
}

@Composable
private fun LiveReadings(
    mode: TransportMode,
    device: DeviceLocationSettings,
    fix: LocationSample?,
    speed: Double?,
    accepted: Boolean,
    now: Long,
) {
    val fresh = fix != null && now - fix.elapsedRealtimeNanos in 0L until FIX_GAP_NANOS
    val accuracy = fix?.horizontalAccuracyMeters
    val validCoordinates = fix != null && fix.latitudeDegrees in -90.0..90.0 && fix.longitudeDegrees in -180.0..180.0
    val good = fresh && validCoordinates && accuracy != null && accuracy in 0.0..MAX_HORIZONTAL_ACCURACY_METERS
    if (device.access == LocationAccess.PRECISE) {
        val availableSpeed = speed?.takeIf { good && accepted && device.providerEnabled && it in 0.0..MAX_SPEED_METERS_PER_SECOND }
        Text(
            availableSpeed?.let { speedLabel(mode, it) } ?: stringResource(R.string.location_speed_unavailable),
            style = if (availableSpeed == null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.displaySmall,
        )
    }
    val message = when (device.access) {
        LocationAccess.NONE -> stringResource(R.string.location_permission_missing)
        LocationAccess.APPROXIMATE -> if (device.providerEnabled) stringResource(R.string.location_approximate_waiting)
            else stringResource(R.string.location_approximate_unavailable)
        LocationAccess.PRECISE -> when {
            !device.providerEnabled -> stringResource(R.string.location_unavailable)
            fix == null -> stringResource(R.string.location_waiting)
            !fresh -> stringResource(R.string.location_stale)
            !good -> stringResource(R.string.location_weak)
            !accepted -> stringResource(R.string.location_rejected)
            else -> stringResource(R.string.location_accuracy, requireNotNull(accuracy))
        }
    }
    if (device.access == LocationAccess.APPROXIMATE && device.providerEnabled && fresh && validCoordinates) {
        Text(stringResource(R.string.location_coarse_coordinates, fix.latitudeDegrees, fix.longitudeDegrees))
    } else {
        Text(message)
    }
    if (device.access == LocationAccess.APPROXIMATE) Text(stringResource(R.string.location_permission_approximate))
    if (device.access == LocationAccess.PRECISE && device.providerEnabled && good && accepted) {
        Text(stringResource(R.string.location_coordinates, fix.latitudeDegrees, fix.longitudeDegrees))
        fix.altitude?.meters?.takeIf { it.isFinite() }?.let { Text(stringResource(R.string.location_elevation, it)) }
        fix.courseDegrees?.takeIf { it in 0.0..<360.0 }?.let { Text(stringResource(R.string.location_course, it)) }
    }
}

@Composable
private fun RecordingStatus(state: LiveRecordingState, now: Long) {
    val snapshot = state.snapshot
    val phase = snapshot.phase
    val status = when (state.problem) {
        StartProblem.LOCATION -> R.string.recording_location_unavailable
        StartProblem.SERVICE -> R.string.recording_start_failed
        StartProblem.STORAGE -> R.string.recording_storage_failed
        null -> when (phase) {
            RecordingPhase.STARTING -> R.string.recording_starting
            RecordingPhase.RECORDING -> R.string.recording_active
            RecordingPhase.PAUSED -> R.string.recording_paused
            RecordingPhase.STOPPING -> R.string.recording_saving
            RecordingPhase.SAVED -> R.string.recording_saved
            RecordingPhase.INTERRUPTED -> R.string.recording_interrupted
            RecordingPhase.ERROR -> R.string.recording_failed
            else -> null
        }
    }
    if (status != null) {
        HorizontalDivider()
        Text(stringResource(status), style = MaterialTheme.typography.titleLarge)
    }
    val metrics = snapshot.metrics
    if (metrics != null && phase != RecordingPhase.ERROR) {
        val sinceUpdate = remember(snapshot) { SystemClock.elapsedRealtimeNanos() }
        val running = if (phase == RecordingPhase.RECORDING) (now - sinceUpdate).coerceAtLeast(0L) else 0L
        Text(stringResource(R.string.recording_elapsed, durationLabel(metrics.recordedDurationNanos + running)))
        metrics.measuredDistanceMeters?.let { Text(stringResource(R.string.recording_distance, it)) }
        if (metrics.acceptedPoints == 0L && phase in listOf(RecordingPhase.SAVED, RecordingPhase.INTERRUPTED)) {
            Text(stringResource(R.string.recording_no_fixes))
        } else {
            Text(trackCounts(metrics.acceptedPoints, metrics.segmentCount))
        }
        val dropped = snapshot.diagnostics.acquisitionDrops + snapshot.diagnostics.storageBackpressureDrops
        if (dropped > 0L) Text(stringResource(R.string.recording_dropped, dropped))
    }
}

@Composable
private fun RecordingControls(
    state: LiveRecordingState,
    canStart: Boolean,
    onStart: () -> Unit,
    onCommand: (LiveCommand) -> Unit,
) {
    if (!state.occupied) {
        Button(onClick = onStart, enabled = canStart, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.recording_start))
        }
        return
    }
    val phase = state.snapshot.phase
    val pending = state.pendingCommand
    if (phase == RecordingPhase.RECORDING || phase == RecordingPhase.PAUSED) {
        val paused = phase == RecordingPhase.PAUSED
        OutlinedButton(onClick = { onCommand(if (paused) LiveCommand.RESUME else LiveCommand.PAUSE) }, enabled = pending == null) {
            Text(stringResource(if (paused) R.string.recording_resume else R.string.recording_pause))
        }
    }
    if (phase in listOf(RecordingPhase.STARTING, RecordingPhase.RECORDING, RecordingPhase.PAUSED)) {
        Button(onClick = { onCommand(LiveCommand.STOP) }, enabled = pending != LiveCommand.STOP, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.recording_stop))
        }
    }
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
internal fun speedLabel(mode: TransportMode, metersPerSecond: Double): String = if (mode == TransportMode.WATER) {
    stringResource(R.string.location_speed_knots, metersPerSecond * 3_600 / 1_852)
} else {
    stringResource(R.string.location_speed_kmh, metersPerSecond * 3.6)
}

private data class DeviceLocationSettings(
    val access: LocationAccess,
    val providerEnabled: Boolean,
    val notificationsEnabled: Boolean,
)

private fun ComponentActivity.locationSettings(): DeviceLocationSettings {
    val access = locationAccess()
    val enabled = access.previewProvider?.let(::providerEnabled) == true
    return DeviceLocationSettings(access, enabled, NotificationManagerCompat.from(this).areNotificationsEnabled())
}
