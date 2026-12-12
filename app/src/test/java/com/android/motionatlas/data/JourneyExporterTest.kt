package com.android.motionatlas.data

import com.android.motionatlas.domain.LocationSourceKind
import com.android.motionatlas.domain.SegmentBoundary
import com.android.motionatlas.domain.SpeedSource
import com.android.motionatlas.tracking.JourneySource
import java.io.StringWriter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JourneyExporterTest {
    private val journey = JourneyEntity(
        id = "rail-1",
        modeId = "rail",
        subtypeId = "high_speed_rail",
        source = JourneySource.LIVE,
        startedAtUtcMillis = 1_796_500_000_000L,
        checkpointAtUtcMillis = 1_796_500_010_000L,
        status = JourneyStatus.SAVED,
        endedAtUtcMillis = 1_796_500_010_000L,
        acceptedPoints = 3,
        segmentCount = 2,
        name = "Kunshan <East> & Shanghai",
        notes = "Window seat",
    )

    private val points = listOf(
        TrackPointEntity(
            journeyId = "rail-1",
            sequence = 1,
            segmentOrdinal = 1,
            boundary = null,
            utcTimeMillis = 1_796_500_001_000L,
            elapsedRealtimeNanos = 1_000_000_000L,
            latitudeDegrees = 31.3851234,
            longitudeDegrees = 120.9812345,
            horizontalAccuracyMeters = 4.5,
            courseDegrees = 92.5,
            altitudeMeters = 28.4,
            altitudeDatumId = "wgs84_ellipsoid",
            speedMetersPerSecond = 84.25,
            speedSource = SpeedSource.PROVIDER,
            speedAccuracyMetersPerSecond = 0.35,
            sourceKind = LocationSourceKind.GNSS,
        ),
        TrackPointEntity(
            journeyId = "rail-1",
            sequence = 2,
            segmentOrdinal = 2,
            boundary = SegmentBoundary.FIX_GAP,
            utcTimeMillis = 1_796_500_009_000L,
            elapsedRealtimeNanos = 9_000_000_000L,
            latitudeDegrees = 31.3860000,
            longitudeDegrees = 120.9900000,
            horizontalAccuracyMeters = 6.0,
            courseDegrees = null,
            altitudeMeters = null,
            altitudeDatumId = null,
            speedMetersPerSecond = null,
            speedSource = null,
            speedAccuracyMetersPerSecond = null,
            sourceKind = LocationSourceKind.NETWORK,
        ),
    )

    @Test
    fun gpxPreservesSegmentsEscapesMetadataAndOmitsMissingFields() {
        val originalLocale = Locale.getDefault()
        try {
            // Verify decimal separators remain dots under a comma-decimal locale.
            Locale.setDefault(Locale.FRANCE)
            val output = StringWriter()
            JourneyExporter.write(journey, ExportFormat.GPX, output) { emit ->
                emit(points.subList(0, 1))
                emit(points.subList(1, 2))
            }
            val gpx = output.toString()
            assertTrue(gpx.contains("xmlns=\"http://www.topografix.com/GPX/1/1\""))
            assertTrue(gpx.contains("<name>Kunshan &lt;East&gt; &amp; Shanghai</name>"))
            assertTrue(gpx.contains("Window seat"))
            assertEquals(2, Regex("<trkseg>").findAll(gpx).count())
            assertEquals(2, Regex("</trkseg>").findAll(gpx).count())
            assertTrue(gpx.contains("lat=\"31.3851234\" lon=\"120.9812345\""))
            assertTrue(gpx.contains("<ele>28.40</ele>"))
            assertTrue(gpx.contains("<ma:location_source>gnss</ma:location_source>"))
            assertTrue(gpx.contains("<ma:location_source>network</ma:location_source>"))
            assertTrue(gpx.contains("<ma:speed_mps>84.250</ma:speed_mps>"))
            assertTrue(gpx.contains("<ma:segment_boundary>fix_gap</ma:segment_boundary>"))
            // Second point has no altitude or speed: must not fabricate <ele>0</ele> or speed 0.
            assertEquals(1, Regex("<ele>").findAll(gpx).count())
            assertEquals(1, Regex("<ma:speed_mps>").findAll(gpx).count())
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun csvIncludesUnitsAndLeavesMissingReadingsBlank() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRANCE)
            val output = StringWriter()
            JourneyExporter.write(journey, ExportFormat.CSV, output) { emit -> emit(points) }
            val lines = output.toString().split("\r\n").filter { it.isNotEmpty() }
            assertEquals(3, lines.size)
            assertEquals(JourneyExporter.CSV_HEADER, lines[0])
            assertTrue(lines[1].startsWith("1,1,,"))
            assertTrue(lines[1].contains(",31.3851234,120.9812345,4.50,84.250,provider,0.350,92.50,28.40,wgs84_ellipsoid,gnss"))
            assertTrue(lines[2].startsWith("2,2,fix_gap,"))
            assertTrue(lines[2].endsWith(",31.3860000,120.9900000,6.00,,,,,,,network"))
            assertFalse(lines[2].contains("null"))
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun suggestedFilenameSanitizesSpecialCharacters() {
        val name = JourneyExporter.suggestedFilename(journey, ExportFormat.GPX)
        assertTrue(name.startsWith("MotionAtlas_Kunshan_East_Shanghai_"))
        assertTrue(name.endsWith(".gpx"))
        assertFalse(name.contains("<") || name.contains("&"))
    }

    @Test
    fun gpxIncludesEscapedStartAndEndPlacesWhenPresent() {
        val output = StringWriter()
        val withPlaces = journey.copy(
            startPlace = "Kunshan, Jiangsu, China",
            endPlace = "Los Angeles & Orange, CA, US",
        )
        JourneyExporter.write(withPlaces, ExportFormat.GPX, output) { emit -> emit(points) }
        val gpx = output.toString()
        assertTrue(gpx.contains("Start: Kunshan, Jiangsu, China."))
        assertTrue(gpx.contains("End: Los Angeles &amp; Orange, CA, US."))
    }
}
