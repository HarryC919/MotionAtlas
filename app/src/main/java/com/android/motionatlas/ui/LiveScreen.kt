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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.android.motionatlas.data.TrackCoordinate
import com.android.motionatlas.domain.LivePreviewTracker
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.LocationSourceKind
import com.android.motionatlas.domain.MAX_SPEED_METERS_PER_SECOND
import com.android.motionatlas.domain.PreviewTelemetry
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.domain.isAcceptedWeakGnss
import com.android.motionatlas.domain.maxAccuracyMetersFor
import com.android.motionatlas.domain.maxGapNanosFor
import com.android.motionatlas.domain.resolveLiveTrackSpeed
import com.android.motionatlas.map.LiveMapPosition
import com.android.motionatlas.map.LiveRouteMap
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.map.MapCornerButton
import com.android.motionatlas.map.defaultLiveMapZoom
import com.android.motionatlas.tracking.LiveCommand
import com.android.motionatlas.tracking.LiveRecording
import com.android.motionatlas.tracking.LiveRecordingState
import com.android.motionatlas.tracking.LocationAccess
import com.android.motionatlas.tracking.RecordingPhase
import com.android.motionatlas.tracking.RecordingSnapshot
import com.android.motionatlas.tracking.StartProblem
import com.android.motionatlas.tracking.lastKnownMapLocation
import com.android.motionatlas.tracking.locationAccess
import com.android.motionatlas.ui.theme.LocalDarkTheme
import com.android.motionatlas.tracking.providerEnabled
import com.android.motionatlas.tracking.requestSingleMapCenterFix
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

@Composable
internal fun LiveScreen(
    activity: ComponentActivity,
    live: LiveRecording,
    state: LiveRecordingState,
    device: DeviceLocationSettings,
    onDeviceChanged: () -> Unit,
    mode: TransportMode,
    subtypeId: String,
    onModeChanged: (TransportMode) -> Unit,
    onSubtypeChanged: (String) -> Unit,
    mapConsent: MapConsent,
    speedUnitPreferences: SpeedUnitPreferences,
    viewMode: LiveViewMode = LiveViewMode.GAUGE,
    mapFullscreen: Boolean = false,
    onMapFullscreenChanged: (Boolean) -> Unit = {},
    onStartRecording: () -> Unit = {},
    onRecordingCommand: (LiveCommand) -> Unit = {},
    onOpenJourney: (String) -> Unit = {},
) {
    val unitOverrides by speedUnitPreferences.units.collectAsState()
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    var previewTelemetry by remember(live) { mutableStateOf(PreviewTelemetry()) }
    var mapCenterFallback by remember(activity) { mutableStateOf<LocationSample?>(null) }
    var lastLiveMapPosition by remember(activity) { mutableStateOf<LiveMapPosition?>(null) }
    var coldCenterCompleted by remember(activity) { mutableStateOf(false) }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        onDeviceChanged()
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        onDeviceChanged()
    }

    val snapshot = state.snapshot
    val spec = snapshot.journey?.spec?.takeIf { state.occupied }
    val activeMode = spec?.mode ?: mode
    val activeSubtype = spec?.subtypeId ?: subtypeId
    val activeOption = transportOptions.getValue(activeMode).firstOrNull { it.id == activeSubtype }
        ?: transportOptions.getValue(activeMode).last()
    val activeUnit = speedUnitPreferences.unitFor(activeMode, activeOption.id, unitOverrides)

    val hasLiveCenter = lastLiveMapPosition != null ||
        (state.occupied && (state.snapshot.latestPoint != null || state.snapshot.liveTrail.isNotEmpty()))
    LaunchedEffect(activity, viewMode, device.access, device.providerEnabled, state.occupied, hasLiveCenter) {
        if (device.access == LocationAccess.NONE || !device.providerEnabled) {
            mapCenterFallback = null
            lastLiveMapPosition = null
            coldCenterCompleted = false
            return@LaunchedEffect
        }
        if (viewMode != LiveViewMode.MAP || state.occupied || hasLiveCenter || coldCenterCompleted) {
            return@LaunchedEffect
        }
        if (mapCenterFallback == null) {
            mapCenterFallback = activity.lastKnownMapLocation()
        }
        val done = CompletableDeferred<Unit>()
        val request = activity.requestSingleMapCenterFix { sample ->
            activity.runOnUiThread {
                mapCenterFallback = sample
                coldCenterCompleted = true
                done.complete(Unit)
            }
        }
        try {
            done.await()
        } finally {
            request.close()
        }
    }

    LaunchedEffect(live, activeMode) {
        live.setPreviewMode(activeMode)
    }
    LaunchedEffect(activity) {
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = SystemClock.elapsedRealtimeNanos()
                delay(1_000)
            }
        }
    }
    LaunchedEffect(activity, live, activeMode) {
        previewTelemetry = PreviewTelemetry()
        val tracker = LivePreviewTracker(activeMode)
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            live.previewFix.collect { sample ->
                previewTelemetry = tracker.onSample(sample)
            }
        }
    }
    LaunchedEffect(activity, live, device.access) {
        val provider = device.access.previewProvider ?: return@LaunchedEffect
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            live.preview(provider).use { awaitCancellation() }
        }
    }

    val paused = state.occupied && snapshot.phase == RecordingPhase.PAUSED
    // While idle or paused the engine holds no GPS listener, so the visible preview supplies readings.
    val usePreview = !state.occupied || paused
    val fix = if (usePreview) previewTelemetry.fix else snapshot.latestFix
    val asOf = maxOf(now, SystemClock.elapsedRealtimeNanos())
    val canStart = device.access == LocationAccess.PRECISE && device.providerEnabled

    val accepted = snapshot.latestPoint?.takeIf { it.sample.elapsedRealtimeNanos == fix?.elapsedRealtimeNanos }
    val readingAccepted = if (usePreview) previewTelemetry.accepted else accepted != null
    val displayedTrackSpeed = resolveLiveTrackSpeed(
        fix = fix,
        mode = activeMode,
        accepted = readingAccepted,
        directSpeed = if (usePreview) previewTelemetry.directSpeed else accepted?.speed,
        heldSpeed = if (usePreview) previewTelemetry.latestSpeed else snapshot.latestSpeed,
        heldSpeedElapsedRealtimeNanos = if (usePreview) {
            previewTelemetry.latestSpeedElapsedRealtimeNanos
        } else {
            snapshot.latestSpeedElapsedRealtimeNanos
        },
        heldSpeedValidUntilElapsedRealtimeNanos = if (usePreview) {
            previewTelemetry.latestSpeedValidUntilElapsedRealtimeNanos
        } else {
            snapshot.latestSpeedValidUntilElapsedRealtimeNanos
        },
        nowElapsedRealtimeNanos = asOf,
    )
    val speed = displayedTrackSpeed?.metersPerSecond
    val acceleration = if (usePreview) {
        previewTelemetry.accelerationMetersPerSecondSquared
    } else {
        snapshot.latestAccelerationMetersPerSecondSquared
    }

    if (viewMode == LiveViewMode.MAP) {
        val liveTrail = remember(state.occupied, snapshot.liveTrail) {
            if (state.occupied) {
                snapshot.liveTrail.map { TrackCoordinate(it.segmentOrdinal, it.latitudeDegrees, it.longitudeDegrees) }
            } else {
                emptyList()
            }
        }
        val currentPosition = resolveLiveMapPosition(
            deviceAccess = device.access,
            providerEnabled = device.providerEnabled,
            fix = fix,
            usePreview = usePreview,
            readingAccepted = readingAccepted,
            latestRecordedSample = if (state.occupied) snapshot.latestPoint?.sample else null,
            lastTrailPoint = liveTrail.lastOrNull(),
            lastLivePosition = lastLiveMapPosition,
            mapCenterFallback = mapCenterFallback,
            nowElapsedRealtimeNanos = asOf,
            mode = activeMode,
        )
        val fixAllowedForMap = readingAccepted || (usePreview && device.access == LocationAccess.APPROXIMATE)
        val freshLivePosition = currentPosition?.takeIf {
            (fix != null && gpsFixHasValidCoordinates(fix) && fixAllowedForMap) ||
                (state.occupied && (snapshot.latestPoint != null || liveTrail.isNotEmpty()))
        }
        LaunchedEffect(freshLivePosition) {
            if (freshLivePosition != null) lastLiveMapPosition = freshLivePosition
        }
        val mapZoom = defaultLiveMapZoom(activeMode)

        Column(Modifier.fillMaxSize()) {
            if (!mapFullscreen) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!state.occupied) {
                        CompactTravelModePicker(
                            mode = activeMode,
                            subtypeId = activeSubtype,
                            onMode = onModeChanged,
                            onSubtype = onSubtypeChanged,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.occupied) {
                            ActiveModeBadge(activeMode, activeOption.id, activeOption.label)
                        }
                        SessionStatusBadge(state, Modifier.testTag("live_session_status"), compact = true)
                        GpsStatusBadge(device, fix, readingAccepted, asOf, Modifier.testTag("live_gps_status"), compact = true, mode = activeMode)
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
                }
            }
            // Keep one LiveRouteMap call site across fullscreen toggles so TextureMapView never reloads.
            LiveRouteMap(
                trail = liveTrail,
                trailColor = routeColor(activeMode.id, LocalDarkTheme.current),
                currentPosition = currentPosition,
                consent = mapConsent,
                defaultZoom = mapZoom,
                fullscreen = mapFullscreen,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (mapFullscreen) Modifier else Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp))
                    .testTag("live_map"),
                topEndAction = {
                    MapCornerButton(
                        icon = if (mapFullscreen) AppIcons.fullscreenExit else AppIcons.fullscreenEnter,
                        contentDescription = stringResource(
                            if (mapFullscreen) R.string.map_exit_fullscreen else R.string.map_enter_fullscreen,
                        ),
                        onClick = { onMapFullscreenChanged(!mapFullscreen) },
                        modifier = Modifier.testTag(if (mapFullscreen) "map_exit_fullscreen" else "live_map_fullscreen"),
                    )
                },
            ) {
                LiveMapTelemetryCard(
                    mode = activeMode,
                    state = state,
                    device = device,
                    fix = fix,
                    speed = speed,
                    accepted = readingAccepted,
                    now = asOf,
                    unit = activeUnit,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .then(if (mapFullscreen) Modifier.statusBarsPadding().padding(12.dp) else Modifier.padding(10.dp)),
                )
                if (mapFullscreen) {
                    CenterRecordingDock(
                        state = state,
                        canStart = canStart,
                        onStart = onStartRecording,
                        onCommand = onRecordingCommand,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 16.dp),
                    )
                }
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TravelModePicker(activeMode, activeSubtype, enabled = !state.occupied, onMode = onModeChanged, onSubtype = onSubtypeChanged)
            // Session and GPS status share one line, wrapping only when the text cannot fit.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SessionStatusBadge(state, Modifier.testTag("live_session_status"))
                GpsStatusBadge(device, fix, readingAccepted, asOf, Modifier.testTag("live_gps_status"), mode = activeMode)
            }

            if (!state.occupied && !canStart) {
                Text(
                    stringResource(startBlockedReason(device)),
                    modifier = Modifier.testTag("start_blocked_reason"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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

            if (viewMode == LiveViewMode.DATA) {
                LiveDataDashboard(
                    mode = activeMode,
                    subtypeId = activeOption.id,
                    device = device,
                    fix = fix,
                    speed = speed,
                    speedSource = displayedTrackSpeed?.source,
                    acceleration = acceleration,
                    accepted = readingAccepted,
                    now = asOf,
                    unit = activeUnit,
                    paused = paused,
                )
            } else {
                LiveReadings(
                    activeMode, device, fix, speed, readingAccepted, asOf, activeOption.gaugeScale, activeUnit, paused,
                    showGpsStatus = false,
                )
            }

            if (state.occupied) RecordingMetrics(state, now, activeUnit, usesPace(activeMode, activeOption.id))

            if (Build.VERSION.SDK_INT >= 33 && canStart && !device.notificationsEnabled) {
                ContextualActions(
                    actionLabel = stringResource(R.string.recording_enable_notifications),
                    onAction = { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
                )
            }
        }
    }
}

@Composable
internal fun ConfirmStopDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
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
internal fun ActiveModeBadge(
    mode: TransportMode,
    subtypeId: String,
    subtypeLabel: Int,
    modifier: Modifier = Modifier,
) {
    val label = if (subtypeId == "other") {
        stringResource(R.string.journey_name, stringResource(mode.label), stringResource(subtypeLabel))
    } else {
        stringResource(subtypeLabel)
    }
    Surface(
        modifier = modifier.testTag("live_active_mode"),
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(mode.icon(), contentDescription = stringResource(mode.label), modifier = Modifier.size(14.dp), tint = routeColor(mode.id, LocalDarkTheme.current))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CompactTravelModePicker(
    mode: TransportMode,
    subtypeId: String,
    onMode: (TransportMode) -> Unit,
    onSubtype: (String) -> Unit,
) {
    val options = transportOptions.getValue(mode)
    val selected = options.firstOrNull { it.id == subtypeId } ?: options.first()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactPickerChip(
            leadingIcon = {
                Icon(
                    mode.icon(),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = routeColor(mode.id, LocalDarkTheme.current),
                )
            },
            selectedLabel = stringResource(mode.label),
            options = TransportMode.entries.map { it.id to stringResource(it.label) },
            onSelect = { id -> transportModeOf(id)?.let(onMode) },
            modifier = Modifier.weight(1f),
            testTag = "live_map_mode",
        )
        CompactPickerChip(
            selectedLabel = stringResource(selected.label),
            options = options.map { it.id to stringResource(it.label) },
            onSelect = onSubtype,
            modifier = Modifier.weight(1.4f),
            testTag = "live_map_subtype",
        )
    }
}

@Composable
private fun CompactPickerChip(
    selectedLabel: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .clickable { expanded = true }
                .semantics { role = Role.DropdownList }
                .testTag(testTag),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leadingIcon?.invoke()
                Text(
                    text = selectedLabel,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(AppIcons.dropdown, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for ((id, label) in options) {
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        expanded = false
                        onSelect(id)
                    },
                )
            }
        }
    }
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
internal fun SessionStatusBadge(
    state: LiveRecordingState,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val status = when (state.problem) {
        StartProblem.LOCATION -> if (compact) R.string.recording_compact_failed else R.string.recording_location_unavailable
        StartProblem.SERVICE -> if (compact) R.string.recording_compact_failed else R.string.recording_start_failed
        StartProblem.STORAGE -> if (compact) R.string.recording_compact_failed else R.string.recording_storage_failed
        null -> when (state.snapshot.phase) {
            RecordingPhase.IDLE, RecordingPhase.CLOSED, RecordingPhase.SAVED, RecordingPhase.INTERRUPTED ->
                if (state.occupied) {
                    if (compact) R.string.recording_compact_starting else R.string.recording_starting
                } else {
                    if (compact) R.string.recording_compact_ready else R.string.recording_ready
                }
            RecordingPhase.STARTING -> if (compact) R.string.recording_compact_starting else R.string.recording_starting
            RecordingPhase.RECORDING -> if (compact) R.string.recording_compact_active else R.string.recording_active
            RecordingPhase.PAUSED -> if (compact) R.string.recording_compact_paused else R.string.recording_paused
            RecordingPhase.STOPPING -> if (compact) R.string.recording_compact_saving else R.string.recording_saving
            RecordingPhase.ERROR -> if (compact) R.string.recording_compact_failed else R.string.recording_failed
        }
    }
    val tone = when {
        state.problem != null || state.snapshot.phase == RecordingPhase.ERROR -> StatusTone.ERROR
        !state.occupied -> StatusTone.NEUTRAL
        state.snapshot.phase == RecordingPhase.PAUSED -> StatusTone.WARNING
        else -> StatusTone.ACTIVE
    }
    StatusBadge(stringResource(status), tone, modifier, compact = compact)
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
            journeyPlaceSummary(state.finishedStartPlace, state.finishedEndPlace)?.let { places ->
                PlaceSummaryRow(places, modifier = Modifier.testTag("finished_journey_places"))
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

internal fun liveRecordedDurationNanos(
    snapshot: RecordingSnapshot,
    nowElapsedRealtimeNanos: Long,
    fallbackSinceNanos: Long,
): Long {
    val metrics = snapshot.metrics ?: return 0L
    val running = if (snapshot.phase == RecordingPhase.RECORDING) {
        val anchor = snapshot.capturedAtElapsedRealtimeNanos ?: fallbackSinceNanos
        (nowElapsedRealtimeNanos - anchor).coerceAtLeast(0L)
    } else {
        0L
    }
    return metrics.recordedDurationNanos + running
}

/**
 * Resolves the Live Map puck position without snapping back to an older cold-start [mapCenterFallback]
 * when GNSS drops in tunnels or trains.
 */
internal fun resolveLiveMapPosition(
    deviceAccess: LocationAccess,
    providerEnabled: Boolean,
    fix: LocationSample?,
    usePreview: Boolean,
    readingAccepted: Boolean,
    latestRecordedSample: LocationSample?,
    lastTrailPoint: TrackCoordinate?,
    lastLivePosition: LiveMapPosition?,
    mapCenterFallback: LocationSample?,
    nowElapsedRealtimeNanos: Long,
    mode: TransportMode = TransportMode.ROAD,
): LiveMapPosition? {
    if (deviceAccess == LocationAccess.NONE || !providerEnabled) return null
    val fixAllowed = readingAccepted || (usePreview && deviceAccess == LocationAccess.APPROXIMATE)
    if (fix != null && gpsFixIsFresh(fix, nowElapsedRealtimeNanos, mode) && gpsFixHasValidCoordinates(fix) && fixAllowed) {
        return LiveMapPosition(fix.latitudeDegrees, fix.longitudeDegrees, fix.horizontalAccuracyMeters)
    }
    if (latestRecordedSample != null && gpsFixHasValidCoordinates(latestRecordedSample)) {
        return LiveMapPosition(
            latestRecordedSample.latitudeDegrees,
            latestRecordedSample.longitudeDegrees,
            latestRecordedSample.horizontalAccuracyMeters,
        )
    }
    if (lastTrailPoint != null) {
        return LiveMapPosition(lastTrailPoint.latitudeDegrees, lastTrailPoint.longitudeDegrees, null)
    }
    if (fix != null && gpsFixHasValidCoordinates(fix) && fixAllowed) {
        return LiveMapPosition(fix.latitudeDegrees, fix.longitudeDegrees, fix.horizontalAccuracyMeters)
    }
    if (lastLivePosition != null) return lastLivePosition
    return mapCenterFallback?.takeIf { gpsFixHasValidCoordinates(it) }?.let {
        LiveMapPosition(it.latitudeDegrees, it.longitudeDegrees, it.horizontalAccuracyMeters)
    }
}

internal fun gpsFixIsFresh(
    fix: LocationSample?,
    now: Long,
    mode: TransportMode = TransportMode.ROAD,
): Boolean = fix != null &&
    now - fix.elapsedRealtimeNanos in 0L until maxGapNanosFor(fix.sourceKind, mode, fix.horizontalAccuracyMeters)

internal fun gpsFixHasValidCoordinates(fix: LocationSample?): Boolean =
    fix != null && fix.latitudeDegrees in -90.0..90.0 && fix.longitudeDegrees in -180.0..180.0

internal fun gpsFixIsGood(
    fix: LocationSample?,
    now: Long,
    mode: TransportMode = TransportMode.ROAD,
): Boolean {
    val accuracy = fix?.horizontalAccuracyMeters
    return gpsFixIsFresh(fix, now, mode) && gpsFixHasValidCoordinates(fix) &&
        accuracy != null && accuracy in 0.0..maxAccuracyMetersFor(fix.sourceKind, mode)
}

/** GPS quality as a status badge; Live shows it beside the session badge. */
@Composable
internal fun GpsStatusBadge(
    device: DeviceLocationSettings,
    fix: LocationSample?,
    accepted: Boolean,
    now: Long,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    mode: TransportMode = TransportMode.ROAD,
) {
    val fresh = gpsFixIsFresh(fix, now, mode)
    val accuracy = fix?.horizontalAccuracyMeters
    val validCoordinates = gpsFixHasValidCoordinates(fix)
    val good = gpsFixIsGood(fix, now, mode)
    val approximateFix = fix?.takeIf {
        device.access == LocationAccess.APPROXIMATE && device.providerEnabled && fresh && validCoordinates
    }
    val networkFallback = device.access == LocationAccess.PRECISE && device.providerEnabled &&
        fix?.sourceKind == LocationSourceKind.NETWORK && good && accepted
    val weakGnss = device.access == LocationAccess.PRECISE && device.providerEnabled &&
        fix != null && isAcceptedWeakGnss(fix, mode) && good && accepted
    val message = when (device.access) {
        LocationAccess.NONE -> stringResource(if (compact) R.string.location_compact_permission_missing else R.string.location_permission_missing)
        LocationAccess.APPROXIMATE -> when {
            !device.providerEnabled -> stringResource(if (compact) R.string.location_compact_unavailable else R.string.location_approximate_unavailable)
            approximateFix == null -> stringResource(if (compact) R.string.location_compact_waiting else R.string.location_approximate_waiting)
            else -> stringResource(if (compact) R.string.location_compact_approximate else R.string.location_approximate_available)
        }
        LocationAccess.PRECISE -> when {
            !device.providerEnabled -> stringResource(if (compact) R.string.location_compact_unavailable else R.string.location_unavailable)
            fix == null -> stringResource(if (compact) R.string.location_compact_waiting else R.string.location_waiting)
            !fresh -> stringResource(if (compact) R.string.location_compact_stale else R.string.location_stale)
            !good -> stringResource(if (compact) R.string.location_compact_weak else R.string.location_weak)
            !accepted -> stringResource(if (compact) R.string.location_compact_rejected else R.string.location_rejected)
            networkFallback -> stringResource(if (compact) R.string.location_compact_network else R.string.location_network_fallback, requireNotNull(accuracy))
            weakGnss -> stringResource(if (compact) R.string.location_compact_weak_accuracy else R.string.location_weak_accuracy, requireNotNull(accuracy))
            else -> stringResource(if (compact) R.string.location_compact_accuracy else R.string.location_accuracy, requireNotNull(accuracy))
        }
    }
    val tone = when {
        device.access == LocationAccess.NONE || !device.providerEnabled -> StatusTone.ERROR
        device.access == LocationAccess.APPROXIMATE || fix == null || !fresh || !good -> StatusTone.WARNING
        !accepted || networkFallback || weakGnss -> StatusTone.WARNING
        else -> StatusTone.SUCCESS
    }
    StatusBadge(message, tone, modifier, compact = compact)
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
    val good = gpsFixIsGood(fix, now, mode)
    if (showGpsStatus) GpsStatusBadge(device, fix, accepted, now, mode = mode)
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
    val displayedDurationNanos = liveRecordedDurationNanos(snapshot, now, sinceUpdate)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetricPanel(
            label = stringResource(R.string.recording_distance_label),
            value = measuredDistanceLabel(metrics.measuredDistanceMeters, metrics.observedDurationNanos, distanceUnit),
            modifier = Modifier.weight(1f).fillMaxHeight(),
            valueTestTag = "live_metric_distance",
        )
        MetricPanel(
            label = stringResource(R.string.recording_duration_label),
            value = durationLabel(displayedDurationNanos),
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val average = metrics.observedAverageSpeedMetersPerSecond
        MetricPanel(
            label = stringResource(if (pace) R.string.recording_average_pace_label else R.string.recording_average_speed_label),
            value = if (pace) {
                formatPace(average, distanceUnit)?.let { measurementText(it) } ?: unavailable
            } else {
                average?.let { speedLabel(it, unit) } ?: unavailable
            },
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        MetricPanel(
            label = stringResource(R.string.recording_top_speed_label),
            value = metrics.maxSpeedMetersPerSecond?.let { speedLabel(it, unit) } ?: unavailable,
            modifier = Modifier.weight(1f).fillMaxHeight(),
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

internal fun ComponentActivity.locationSettings(): DeviceLocationSettings {
    val access = locationAccess()
    val enabled = access.previewProvider?.let(::providerEnabled) == true
    return DeviceLocationSettings(access, enabled, NotificationManagerCompat.from(this).areNotificationsEnabled())
}

internal const val LIVE_SELECTION_PREFERENCES = "live_selection"
private const val KEY_MODE = "mode"
private const val KEY_SUBTYPE = "subtype"

internal fun SharedPreferences.savedMode(): TransportMode =
    getString(KEY_MODE, null)?.let(::transportModeOf) ?: TransportMode.ROAD

internal fun SharedPreferences.savedSubtype(mode: TransportMode): String {
    val options = transportOptions.getValue(mode)
    return getString(KEY_SUBTYPE, null)?.takeIf { id -> options.any { it.id == id } } ?: options.first().id
}

internal fun SharedPreferences.saveSelection(mode: TransportMode, subtypeId: String) {
    edit {
        putString(KEY_MODE, mode.id)
        putString(KEY_SUBTYPE, subtypeId)
    }
}
