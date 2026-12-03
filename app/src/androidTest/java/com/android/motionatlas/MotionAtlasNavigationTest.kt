package com.android.motionatlas

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
}
