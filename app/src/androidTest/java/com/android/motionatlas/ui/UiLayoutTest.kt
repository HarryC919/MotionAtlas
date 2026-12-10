package com.android.motionatlas.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.motionatlas.MainActivity
import com.android.motionatlas.MotionAtlasApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UiLayoutTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun allLiveModeLabelsAreFullyVisibleWithoutHorizontalScrolling() = withGaugeView {
        val road = compose.onNodeWithText("Road").getUnclippedBoundsInRoot()
        val waterNode = compose.onNodeWithText("Water").assertIsDisplayed()
        val water = waterNode.getUnclippedBoundsInRoot()

        assertTrue("Water label is clipped: $water", water.right - water.left >= road.right - road.left)
        val density = compose.activity.resources.displayMetrics.density
        val contentRight = compose.activity.resources.displayMetrics.widthPixels / density - 20
        assertTrue("Water label extends beyond the content area: $water", water.right.value <= contentRight)
        compose.onNodeWithTag("live_mode_water").assertIsDisplayed()
    }

    @Test
    fun allFourLiveModesShareOneRowOnAnOrdinaryPhone() = withGaugeView {
        val tops = listOf("road", "rail", "air", "water").map {
            compose.onNodeWithTag("live_mode_$it").assertIsDisplayed().getUnclippedBoundsInRoot().top
        }
        assertTrue("Mode tiles should share one row: $tops", tops.distinct().size == 1)
    }

    private fun withGaugeView(block: () -> Unit) {
        val preferences = compose.activity.getSharedPreferences("live_selection", Context.MODE_PRIVATE)
        val originalView = preferences.getString("view_mode", null)
        try {
            if (compose.onAllNodesWithText("Live · Gauge").fetchSemanticsNodes().isEmpty()) {
                compose.onNodeWithTag("live_view_picker").performClick()
                compose.onNodeWithTag("live_view_gauge").performClick()
            }
            block()
        } finally {
            preferences.edit { putString("view_mode", originalView) }
        }
    }

    @Test
    fun sessionAndGpsStatusShareOneLine() {
        val session = compose.onNodeWithTag("live_session_status").assertIsDisplayed().getUnclippedBoundsInRoot()
        val gps = compose.onNodeWithTag("live_gps_status").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Status badges should share a line: $session / $gps", gps.left >= session.right && gps.top < session.bottom)
    }

    @Test
    fun appearanceSettingOverridesTheSystemThemeAndSystemBars() {
        val preferences = (compose.activity.application as MotionAtlasApplication).appearancePreferences
        val original = preferences.appearance.value
        try {
            compose.runOnUiThread { preferences.setAppearance(Appearance.SYSTEM) }
            compose.onNodeWithContentDescription("Settings").performClick()
            compose.onNodeWithTag("appearance_system").assertIsSelected()

            compose.onNodeWithTag("appearance_dark").performClick().assertIsSelected()
            compose.waitForIdle()
            assertEquals(Appearance.DARK, preferences.appearance.value)
            assertFalse("Dark appearance needs light status bar icons", lightStatusBarIcons())

            compose.onNodeWithTag("appearance_light").performClick().assertIsSelected()
            compose.waitForIdle()
            assertTrue("Light appearance needs dark status bar icons", lightStatusBarIcons())
        } finally {
            compose.runOnUiThread { preferences.setAppearance(original) }
        }
    }

    private fun lightStatusBarIcons(): Boolean {
        var light = false
        compose.runOnUiThread {
            val window = compose.activity.window
            light = WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars
        }
        return light
    }

    @Test
    fun speedUnitLabelsRetainReadableWidthBesideSelectors() {
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Speed units").performClick()

        val label = compose.onNodeWithText("Bicycle").getUnclippedBoundsInRoot()
        val selector = compose.onNodeWithTag("unit_road_bicycle").getUnclippedBoundsInRoot()

        assertTrue("Subtype label is too narrow: $label", label.right - label.left >= 80.dp)
        assertTrue("Subtype label overlaps its selector: $label / $selector", label.right <= selector.left)
    }
}
