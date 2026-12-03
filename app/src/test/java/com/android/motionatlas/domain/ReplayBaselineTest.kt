package com.android.motionatlas.domain

import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit.MILLISECONDS
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class ReplayBaselineTest(
    private val caseName: String,
    private val fixture: JSONObject,
    private val utcBaseMillis: Long,
) {
    @Test
    fun replayMatchesExpectedMeasurements() {
        val events = fixture.getJSONArray("events")
        val start = events.getJSONObject(0)
        assertEquals("start", start.getString("type"))
        var elapsedMillis = start.getLong("tMs")
        val modeId = fixture.getString("mode")
        val journey = JourneyAccumulator(TransportMode.entries.single { it.id == modeId }) {
            MILLISECONDS.toNanos(elapsedMillis)
        }
        val points = mutableListOf<TrackPoint>()
        var totals: JourneyMetrics? = null

        for (index in 1 until events.length()) {
            val event = events.getJSONObject(index)
            elapsedMillis = event.getLong("tMs")
            when (val type = event.getString("type")) {
                "fix" -> {
                    val result = journey.record(event.toSample(utcBaseMillis, elapsedMillis))
                    check(result is FixResult.Accepted) { "$caseName rejected fix at ${elapsedMillis}ms: $result" }
                    points.add(result.point)
                }
                "pause" -> journey.pause()
                "resume" -> journey.resume()
                "stop" -> totals = journey.finish()
                else -> error("Unknown replay event $type in $caseName")
            }
        }

        val expected = fixture.getJSONObject("expected")
        val actual = requireNotNull(totals)
        assertEquals(modeId, actual.mode.id)
        assertEquals(expected.getLong("acceptedPoints"), actual.acceptedPoints)
        assertEquals(expected.getInt("segments"), actual.segmentCount)
        assertEquals(MILLISECONDS.toNanos(expected.getLong("recordedMs")), actual.recordedDurationNanos)
        assertEquals(MILLISECONDS.toNanos(expected.getLong("observedMs")), actual.observedDurationNanos)
        assertEquals(expected.getDouble("distanceM"), requireNotNull(actual.measuredDistanceMeters), 0.01)
        assertEquals(expected.getDouble("maxSpeedMps"), requireNotNull(actual.maxSpeedMetersPerSecond), 0.01)
        assertEquals((1L..expected.getLong("acceptedPoints")).toList(), points.map { it.sequence })

        when (caseName) {
            "road_constant_speed" -> {
                val speed = requireNotNull(points[2].speed)
                assertEquals(SpeedSource.DERIVED, speed.source)
                assertEquals(2.224, speed.metersPerSecond, 0.01)
            }
            "rail_pause_resume" -> {
                assertEquals(listOf(1, 1, 1, 2, 2, 2), points.map { it.segmentOrdinal })
                assertEquals(SegmentBoundary.PAUSE, points[3].boundary)
            }
            "air_antimeridian_and_gap" -> {
                assertNull(points[2].sample.altitude)
                assertEquals(Altitude(10455.0, AltitudeDatum.WGS84_ELLIPSOID), points[3].sample.altitude)
                assertEquals(SegmentBoundary.FIX_GAP, points[4].boundary)
            }
            "water_derived_speed" -> {
                assertNull(points[0].speed)
                assertEquals(SpeedSource.DERIVED, points[1].speed?.source)
            }
        }
    }

    private fun JSONObject.toSample(utcBaseMillis: Long, elapsedMillis: Long) = LocationSample(
        utcTimeMillis = utcBaseMillis + elapsedMillis,
        elapsedRealtimeNanos = MILLISECONDS.toNanos(elapsedMillis),
        latitudeDegrees = getDouble("lat"),
        longitudeDegrees = getDouble("lon"),
        horizontalAccuracyMeters = getDouble("horizontalAccuracyM"),
        speedMetersPerSecond = if (isNull("speedMps")) null else getDouble("speedMps"),
        altitude = if (isNull("altitudeM")) null else Altitude(
            meters = getDouble("altitudeM"),
            datum = AltitudeDatum.entries.single { it.id == getString("altitudeDatum") },
        ),
    )

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> {
            val path = requireNotNull(System.getProperty("motionatlas.replayBaseline"))
            val baseline = JSONObject(File(path).readText())
            val utcBaseMillis = Instant.parse(baseline.getString("utcBase")).toEpochMilli()
            val cases = baseline.getJSONArray("cases")
            return List(cases.length()) { index ->
                val fixture = cases.getJSONObject(index)
                arrayOf(fixture.getString("id"), fixture, utcBaseMillis)
            }
        }
    }
}
