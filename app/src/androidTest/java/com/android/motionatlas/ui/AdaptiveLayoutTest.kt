package com.android.motionatlas.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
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
import com.android.motionatlas.domain.JourneyMetrics
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.map.MapConsent
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.tracking.LiveRecordingState
import com.android.motionatlas.tracking.LocationAccess
import com.android.motionatlas.tracking.RecordingPhase
import com.android.motionatlas.tracking.RecordingSnapshot
import com.android.motionatlas.ui.theme.MotionAtlasTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import kotlin.math.abs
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
    fun bottomDockKeepsTabsAndDynamicRecordingControlsAccessibleAtLargeFonts() {
        compose.setContent {
            MotionAtlasTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                    Column(Modifier.width(320.dp)) {
                        BottomDockBar(
                            selectedTab = HomeTab.LIVE,
                            onSelectTab = {},
                            recordingState = LiveRecordingState(
                                occupied = true,
                                snapshot = RecordingSnapshot(phase = RecordingPhase.RECORDING),
                            ),
                            canStart = false,
                            onStart = {},
                            onCommand = {},
                        )
                    }
                }
            }
        }

        val live = compose.onNodeWithTag("tab_live").assertIsDisplayed().getUnclippedBoundsInRoot()
        val pause = compose.onNodeWithTag("recording_pause").assertIsDisplayed().getUnclippedBoundsInRoot()
        val stop = compose.onNodeWithTag("recording_stop").assertIsDisplayed().getUnclippedBoundsInRoot()
        val stats = compose.onNodeWithTag("tab_statistics").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Pause should sit left of Stop: $pause / $stop", stop.left >= pause.right)
        assertTrue("Dock controls should stay centered between tabs: $live / $pause / $stats", pause.left >= live.right && stats.left >= stop.right)
    }

    @Test
    fun centerRecordingDockSwitchesBetweenPlayPauseResumeAndStop() {
        val state = mutableStateOf(LiveRecordingState(occupied = false))
        compose.setContent {
            MotionAtlasTheme {
                Column(Modifier.width(360.dp)) {
                    BottomDockBar(
                        selectedTab = HomeTab.ATLAS,
                        onSelectTab = {},
                        recordingState = state.value,
                        canStart = true,
                        onStart = {},
                        onCommand = {},
                    )
                }
            }
        }

        compose.onNodeWithTag("recording_start").assertIsDisplayed()
        compose.onNodeWithTag("recording_stop").assertDoesNotExist()

        compose.runOnUiThread {
            state.value = LiveRecordingState(occupied = true, snapshot = RecordingSnapshot(phase = RecordingPhase.RECORDING))
        }
        compose.onNodeWithTag("recording_pause").assertIsDisplayed()
        compose.onNodeWithTag("recording_stop").assertIsDisplayed()

        compose.runOnUiThread {
            state.value = LiveRecordingState(occupied = true, snapshot = RecordingSnapshot(phase = RecordingPhase.PAUSED))
        }
        compose.onNodeWithTag("recording_resume").assertIsDisplayed()
        compose.onNodeWithTag("recording_stop").assertIsDisplayed()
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

    @Test
    fun liveDataDashboardShowsTelemetryWhenFreshAndHidesWhenStaleOrDisabled() {
        val fix = LocationSample(
            utcTimeMillis = 1_000,
            elapsedRealtimeNanos = 0,
            latitudeDegrees = 31.38524,
            longitudeDegrees = 120.95162,
            horizontalAccuracyMeters = 4.0,
            speedMetersPerSecond = 10.0,
            speedAccuracyMetersPerSecond = 0.5,
            courseDegrees = 90.0,
            altitude = Altitude(42.0, AltitudeDatum.WGS84_ELLIPSOID),
        )
        val now = mutableStateOf(0L)
        compose.setContent {
            MotionAtlasTheme {
                Column(Modifier.width(360.dp)) {
                    LiveDataDashboard(
                        mode = TransportMode.ROAD,
                        subtypeId = "car",
                        device = DeviceLocationSettings(LocationAccess.PRECISE, providerEnabled = true, notificationsEnabled = true),
                        fix = fix,
                        speed = fix.speedMetersPerSecond,
                        acceleration = 1.5,
                        accepted = true,
                        now = now.value,
                        unit = SpeedUnit.KMH,
                    )
                }
            }
        }

        compose.onNodeWithTag("live_data_speed_value").assertIsDisplayed().assertTextEquals("36")
        compose.onNodeWithTag("live_data_course_value").assertIsDisplayed().assertTextEquals("90° E")
        compose.onNodeWithTag("live_data_altitude_value").assertIsDisplayed().assertTextEquals("42 m")
        compose.onNodeWithTag("live_data_acceleration_value").assertIsDisplayed().assertTextEquals("+1.5 m/s²")
        compose.onNodeWithTag("live_data_latitude_value").assertIsDisplayed().assertTextEquals("31.38524° N")
        compose.onNodeWithTag("live_data_longitude_value").assertIsDisplayed().assertTextEquals("120.95162° E")

        val courseBounds = compose.onNodeWithTag("live_data_course_card").getUnclippedBoundsInRoot()
        val altitudeBounds = compose.onNodeWithTag("live_data_altitude_card").getUnclippedBoundsInRoot()
        val accelBounds = compose.onNodeWithTag("live_data_acceleration_card").getUnclippedBoundsInRoot()
        val accuracyBounds = compose.onNodeWithTag("live_data_accuracy_card").getUnclippedBoundsInRoot()
        assertEquals(
            "Course and altitude cards must match in height",
            (courseBounds.bottom - courseBounds.top).value,
            (altitudeBounds.bottom - altitudeBounds.top).value,
            1f,
        )
        assertTrue(
            "Acceleration and accuracy cards must match in height: $accelBounds / $accuracyBounds",
            abs((accelBounds.bottom - accelBounds.top).value - (accuracyBounds.bottom - accuracyBounds.top).value) <= 1f,
        )

        compose.runOnUiThread { now.value = FIX_GAP_NANOS + 1 }
        compose.onNodeWithTag("live_data_speed_value").assertTextEquals("—")
        compose.onNodeWithTag("live_data_course_value").assertTextEquals("—")
        compose.onNodeWithTag("live_data_altitude_value").assertTextEquals("—")
        compose.onNodeWithTag("live_data_acceleration_value").assertTextEquals("—")
        compose.onNodeWithTag("live_data_latitude_value").assertTextEquals("—")
        compose.onNodeWithTag("live_data_longitude_value").assertTextEquals("—")
    }

    @Test
    fun liveMapTelemetryCardShowsSpeedAltitudeAndRecordingTotalsWithoutDirection() {
        val fix = LocationSample(
            utcTimeMillis = 1_000,
            elapsedRealtimeNanos = 0,
            latitudeDegrees = 31.38524,
            longitudeDegrees = 120.95162,
            horizontalAccuracyMeters = 4.0,
            speedMetersPerSecond = 25.0,
            courseDegrees = 180.0,
            altitude = Altitude(18.0, AltitudeDatum.WGS84_ELLIPSOID),
        )
        val recording = LiveRecordingState(
            occupied = true,
            snapshot = RecordingSnapshot(
                phase = RecordingPhase.PAUSED,
                metrics = JourneyMetrics(
                    mode = TransportMode.RAIL,
                    acceptedPoints = 20,
                    segmentCount = 1,
                    recordedDurationNanos = 125_000_000_000L,
                    observedDurationNanos = 125_000_000_000L,
                    measuredDistanceMeters = 3_450.0,
                    maxSpeedMetersPerSecond = 30.0,
                ),
            ),
        )
        compose.setContent {
            MotionAtlasTheme {
                Column(Modifier.width(360.dp)) {
                    LiveMapTelemetryCard(
                        mode = TransportMode.RAIL,
                        state = recording,
                        device = DeviceLocationSettings(LocationAccess.PRECISE, providerEnabled = true, notificationsEnabled = true),
                        fix = fix,
                        speed = fix.speedMetersPerSecond,
                        accepted = true,
                        now = 0L,
                        unit = SpeedUnit.KMH,
                    )
                }
            }
        }

        val speed = compose.onNodeWithTag("live_map_speed_value").assertIsDisplayed().getUnclippedBoundsInRoot()
        val altitude = compose.onNodeWithTag("live_map_altitude_value").assertIsDisplayed().getUnclippedBoundsInRoot()
        compose.onNodeWithTag("live_map_distance_value").assertIsDisplayed().assertTextEquals("3.45 km")
        compose.onNodeWithTag("live_map_duration_value").assertIsDisplayed().assertTextEquals("0:02:05")
        compose.onNodeWithText("Direction of travel").assertDoesNotExist()
        compose.onNodeWithText("180° S").assertDoesNotExist()
        assertTrue("Altitude should stack below Speed: $speed / $altitude", altitude.top >= speed.bottom)
        val card = compose.onNodeWithTag("live_map_telemetry_card").getUnclippedBoundsInRoot()
        assertTrue("Top-left vertical telemetry card should stay narrow: $card", (card.right - card.left) <= 160.dp)
    }

    @Test
    fun liveMapRecordingStatusBadgesFitOnOneRowAtPhoneWidth() {
        val fix = LocationSample(
            utcTimeMillis = 1_000,
            elapsedRealtimeNanos = 0L,
            latitudeDegrees = 31.23,
            longitudeDegrees = 121.42,
            horizontalAccuracyMeters = 10.0,
            speedMetersPerSecond = 20.0,
        )
        val recording = LiveRecordingState(
            occupied = true,
            snapshot = RecordingSnapshot(phase = RecordingPhase.RECORDING),
        )
        val highSpeedRail = transportOptions.getValue(TransportMode.RAIL).first { it.id == "high_speed_rail" }
        compose.setContent {
            MotionAtlasTheme {
                Row(
                    modifier = Modifier.width(336.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ActiveModeBadge(TransportMode.RAIL, highSpeedRail.id, highSpeedRail.label)
                    SessionStatusBadge(recording, Modifier.testTag("live_session_status"), compact = true)
                    GpsStatusBadge(
                        DeviceLocationSettings(LocationAccess.PRECISE, providerEnabled = true, notificationsEnabled = true),
                        fix = fix,
                        accepted = true,
                        now = 0L,
                        modifier = Modifier.testTag("live_gps_status"),
                        compact = true,
                    )
                }
            }
        }

        val mode = compose.onNodeWithTag("live_active_mode").assertIsDisplayed().getUnclippedBoundsInRoot()
        val session = compose.onNodeWithTag("live_session_status").assertIsDisplayed().getUnclippedBoundsInRoot()
        val gps = compose.onNodeWithTag("live_gps_status").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Session badge should sit to the right of mode badge: $mode / $session", session.left >= mode.right)
        assertTrue("GPS badge should sit to the right of session badge: $session / $gps", gps.left >= session.right)
        assertTrue("All three badges should fit within 336 dp: $gps", gps.right <= 336.dp)
    }

    private data class ReadingScenario(
        val fix: LocationSample,
        val accepted: Boolean,
        val now: Long,
        val providerEnabled: Boolean,
    )
}
