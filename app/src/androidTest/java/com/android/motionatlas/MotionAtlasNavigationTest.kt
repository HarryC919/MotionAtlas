package com.android.motionatlas

import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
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
        compose.onNodeWithText("Live").assertIsSelected()

        for (tab in listOf("Atlas", "Journeys", "Statistics", "Live")) {
            compose.onNodeWithText(tab).performSemanticsAction(SemanticsActions.OnClick)
            compose.onNodeWithText(tab).assertIsSelected()
        }
    }

    @Test
    fun settingsBackReturnsToPreviouslySelectedTab() {
        compose.onNodeWithText("Atlas").performClick()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Back").assertIsDisplayed()

        pressBack()

        compose.onNodeWithText("Atlas").assertIsSelected()
    }

    @Test
    fun activityRecreationRetainsTheSelectedTab() {
        compose.onNodeWithText("Journeys").performClick()

        compose.activityRule.scenario.recreate()

        compose.onNodeWithText("Journeys").assertIsSelected()
    }

    @Test
    fun atlasFiltersSurviveActivityRecreation() {
        compose.onNodeWithText("Atlas").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("All modes").performClick()
        compose.onNodeWithText("Rail").performClick()
        compose.onNodeWithText("All dates").performClick()
        compose.onNodeWithText("Past 7 days").performClick()

        compose.activityRule.scenario.recreate()

        compose.onNodeWithText("Atlas").assertIsSelected()
        compose.onNodeWithText("Rail").assertIsDisplayed()
        compose.onNodeWithText("Past 7 days").assertIsDisplayed()
    }

    @Test
    fun statisticsFiltersSurviveActivityRecreation() {
        compose.onNodeWithText("Statistics").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("All modes").performClick()
        compose.onNodeWithText("Water").performClick()
        compose.onNodeWithText("All dates").performClick()
        compose.onNodeWithText("Past 30 days").performClick()

        compose.activityRule.scenario.recreate()

        compose.onNodeWithText("Statistics").assertIsSelected()
        compose.onNodeWithText("Water").assertIsDisplayed()
        compose.onNodeWithText("Past 30 days").assertIsDisplayed()
    }

    @Test
    fun liveRetainsTheChosenRailSubtypeAcrossTabs() {
        compose.onNodeWithText("Rail").performClick()
        compose.onNodeWithText("High-speed rail").performClick()
        compose.onNodeWithText("Metro").performClick()
        compose.onNodeWithText("Journeys").performClick()
        compose.onNodeWithText("Live").performClick()
        compose.onNodeWithText("Metro").assertIsDisplayed()
    }

    @Test
    fun debugRailReplayCommitsThroughTheAndroidWorkers() {
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Replay a journey").performClick()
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
            compose.onNodeWithText(worker, substring = true).fetchSemanticsNode()
                .config[SemanticsProperties.Text].single().text
        }
        Log.i("MotionAtlasReplayTest", identities.joinToString(", "))
        pressBack()
        compose.waitUntil(12_000) {
            compose.onAllNodesWithText("Replay a journey")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNodeWithText("Replay a journey").performClick()
        compose.waitUntil(12_000) {
            compose.onAllNodesWithText("Rail (6 points, 2 segments)")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onAllNodesWithText("Rail (6 points, 2 segments)")[0].performScrollTo().assertIsDisplayed()
        pressBack()
    }
}
