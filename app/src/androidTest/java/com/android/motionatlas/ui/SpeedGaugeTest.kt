package com.android.motionatlas.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.ui.theme.MotionAtlasTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpeedGaugeTest {
    @get:Rule
    val compose = createComposeRule()

    private val car = transportOptions.getValue(TransportMode.ROAD).single { it.id == "car" }.gaugeScale
    private val ferry = transportOptions.getValue(TransportMode.WATER).single { it.id == "ferry" }.gaugeScale

    @Test
    fun aboveScaleKeepsTheActualReadingVisible() {
        compose.setContent {
            MotionAtlasTheme {
                SpeedGauge(300.0 / 3.6, car, SpeedUnit.KMH)
            }
        }

        compose.onNodeWithTag("speed_gauge_value", useUnmergedTree = true).assertTextEquals("300")
        compose.onNodeWithText("km/h", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Above scale", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Speed 300 km/h. Above scale. Scale 0 to 240 km/h.").assertExists()
    }

    @Test
    fun unavailableReadingDoesNotBecomeAZeroMeasurement() {
        compose.setContent {
            MotionAtlasTheme {
                SpeedGauge(null, car, SpeedUnit.KMH)
            }
        }

        compose.onNodeWithTag("speed_gauge_value", useUnmergedTree = true).assertTextEquals("—")
        compose.onNodeWithText("Speed unavailable", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Speed unavailable. Scale 0 to 240 km/h.").assertExists()
    }

    @Test
    fun waterCanRenderItsSelectedKnotUnit() {
        compose.setContent {
            MotionAtlasTheme {
                SpeedGauge(10.0, ferry, SpeedUnit.KN)
            }
        }

        compose.onNodeWithTag("speed_gauge_value", useUnmergedTree = true).assertTextEquals("19.4")
        compose.onNodeWithText("kn", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Speed 19.4 kn. Scale 0 to 40 kn.").assertExists()
    }

    @Test
    fun equivalentCarReadingsExposeEquivalentScaleDescriptions() {
        val expected = mapOf(
            SpeedUnit.KMH to ("120" to "240"),
            SpeedUnit.MS to ("33.3" to "66.7"),
            SpeedUnit.MPH to ("74.6" to "149.1"),
            SpeedUnit.KN to ("64.8" to "129.6"),
        )
        val selectedUnit = mutableStateOf(SpeedUnit.KMH)
        compose.setContent {
            MotionAtlasTheme {
                SpeedGauge(120.0 / 3.6, car, selectedUnit.value)
            }
        }
        expected.forEach { (unit, labels) ->
            compose.runOnUiThread { selectedUnit.value = unit }
            compose.onNodeWithTag("speed_gauge_value", useUnmergedTree = true).assertTextEquals(labels.first)
            val unitLabel = unitShortLabel(unit)
            compose.onNodeWithContentDescription("Speed ${labels.first} $unitLabel. Scale 0 to ${labels.second} $unitLabel.").assertExists()
        }
    }

    private fun unitShortLabel(unit: SpeedUnit) = when (unit) {
        SpeedUnit.KMH -> "km/h"
        SpeedUnit.MS -> "m/s"
        SpeedUnit.MPH -> "mph"
        SpeedUnit.KN -> "kn"
    }
}
