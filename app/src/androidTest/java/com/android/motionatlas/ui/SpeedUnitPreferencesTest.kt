package com.android.motionatlas.ui

import android.content.Context
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.ui.theme.MotionAtlasTheme
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpeedUnitPreferencesTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val preferenceName = "speed-unit-test-${UUID.randomUUID()}"
    private lateinit var preferences: SpeedUnitPreferences

    @Before
    fun setUp() {
        context.getSharedPreferences(preferenceName, Context.MODE_PRIVATE).edit().clear().commit()
        preferences = SpeedUnitPreferences(context, preferenceName)
    }

    @After
    fun tearDown() {
        context.getSharedPreferences(preferenceName, Context.MODE_PRIVATE).edit().clear().commit()
        context.deleteSharedPreferences(preferenceName)
    }

    @Test
    fun defaultsAndEditsAreIndependentPerSubtype() {
        assertEquals(SpeedUnit.KMH, preferences.unitFor(TransportMode.ROAD, "walk"))
        assertEquals(SpeedUnit.KN, preferences.unitFor(TransportMode.WATER, "ferry"))

        preferences.setUnit(TransportMode.ROAD, "walk", SpeedUnit.MS)
        preferences.setUnit(TransportMode.WATER, "ferry", SpeedUnit.MPH)

        assertEquals(SpeedUnit.MS, preferences.unitFor(TransportMode.ROAD, "walk"))
        assertEquals(SpeedUnit.KMH, preferences.unitFor(TransportMode.ROAD, "car"))
        assertEquals(SpeedUnit.MPH, preferences.unitFor(TransportMode.WATER, "ferry"))
        assertEquals(SpeedUnit.KN, preferences.unitFor(TransportMode.WATER, "boat"))
        assertEquals(SpeedUnit.MS, preferences.units.value["speed_unit.road.walk"])
    }

    @Test
    fun choosingAUnitUpdatesOnlyThatSubtypeOnTheCurrentPage() {
        compose.setContent { MotionAtlasTheme { SpeedUnitsScreen(preferences) } }

        compose.onNodeWithTag("unit_road_walk").assertTextEquals("km/h").performClick()
        compose.onNodeWithText("m/s").performClick()

        compose.onNodeWithTag("unit_road_walk").assertTextEquals("m/s")
        compose.onNodeWithTag("unit_road_car").assertTextEquals("km/h")
    }

    @Test
    fun recreatedWrapperRestoresEditedValues() {
        preferences.setUnit(TransportMode.ROAD, "walk", SpeedUnit.MS)
        preferences.setUnit(TransportMode.WATER, "ferry", SpeedUnit.MPH)

        val restored = SpeedUnitPreferences(context, preferenceName)

        assertEquals(SpeedUnit.MS, restored.unitFor(TransportMode.ROAD, "walk"))
        assertEquals(SpeedUnit.MPH, restored.unitFor(TransportMode.WATER, "ferry"))
        assertEquals(SpeedUnit.KMH, restored.unitFor(TransportMode.ROAD, "car"))
        assertEquals(SpeedUnit.KN, restored.unitFor(TransportMode.WATER, "boat"))
    }
}
