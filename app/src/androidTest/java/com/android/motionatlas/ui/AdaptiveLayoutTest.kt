package com.android.motionatlas.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.motionatlas.data.AtlasRoutes
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyRoute
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.domain.Altitude
import com.android.motionatlas.domain.AltitudeDatum
import com.android.motionatlas.domain.FIX_GAP_NANOS
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.tracking.LiveRecordingState
import com.android.motionatlas.tracking.LocationAccess
import com.android.motionatlas.tracking.RecordingPhase
import com.android.motionatlas.tracking.RecordingSnapshot
import com.android.motionatlas.ui.theme.MotionAtlasTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AdaptiveLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun staleRejectedAndProviderOffFixesHideAuxiliaryMeasurements() {
        val fix = LocationSample(
            utcTimeMillis = 1_000,
            elapsedRealtimeNanos = 0,
            latitudeDegrees = 0.0,
            longitudeDegrees = 0.0,
            horizontalAccuracyMeters = 3.0,
            speedMetersPerSecond = 4.0,
            courseDegrees = 90.0,
            altitude = Altitude(100.0, AltitudeDatum.WGS84_ELLIPSOID),
        )
        val scenario = mutableStateOf(
            ReadingScenario(fix, accepted = true, now = FIX_GAP_NANOS + 1, providerEnabled = true),
        )
        compose.setContent {
            MotionAtlasTheme {
                val current = scenario.value
                LiveReadings(
                    TransportMode.ROAD,
                    DeviceLocationSettings(LocationAccess.PRECISE, current.providerEnabled, true),
                    current.fix,
                    current.fix.speedMetersPerSecond,
                    current.accepted,
                    current.now,
                    transportOptions.getValue(TransportMode.ROAD).first().gaugeScale,
                    SpeedUnit.KMH,
                )
            }
        }

        repeat(3) { index ->
            compose.runOnUiThread {
                scenario.value = when (index) {
                    0 -> ReadingScenario(fix, accepted = true, now = FIX_GAP_NANOS + 1, providerEnabled = true)
                    1 -> ReadingScenario(fix, accepted = false, now = 0, providerEnabled = true)
                    else -> ReadingScenario(fix, accepted = true, now = 0, providerEnabled = false)
                }
            }
            compose.onNodeWithTag("live_altitude_value").assertIsDisplayed().assertTextEquals("—")
            compose.onNodeWithTag("live_course_value").assertIsDisplayed().assertTextEquals("—")
            compose.onNodeWithText("100 m").assertDoesNotExist()
            compose.onNodeWithText("90° E").assertDoesNotExist()
            compose.onNodeWithTag("speed_gauge_value", useUnmergedTree = true).assertTextEquals("—")
        }
    }

    @Test
    fun approximateStatusReportsWhenCoordinatesAreAvailable() {
        val fix = LocationSample(1_000, 0, 10.0, 20.0, horizontalAccuracyMeters = 50.0)
        val now = mutableStateOf(FIX_GAP_NANOS + 1)
        compose.setContent {
            MotionAtlasTheme {
                LiveReadings(
                    TransportMode.ROAD,
                    DeviceLocationSettings(LocationAccess.APPROXIMATE, providerEnabled = true, notificationsEnabled = true),
                    fix,
                    speed = null,
                    accepted = true,
                    now = now.value,
                    scale = transportOptions.getValue(TransportMode.ROAD).first().gaugeScale,
                    unit = SpeedUnit.KMH,
                )
            }
        }

        compose.onNodeWithText("Finding approximate fix…").assertIsDisplayed()
        compose.runOnUiThread { now.value = 0 }
        compose.onNodeWithText("Approximate location").assertIsDisplayed()
        compose.onNodeWithText("Finding approximate fix…").assertDoesNotExist()
        // Coordinates are never printed on Live, so screenshots and demos do not reveal a position.
        compose.onNodeWithText("10.00", substring = true).assertDoesNotExist()

        compose.runOnUiThread { now.value = FIX_GAP_NANOS }
        compose.onNodeWithText("Finding approximate fix…").assertIsDisplayed()
    }

    @Test
    fun largeFontsKeepStatusAndRecordingActionsReadable() {
        compose.setContent {
            MotionAtlasTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                    Column(Modifier.width(280.dp)) {
                        StatusBadge(
                            "Location accuracy is currently insufficient for a reliable live reading",
                            StatusTone.WARNING,
                        )
                        ContextualActions("Allow precise location access", {}, secondaryLabel = "Open application settings", onSecondary = {})
                    }
                }
            }
        }

        val status = compose.onNodeWithText("Location accuracy is currently insufficient for a reliable live reading")
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Status copy is limited to two lines: $status", status.bottom - status.top > 50.dp)
        compose.onNodeWithText("Allow precise location access").assertIsDisplayed()
        compose.onNodeWithText("Open application settings").assertIsDisplayed()
    }

    @Test
    fun recordingActionsStackForLargeFonts() {
        compose.setContent {
            MotionAtlasTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                    Column(Modifier.width(280.dp)) {
                        RecordingControls(
                            LiveRecordingState(occupied = true, snapshot = RecordingSnapshot(phase = RecordingPhase.RECORDING)),
                            canStart = false,
                            onStart = {},
                            onCommand = {},
                        )
                    }
                }
            }
        }

        val pause = compose.onNodeWithText("Pause").assertIsDisplayed().getUnclippedBoundsInRoot()
        val stop = compose.onNodeWithText("Stop and save").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Recording actions should stack at this width: $pause / $stop", stop.top >= pause.bottom)
    }

    @Test
    fun recordingActionsSitSideBySideOnAnOrdinaryPhone() {
        compose.setContent {
            MotionAtlasTheme {
                Column(Modifier.width(360.dp)) {
                    RecordingControls(
                        LiveRecordingState(occupied = true, snapshot = RecordingSnapshot(phase = RecordingPhase.RECORDING)),
                        canStart = false,
                        onStart = {},
                        onCommand = {},
                    )
                }
            }
        }

        val pause = compose.onNodeWithText("Pause").assertIsDisplayed().getUnclippedBoundsInRoot()
        val stop = compose.onNodeWithText("Stop and save").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Pause and Stop should share a row: $pause / $stop", stop.left >= pause.right && stop.top < pause.bottom)
    }

    @Test
    fun speedReadingFitsANarrowLargeFontWindow() {
        compose.setContent {
            MotionAtlasTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                    Column(Modifier.width(160.dp)) {
                        SpeedGauge(120.0 / 3.6, transportOptions.getValue(TransportMode.ROAD).single { it.id == "car" }.gaugeScale, SpeedUnit.MPH)
                    }
                }
            }
        }

        val value = compose.onNodeWithTag("speed_gauge_value", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("Speed reading is wider than its container: $value", value.right - value.left <= 160.dp)
    }

    @Test
    fun atlasRetainsUsableMapHeightWithRoutesOnAShortLargeFontScreen() {
        val journey = JourneyEntity(
            id = "synthetic-layout-route",
            modeId = "road",
            subtypeId = "walk",
            source = JourneySource.LIVE,
            startedAtUtcMillis = 1_000,
            checkpointAtUtcMillis = 1_000,
            status = JourneyStatus.SAVED,
            endedAtUtcMillis = 2_000,
        )
        compose.setContent {
            MotionAtlasTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                    AtlasContent(
                        result = Result.success(AtlasRoutes(listOf(JourneyRoute(journey, emptyList())), hasMore = false)),
                        consent = MapConsent(enabled = false, setEnabled = {}),
                        onOpenJourney = {},
                        mode = null,
                        period = JourneyPeriod.ALL,
                        onMode = {},
                        onPeriod = {},
                        modifier = Modifier.width(360.dp).height(420.dp),
                    )
                }
            }
        }

        val map = compose.onNodeWithTag("atlas_map").getUnclippedBoundsInRoot()
        assertTrue("Map collapsed under surrounding content: $map", map.bottom - map.top >= 240.dp)
    }

    private data class ReadingScenario(
        val fix: LocationSample,
        val accepted: Boolean,
        val now: Long,
        val providerEnabled: Boolean,
    )
}
