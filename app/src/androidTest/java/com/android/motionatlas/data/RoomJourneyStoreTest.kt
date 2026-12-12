package com.android.motionatlas.data

import android.content.Context
import android.database.sqlite.SQLiteException
import android.os.Process
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.motionatlas.domain.JourneyMetrics
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.LocationSourceKind
import com.android.motionatlas.domain.SegmentBoundary
import com.android.motionatlas.domain.TrackPoint
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.replay.ReplayFixture
import com.android.motionatlas.replay.replayFixture
import com.android.motionatlas.tracking.HandlerAcquisitionThread
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.tracking.JourneyStore
import com.android.motionatlas.tracking.RecordingBatch
import com.android.motionatlas.tracking.RecordingCommit
import com.android.motionatlas.tracking.RecordingHeader
import com.android.motionatlas.tracking.RecordingPhase
import com.android.motionatlas.tracking.RecordingResult
import com.android.motionatlas.tracking.RecordingSnapshot
import com.android.motionatlas.tracking.RecordingSpec
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomJourneyStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val databaseName = "motionatlas-test-${UUID.randomUUID()}.db"
    private lateinit var database: MotionAtlasDatabase
    private val header = RecordingHeader(
        UUID.randomUUID(),
        RecordingSpec(TransportMode.RAIL, "high_speed_rail", JourneySource.SIMULATION),
        10_000L,
    )

    @Before
    fun openDatabase() {
        database = MotionAtlasDatabase.open(context, databaseName)
    }

    @After
    fun removeTestDatabase() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun railReplaySurvivesDatabaseReopenWithItsTrackAndSummary() = runBlocking<Unit> {
        val rail = loadRail()
        val snapshot = replayFixture(
            rail,
            HandlerAcquisitionThread(),
            store = RoomJourneyStore(database),
            osThreadId = Process::myTid,
        )
        assertEquals(RecordingPhase.SAVED, snapshot.phase)
        assertEquals(6L, snapshot.diagnostics.committedPoints)
        val id = requireNotNull(snapshot.journey).id.toString()

        reopen()
        val record = requireNotNull(database.journeys().find(id))
        val points = database.journeys().points(id, afterSequence = 0, limit = 32)
        assertEquals(JourneyStatus.SAVED, record.status)
        assertEquals(JourneySource.SIMULATION, record.source)
        assertEquals(6L, record.acceptedPoints)
        assertEquals(2, record.segmentCount)
        assertEquals(4_600_000_000L, record.recordedDurationNanos)
        assertEquals(4_000_000_000L, record.observedDurationNanos)
        assertEquals(355.824, requireNotNull(record.measuredDistanceMeters), 0.01)
        assertEquals((1L..6L).toList(), points.map { it.sequence })
        assertEquals(listOf(1, 1, 1, 2, 2, 2), points.map { it.segmentOrdinal })
        assertEquals(SegmentBoundary.PAUSE, points[3].boundary)
        assertEquals(List(6) { LocationSourceKind.GNSS }, points.map { it.sourceKind })
        assertEquals(rail.steps.mapNotNull { it.sample?.longitudeDegrees }, points.map { it.longitudeDegrees })
        val writer = requireNotNull(snapshot.diagnostics.storageThread)
        Log.i("MotionAtlasRoomTest", "Rail SQLite writes on ${writer.name} (TID ${writer.osThreadId})")
    }

    @Test
    fun savedWaitsForTheSqliteTransaction() = runBlocking<Unit> {
        val staged = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val latest = MutableStateFlow<RecordingSnapshot?>(null)
        val durable = RoomJourneyStore(database)
        val blockedCommit = object : JourneyStore by durable {
            override fun finish(journeyId: UUID, commit: RecordingCommit) {
                database.runInTransaction {
                    durable.finish(journeyId, commit)
                    staged.complete(Unit)
                    check(release.await(8, SECONDS)) { "Timed out waiting to release the SQLite transaction" }
                }
            }
        }
        val replay = async {
            replayFixture(loadRail(), HandlerAcquisitionThread(), store = blockedCommit, observe = { latest.value = it })
        }

        try {
            val pending = withTimeout(5_000) {
                staged.await()
                latest.filterNotNull().first { it.phase in listOf(RecordingPhase.STOPPING, RecordingPhase.SAVED) }
            }
            assertEquals(RecordingPhase.STOPPING, pending.phase)
            assertNull(pending.committedResult)
        } finally {
            release.countDown()
        }

        val completed = replay.await()
        assertEquals(RecordingPhase.SAVED, completed.phase)
        assertEquals(RecordingResult.SAVED, completed.committedResult)
        val id = requireNotNull(completed.journey).id.toString()
        assertEquals(JourneyStatus.SAVED, database.journeys().find(id)?.status)
    }

    @Test
    fun aFailedCheckpointRollsBackThePointInsert() {
        val store = RoomJourneyStore(database)
        store.open(header)
        store.append(header.id, batch(1))
        database.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER fail_checkpoint BEFORE UPDATE OF acceptedPoints ON journeys
            WHEN NEW.acceptedPoints = 2
            BEGIN SELECT RAISE(ABORT, 'Synthetic checkpoint failure'); END
            """.trimIndent(),
        )

        assertThrows(SQLiteException::class.java) { store.append(header.id, batch(2)) }

        val id = header.id.toString()
        val journey = requireNotNull(database.journeys().find(id))
        assertEquals(1L, journey.acceptedPoints)
        assertEquals(11_200L, journey.checkpointAtUtcMillis)
        assertEquals(1L, database.journeys().points(id, 0, 32).single().sequence)
        assertEquals(1, store.recoverInterrupted())
        val interrupted = database.journeys().recentClosed(JourneySource.SIMULATION, limit = 1).single()
        assertEquals(id, interrupted.id)
        assertEquals(JourneyStatus.INTERRUPTED, interrupted.status)
    }

    @Test
    fun recoveryKeepsTheCommittedPrefixAndRejectsLateWrites() {
        RoomJourneyStore(database).apply {
            open(header)
            append(header.id, batch(1))
        }
        reopen()
        val recovered = RoomJourneyStore(database)
        assertEquals(1, recovered.recoverInterrupted())
        assertEquals(0, recovered.recoverInterrupted())
        val id = header.id.toString()
        val journey = requireNotNull(database.journeys().find(id))
        assertEquals(JourneyStatus.INTERRUPTED, journey.status)
        assertEquals(11_200L, journey.endedAtUtcMillis)
        assertEquals(1L, journey.acceptedPoints)
        val lastPoint = database.journeys().points(id, 0, 32).single()
        assertEquals(1L, lastPoint.sequence)
        assertEquals(11_000L, lastPoint.utcTimeMillis)
        assertThrows(IllegalStateException::class.java) { recovered.append(header.id, batch(2)) }
    }

    @Test
    fun rejectsMismatchedFinalTotalsAndCascadesDeletion() {
        val store = RoomJourneyStore(database)
        val id = header.id.toString()
        store.open(header)
        store.append(header.id, batch(1))
        val final = RecordingCommit(RecordingResult.SAVED, batch(1).checkpoint, 12_000L, 2L, 1L)
        val mismatched = final.copy(metrics = final.metrics.copy(acceptedPoints = 2))

        assertThrows(IllegalStateException::class.java) { store.finish(header.id, mismatched) }
        assertEquals(JourneyStatus.OPEN, database.journeys().find(id)?.status)
        store.finish(header.id, final)
        val completed = requireNotNull(database.journeys().find(id))
        assertEquals(JourneyStatus.SAVED, completed.status)
        assertEquals(2L, completed.acquisitionDrops)
        assertEquals(1L, completed.storageBackpressureDrops)
        assertEquals(1, database.journeys().deleteClosed(id, JourneySource.SIMULATION))
        assertNull(database.journeys().find(id))
        assertTrue(database.journeys().points(id, 0, 32).isEmpty())
    }

    @Test
    fun atlasFiltersByLiveTrackDateAndModeBeforeTheRouteLimit() {
        val dao = database.journeys()
        val rail = JourneyEntity(
            id = "rail", modeId = "rail", subtypeId = "metro", source = JourneySource.LIVE,
            startedAtUtcMillis = 30, checkpointAtUtcMillis = 40, status = JourneyStatus.SAVED, acceptedPoints = 2,
        )
        listOf(
            rail,
            rail.copy(id = "open", startedAtUtcMillis = 50, status = JourneyStatus.OPEN),
            rail.copy(id = "at-end", startedAtUtcMillis = 50, status = JourneyStatus.SAVED),
            rail.copy(id = "road", startedAtUtcMillis = 45, modeId = "road", status = JourneyStatus.INTERRUPTED),
            rail.copy(id = "replay", startedAtUtcMillis = 43, source = JourneySource.SIMULATION),
            rail.copy(id = "empty", startedAtUtcMillis = 41, acceptedPoints = 0),
            rail.copy(id = "older", startedAtUtcMillis = 10),
            rail.copy(id = "future", startedAtUtcMillis = 65),
        ).forEach(dao::insert)

        assertEquals(listOf("rail"), dao.recentMapped("rail", 20, 50, limit = 1).map { it.id })
        assertEquals(listOf("road", "rail"), dao.recentMapped(null, 20, 50, limit = 3).map { it.id })
    }

    @Test
    fun displaySamplingRetainsGapEdgesAndTheFinalFix() {
        val dao = database.journeys()
        val journey = JourneyEntity(
            id = "track", modeId = "air", subtypeId = "commercial_flight", source = JourneySource.LIVE,
            startedAtUtcMillis = 0, checkpointAtUtcMillis = 12, status = JourneyStatus.SAVED,
            acceptedPoints = 12, segmentCount = 2,
        )
        dao.insert(journey)
        dao.insertPoints((1L..12L).map { sequence ->
            TrackPointEntity(
                journeyId = journey.id, sequence = sequence, segmentOrdinal = if (sequence < 6L) 1 else 2,
                boundary = SegmentBoundary.FIX_GAP.takeIf { sequence == 6L }, utcTimeMillis = sequence,
                elapsedRealtimeNanos = sequence, latitudeDegrees = 35.0, longitudeDegrees = sequence.toDouble(),
                horizontalAccuracyMeters = null, courseDegrees = null, altitudeMeters = null, altitudeDatumId = null,
                speedMetersPerSecond = null, speedSource = null, speedAccuracyMetersPerSecond = null,
            )
        })

        val route = dao.route(journey, pointLimit = 8, includeProfile = true)
        assertTrue(route.simplified)
        assertTrue(route.points.size <= 8)
        assertEquals(listOf(1.0, 3.0, 5.0, 6.0, 9.0, 12.0), route.points.map { it.longitudeDegrees })
        assertEquals(12, route.profile.size)
        assertEquals(listOf(1, 2), route.profile.map { it.segmentOrdinal }.distinct())
        val tightlyBounded = dao.route(journey, pointLimit = 3)
        assertEquals(listOf(1.0, 5.0, 12.0), tightlyBounded.points.map { it.longitudeDegrees })
    }

    @Test
    fun persistedTrackPointsRetainGnssAndNetworkSourceKindAcrossReopen() {
        val store = RoomJourneyStore(database)
        store.open(header)
        store.append(header.id, batch(1, sourceKind = LocationSourceKind.GNSS))
        store.append(header.id, batch(2, sourceKind = LocationSourceKind.NETWORK))
        store.finish(header.id, RecordingCommit(RecordingResult.SAVED, batch(2, LocationSourceKind.NETWORK).checkpoint, 13_000L, 0L, 0L))

        reopen()
        val points = database.journeys().points(header.id.toString(), afterSequence = 0, limit = 8)
        assertEquals(listOf(LocationSourceKind.GNSS, LocationSourceKind.NETWORK), points.map { it.sourceKind })
    }

    private fun reopen() {
        database.close()
        database = MotionAtlasDatabase.open(context, databaseName)
    }

    private fun loadRail(): ReplayFixture {
        val data = context.assets.open("replay_baseline.json").bufferedReader().use { it.readText() }
        return ReplayFixture.parseAll(data).single { it.mode == TransportMode.RAIL }
    }

    private fun batch(sequence: Long, sourceKind: LocationSourceKind = LocationSourceKind.GNSS) = RecordingBatch(
        points = listOf(
            TrackPoint(
                sample = LocationSample(
                    utcTimeMillis = header.startedAtUtcMillis + sequence * 1_000,
                    elapsedRealtimeNanos = sequence * 1_000_000_000,
                    latitudeDegrees = 0.0,
                    longitudeDegrees = 0.0,
                    horizontalAccuracyMeters = 3.0,
                    sourceKind = sourceKind,
                ),
                sequence = sequence,
                segmentOrdinal = 1,
                boundary = null,
                speed = null,
            ),
        ),
        checkpoint = JourneyMetrics(
            mode = TransportMode.RAIL,
            acceptedPoints = sequence,
            segmentCount = 1,
            recordedDurationNanos = sequence * 1_000_000_000 + 200_000_000,
            observedDurationNanos = (sequence - 1) * 1_000_000_000,
            measuredDistanceMeters = 0.0,
            maxSpeedMetersPerSecond = null,
        ),
        checkpointAtUtcMillis = header.startedAtUtcMillis + sequence * 1_000 + 200,
    )
}
