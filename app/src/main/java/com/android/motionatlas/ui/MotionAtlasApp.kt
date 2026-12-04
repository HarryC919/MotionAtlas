package com.android.motionatlas.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.android.motionatlas.R
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.tracking.LiveRecording

private enum class HomeTab(@get:StringRes val label: Int) {
    LIVE(R.string.tab_live),
    ATLAS(R.string.tab_atlas),
    JOURNEYS(R.string.tab_journeys),
    STATISTICS(R.string.tab_statistics)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MotionAtlasApp(activity: ComponentActivity, liveRequest: Int) {
    var selectedTab by rememberSaveable { mutableStateOf(HomeTab.LIVE) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var selectedJourneyId by rememberSaveable { mutableStateOf<String?>(null) }
    val mapPreferences = remember(activity) { activity.getSharedPreferences("map", Context.MODE_PRIVATE) }
    var mapEnabled by remember(mapPreferences) { mutableStateOf(mapPreferences.getBoolean("amap_consent", false)) }
    val mapConsent = MapConsent(mapEnabled) { enabled ->
        mapEnabled = enabled
        mapPreferences.edit { putBoolean("amap_consent", enabled) }
    }
    val live = remember(activity) { LiveRecording.get(activity) }
    val tabState = rememberSaveableStateHolder()

    LaunchedEffect(liveRequest) {
        if (liveRequest > 0) {
            settingsOpen = false
            selectedTab = HomeTab.LIVE
        }
    }

    BackHandler(enabled = settingsOpen || selectedTab != HomeTab.LIVE) {
        if (settingsOpen) {
            settingsOpen = false
        } else {
            selectedTab = HomeTab.LIVE
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (settingsOpen) R.string.settings else R.string.app_name))
                },
                navigationIcon = {
                    if (settingsOpen) {
                        TextButton(onClick = { settingsOpen = false }) {
                            Text(stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    if (!settingsOpen) {
                        TextButton(onClick = { settingsOpen = true }) {
                            Text(stringResource(R.string.settings))
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (!settingsOpen) {
                PrimaryScrollableTabRow(selectedTabIndex = selectedTab.ordinal, edgePadding = 0.dp) {
                    for (tab in HomeTab.entries) {
                        Tab(
                            selected = tab == selectedTab,
                            onClick = { selectedTab = tab },
                            text = { Text(stringResource(tab.label)) }
                        )
                    }
                }
            }

            when {
                settingsOpen -> SettingsContent()
                selectedTab == HomeTab.LIVE -> tabState.SaveableStateProvider(HomeTab.LIVE.name) { LiveScreen(activity, live) }
                selectedTab == HomeTab.JOURNEYS -> tabState.SaveableStateProvider(HomeTab.JOURNEYS.name) {
                    JourneysScreen(activity, live, selectedJourneyId, onSelect = { selectedJourneyId = it }, mapConsent = mapConsent)
                }
                selectedTab == HomeTab.ATLAS -> tabState.SaveableStateProvider(HomeTab.ATLAS.name) {
                    AtlasScreen(live, mapConsent, onOpenJourney = {
                        selectedJourneyId = it
                        selectedTab = HomeTab.JOURNEYS
                    })
                }
                else -> Placeholder(R.string.statistics_placeholder)
            }
        }
    }
}

@Composable
private fun Placeholder(@StringRes message: Int) {
    Text(
        text = stringResource(message),
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        style = MaterialTheme.typography.bodyLarge,
    )
}
