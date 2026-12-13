package com.android.motionatlas.ui

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.motionatlas.data.DayTotals
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyModeTotals
import com.android.motionatlas.data.JourneySpan
import com.android.motionatlas.data.PassportStamp
import com.android.motionatlas.data.StatisticsSnapshot
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.ui.theme.DarkColorScheme
import com.android.motionatlas.ui.theme.LightColorScheme
import com.android.motionatlas.ui.theme.MotionAtlasTheme
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StatisticsPosterInstrumentedTest {
    @get:Rule
    val compose = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun syntheticSnapshot(
        selectedMode: TransportMode? = null,
        period: JourneyPeriod = JourneyPeriod.ALL,
        distanceUnit: DistanceUnit = DistanceUnit.KILOMETER,
        darkTheme: Boolean = false,
        empty: Boolean = false,
        unmeasured: Boolean = false,
        largeNumbers: Boolean = false,
    ): StatisticsPosterSnapshot {
        val zone = ZoneOffset.UTC
        val dec12 = LocalDate.of(2026, 12, 12)
        val now = dec12.atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        val dec4 = LocalDate.of(2026, 12, 4).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val window = period.window(now, zone)
        val month = YearMonth.of(2026, 12)

        val totals = when {
            empty -> emptyList()
            unmeasured -> listOf(
                JourneyModeTotals(
                    modeId = selectedMode?.id ?: TransportMode.AIR.id,
                    journeyCount = 2,
                    measuredDistanceMeters = null,
                    incompleteCount = 2,
                    recordedDurationNanos = Duration.ofMinutes(42).toNanos(),
                    longestDistanceMeters = null,
                ),
            )
            largeNumbers -> listOf(
                JourneyModeTotals("road", 8_420, 412_500_000.0, 23, Duration.ofHours(6_420).toNanos(), 1_250_000.0),
                JourneyModeTotals("rail", 3_925, 575_154_000.0, 7, Duration.ofHours(3_456).toNanos(), 2_180_000.0),
                JourneyModeTotals("air", 180, 987_654_000.0, 2, Duration.ofHours(1_120).toNanos(), 12_500_000.0),
                JourneyModeTotals("water", 95, 18_400_000.0, 1, Duration.ofHours(420).toNanos(), 840_000.0),
            )
            selectedMode != null -> listOf(
                JourneyModeTotals(
                    modeId = selectedMode.id,
                    journeyCount = 3,
                    measuredDistanceMeters = 54_300.0,
                    incompleteCount = 1,
                    recordedDurationNanos = Duration.ofMinutes(49).toNanos(),
                    longestDistanceMeters = 47_570.0,
                ),
            )
            else -> listOf(
                JourneyModeTotals("road", 4, 16_620.0, 1, Duration.ofMinutes(58).toNanos(), 11_060.0),
                JourneyModeTotals("rail", 3, 54_300.0, 2, Duration.ofMinutes(49).toNanos(), 47_570.0),
            )
        }

        val privateJourney = JourneyEntity(
            id = "private-journey-uuid",
            modeId = selectedMode?.id ?: "rail",
            subtypeId = "high_speed_rail",
            source = JourneySource.LIVE,
            startedAtUtcMillis = dec12.atTime(10, 0).atZone(zone).toInstant().toEpochMilli(),
            checkpointAtUtcMillis = dec12.atTime(10, 30).atZone(zone).toInstant().toEpochMilli(),
            recordedDurationNanos = Duration.ofMinutes(19).plusSeconds(31).toNanos(),
            observedDurationNanos = Duration.ofMinutes(15).toNanos(),
            measuredDistanceMeters = if (unmeasured) null else 47_570.0,
            maxSpeedMetersPerSecond = if (unmeasured) null else 84.28,
            name = "Secret Home Commute",
            notes = "Private door code 4321",
            startPlace = "123 Secret Street",
            endPlace = "Confidential HQ",
        )
        val statsSnapshot = StatisticsSnapshot(
            totals = totals,
            stamps = listOf(
                PassportStamp("road", 4, "first-road", dec4),
                PassportStamp("rail", 3, "first-rail", dec12.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()),
            ),
            span = if (empty) JourneySpan(null, null) else JourneySpan(dec4, now),
            longest = if (empty || unmeasured) null else privateJourney,
            fastest = if (empty || unmeasured) null else privateJourney,
            duration = if (empty) null else privateJourney,
        )
        val selection = StatisticsSelection(statsSnapshot, window, zone, now)
        val dayCounts = if (empty) {
            emptyMap()
        } else {
            mapOf(
                LocalDate.of(2026, 12, 4).toEpochDay() to DayTotals(1, 5_000.0),
                LocalDate.of(2026, 12, 10).toEpochDay() to DayTotals(2, 11_620.0),
                dec12.toEpochDay() to DayTotals(4, 54_300.0),
            )
        }
        val prefs = SpeedUnitPreferences(context)
        return buildStatisticsPosterSnapshot(
            selection = selection,
            selectedMode = selectedMode,
            period = period,
            distanceUnit = distanceUnit,
            speedUnitPreferences = prefs,
            unitOverrides = emptyMap(),
            darkTheme = darkTheme,
            visibleCalendarMonth = month,
            visibleCalendarDays = dayCounts,
        )
    }

    @Test
    fun posterRendererProduces1080PxAdaptivePostersAcrossThemesModesUnitsAndVolumes() {
        val lightAll = syntheticSnapshot(darkTheme = false)
        val lightNoCal = StatisticsPosterRenderer.render(context, lightAll, includeCalendar = false, locale = Locale.US)
        val lightWithCal = StatisticsPosterRenderer.render(context, lightAll, includeCalendar = true, locale = Locale.US)
        try {
            assertEquals(POSTER_WIDTH_PX, lightNoCal.width)
            assertEquals(POSTER_WIDTH_PX, lightWithCal.width)
            assertTrue("Calendar ON should increase poster height", lightWithCal.height > lightNoCal.height)
            assertTrue(lightWithCal.height <= MAX_POSTER_HEIGHT_PX)
            assertEquals(LightColorScheme.background.toArgb(), lightNoCal.getPixel(2, 2))
        } finally {
            lightNoCal.recycle()
            lightWithCal.recycle()
        }

        val darkAll = syntheticSnapshot(darkTheme = true)
        val darkBmp = StatisticsPosterRenderer.render(context, darkAll, includeCalendar = true, locale = Locale.US)
        try {
            assertEquals(POSTER_WIDTH_PX, darkBmp.width)
            assertEquals(DarkColorScheme.background.toArgb(), darkBmp.getPixel(2, 2))
        } finally {
            darkBmp.recycle()
        }

        // Single mode omits By Transport Mode section and produces a shorter poster than All modes.
        val allNoCal = StatisticsPosterRenderer.render(context, lightAll, includeCalendar = false, locale = Locale.US)
        try {
            for (mode in TransportMode.entries) {
                val singleBmp = StatisticsPosterRenderer.render(
                    context,
                    syntheticSnapshot(selectedMode = mode, darkTheme = mode == TransportMode.RAIL),
                    includeCalendar = false,
                    locale = Locale.US,
                )
                try {
                    assertEquals(POSTER_WIDTH_PX, singleBmp.width)
                    assertTrue(singleBmp.height < allNoCal.height)
                } finally {
                    singleBmp.recycle()
                }
            }
        } finally {
            allNoCal.recycle()
        }

        // Exercise all periods, distance units, empty, unmeasured, and large-volume edge cases.
        val edgeCases = listOf(
            syntheticSnapshot(period = JourneyPeriod.WEEK, distanceUnit = DistanceUnit.MILE),
            syntheticSnapshot(period = JourneyPeriod.MONTH, distanceUnit = DistanceUnit.NAUTICAL_MILE),
            syntheticSnapshot(period = JourneyPeriod.YEAR, distanceUnit = DistanceUnit.KILOMETER),
            syntheticSnapshot(empty = true),
            syntheticSnapshot(empty = true, selectedMode = TransportMode.WATER, period = JourneyPeriod.WEEK),
            syntheticSnapshot(unmeasured = true),
            syntheticSnapshot(largeNumbers = true, distanceUnit = DistanceUnit.NAUTICAL_MILE, darkTheme = true),
        )
        for (snap in edgeCases) {
            val bmp = StatisticsPosterRenderer.render(context, snap, includeCalendar = true, locale = Locale.US)
            try {
                assertEquals(POSTER_WIDTH_PX, bmp.width)
                assertTrue(bmp.height in 720..MAX_POSTER_HEIGHT_PX)
            } finally {
                bmp.recycle()
            }
        }
    }

    @Test
    fun oversizedPosterKeepsFooterAndBottomMargin() {
        val base = syntheticSnapshot(darkTheme = false)
        // Force an over-budget layout independently of fonts and device locale.
        val oversized = base.copy(modeRows = List(18) { base.modeRows.first() })
        val bitmap = StatisticsPosterRenderer.render(context, oversized, includeCalendar = true, locale = Locale.US)
        try {
            assertEquals(MAX_POSTER_HEIGHT_PX, bitmap.height)
            val background = LightColorScheme.background.toArgb()
            val center = bitmap.width / 2
            assertTrue((center - 100..center + 100).all { bitmap.getPixel(it, bitmap.height - 2) == background })
            assertTrue((bitmap.height - 100 until bitmap.height - 20).any { y ->
                (center - 100..center + 100).any { x -> bitmap.getPixel(x, y) != background }
            })
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun posterSnapshotStripsPrivateFieldsAndRoundTripsThroughSaver() {
        val snapshot = syntheticSnapshot(darkTheme = true)
        val serializedText = snapshot.toString()
        assertFalse(serializedText.contains("Secret Home Commute"))
        assertFalse(serializedText.contains("Private door code"))
        assertFalse(serializedText.contains("123 Secret Street"))
        assertFalse(serializedText.contains("Confidential HQ"))
        assertFalse(serializedText.contains("private-journey-uuid"))

        val scope = SaverScope { true }
        val bundle = with(StatisticsPosterSnapshotSaver) { scope.save(snapshot) }
        assertNotNull(bundle)
        val restored = StatisticsPosterSnapshotSaver.restore(requireNotNull(bundle))
        assertEquals(snapshot, restored)
    }

    @Test
    fun shareStorageProducesValidPngFileProviderUriAndChooserWithoutMetadataLeak() {
        val snapshot = syntheticSnapshot()
        val bitmap = StatisticsPosterRenderer.render(context, snapshot, includeCalendar = false, locale = Locale.US)
        var sharedUri: android.net.Uri? = null
        try {
            val uri = StatisticsPosterStorage.writeForShare(context, bitmap, "MotionAtlas_Statistics_Test.png")
            sharedUri = uri
            assertEquals("content", uri.scheme)
            assertEquals("${context.packageName}.fileprovider", uri.authority)

            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            assertNotNull(bytes)
            val pngBytes = requireNotNull(bytes)
            val pngMagic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
            assertArrayEquals(pngMagic, pngBytes.copyOf(8))

            val decoded = BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size)
            assertNotNull(decoded)
            assertEquals(POSTER_WIDTH_PX, decoded.width)
            assertEquals(bitmap.height, decoded.height)
            decoded.recycle()

            val ascii = String(pngBytes, Charsets.ISO_8859_1)
            assertFalse(ascii.contains("Exif"))
            assertFalse(ascii.contains("Secret Home Commute"))
            assertFalse(ascii.contains("123 Secret Street"))

            val chooser = StatisticsPosterStorage.buildShareChooserIntent(
                uri = uri,
                subject = "MotionAtlas Travel Statistics",
                chooserTitle = "Share statistics poster",
            )
            assertEquals(Intent.ACTION_CHOOSER, chooser.action)
            assertTrue(chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            @Suppress("DEPRECATION")
            val target = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            assertNotNull(target)
            assertEquals(Intent.ACTION_SEND, target?.action)
            assertEquals(POSTER_MIME_TYPE, target?.type)
            assertNotNull(target?.clipData)
            assertTrue((target?.flags ?: 0) and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        } finally {
            bitmap.recycle()
            sharedUri?.let { context.contentResolver.delete(it, null, null) }
        }
    }

    @Test
    fun saveToGalleryWritesReadablePngWithoutStoragePermissions() {
        val snapshot = syntheticSnapshot(darkTheme = true)
        val bitmap = StatisticsPosterRenderer.render(context, snapshot, includeCalendar = true, locale = Locale.US)
        var savedUri: android.net.Uri? = null
        try {
            savedUri = StatisticsPosterStorage.saveToGallery(context, bitmap, "MotionAtlas_Statistics_Test_Save.png")
            assertEquals("content", savedUri.scheme)
            val bytes = context.contentResolver.openInputStream(savedUri)?.use { it.readBytes() }
            assertNotNull(bytes)
            val decoded = BitmapFactory.decodeByteArray(requireNotNull(bytes), 0, bytes.size)
            assertNotNull(decoded)
            assertEquals(POSTER_WIDTH_PX, decoded.width)
            assertEquals(bitmap.height, decoded.height)
            decoded.recycle()
        } finally {
            savedUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            bitmap.recycle()
        }
    }

    @Test
    fun failedCalendarReadBlocksExportUntilCalendarIsExcludedOrLoaded() {
        val source = syntheticSnapshot()
        val unloaded = source.copy(calendar = source.calendar.copy(loaded = false, dayJourneyCounts = emptyMap()))
        var fail = true
        compose.setContent {
            MotionAtlasTheme {
                StatisticsPosterPreviewScreen(
                    snapshot = unloaded,
                    loadCalendar = {
                        if (fail) error("Synthetic calendar failure")
                        emptyMap()
                    },
                    renderPoster = { _, snap, include ->
                        check(!include || snap.calendar.loaded)
                        android.graphics.Bitmap.createBitmap(32, 48, android.graphics.Bitmap.Config.ARGB_8888)
                    },
                )
            }
        }
        val toggle = compose.onNodeWithTag("poster_calendar_toggle")
        val share = compose.onNodeWithTag("poster_share_button")
        val save = compose.onNodeWithTag("poster_save_button")
        share.assertIsEnabled()
        toggle.performClick()
        share.assertIsNotEnabled()
        save.assertIsNotEnabled()
        toggle.performClick()
        share.assertIsEnabled()
        compose.runOnIdle { fail = false }
        toggle.performClick()
        save.assertIsEnabled()
        share.assertIsEnabled()
    }

    @Test
    fun previewScreenSupportsCalendarToggleSaveShareFailuresRetryAndDuplicateClickGuard() {
        val snapshot = syntheticSnapshot()
        var failNextRender = true
        var failSave = false
        var failShare = false
        var saveCount = 0
        var shareCount = 0
        var lastRenderedHeight = 0
        val saveGate = CompletableDeferred<Unit>()
        var blockSave = false

        compose.setContent {
            MotionAtlasTheme {
                StatisticsPosterPreviewScreen(
                    snapshot = snapshot,
                    renderPoster = { ctx, snap, includeCal ->
                        if (failNextRender) {
                            failNextRender = false
                            throw IllegalStateException("Synthetic render failure")
                        }
                        StatisticsPosterRenderer.render(ctx, snap, includeCal, Locale.US).also {
                            lastRenderedHeight = it.height
                        }
                    },
                    savePoster = { _, _, _ ->
                        saveCount++
                        if (blockSave) saveGate.await()
                        if (failSave) throw IllegalStateException("Synthetic save failure")
                    },
                    sharePoster = { _, _, _, _, _ ->
                        shareCount++
                        if (failShare) throw IllegalStateException("Synthetic share failure")
                    },
                )
            }
        }

        // Render failure -> Retry recovery.
        compose.onNodeWithTag("poster_render_error").assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("poster_preview_image").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("poster_preview_image").assertIsDisplayed()
        compose.onNodeWithTag("poster_calendar_toggle").assertIsOff()
        val heightWithoutCalendar = lastRenderedHeight

        // Toggle Travel Calendar ON -> poster grows taller.
        compose.onNodeWithTag("poster_calendar_toggle").performClick()
        compose.onNodeWithTag("poster_calendar_toggle").assertIsOn()
        compose.waitUntil(5_000) { lastRenderedHeight > heightWithoutCalendar }
        assertTrue(lastRenderedHeight > heightWithoutCalendar)

        // Toggle back OFF.
        compose.onNodeWithTag("poster_calendar_toggle").performClick()
        compose.onNodeWithTag("poster_calendar_toggle").assertIsOff()
        compose.waitUntil(5_000) { lastRenderedHeight == heightWithoutCalendar }

        // Save success and failure.
        compose.onNodeWithTag("poster_save_button").assertIsEnabled().performClick()
        compose.onNodeWithText("Saved to Photos.").assertIsDisplayed()
        assertEquals(1, saveCount)

        failSave = true
        compose.onNodeWithTag("poster_save_button").performClick()
        compose.onNodeWithText("Image could not be saved. Try again.").assertIsDisplayed()
        assertEquals(2, saveCount)

        // Share success and failure.
        compose.onNodeWithTag("poster_share_button").performClick()
        compose.waitForIdle()
        assertEquals(1, shareCount)

        failShare = true
        compose.onNodeWithTag("poster_share_button").performClick()
        compose.onNodeWithText("Poster could not be shared. Try again.").assertIsDisplayed()
        assertEquals(2, shareCount)

        // Duplicate-click guard while save is in flight.
        failSave = false
        blockSave = true
        compose.onNodeWithTag("poster_save_button").performClick()
        compose.onNodeWithTag("poster_save_button").performClick()
        compose.onNodeWithTag("poster_share_button").performClick()
        compose.runOnIdle {
            assertEquals(3, saveCount)
            assertEquals(2, shareCount)
            saveGate.complete(Unit)
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithTag("poster_feedback_banner").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Saved to Photos.").assertIsDisplayed()
    }
}
