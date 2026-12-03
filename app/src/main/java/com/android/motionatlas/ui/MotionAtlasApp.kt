package com.android.motionatlas.ui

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.motionatlas.R

private enum class HomeTab(
    @get:StringRes val label: Int,
    @get:StringRes val message: Int
) {
    LIVE(R.string.tab_live, R.string.live_placeholder),
    ATLAS(R.string.tab_atlas, R.string.atlas_placeholder),
    JOURNEYS(R.string.tab_journeys, R.string.journeys_placeholder),
    STATISTICS(R.string.tab_statistics, R.string.statistics_placeholder)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MotionAtlasApp() {
    var selectedTab by rememberSaveable { mutableStateOf(HomeTab.LIVE) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }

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

            if (settingsOpen) {
                SettingsContent()
            } else {
                Text(
                    text = stringResource(selectedTab.message),
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}
