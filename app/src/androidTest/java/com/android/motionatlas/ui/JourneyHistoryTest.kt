package com.android.motionatlas.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyPage
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.ui.theme.MotionAtlasTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JourneyHistoryTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun emptyHistoryOffersAnActionToOpenLive() {
        var openedLive = false
        compose.setContent {
            MotionAtlasTheme {
                JourneyHistoryContent(
                    result = Result.success(JourneyPage(emptyList(), hasMore = false)),
                    onSelect = {},
                    onGoLive = { openedLive = true },
                    onRetry = {},
                )
            }
        }

        compose.onNodeWithText("Go to Live").performClick()
        compose.runOnIdle { assertTrue(openedLive) }
    }

    @Test
    fun singleFixIsUnavailableAndAnObservedZeroIsDisplayed() {
        val journey = mutableStateOf(
            JourneyEntity(
                id = "synthetic-walk",
                modeId = "road",
                subtypeId = "walk",
                source = JourneySource.LIVE,
                startedAtUtcMillis = 1_000,
                checkpointAtUtcMillis = 2_000,
                status = JourneyStatus.SAVED,
                endedAtUtcMillis = 2_000,
                acceptedPoints = 1,
                segmentCount = 1,
                recordedDurationNanos = 1_000_000_000,
                measuredDistanceMeters = 0.0,
            ),
        )
        compose.setContent {
            MotionAtlasTheme {
                JourneyHistoryContent(
                    result = Result.success(JourneyPage(listOf(journey.value), hasMore = false)),
                    onSelect = {},
                    onGoLive = {},
                    onRetry = {},
                )
            }
        }

        compose.onNodeWithText("Unavailable").assertExists()
        compose.onNodeWithText("0 m").assertDoesNotExist()

        compose.runOnUiThread {
            journey.value = journey.value.copy(acceptedPoints = 2, observedDurationNanos = 1_000_000_000)
        }
        compose.onNodeWithText("0 m").assertExists()
        compose.onNodeWithText("Unavailable").assertDoesNotExist()
    }

    @Test
    fun filteredEmptyHistoryOffersToClearFilters() {
        var cleared = false
        compose.setContent {
            MotionAtlasTheme {
                JourneyHistoryContent(
                    result = Result.success(JourneyPage(emptyList(), hasMore = false)),
                    onSelect = {},
                    onGoLive = {},
                    onRetry = {},
                    filtered = true,
                    onClearFilters = { cleared = true },
                )
            }
        }

        compose.onNodeWithText("Clear filters").performClick()
        compose.runOnIdle { assertTrue(cleared) }
    }

    @Test
    fun longJourneysShowKilometresAndOlderPagesCanBeRequested() {
        var requested = false
        val journey = JourneyEntity(
            id = "synthetic-rail",
            modeId = "rail",
            subtypeId = "high_speed_rail",
            source = JourneySource.LIVE,
            startedAtUtcMillis = 1_000,
            checkpointAtUtcMillis = 2_000,
            status = JourneyStatus.SAVED,
            endedAtUtcMillis = 2_000,
            acceptedPoints = 100,
            segmentCount = 1,
            recordedDurationNanos = 3_600_000_000_000,
            observedDurationNanos = 3_600_000_000_000,
            measuredDistanceMeters = 300_000.0,
        )
        compose.setContent {
            MotionAtlasTheme {
                JourneyHistoryContent(
                    result = Result.success(JourneyPage(listOf(journey), hasMore = true)),
                    onSelect = {},
                    onGoLive = {},
                    onRetry = {},
                    onShowMore = { requested = true },
                )
            }
        }

        compose.onNodeWithText("300 km").assertExists()
        compose.onNodeWithText("300000 m").assertDoesNotExist()
        compose.onNodeWithTag("journeys_show_more").performClick()
        compose.runOnIdle { assertTrue(requested) }
    }

    @Test
    fun historyRowsDisplayDistinctAndMatchingPlacesCleanly() {
        val intercity = JourneyEntity(
            id = "intercity",
            modeId = "rail",
            subtypeId = "high_speed_rail",
            source = JourneySource.LIVE,
            startedAtUtcMillis = 2_000,
            checkpointAtUtcMillis = 3_000,
            status = JourneyStatus.SAVED,
            endedAtUtcMillis = 3_000,
            acceptedPoints = 20,
            segmentCount = 1,
            recordedDurationNanos = 1_000_000_000,
            observedDurationNanos = 1_000_000_000,
            measuredDistanceMeters = 50_000.0,
            startPlace = "Kunshan, Jiangsu, China",
            endPlace = "Shanghai, China",
        )
        val local = intercity.copy(
            id = "local",
            startedAtUtcMillis = 1_000,
            startPlace = "Los Angeles, CA, US",
            endPlace = "Los Angeles, CA, US",
        )
        compose.setContent {
            MotionAtlasTheme {
                JourneyHistoryContent(
                    result = Result.success(JourneyPage(listOf(intercity, local), hasMore = false)),
                    onSelect = {},
                    onGoLive = {},
                    onRetry = {},
                )
            }
        }

        compose.onNodeWithText("Kunshan, Jiangsu, China → Shanghai, China").assertExists()
        compose.onNodeWithText("Los Angeles, CA, US").assertExists()
        compose.onNodeWithText("Los Angeles, CA, US → Los Angeles, CA, US").assertDoesNotExist()
    }
}
