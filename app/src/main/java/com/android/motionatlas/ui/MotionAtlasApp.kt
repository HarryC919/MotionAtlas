package com.android.motionatlas.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.edit
import com.android.motionatlas.MotionAtlasApplication
import com.android.motionatlas.R
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.map.revokeAmapConsent
import com.android.motionatlas.tracking.LiveRecording

private enum class HomeTab(@get:StringRes val label: Int, val tag: String) {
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
    // Journey detail is a subpage over whichever tab opened it, so Back returns to that tab.
    var openJourneyId by rememberSaveable { mutableStateOf<String?>(null) }
    val mapPreferences = remember(activity) { activity.getSharedPreferences("map", Context.MODE_PRIVATE) }
    var mapEnabled by remember(mapPreferences) { mutableStateOf(mapPreferences.getBoolean("amap_consent", false)) }
    val mapConsent = MapConsent(mapEnabled) { enabled ->
        mapEnabled = enabled
        mapPreferences.edit { putBoolean("amap_consent", enabled) }
        if (!enabled) revokeAmapConsent(activity)
    }
    val live = remember(activity) { LiveRecording.get(activity) }
    val speedUnitPreferences = remember(activity) {
        (activity.application as MotionAtlasApplication).speedUnitPreferences
    }
    val appearancePreferences = remember(activity) {
        (activity.application as MotionAtlasApplication).appearancePreferences
    }
    val tabState = rememberSaveableStateHolder()

    LaunchedEffect(liveRequest) {
        if (liveRequest > 0) {
            settingsOpen = false
            speedUnitsOpen = false
            openJourneyId = null
            selectedTab = HomeTab.LIVE
        }
    }

    val subpageOpen = settingsOpen || openJourneyId != null
    BackHandler(enabled = subpageOpen || selectedTab != HomeTab.LIVE) {
        when {
            speedUnitsOpen -> speedUnitsOpen = false
            settingsOpen -> settingsOpen = false
            openJourneyId != null -> openJourneyId = null
            else -> selectedTab = HomeTab.LIVE
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val title = when {
                        speedUnitsOpen -> R.string.speed_units
                        settingsOpen -> R.string.settings
                        openJourneyId != null -> R.string.journey_page_title
                        else -> selectedTab.label
                    }
                    Text(stringResource(title))
                },
                navigationIcon = {
                    if (subpageOpen) {
                        IconButton(onClick = {
                            when {
                                speedUnitsOpen -> speedUnitsOpen = false
                                settingsOpen -> settingsOpen = false
                                else -> openJourneyId = null
                            }
                        }) {
                            Icon(AppIcons.back, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    if (!subpageOpen) {
                        IconButton(onClick = {
                            settingsOpen = true
                            speedUnitsOpen = false
                        }) {
                            Icon(AppIcons.settings, contentDescription = stringResource(R.string.settings))
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (!subpageOpen) {
                NavigationBar {
                    for (tab in HomeTab.entries) {
                        NavigationBarItem(
                            selected = tab == selectedTab,
                            onClick = { selectedTab = tab },
                            icon = { Icon(tab.icon(), contentDescription = null) },
                            label = { Text(stringResource(tab.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag(tab.tag),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            val journeyId = openJourneyId
            when {
                speedUnitsOpen -> SpeedUnitsScreen(speedUnitPreferences)
                settingsOpen -> SettingsScreen(
                    live = live,
                    mapConsent = mapConsent,
                    appearancePreferences = appearancePreferences,
                    onOpenSpeedUnits = { speedUnitsOpen = true },
                    onHistoryCleared = { openJourneyId = null },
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
                        speedUnitPreferences = speedUnitPreferences,
                        stopRequested = stopRequested,
                        onStopRequestHandled = onStopRequestHandled,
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
                    AtlasScreen(live, mapConsent, speedUnitPreferences, onOpenJourney = { openJourneyId = it })
                }
                else -> tabState.SaveableStateProvider(HomeTab.STATISTICS.name) {
                    StatisticsScreen(live, speedUnitPreferences, onGoLive = { selectedTab = HomeTab.LIVE })
                }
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
