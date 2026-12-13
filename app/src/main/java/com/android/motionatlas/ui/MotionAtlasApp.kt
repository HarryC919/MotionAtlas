package com.android.motionatlas.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.android.motionatlas.MotionAtlasApplication
import com.android.motionatlas.R
import com.android.motionatlas.map.LiveMapPosition
import com.android.motionatlas.map.LocalResidentMapPool
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.map.ResidentLiveMapPrewarmer
import com.android.motionatlas.map.ResidentMapPool
import com.android.motionatlas.map.defaultLiveMapZoom
import com.android.motionatlas.map.revokeAmapConsent
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.tracking.LiveCommand
import com.android.motionatlas.tracking.LiveRecording
import com.android.motionatlas.tracking.LiveRecordingState
import com.android.motionatlas.tracking.LocationAccess
import com.android.motionatlas.tracking.RecordingPhase
import com.android.motionatlas.tracking.RecordingSpec
import com.android.motionatlas.tracking.lastKnownMapLocation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class HomeTab(@get:StringRes val label: Int, val tag: String) {
    LIVE(R.string.tab_live, "tab_live"),
    ATLAS(R.string.tab_atlas, "tab_atlas"),
    JOURNEYS(R.string.tab_journeys, "tab_journeys"),
    STATISTICS(R.string.tab_statistics, "tab_statistics"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MotionAtlasApp(
    activity: ComponentActivity,
    liveRequest: Int,
    stopRequested: Boolean = false,
    onStopRequestHandled: () -> Unit = {},
) {
    var selectedTab by rememberSaveable { mutableStateOf(HomeTab.LIVE) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var speedUnitsOpen by rememberSaveable { mutableStateOf(false) }
    // Journey detail and Statistics poster preview are subpages over whichever tab opened them.
    var openJourneyId by rememberSaveable { mutableStateOf<String?>(null) }
    var availableStatisticsPoster by remember { mutableStateOf<StatisticsPosterSnapshot?>(null) }
    var activePosterSnapshot by rememberSaveable(stateSaver = StatisticsPosterSnapshotSaver) {
        mutableStateOf<StatisticsPosterSnapshot?>(null)
    }
    val mapPreferences = remember(activity) { activity.getSharedPreferences("map", Context.MODE_PRIVATE) }
    var mapEnabled by remember(mapPreferences) { mutableStateOf(mapPreferences.getBoolean("amap_consent", false)) }
    val residentMapPool = remember(activity) { ResidentMapPool() }
    val mapConsent = MapConsent(mapEnabled) { enabled ->
        mapEnabled = enabled
        mapPreferences.edit { putBoolean("amap_consent", enabled) }
        if (!enabled) {
            residentMapPool.close()
            revokeAmapConsent(activity)
        }
    }
    DisposableEffect(residentMapPool) {
        onDispose { residentMapPool.close() }
    }
    val livePreferences = remember(activity) { activity.getSharedPreferences(LIVE_SELECTION_PREFERENCES, Context.MODE_PRIVATE) }
    var liveViewMode by rememberSaveable { mutableStateOf(livePreferences.savedLiveViewMode()) }
    var mode by rememberSaveable { mutableStateOf(livePreferences.savedMode()) }
    var subtypeId by rememberSaveable { mutableStateOf(livePreferences.savedSubtype(mode)) }
    var confirmStop by rememberSaveable { mutableStateOf(false) }
    var mapFullscreen by rememberSaveable { mutableStateOf(false) }

    val live = remember(activity) { LiveRecording.get(activity) }
    var liveState by remember(live) { mutableStateOf(live.state.value) }
    var wasOccupied by remember { mutableStateOf(liveState.occupied) }
    var device by remember(activity) { mutableStateOf(activity.locationSettings()) }

    val speedUnitPreferences = remember(activity) {
        (activity.application as MotionAtlasApplication).speedUnitPreferences
    }
    val appearancePreferences = remember(activity) {
        (activity.application as MotionAtlasApplication).appearancePreferences
    }
    val tabState = rememberSaveableStateHolder()

    LaunchedEffect(activity, live) {
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { live.state.collect { liveState = it } }
            while (true) {
                device = activity.locationSettings()
                delay(1_000)
            }
        }
    }
    LaunchedEffect(liveRequest) {
        if (liveRequest > 0) {
            settingsOpen = false
            speedUnitsOpen = false
            openJourneyId = null
            activePosterSnapshot = null
            selectedTab = HomeTab.LIVE
        }
    }
    LaunchedEffect(stopRequested) {
        if (stopRequested) {
            if (live.state.value.occupied) confirmStop = true
            onStopRequestHandled()
        }
    }
    LaunchedEffect(liveState.occupied) {
        if (!liveState.occupied) {
            confirmStop = false
            if (wasOccupied) mapFullscreen = false
        }
        wasOccupied = liveState.occupied
    }

    val canStart = device.access == LocationAccess.PRECISE && device.providerEnabled
    val subpageOpen = settingsOpen || openJourneyId != null || activePosterSnapshot != null
    val liveMapVisible = !subpageOpen && selectedTab == HomeTab.LIVE && liveViewMode == LiveViewMode.MAP
    val fullscreenActive = mapFullscreen && !subpageOpen &&
        ((selectedTab == HomeTab.LIVE && liveViewMode == LiveViewMode.MAP) || selectedTab == HomeTab.ATLAS)
    val prewarmPosition = remember(activity, device.access, device.providerEnabled) {
        if (device.access == LocationAccess.NONE || !device.providerEnabled) {
            null
        } else {
            activity.lastKnownMapLocation()?.let {
                LiveMapPosition(it.latitudeDegrees, it.longitudeDegrees, it.horizontalAccuracyMeters)
            }
        }
    }
    val startRecording: () -> Unit = {
        live.requestStart(activity, RecordingSpec(mode, subtypeId, JourneySource.LIVE))
    }
    val submitCommand: (LiveCommand) -> Unit = { command ->
        if (command == LiveCommand.STOP) {
            confirmStop = true
        } else {
            liveState.requestedJourneyId?.let { live.command(it, command) }
        }
    }
    BackHandler(enabled = fullscreenActive || subpageOpen || selectedTab != HomeTab.LIVE) {
        when {
            fullscreenActive -> mapFullscreen = false
            speedUnitsOpen -> speedUnitsOpen = false
            settingsOpen -> settingsOpen = false
            activePosterSnapshot != null -> activePosterSnapshot = null
            openJourneyId != null -> openJourneyId = null
            else -> selectedTab = HomeTab.LIVE
        }
    }

    CompositionLocalProvider(LocalResidentMapPool provides residentMapPool) {
    Scaffold(
        contentWindowInsets = if (fullscreenActive) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (!fullscreenActive) {
                TopAppBar(
                    title = {
                        if (!subpageOpen && selectedTab == HomeTab.LIVE) {
                            LiveViewTitleDropdown(
                                viewMode = liveViewMode,
                                onSelect = { selected ->
                                    liveViewMode = selected
                                    livePreferences.saveLiveViewMode(selected)
                                    if (selected != LiveViewMode.MAP) mapFullscreen = false
                                },
                            )
                        } else {
                            val title = when {
                                speedUnitsOpen -> R.string.speed_units
                                settingsOpen -> R.string.settings
                                activePosterSnapshot != null -> R.string.poster_preview_title
                                openJourneyId != null -> R.string.journey_page_title
                                else -> selectedTab.label
                            }
                            Text(stringResource(title))
                        }
                    },
                    navigationIcon = {
                        if (subpageOpen) {
                            IconButton(onClick = {
                                when {
                                    speedUnitsOpen -> speedUnitsOpen = false
                                    settingsOpen -> settingsOpen = false
                                    activePosterSnapshot != null -> activePosterSnapshot = null
                                    else -> openJourneyId = null
                                }
                            }) {
                                Icon(AppIcons.back, contentDescription = stringResource(R.string.back))
                            }
                        }
                    },
                    actions = {
                        when {
                            activePosterSnapshot != null && !settingsOpen && !speedUnitsOpen -> {
                                TextButton(
                                    onClick = { activePosterSnapshot = null },
                                    modifier = Modifier.testTag("poster_cancel_button"),
                                ) {
                                    Text(stringResource(R.string.cancel))
                                }
                            }
                            !subpageOpen -> {
                                if (selectedTab == HomeTab.STATISTICS) {
                                    IconButton(
                                        onClick = {
                                            if (activePosterSnapshot == null) {
                                                availableStatisticsPoster?.let { activePosterSnapshot = it }
                                            }
                                        },
                                        enabled = availableStatisticsPoster != null,
                                        modifier = Modifier.testTag("statistics_share_button"),
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.share,
                                            contentDescription = stringResource(R.string.poster_share_action),
                                        )
                                    }
                                }
                                IconButton(onClick = {
                                    settingsOpen = true
                                    speedUnitsOpen = false
                                }) {
                                    Icon(AppIcons.settings, contentDescription = stringResource(R.string.settings))
                                }
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (!subpageOpen && !fullscreenActive) {
                BottomDockBar(
                    selectedTab = selectedTab,
                    onSelectTab = { tab ->
                        if (tab != selectedTab) mapFullscreen = false
                        selectedTab = tab
                    },
                    recordingState = liveState,
                    canStart = canStart,
                    onStart = startRecording,
                    onCommand = submitCommand,
                )
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            ResidentLiveMapPrewarmer(
                consent = mapConsent,
                defaultZoom = defaultLiveMapZoom(mode),
                initialPosition = prewarmPosition,
                activeLiveMapVisible = liveMapVisible,
                modifier = Modifier.fillMaxSize(),
            )
            val journeyId = openJourneyId
            val posterSnapshot = activePosterSnapshot
            when {
                speedUnitsOpen -> SpeedUnitsScreen(speedUnitPreferences)
                settingsOpen -> SettingsScreen(
                    live = live,
                    mapConsent = mapConsent,
                    appearancePreferences = appearancePreferences,
                    onOpenSpeedUnits = { speedUnitsOpen = true },
                    onHistoryCleared = {
                        openJourneyId = null
                        activePosterSnapshot = null
                        availableStatisticsPoster = null
                    },
                )
                posterSnapshot != null -> StatisticsPosterPreviewScreen(
                    snapshot = posterSnapshot,
                    live = live,
                    onSnapshotUpdated = { updated ->
                        if (activePosterSnapshot != null) activePosterSnapshot = updated
                    },
                )
                journeyId != null -> JourneyDetailScreen(
                    live = live,
                    id = journeyId,
                    mapConsent = mapConsent,
                    speedUnitPreferences = speedUnitPreferences,
                    onClose = { openJourneyId = null },
                )
                selectedTab == HomeTab.LIVE -> tabState.SaveableStateProvider(HomeTab.LIVE.name) {
                    LiveScreen(
                        activity = activity,
                        live = live,
                        state = liveState,
                        device = device,
                        onDeviceChanged = { device = activity.locationSettings() },
                        mode = mode,
                        subtypeId = subtypeId,
                        onModeChanged = { newMode ->
                            mode = newMode
                            subtypeId = transportOptions.getValue(newMode).first().id
                            livePreferences.saveSelection(mode, subtypeId)
                        },
                        onSubtypeChanged = { newSubtype ->
                            subtypeId = newSubtype
                            livePreferences.saveSelection(mode, subtypeId)
                        },
                        mapConsent = mapConsent,
                        speedUnitPreferences = speedUnitPreferences,
                        viewMode = liveViewMode,
                        mapFullscreen = fullscreenActive,
                        onMapFullscreenChanged = { mapFullscreen = it },
                        onStartRecording = startRecording,
                        onRecordingCommand = submitCommand,
                        onOpenJourney = { openJourneyId = it },
                    )
                }
                selectedTab == HomeTab.JOURNEYS -> tabState.SaveableStateProvider(HomeTab.JOURNEYS.name) {
                    JourneysScreen(
                        live = live,
                        speedUnitPreferences = speedUnitPreferences,
                        onSelect = { openJourneyId = it },
                        onGoLive = { selectedTab = HomeTab.LIVE },
                    )
                }
                selectedTab == HomeTab.ATLAS -> tabState.SaveableStateProvider(HomeTab.ATLAS.name) {
                    AtlasScreen(
                        live = live,
                        consent = mapConsent,
                        speedUnitPreferences = speedUnitPreferences,
                        onOpenJourney = { openJourneyId = it },
                        fullscreen = fullscreenActive,
                        onFullscreenChanged = { mapFullscreen = it },
                    )
                }
                else -> tabState.SaveableStateProvider(HomeTab.STATISTICS.name) {
                    StatisticsScreen(
                        live = live,
                        speedUnitPreferences = speedUnitPreferences,
                        onOpenJourney = { openJourneyId = it },
                        onGoLive = { selectedTab = HomeTab.LIVE },
                        onPosterSnapshotChanged = { availableStatisticsPoster = it },
                    )
                }
            }
        }
    }

    if (confirmStop) {
        ConfirmStopDialog(
            onDismiss = { confirmStop = false },
            onConfirm = {
                confirmStop = false
                liveState.requestedJourneyId?.let { live.command(it, LiveCommand.STOP) }
            },
        )
    }
    }
}

/**
 * Five-slot bottom bar: Live and Atlas on the left, dynamic Play / Pause+Stop recording controls
 * centered, and Journeys and Statistics on the right.
 */
@Composable
internal fun BottomDockBar(
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    recordingState: LiveRecordingState,
    canStart: Boolean,
    onStart: () -> Unit,
    onCommand: (LiveCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dualControls = recordingState.occupied &&
        (recordingState.snapshot.phase == RecordingPhase.RECORDING ||
            recordingState.snapshot.phase == RecordingPhase.PAUSED)
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                val centerReserved = if (dualControls) 104.dp else 64.dp
                val slotWidth = (maxWidth - centerReserved) / 4
                val showLabels = slotWidth / LocalDensity.current.fontScale >= 58.dp
                Row(
                    modifier = Modifier.fillMaxSize().selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DockTabItem(
                        tab = HomeTab.LIVE,
                        selected = selectedTab == HomeTab.LIVE,
                        showLabel = showLabels,
                        onClick = { onSelectTab(HomeTab.LIVE) },
                        modifier = Modifier.weight(1f),
                    )
                    DockTabItem(
                        tab = HomeTab.ATLAS,
                        selected = selectedTab == HomeTab.ATLAS,
                        showLabel = showLabels,
                        onClick = { onSelectTab(HomeTab.ATLAS) },
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier.padding(horizontal = 4.dp).animateContentSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CenterRecordingDock(
                            state = recordingState,
                            canStart = canStart,
                            onStart = onStart,
                            onCommand = onCommand,
                        )
                    }
                    DockTabItem(
                        tab = HomeTab.JOURNEYS,
                        selected = selectedTab == HomeTab.JOURNEYS,
                        showLabel = showLabels,
                        onClick = { onSelectTab(HomeTab.JOURNEYS) },
                        modifier = Modifier.weight(1f),
                    )
                    DockTabItem(
                        tab = HomeTab.STATISTICS,
                        selected = selectedTab == HomeTab.STATISTICS,
                        showLabel = showLabels,
                        onClick = { onSelectTab(HomeTab.STATISTICS) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DockTabItem(
    tab: HomeTab,
    selected: Boolean,
    showLabel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(tab.label)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .semantics { if (!showLabel) contentDescription = label }
            .testTag(tab.tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) scheme.secondaryContainer else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = tab.icon(),
                contentDescription = null,
                modifier = Modifier.size(21.dp),
                tint = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
            )
        }
        if (showLabel) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CenterRecordingDock(
    state: LiveRecordingState,
    canStart: Boolean,
    onStart: () -> Unit,
    onCommand: (LiveCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    if (!state.occupied) {
        Surface(
            onClick = onStart,
            enabled = canStart,
            modifier = modifier.size(52.dp).testTag("recording_start"),
            shape = CircleShape,
            color = if (canStart) scheme.primary else scheme.surfaceContainerHighest,
            contentColor = if (canStart) scheme.onPrimary else scheme.onSurfaceVariant.copy(alpha = 0.45f),
            shadowElevation = if (canStart) 2.dp else 0.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = AppIcons.play,
                    contentDescription = stringResource(R.string.recording_start),
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        return
    }

    val phase = state.snapshot.phase
    val pending = state.pendingCommand
    val stopEnabled = pending != LiveCommand.STOP
    val stopDescription = stringResource(if (pending == LiveCommand.STOP) R.string.recording_saving else R.string.recording_stop)

    if (phase == RecordingPhase.RECORDING || phase == RecordingPhase.PAUSED) {
        val paused = phase == RecordingPhase.PAUSED
        Surface(
            modifier = modifier.testTag("recording_active_dock"),
            shape = CircleShape,
            color = scheme.surfaceContainerHighest,
            border = BorderStroke(1.dp, scheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = { onCommand(if (paused) LiveCommand.RESUME else LiveCommand.PAUSE) },
                    enabled = pending == null,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag(if (paused) "recording_resume" else "recording_pause"),
                    shape = CircleShape,
                    color = scheme.primary,
                    contentColor = scheme.onPrimary,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (paused) AppIcons.play else AppIcons.pause,
                            contentDescription = stringResource(if (paused) R.string.recording_resume else R.string.recording_pause),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Surface(
                    onClick = { onCommand(LiveCommand.STOP) },
                    enabled = stopEnabled,
                    modifier = Modifier.size(44.dp).testTag("recording_stop"),
                    shape = CircleShape,
                    color = scheme.errorContainer,
                    contentColor = scheme.onErrorContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.stop,
                            contentDescription = stopDescription,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    } else {
        Surface(
            onClick = { onCommand(LiveCommand.STOP) },
            enabled = stopEnabled,
            modifier = modifier.size(52.dp).testTag("recording_stop"),
            shape = CircleShape,
            color = scheme.errorContainer,
            contentColor = scheme.onErrorContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = AppIcons.stop,
                    contentDescription = stopDescription,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

private fun HomeTab.icon() = when (this) {
    HomeTab.LIVE -> AppIcons.live
    HomeTab.ATLAS -> AppIcons.atlas
    HomeTab.JOURNEYS -> AppIcons.journeys
    HomeTab.STATISTICS -> AppIcons.statistics
}
