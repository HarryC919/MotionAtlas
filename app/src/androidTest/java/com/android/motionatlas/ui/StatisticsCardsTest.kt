package com.android.motionatlas.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.android.motionatlas.data.DayTotals
import com.android.motionatlas.data.JourneyModeTotals
import com.android.motionatlas.data.PassportStamp
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.ui.theme.MotionAtlasTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StatisticsCardsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun emptySelectionShowsZeroButMissingDistanceStaysUnavailable() {
        val rows = mutableStateOf(emptyList<JourneyModeTotals>())
        compose.setContent {
            MotionAtlasTheme {
                StatisticsSummary(rows.value, DistanceUnit.KILOMETER, TransportMode.AIR)
            }
        }
        compose.onNodeWithTag("statistics_total_distance").assertTextEquals("0 m")
        compose.onNodeWithText("0 journeys").assertIsDisplayed()
        compose.onNodeWithText("0:00:00").assertIsDisplayed()
        compose.runOnIdle { rows.value = listOf(JourneyModeTotals("air", 1, null, 1)) }
        compose.onNodeWithTag("statistics_total_distance").assertTextEquals("Unavailable")
        compose.onNodeWithText("1 journey").assertIsDisplayed()
    }

    @Test
    fun stampDetailsDistinguishLockedAndEarnedAndOpenTheEarliestJourney() {
        var opened: String? = null
        val mode = mutableStateOf<TransportMode?>(null)
        compose.setContent {
            MotionAtlasTheme(darkTheme = mode.value == TransportMode.RAIL) {
                Column(Modifier.width(350.dp)) {
                    StatisticsSummary(listOf(JourneyModeTotals("road", 1, 0.0, 0)), DistanceUnit.KILOMETER, mode.value)
                    Passport(listOf(PassportStamp("road", 1, "first", 0)), true, ZoneOffset.UTC) { opened = it }
                }
            }
        }
        TransportMode.entries.forEach { value ->
            compose.runOnIdle { mode.value = value }
            compose.waitForIdle()
        }
        compose.onNodeWithText("Air").performClick()
        compose.onNodeWithText("Save a journey in Air mode to earn this stamp.").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Road").performClick()
        compose.onNodeWithText("View first journey").performClick()
        compose.runOnIdle { assertEquals("first", opened) }
    }

    @Test
    fun daySelectionAnnouncesExactCountsBeyondThreeDots() {
        val today = LocalDate.of(2026, 12, 12)
        val key = today.toEpochDay()
        val selected = mutableStateOf(key - 1)
        compose.setContent {
            MotionAtlasTheme {
                CalendarGrid(YearMonth.from(today), today, setOf(key - 1, key),
                    mapOf(key to DayTotals(5, 102.0)), selected.value) { selected.value = it }
            }
        }
        val date = today.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
        compose.onNodeWithContentDescription("$date · 5 journeys").performClick().assertIsSelected()
        compose.runOnIdle { assertEquals(key, selected.value) }
    }
}
