package com.android.motionatlas.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyRoute
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.data.ProfileSample
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.ui.theme.MotionAtlasTheme
import java.text.DateFormat
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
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
        compose.onNodeWithTag("journey_export_gpx").assertDoesNotExist()
    }

    @Test
    fun profileChartsRespectUnitsAndExportButtonsAppearForRecordedTracks() {
        val samples = listOf(
            ProfileSample(1, 0L, 10.0, 40.0),
            ProfileSample(1, 2_000_000_000L, 80.0, 52.0),
            ProfileSample(2, 10_000_000_000L, 85.0, 48.0),
        )
        renderDetail(
            journey("rail", "high_speed_rail").copy(
                acceptedPoints = 3,
                segmentCount = 2,
                observedDurationNanos = 2_000_000_000,
                measuredDistanceMeters = 1_500.0,
                maxSpeedMetersPerSecond = 85.0,
            ),
            profile = samples,
        )

        compose.onNodeWithTag("journey_speed_chart").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Peak 306 km/h").assertExists()
        compose.onNodeWithTag("journey_altitude_chart").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("40–52 m").assertExists()
        compose.onNodeWithTag("journey_export_gpx").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("journey_export_csv").performScrollTo().assertIsDisplayed()

        compose.runOnUiThread { preferences.setUnit(TransportMode.RAIL, "high_speed_rail", SpeedUnit.MPH) }
        compose.onNodeWithText("Peak 190 mph").assertExists()
        compose.onNodeWithText("131–171 ft").assertExists()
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

    @Test
    fun startAndEndPlacesAppearInDetailAndAreEditableInDialog() {
        val sample = journey("rail", "high_speed_rail").copy(
            acceptedPoints = 4,
            segmentCount = 1,
            startPlace = "Kunshan, Jiangsu, China",
            endPlace = "Shanghai, China",
        )
        renderDetail(sample)

        compose.onNodeWithTag("journey_detail_places").assertTextEquals("Kunshan, Jiangsu, China → Shanghai, China")
        compose.onNodeWithTag("journey_detail_start_place").performScrollTo().assertTextEquals("Start: Kunshan, Jiangsu, China")
        compose.onNodeWithTag("journey_detail_end_place").performScrollTo().assertTextEquals("End: Shanghai, China")
    }

    @Test
    fun editDialogSupportsManualPlaceEditingAndGpsDetection() {
        var saved: JourneyDetailsEdit? = null
        val sample = journey("air", "commercial_flight").copy(
            acceptedPoints = 10,
            segmentCount = 1,
            name = "Transpacific",
            startPlace = "Shanghai, China",
            endPlace = "",
        )
        compose.setContent {
            MotionAtlasTheme {
                EditJourneyDialog(
                    journey = sample,
                    busy = false,
                    failed = false,
                    onDismiss = {},
                    onDetectPlaces = { "Kunshan, Jiangsu, China" to "Los Angeles, CA, US" },
                    onSave = { edit -> saved = edit },
                )
            }
        }

        compose.onNodeWithTag("edit_journey_detect_places").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("edit_journey_end_place").performScrollTo().performTextClearance()
        compose.onNodeWithTag("edit_journey_end_place").performTextInput("San Francisco, CA, US")
        compose.onNodeWithText("Save changes").performClick()

        compose.runOnIdle {
            assertEquals(
                JourneyDetailsEdit(
                    name = "Transpacific",
                    notes = "",
                    startPlace = "Kunshan, Jiangsu, China",
                    endPlace = "San Francisco, CA, US",
                    updateStartPlace = true,
                    updateEndPlace = true,
                ),
                saved,
            )
        }
    }

    @Test
    fun editDialogSyncsLateDetectedPlacesAndKeepsUntouchedPlacesOnNameOnlySave() {
        var saved: JourneyDetailsEdit? = null
        val state = mutableStateOf(
            journey("rail", "high_speed_rail").copy(
                acceptedPoints = 10,
                segmentCount = 1,
                name = null,
                startPlace = null,
                endPlace = null,
            ),
        )
        compose.setContent {
            MotionAtlasTheme {
                EditJourneyDialog(
                    journey = state.value,
                    busy = false,
                    failed = false,
                    onDismiss = {},
                    onSave = { edit -> saved = edit },
                )
            }
        }

        compose.onNodeWithTag("edit_journey_name").performTextInput("Morning express")
        compose.runOnUiThread {
            state.value = state.value.copy(
                startPlace = "Kunshan, Jiangsu, China",
                endPlace = "Shanghai, China",
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("Save changes").performClick()

        compose.runOnIdle {
            assertEquals(
                JourneyDetailsEdit(
                    name = "Morning express",
                    notes = "",
                    startPlace = "Kunshan, Jiangsu, China",
                    endPlace = "Shanghai, China",
                    updateStartPlace = false,
                    updateEndPlace = false,
                ),
                saved,
            )
        }
    }

    private fun renderDetail(journey: JourneyEntity, profile: List<ProfileSample> = emptyList()) {
        compose.setContent {
            MotionAtlasTheme {
                JourneyDetail(
                    route = JourneyRoute(journey, emptyList(), profile),
                    dateFormat = DateFormat.getDateTimeInstance(),
                    mapConsent = MapConsent(enabled = false, setEnabled = {}),
                    speedUnitPreferences = preferences,
                    onEdit = {},
                    onDelete = {},
                    onExportGpx = {},
                    onExportCsv = {},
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
