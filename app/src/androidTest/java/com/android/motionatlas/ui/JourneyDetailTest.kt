package com.android.motionatlas.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyRoute
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.ui.theme.MotionAtlasTheme
import java.text.DateFormat
import java.util.UUID
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JourneyDetailTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val preferenceName = "journey-detail-test-${UUID.randomUUID()}"
    private val preferences = SpeedUnitPreferences(context, preferenceName)

    @After
    fun tearDown() {
        context.deleteSharedPreferences(preferenceName)
    }

    @Test
    fun noFixJourneyDoesNotFabricateZeroMeasurements() {
        renderDetail(journey("road", "walk"))

        compose.onNodeWithText("No usable location fixes").assertExists()
        compose.onNodeWithTag("journey_metric_distance").assertTextEquals("Unavailable")
        compose.onNodeWithTag("journey_metric_top_speed").assertTextEquals("Unavailable")
        compose.onNodeWithText("0 m").assertDoesNotExist()
        compose.onNodeWithText("0 km/h").assertDoesNotExist()
    }

    @Test
    fun waterTopSpeedUpdatesWhenTheSubtypeUnitChanges() {
        renderDetail(
            journey("water", "ferry").copy(
                acceptedPoints = 2,
                segmentCount = 1,
                observedDurationNanos = 1_000_000_000,
                measuredDistanceMeters = 100.0,
                maxSpeedMetersPerSecond = 10.0,
            ),
        )

        compose.onNodeWithTag("journey_metric_top_speed").assertTextEquals("19.4 kn")
        compose.runOnUiThread { preferences.setUnit(TransportMode.WATER, "ferry", SpeedUnit.MPH) }
        compose.onNodeWithTag("journey_metric_top_speed").assertTextEquals("22.4 mph")
    }

    private fun renderDetail(journey: JourneyEntity) {
        compose.setContent {
            MotionAtlasTheme {
                JourneyDetail(
                    route = JourneyRoute(journey, emptyList()),
                    dateFormat = DateFormat.getDateTimeInstance(),
                    mapConsent = MapConsent(enabled = false, setEnabled = {}),
                    speedUnitPreferences = preferences,
                    onEdit = {},
                    onDelete = {},
                )
            }
        }
    }

    private fun journey(mode: String, subtype: String) = JourneyEntity(
        id = UUID.randomUUID().toString(),
        modeId = mode,
        subtypeId = subtype,
        source = JourneySource.LIVE,
        startedAtUtcMillis = 1_000,
        checkpointAtUtcMillis = 1_000,
        status = JourneyStatus.SAVED,
        endedAtUtcMillis = 2_000,
        recordedDurationNanos = 1_000_000_000,
    )
}
