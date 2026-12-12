package com.android.motionatlas.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.motionatlas.domain.FIX_GAP_NANOS
import com.android.motionatlas.domain.SegmentBoundary
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.ui.DistanceUnit
import com.android.motionatlas.ui.SpeedUnit
import com.android.motionatlas.ui.SpeedUnitPreferences
import com.android.motionatlas.ui.statisticsDistanceUnit
import java.util.UUID
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JourneyHistoryStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val databaseName = "motionatlas-history-${UUID.randomUUID()}.db"
    private var database = MotionAtlasDatabase.open(context, databaseName)

    @After
    fun closeDatabase() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun versionOneUpgradePreservesTheTrackAndAllowsPersistentMetadata() {
        createVersionOneDatabase()
        val dao = database.journeys()
        val original = requireNotNull(dao.find("legacy"))
        assertEquals(JourneyStatus.SAVED, original.status)
        assertEquals(123.0, requireNotNull(original.measuredDistanceMeters), 0.0)
        assertEquals(2L, original.acceptedPoints)
        assertNull(original.name)
        assertNull(original.notes)
        assertNull(original.startPlace)
        assertNull(original.endPlace)
        val points = dao.points("legacy", 0, 4)
        assertEquals(listOf(1L, 2L), points.map { it.sequence })
        assertEquals(listOf(null, null), points.map { it.sourceKind })

        assertEquals(
            1,
            dao.updateLiveDetails(
                "legacy",
                "Field test",
                "Synthetic notes",
                "Kunshan, Jiangsu, China",
                "Los Angeles, CA, US",
            ),
        )
        database.close()
        database = MotionAtlasDatabase.open(context, databaseName)
        val reopened = database.journeys()
        assertEquals(
            original.copy(
                name = "Field test",
                notes = "Synthetic notes",
                startPlace = "Kunshan, Jiangsu, China",
                endPlace = "Los Angeles, CA, US",
            ),
            reopened.find("legacy"),
        )
        assertEquals(points, reopened.points("legacy", 0, 4))
        assertEquals(1, reopened.updateLiveDetails("legacy", "Name only", null, null, null, updateStartPlace = false, updateEndPlace = false))
        val nameOnly = requireNotNull(reopened.find("legacy"))
        assertEquals("Name only", nameOnly.name)
        assertEquals("Kunshan, Jiangsu, China", nameOnly.startPlace)
        assertEquals("Los Angeles, CA, US", nameOnly.endPlace)
        assertEquals(1, reopened.updateLiveDetails("legacy", null, null, null, null))
        assertEquals(original, reopened.find("legacy"))
    }

    @Test
    fun statisticsCardsShareSavedScopeAndBreakTiesByStartThenId() {
        val dao = database.journeys()
        val a = journey("a", 100).copy(maxSpeedMetersPerSecond = 10.0)
        listOf(
            a.copy(id = "z"), a, a.copy(id = "b", startedAtUtcMillis = 110),
            a.copy(id = "excluded", status = JourneyStatus.INTERRUPTED, measuredDistanceMeters = 500.0),
            a.copy(id = "sim", source = JourneySource.SIMULATION, maxSpeedMetersPerSecond = 50.0),
            a.copy(id = "outside", startedAtUtcMillis = 200, recordedDurationNanos = 99_000_000_000),
            a.copy(id = "rail", modeId = "rail", observedDurationNanos = 0, maxSpeedMetersPerSecond = null),
        ).forEach(dao::insert)
        assertEquals(PassportStamp("road", 4, "a", 100), dao.passport().single { it.modeId == "road" })
        assertEquals(JourneySpan(100, 110), dao.span(null, 100, 200))
        assertEquals("a", dao.longest(null, 100, 200)?.id)
        assertEquals("a", dao.fastest(null, 100, 200)?.id)
        assertEquals("a", dao.longestRecording(null, 100, 200)?.id)
        assertNull(dao.longest("rail", 100, 200))
        assertNull(dao.fastest("rail", 100, 200))
        assertEquals(DayTotals(1, null), dao.dayTotals("rail", 100, 200))
        assertEquals(DayTotals(4, 369.0), dao.dayTotals(null, 100, 200))
        assertEquals(listOf("a", "z"), dao.dayPage("road", 100, 200, 2, 1).map { it.id })
        dao.deleteClosed("a", JourneySource.LIVE)
        dao.deleteClosed("rail", JourneySource.LIVE)
        assertEquals(PassportStamp("road", 3, "z", 100), dao.passport().single())
    }

    @Test
    fun statisticsUseTheHalfOpenWindowAndCountOnlySavedLiveJourneys() {
        val dao = database.journeys()
        val road = journey("road", start = 100)
        val providerGap = road.copy(
            id = "road-provider-gap", acceptedPoints = 4, segmentCount = 2,
            recordedDurationNanos = 4_000_000_000L, observedDurationNanos = 2_000_000_000L,
        )
        val stationary = road.copy(id = "rail-stationary", modeId = "rail", measuredDistanceMeters = 0.0, segmentCount = 2)
        listOf(
            road,
            road.copy(id = "road-gap", startedAtUtcMillis = 150, recordedDurationNanos = 12_000_000_000L),
            providerGap,
            stationary,
            road.copy(id = "air-no-fix", modeId = "air", measuredDistanceMeters = null, observedDurationNanos = 0),
            road.copy(id = "air-one-fix", modeId = "air", measuredDistanceMeters = 0.0, observedDurationNanos = 0),
            road.copy(id = "before", startedAtUtcMillis = 99),
            road.copy(id = "end", startedAtUtcMillis = 200),
            road.copy(id = "simulated", source = JourneySource.SIMULATION),
            road.copy(id = "open", status = JourneyStatus.OPEN),
            road.copy(id = "interrupted", status = JourneyStatus.INTERRUPTED),
        ).forEach(dao::insert)
        dao.insertPoints(
            listOf(
                point(providerGap.id).copy(sequence = 3, segmentOrdinal = 2, boundary = SegmentBoundary.PROVIDER_LOST),
                point(stationary.id).copy(sequence = 2, segmentOrdinal = 2, boundary = SegmentBoundary.PAUSE),
            ),
        )

        val totals = dao.modeTotals(100, 200, FIX_GAP_NANOS).associateBy { it.modeId }
        assertEquals(setOf("road", "rail", "air"), totals.keys)
        val measuredRoad = totals.getValue("road")
        assertEquals(3L, measuredRoad.journeyCount)
        assertEquals(369.0, requireNotNull(measuredRoad.measuredDistanceMeters), 0.0)
        assertEquals(2L, measuredRoad.incompleteCount)
        val measuredRail = totals.getValue("rail")
        assertEquals(0.0, requireNotNull(measuredRail.measuredDistanceMeters), 0.0)
        assertEquals(0L, measuredRail.incompleteCount)
        val unmeasured = totals.getValue("air")
        assertEquals(2L, unmeasured.journeyCount)
        assertNull(unmeasured.measuredDistanceMeters)
        assertEquals(2L, unmeasured.incompleteCount)
        assertTrue(dao.modeTotals(101, 150, FIX_GAP_NANOS).isEmpty())

        assertEquals(1, dao.deleteClosed("road-gap", JourneySource.LIVE))
        val remaining = dao.modeTotals(100, 200, FIX_GAP_NANOS).first { it.modeId == "road" }
        assertEquals(2L, remaining.journeyCount)
        assertEquals(246.0, requireNotNull(remaining.measuredDistanceMeters), 0.0)
        assertEquals(1L, remaining.incompleteCount)
    }

    @Test
    fun statisticsDistanceUnitsFollowOnlySubtypesThatContributeDistance() {
        val dao = database.journeys()
        listOf(
            journey("walk", start = 120),
            journey("no-fix-bus", start = 150).copy(
                subtypeId = "bus", acceptedPoints = 0, segmentCount = 0,
                observedDurationNanos = 0, measuredDistanceMeters = null,
            ),
            journey("car", start = 220).copy(subtypeId = "car"),
        ).forEach(dao::insert)

        val preferenceName = "$databaseName-units"
        val preferences = SpeedUnitPreferences(context, preferenceName)
        try {
            preferences.setUnit(TransportMode.ROAD, "walk", SpeedUnit.MPH)
            fun unitUntil(end: Long): DistanceUnit {
                val totals = dao.modeTotals(100, end, FIX_GAP_NANOS)
                return preferences.statisticsDistanceUnit(totals, preferences.units.value)
            }

            assertEquals(DistanceUnit.MILE, unitUntil(200))
            assertEquals(DistanceUnit.KILOMETER, unitUntil(300))
        } finally {
            context.deleteSharedPreferences(preferenceName)
        }
    }

    @Test
    fun editsAndDeletionsProtectActiveAndSimulatedJourneys() {
        val dao = database.journeys()
        val open = journey("open").copy(status = JourneyStatus.OPEN)
        val simulated = journey("simulated").copy(source = JourneySource.SIMULATION)
        val interrupted = journey("interrupted").copy(status = JourneyStatus.INTERRUPTED)
        listOf(open, simulated, interrupted, journey("saved")).forEach(dao::insert)
        dao.insertPoints(listOf(point("saved"), point("interrupted"), point("simulated")))

        assertEquals(0, dao.updateLiveDetails("open", "Unexpected", "Pending", "Start", "End"))
        assertEquals(0, dao.updateLiveDetails("simulated", "Unexpected", "Synthetic", "Start", "End"))
        assertEquals(0, dao.fillMissingLivePlaces("open", "Start", "End"))
        assertEquals(0, dao.fillMissingLivePlaces("simulated", "Start", "End"))
        assertEquals(1, dao.updateLiveDetails("interrupted", "Interrupted walk", null, "Kunshan, Jiangsu, China", null))
        assertEquals(1, dao.fillMissingLivePlaces("interrupted", "Ignored start", "Shanghai, China"))
        val updatedInterrupted = requireNotNull(dao.find("interrupted"))
        assertEquals("Kunshan, Jiangsu, China", updatedInterrupted.startPlace)
        assertEquals("Shanghai, China", updatedInterrupted.endPlace)
        assertEquals(0, dao.fillMissingLivePlaces("interrupted", "Ignored", "Also ignored"))
        assertEquals(0, dao.deleteClosed("open", JourneySource.LIVE))
        assertEquals(0, dao.deleteClosed("simulated", JourneySource.LIVE))
        assertNull(dao.clearLiveHistory())
        assertEquals(1, dao.points("saved", 0, 4).size)
        assertEquals(1, dao.deleteClosed("interrupted", JourneySource.LIVE))
        assertTrue(dao.points("interrupted", 0, 4).isEmpty())

        dao.recoverInterrupted()
        assertEquals(2, dao.clearLiveHistory())
        assertNull(dao.find("saved"))
        assertNull(dao.find("open"))
        assertTrue(dao.points("saved", 0, 4).isEmpty())
        assertEquals(simulated, dao.find("simulated"))
        assertEquals(1, dao.points("simulated", 0, 4).size)
    }

    @Test
    fun firstAndLastCoordinateQueriesReturnOrderedTrackEndpoints() {
        val dao = database.journeys()
        dao.insert(journey("route"))
        dao.insertPoints(
            listOf(
                point("route").copy(sequence = 1, latitudeDegrees = 31.3851, longitudeDegrees = 120.9812),
                point("route").copy(sequence = 2, latitudeDegrees = 31.3000, longitudeDegrees = 121.2000),
                point("route").copy(sequence = 3, latitudeDegrees = 31.2304, longitudeDegrees = 121.4737),
            ),
        )

        val first = requireNotNull(dao.firstCoordinate("route"))
        val last = requireNotNull(dao.lastCoordinate("route"))
        assertEquals(31.3851, first.latitudeDegrees, 0.0)
        assertEquals(120.9812, first.longitudeDegrees, 0.0)
        assertEquals(31.2304, last.latitudeDegrees, 0.0)
        assertEquals(121.4737, last.longitudeDegrees, 0.0)
        assertNull(dao.firstCoordinate("missing"))
        assertNull(dao.lastCoordinate("missing"))
    }

    private fun createVersionOneDatabase() {
        val file = context.getDatabasePath(databaseName)
        file.parentFile?.mkdirs()
        val path = "com.android.motionatlas.data.MotionAtlasDatabase/1.json"
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val schema = JSONObject(assets.open(path).bufferedReader().use { it.readText() }).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { sqlite ->
            val tables = schema.getJSONArray("entities")
            for (index in 0 until tables.length()) {
                val table = tables.getJSONObject(index)
                val name = table.getString("tableName")
                sqlite.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", name))
                val indices = table.optJSONArray("indices") ?: continue
                for (entry in 0 until indices.length()) {
                    sqlite.execSQL(indices.getJSONObject(entry).getString("createSql").replace("\${TABLE_NAME}", name))
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (index in 0 until setup.length()) sqlite.execSQL(setup.getString(index))
            val row = journey("legacy")
            sqlite.execSQL(
                """
                INSERT INTO journeys (
                    id, modeId, subtypeId, source, startedAtUtcMillis, checkpointAtUtcMillis, status,
                    acceptedPoints, segmentCount, recordedDurationNanos, observedDurationNanos,
                    measuredDistanceMeters, acquisitionDrops, storageBackpressureDrops, metricsVersion
                ) VALUES (?, ?, ?, 'LIVE', ?, ?, 'SAVED', ?, ?, ?, ?, ?, 0, 0, 1)
                """.trimIndent(),
                arrayOf<Any?>(
                    row.id, row.modeId, row.subtypeId, row.startedAtUtcMillis, row.checkpointAtUtcMillis,
                    row.acceptedPoints, row.segmentCount, row.recordedDurationNanos, row.observedDurationNanos,
                    row.measuredDistanceMeters,
                ),
            )
            for (sequence in 1L..2L) {
                sqlite.execSQL(
                    """
                    INSERT INTO track_points (
                        journeyId, sequence, segmentOrdinal, utcTimeMillis, elapsedRealtimeNanos,
                        latitudeDegrees, longitudeDegrees
                    ) VALUES ('legacy', ?, 1, 150, 1, 20.0, 30.0)
                    """.trimIndent(),
                    arrayOf(sequence),
                )
            }
            sqlite.version = 1
        }
    }

    private fun journey(id: String, start: Long = 120L) = JourneyEntity(
        id = id, modeId = "road", subtypeId = "walk", source = JourneySource.LIVE,
        startedAtUtcMillis = start, checkpointAtUtcMillis = start + 2, status = JourneyStatus.SAVED,
        acceptedPoints = 2, segmentCount = 1, recordedDurationNanos = 2_000_000_000L,
        observedDurationNanos = 1_000_000_000L, measuredDistanceMeters = 123.0,
    )

    private fun point(id: String) = TrackPointEntity(
        journeyId = id, sequence = 1, segmentOrdinal = 1, boundary = null, utcTimeMillis = 150,
        elapsedRealtimeNanos = 1, latitudeDegrees = 20.0, longitudeDegrees = 30.0,
        horizontalAccuracyMeters = null, courseDegrees = null, altitudeMeters = null, altitudeDatumId = null,
        speedMetersPerSecond = null, speedSource = null, speedAccuracyMetersPerSecond = null,
    )
}
