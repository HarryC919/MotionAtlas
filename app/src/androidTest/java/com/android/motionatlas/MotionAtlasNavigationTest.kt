package com.android.motionatlas

import android.content.Context
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.content.edit
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MotionAtlasNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun eachTabBecomesSelected() {
        compose.onNodeWithTag("tab_live").assertIsSelected()

        for (tab in listOf("atlas", "journeys", "statistics", "live")) {
            compose.onNodeWithTag("tab_$tab").performSemanticsAction(SemanticsActions.OnClick)
            compose.onNodeWithTag("tab_$tab").assertIsSelected()
            compose.onNodeWithTag("recording_start").assertIsDisplayed()
        }
    }

    @Test
    fun settingsBackReturnsToPreviouslySelectedTab() {
        compose.onNodeWithTag("tab_atlas").performClick()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()

        pressBack()

        compose.onNodeWithTag("tab_atlas").assertIsSelected()
    }

    @Test
    fun activityRecreationRetainsTheSelectedTab() {
        compose.onNodeWithTag("tab_journeys").performClick()

        compose.activityRule.scenario.recreate()

        compose.onNodeWithTag("tab_journeys").assertIsSelected()
    }

    @Test
    fun atlasFiltersSurviveActivityRecreation() {
        compose.onNodeWithTag("tab_atlas").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("All modes").performClick()
        compose.onNodeWithTag("filter_mode_rail").performClick()
        compose.onNodeWithText("All dates").performClick()
        compose.onNodeWithText("Past 7 days").performClick()

        compose.activityRule.scenario.recreate()

        compose.onNodeWithTag("tab_atlas").assertIsSelected()
        compose.onNodeWithTag("filter_mode").assertIsDisplayed().assertTextEquals("Rail")
        compose.onNodeWithTag("filter_period").assertIsDisplayed().assertTextEquals("Past 7 days")
    }

    @Test
    fun statisticsFiltersSurviveActivityRecreation() {
        compose.onNodeWithTag("tab_statistics").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("All modes").performClick()
        compose.onNodeWithTag("filter_mode_water").performClick()
        compose.onNodeWithText("All dates").performClick()
        compose.onNodeWithText("Past 30 days").performClick()

        compose.activityRule.scenario.recreate()

        compose.onNodeWithTag("tab_statistics").assertIsSelected()
        compose.onNodeWithTag("filter_mode").assertIsDisplayed().assertTextEquals("Water")
        compose.onNodeWithTag("filter_period").assertIsDisplayed().assertTextEquals("Past 30 days")
    }

    @Test
    fun statisticsShareButtonOpensPreviewSurvivesRecreationAndReturns() {
        compose.onNodeWithTag("tab_statistics").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(8_000) {
            compose.onAllNodesWithTag("statistics_share_button")
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .any { !it.config.contains(SemanticsProperties.Disabled) }
        }
        val shareNode = compose.onNodeWithTag("statistics_share_button").assertIsDisplayed().assertIsEnabled()
        val settingsNode = compose.onNodeWithContentDescription("Settings").assertIsDisplayed()
        val shareBounds = shareNode.getUnclippedBoundsInRoot()
        val settingsBounds = settingsNode.getUnclippedBoundsInRoot()
        org.junit.Assert.assertTrue(
            "Share button must sit to the left of Settings",
            shareBounds.right <= settingsBounds.left,
        )

        shareNode.performClick()
        compose.onNodeWithText("Share statistics").assertIsDisplayed()
        compose.waitUntil(8_000) {
            compose.onAllNodesWithTag("poster_preview_image").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("poster_preview_image").assertIsDisplayed()
        compose.onNodeWithTag("poster_calendar_toggle").assertIsOff()
        compose.onNodeWithTag("poster_save_button").assertIsDisplayed()
        compose.onNodeWithTag("poster_share_button").assertIsDisplayed()

        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Share statistics").assertIsDisplayed()
        compose.waitUntil(8_000) {
            compose.onAllNodesWithTag("poster_preview_image").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithTag("poster_cancel_button").performClick()
        compose.onNodeWithTag("tab_statistics").assertIsSelected()
    }

    @Test
    fun liveRetainsTheChosenRailSubtypeAcrossTabs() {
        val preferences = compose.activity.getSharedPreferences("live_selection", Context.MODE_PRIVATE)
        val originalMode = preferences.getString("mode", null)
        val originalSubtype = preferences.getString("subtype", null)
        val originalView = preferences.getString("view_mode", null)
        try {
            selectLiveGauge()
            compose.onNodeWithTag("live_mode_road").performClick()
            compose.onNodeWithTag("live_mode_rail").performClick()
            compose.onNodeWithTag("live_subtype").performClick()
            compose.onNodeWithText("Metro").performClick()
            compose.onNodeWithTag("tab_journeys").performClick()
            compose.onNodeWithTag("tab_live").performClick()
            compose.onNodeWithTag("live_mode_rail").assertIsDisplayed().assertIsSelected()
            compose.onNodeWithTag("live_subtype").assertIsDisplayed().assertTextEquals("Metro")
            compose.onNodeWithTag("recording_start").assertIsDisplayed()
            compose.activityRule.scenario.recreate()
            compose.onNodeWithTag("live_subtype").assertIsDisplayed().assertTextEquals("Metro")
        } finally {
            preferences.edit {
                putString("mode", originalMode)
                putString("subtype", originalSubtype)
                putString("view_mode", originalView)
            }
        }
    }

    @Test
    fun liveViewModeSwitchesFromTitleDropdownAndSurvivesRecreation() {
        val preferences = compose.activity.getSharedPreferences("live_selection", Context.MODE_PRIVATE)
        val originalView = preferences.getString("view_mode", null)
        try {
            selectLiveGauge()
            compose.onNodeWithTag("live_view_picker").assertIsDisplayed()
            compose.onNodeWithText("Live · Gauge").assertIsDisplayed()

            compose.onNodeWithTag("live_view_picker").performClick()
            compose.onNodeWithTag("live_view_data").performClick()
            compose.onNodeWithText("Live · Data").assertIsDisplayed()
            compose.onNodeWithTag("live_data_speed_card").assertIsDisplayed()

            compose.onNodeWithTag("live_view_picker").performClick()
            compose.onNodeWithTag("live_view_map").performClick()
            compose.onNodeWithText("Live · Map").assertIsDisplayed()
            compose.onNodeWithTag("live_map").assertIsDisplayed()
            compose.onNodeWithTag("live_map_telemetry_card").assertIsDisplayed()

            compose.activityRule.scenario.recreate()
            compose.onNodeWithText("Live · Map").assertIsDisplayed()
            compose.onNodeWithTag("live_map").assertIsDisplayed()

            compose.onNodeWithTag("live_map_fullscreen").performClick()
            compose.onNodeWithTag("map_exit_fullscreen").assertIsDisplayed()
            compose.onNodeWithTag("live_map_telemetry_card").assertIsDisplayed()
            compose.onNodeWithTag("recording_start").assertIsDisplayed()
            compose.onNodeWithTag("tab_live").assertDoesNotExist()
            compose.onNodeWithTag("map_exit_fullscreen").performClick()
            compose.onNodeWithTag("tab_live").assertIsDisplayed()

            compose.onNodeWithTag("tab_atlas").performClick()
            compose.onNodeWithTag("atlas_map_fullscreen").performClick()
            compose.onNodeWithTag("map_exit_fullscreen").assertIsDisplayed()
            compose.onNodeWithTag("atlas_map").assertIsDisplayed()
            compose.onNodeWithTag("filter_mode").assertDoesNotExist()
            compose.onNodeWithTag("tab_atlas").assertDoesNotExist()
            compose.onNodeWithTag("map_exit_fullscreen").performClick()
            compose.onNodeWithTag("filter_mode").assertIsDisplayed()
        } finally {
            preferences.edit { putString("view_mode", originalView) }
        }
    }

    @Test
    fun speedUnitsSubpageSurvivesRecreationAndKeepsItsBackStack() {
        compose.onNodeWithTag("tab_statistics").performClick()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Speed units").performClick()

        compose.activityRule.scenario.recreate()

        compose.onNodeWithTag("unit_road_walk").performScrollTo().assertIsDisplayed()
        pressBack()
        compose.onNodeWithText("Journey storage").assertIsDisplayed()
        pressBack()
        compose.onNodeWithTag("tab_statistics").assertIsSelected()
    }

    @Test
    fun debugRailReplayCommitsThroughTheAndroidWorkers() {
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Replay a journey").performScrollTo().performClick()
        compose.waitUntil(12_000) {
            compose.onAllNodesWithText("Rail").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNodeWithText("Rail").performClick()
        compose.waitUntil(12_000) {
            compose.onAllNodesWithText("Simulation complete")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1
        }
        compose.onNodeWithText("6 points, 2 segments").assertIsDisplayed()
        val workers = listOf("motionatlas-acquisition", "motionatlas-processing", "motionatlas-storage")
        val identities = workers.map { worker ->
            compose.onAllNodesWithText(worker, substring = true).onFirst().fetchSemanticsNode()
                .config[SemanticsProperties.Text].single().text
        }
        Log.i("MotionAtlasReplayTest", identities.joinToString(", "))
        pressBack()
        compose.waitUntil(12_000) {
            compose.onAllNodesWithText("Replay a journey")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNodeWithText("Replay a journey").performScrollTo().performClick()
        compose.waitUntil(12_000) {
            compose.onAllNodesWithText("Rail (6 points, 2 segments)")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onAllNodesWithText("Rail (6 points, 2 segments)")[0].performScrollTo().assertIsDisplayed()
        pressBack()
    }

    private fun selectLiveGauge() {
        if (compose.onAllNodesWithText("Live · Gauge").fetchSemanticsNodes().isEmpty()) {
            compose.onNodeWithTag("live_view_picker").performClick()
            compose.onNodeWithTag("live_view_gauge").performClick()
        }
    }
}
