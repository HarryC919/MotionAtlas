package com.android.motionatlas.tracking

import android.content.Context
import android.os.Handler
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.motionatlas.MainActivity
import com.android.motionatlas.data.ATLAS_POINT_LIMIT
import com.android.motionatlas.data.DETAIL_POINT_LIMIT
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.data.MotionAtlasDatabase
import com.android.motionatlas.data.RoomJourneyStore
import com.android.motionatlas.data.route
import com.android.motionatlas.domain.Altitude
import com.android.motionatlas.domain.AltitudeDatum
import com.android.motionatlas.domain.FixRejection
import com.android.motionatlas.domain.JourneyMetrics
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.TransportMode
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PipelineEvaluationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val databaseName = "motionatlas-eval-${UUID.randomUUID()}.db"
    private lateinit var database: MotionAtlasDatabase

    @Before
    fun openDatabase() {
        database = MotionAtlasDatabase.open(context, databaseName)
    }

    @After
    fun closeDatabase() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun reproducibleOneHzAndStressReplayMeasurements() = runBlocking<Unit> {
        // Keep the app foregrounded so OEM background freezers (e.g. ColorOS HANS) do not freeze
        // the headless test process between paced synthetic ticks.
        ActivityScenario.launch(MainActivity::class.java).use {
            // One warm-up plus three measured runs per rate, matching docs/evaluation/README.md.
            runRateSeries(label = "1Hz_6pts", count = 6, intervalMillis = 1_000L, warmups = 1, measuredRuns = 3)
            runRateSeries(label = "100Hz_320pts", count = 320, intervalMillis = 10L, warmups = 1, measuredRuns = 3)
        }
    }

    @Test
    fun blockedWriterOverlapsAcquisitionAndProcessingOnAndroid() = runBlocking<Unit> {
        val appendEntered = CountDownLatch(1)
        val allowAppendFinish = CountDownLatch(1)
        val firstAppend = AtomicBoolean(true)
        val durable = RoomJourneyStore(database)
        val delayedStore = object : JourneyStore by durable {
            override fun append(journeyId: UUID, batch: RecordingBatch) {
                if (firstAppend.compareAndSet(true, false)) {
                    appendEntered.countDown()
                    check(allowAppendFinish.await(5, SECONDS))
                }
                durable.append(journeyId, batch)
            }
        }
        val acquisition = HandlerAcquisitionThread()
        val handler = Handler(acquisition.looper)
        val source = EmittingSource(acquisition)
        val elapsed = AtomicLong(0L)
        val utcBase = 1_796_500_000_000L
        val engine = RecordingEngine(
            source = source,
            store = delayedStore,
            acquisitionThread = acquisition,
            elapsedRealtimeNanos = { elapsed.get() },
            utcMillis = { utcBase + elapsed.get() / 1_000_000L },
            osThreadId = Process::myTid,
            tracer = AndroidWorkerTracer,
        )
        try {
            val spec = RecordingSpec(TransportMode.RAIL, "high_speed_rail", JourneySource.SIMULATION)
            assertEquals(Submission.QUEUED, engine.start(spec))
            val started = withTimeout(5_000) { engine.state.first { it.acquisitionReady } }
            val id = requireNotNull(started.journey).id

            // Emit 160 fixes at ~100 Hz while the first 32-point SQLite append is held open.
            val totalFixes = 160
            for (index in 1..totalFixes) {
                val sampleElapsed = index * 1_000_000_000L
                val sample = railSample(index, utcBase, sampleElapsed)
                handler.postDelayed(
                    {
                        elapsed.accumulateAndGet(sampleElapsed, ::maxOf)
                        source.emitOnCurrentThread(sample)
                    },
                    (index - 1) * 8L,
                )
            }
            assertTrue("Storage worker did not enter first append", appendEntered.await(5, SECONDS))
            val overlapping = withTimeout(5_000) {
                engine.state.first { (it.metrics?.acceptedPoints ?: 0L) >= 96L }
            }
            assertEquals(0L, overlapping.diagnostics.committedPoints)
            assertTrue(overlapping.diagnostics.storageOutstandingHighWater >= 2)
            Log.i(
                TAG,
                "overlap acceptedWhileFirstWriteBlocked=${overlapping.metrics?.acceptedPoints} " +
                    "committed=${overlapping.diagnostics.committedPoints} " +
                    "storageOutstandingPeak=${overlapping.diagnostics.storageOutstandingHighWater}",
            )
            allowAppendFinish.countDown()

            withTimeout(10_000) { engine.state.first { it.diagnostics.dequeuedFixes >= totalFixes.toLong() } }
            assertEquals(Submission.QUEUED, engine.stop(id))
            val saved = withTimeout(10_000) { engine.state.first { it.phase == RecordingPhase.SAVED } }
            assertEquals(totalFixes.toLong(), saved.diagnostics.committedPoints)
            assertEquals(0L, saved.diagnostics.acquisitionDrops)
            assertEquals(0L, saved.diagnostics.storageBackpressureDrops)
            val tids = listOfNotNull(
                saved.diagnostics.acquisitionThread?.osThreadId,
                saved.diagnostics.processingThread?.osThreadId,
                saved.diagnostics.storageThread?.osThreadId,
            ).toSet()
            assertEquals(3, tids.size)
        } finally {
            allowAppendFinish.countDown()
            engine.close()
            withTimeout(5_000) { engine.state.first { it.phase == RecordingPhase.CLOSED } }
        }
    }

    @Test
    fun longRailRouteFiveThousandPointsSamplesFastAndPreservesBoundaries() = runBlocking<Unit> {
        val totalPoints = 5_000
        val acquisition = HandlerAcquisitionThread()
        val source = EmittingSource(acquisition)
        val elapsed = AtomicLong(0L)
        val utcBase = 1_796_510_000_000L
        val engine = RecordingEngine(
            source = source,
            store = RoomJourneyStore(database),
            acquisitionThread = acquisition,
            elapsedRealtimeNanos = { elapsed.get() },
            utcMillis = { utcBase + elapsed.get() / 1_000_000L },
            osThreadId = Process::myTid,
            tracer = AndroidWorkerTracer,
        )
        val id: UUID
        val startWall = SystemClock.elapsedRealtimeNanos()
        try {
            val spec = RecordingSpec(TransportMode.RAIL, "high_speed_rail", JourneySource.LIVE)
            assertEquals(Submission.QUEUED, engine.start(spec))
            val started = withTimeout(5_000) { engine.state.first { it.acquisitionReady } }
            id = requireNotNull(started.journey).id

            var simulatedSeconds = 0L
            // Emit in 128-point chunks so acquisition never overflows the 256-slot sample semaphore.
            var index = 1
            while (index <= totalPoints) {
                val chunkEnd = minOf(index + 127, totalPoints)
                val samples = ArrayList<LocationSample>(chunkEnd - index + 1)
                for (seq in index..chunkEnd) {
                    // Simulate two tunnel FIX_GAP outages (10 s) and one station gap (20 s) across 4 segments.
                    simulatedSeconds += when (seq) {
                        1_251, 2_501 -> 10L
                        3_751 -> 20L
                        else -> 1L
                    }
                    samples.add(railSample(seq, utcBase, simulatedSeconds * 1_000_000_000L))
                }
                val chunkMaxElapsed = simulatedSeconds * 1_000_000_000L
                elapsed.set(chunkMaxElapsed)
                acquisition.post {
                    for (sample in samples) source.emitOnCurrentThread(sample)
                }
                val targetDequeued = chunkEnd.toLong()
                val targetCommitted = (chunkEnd - 128).coerceAtLeast(0).toLong()
                withTimeout(15_000) {
                    engine.state.first {
                        it.diagnostics.dequeuedFixes >= targetDequeued &&
                            it.diagnostics.committedPoints >= targetCommitted
                    }
                }
                index = chunkEnd + 1
            }

            assertEquals(Submission.QUEUED, engine.stop(id))
            val saved = withTimeout(20_000) { engine.state.first { it.phase == RecordingPhase.SAVED } }
            val commitElapsedMs = (SystemClock.elapsedRealtimeNanos() - startWall) / 1_000_000.0
            assertEquals(totalPoints.toLong(), saved.diagnostics.committedPoints)
            assertEquals(4, saved.metrics?.segmentCount)
            assertEquals(0L, saved.diagnostics.acquisitionDrops)
            assertEquals(0L, saved.diagnostics.storageBackpressureDrops)

            val dao = database.journeys()
            val journey = requireNotNull(dao.find(id.toString()))
            assertEquals(JourneyStatus.SAVED, journey.status)
            assertEquals(totalPoints.toLong(), journey.acceptedPoints)
            assertEquals(4, journey.segmentCount)

            val detailStart = SystemClock.elapsedRealtimeNanos()
            val detailRoute = dao.route(journey, DETAIL_POINT_LIMIT)
            val detailMs = (SystemClock.elapsedRealtimeNanos() - detailStart) / 1_000_000.0

            val atlasStart = SystemClock.elapsedRealtimeNanos()
            val atlasRoute = dao.route(journey, ATLAS_POINT_LIMIT)
            val atlasMs = (SystemClock.elapsedRealtimeNanos() - atlasStart) / 1_000_000.0

            assertTrue(detailRoute.simplified)
            assertTrue(atlasRoute.simplified)
            assertTrue(detailRoute.points.size <= DETAIL_POINT_LIMIT)
            assertTrue(atlasRoute.points.size <= ATLAS_POINT_LIMIT)
            assertEquals(listOf(1, 2, 3, 4), detailRoute.points.map { it.segmentOrdinal }.distinct())
            assertEquals(listOf(1, 2, 3, 4), atlasRoute.points.map { it.segmentOrdinal }.distinct())
            val finalLon = railSample(totalPoints, utcBase, 0L).longitudeDegrees
            assertEquals(finalLon, detailRoute.points.last().longitudeDegrees, 1e-9)
            assertEquals(finalLon, atlasRoute.points.last().longitudeDegrees, 1e-9)

            Log.i(
                TAG,
                String.format(
                    Locale.US,
                    "long_route points=%d segments=%d ingestMs=%.1f throughput=%.0fpts/s " +
                        "detailPts=%d detailMs=%.2f atlasPts=%d atlasMs=%.2f " +
                        "maxHandoffMs=%.2f maxCommitMs=%.2f",
                    totalPoints,
                    journey.segmentCount,
                    commitElapsedMs,
                    totalPoints / (commitElapsedMs / 1_000.0),
                    detailRoute.points.size,
                    detailMs,
                    atlasRoute.points.size,
                    atlasMs,
                    saved.diagnostics.maxHandoffNanos / 1_000_000.0,
                    saved.diagnostics.maxBatchCommitNanos / 1_000_000.0,
                ),
            )
        } finally {
            engine.close()
            withTimeout(5_000) { engine.state.first { it.phase == RecordingPhase.CLOSED } }
        }
    }

    @Test
    fun liveDiagnosticsRecorderPersistsRedactedSummaryAndRestoresState() {
        val prefs = context.getSharedPreferences("motionatlas_live_diagnostics", Context.MODE_PRIVATE)
        val original = prefs.getString("records", null)
        try {
            val snapshot = RecordingSnapshot(
                phase = RecordingPhase.SAVED,
                journey = RecordingHeader(
                    UUID.randomUUID(),
                    RecordingSpec(TransportMode.RAIL, "high_speed_rail", JourneySource.LIVE),
                    1_796_500_000_000L,
                ),
                metrics = JourneyMetrics(
                    mode = TransportMode.RAIL,
                    acceptedPoints = 42L,
                    segmentCount = 2,
                    recordedDurationNanos = 50_000_000_000L,
                    observedDurationNanos = 41_000_000_000L,
                    measuredDistanceMeters = 3_400.0,
                    maxSpeedMetersPerSecond = 85.0,
                ),
                diagnostics = RecordingDiagnostics(
                    acquisitionThread = WorkerIdentity(ACQUISITION_THREAD, 1L, 1001),
                    processingThread = WorkerIdentity(PROCESSING_THREAD, 2L, 1002),
                    storageThread = WorkerIdentity(STORAGE_THREAD, 3L, 1003),
                    callbacks = 45L,
                    admittedFixes = 45L,
                    dequeuedFixes = 45L,
                    invalidFixes = 3L,
                    rejectionCounts = mapOf(FixRejection.WEAK_ACCURACY to 2L, FixRejection.IMPLAUSIBLE_JUMP to 1L),
                    committedPoints = 42L,
                    sampleQueueHighWater = 4,
                    inboxHighWater = 5,
                    storageOutstandingHighWater = 2,
                    maxHandoffNanos = 250_000L,
                    maxBatchCommitNanos = 4_500_000L,
                ),
            )
            LiveDiagnosticsRecorder.record(context, snapshot)
            val latest = LiveDiagnosticsRecorder.recent(context).first()
            assertEquals("SAVED", latest.phase)
            assertEquals("rail", latest.modeId)
            assertEquals("high_speed_rail", latest.subtypeId)
            assertEquals(42L, latest.acceptedPoints)
            assertEquals("weak_accuracy=2, implausible_jump=1", latest.rejectionSummary)
            assertEquals(
                listOf(
                    "$ACQUISITION_THREAD (TID 1001)",
                    "$PROCESSING_THREAD (TID 1002)",
                    "$STORAGE_THREAD (TID 1003)",
                ),
                latest.workers,
            )
        } finally {
            prefs.edit(commit = true) {
                if (original == null) remove("records") else putString("records", original)
            }
        }
    }

    private suspend fun runRateSeries(
        label: String,
        count: Int,
        intervalMillis: Long,
        warmups: Int,
        measuredRuns: Int,
    ) {
        for (attempt in 1..(warmups + measuredRuns)) {
            val isWarmup = attempt <= warmups
            val runIndex = attempt - warmups
            val handoffs = Collections.synchronizedList(ArrayList<Long>(count))
            val commits = Collections.synchronizedList(ArrayList<Long>())
            val listener = object : RecordingLatencyListener {
                override fun onFixHandoff(handoffNanos: Long) { handoffs.add(handoffNanos) }
                override fun onBatchCommit(batchSize: Int, commitNanos: Long) { commits.add(commitNanos) }
            }
            val acquisition = HandlerAcquisitionThread()
            val handler = Handler(acquisition.looper)
            val source = EmittingSource(acquisition)
            val elapsed = AtomicLong(0L)
            val utcBase = 1_796_500_000_000L + attempt * 60_000L
            val engine = RecordingEngine(
                source = source,
                store = RoomJourneyStore(database),
                acquisitionThread = acquisition,
                elapsedRealtimeNanos = { elapsed.get() },
                utcMillis = { utcBase + elapsed.get() / 1_000_000L },
                osThreadId = Process::myTid,
                tracer = AndroidWorkerTracer,
                latencyListener = listener,
            )
            try {
                val spec = RecordingSpec(TransportMode.RAIL, "high_speed_rail", JourneySource.SIMULATION)
                assertEquals(Submission.QUEUED, engine.start(spec))
                val started = withTimeout(5_000) { engine.state.first { it.acquisitionReady } }
                val id = requireNotNull(started.journey).id

                val wallStart = SystemClock.elapsedRealtimeNanos()
                val emittedAll = CountDownLatch(1)
                for (index in 1..count) {
                    val sampleElapsed = index * 1_000_000_000L
                    val sample = railSample(index, utcBase, sampleElapsed)
                    val delayMs = (index - 1) * intervalMillis
                    handler.postDelayed(
                        {
                            elapsed.accumulateAndGet(sampleElapsed, ::maxOf)
                            source.emitOnCurrentThread(sample)
                            if (index == count) emittedAll.countDown()
                        },
                        delayMs,
                    )
                }
                assertTrue("Timed out emitting $label", emittedAll.await((count * intervalMillis) + 10_000L, MILLISECONDS))
                withTimeout(15_000) { engine.state.first { it.diagnostics.dequeuedFixes >= count.toLong() } }
                assertEquals(Submission.QUEUED, engine.stop(id))
                val saved = withTimeout(15_000) { engine.state.first { it.phase == RecordingPhase.SAVED } }
                val wallMs = (SystemClock.elapsedRealtimeNanos() - wallStart) / 1_000_000.0

                val d = saved.diagnostics
                assertEquals(count.toLong(), d.committedPoints)
                assertEquals(0L, d.acquisitionDrops)
                assertEquals(0L, d.storageBackpressureDrops)
                assertEquals(0L, d.invalidFixes)
                assertEquals(0L, d.writeFailures)
                val tids = listOfNotNull(
                    d.acquisitionThread?.osThreadId,
                    d.processingThread?.osThreadId,
                    d.storageThread?.osThreadId,
                ).toSet()
                assertEquals(3, tids.size)

                if (!isWarmup) {
                    val handoffSorted = handoffs.sorted()
                    val commitSorted = commits.sorted()
                    Log.i(
                        TAG,
                        String.format(
                            Locale.US,
                            "benchmark=%s run=%d wallMs=%.1f rate=%.1fpts/s committed=%d batches=%d " +
                                "drops=%d/%d peaks(sample/inbox/store)=%d/%d/%d " +
                                "handoffMs(p50/p95/max)=%.3f/%.3f/%.3f " +
                                "commitMs(p50/p95/max)=%.3f/%.3f/%.3f " +
                                "tids(acq/proc/store)=%s/%s/%s",
                            label,
                            runIndex,
                            wallMs,
                            count / (wallMs / 1_000.0),
                            d.committedPoints,
                            commitSorted.size,
                            d.acquisitionDrops,
                            d.storageBackpressureDrops,
                            d.sampleQueueHighWater,
                            d.inboxHighWater,
                            d.storageOutstandingHighWater,
                            percentileMs(handoffSorted, 0.50),
                            percentileMs(handoffSorted, 0.95),
                            d.maxHandoffNanos / 1_000_000.0,
                            percentileMs(commitSorted, 0.50),
                            percentileMs(commitSorted, 0.95),
                            d.maxBatchCommitNanos / 1_000_000.0,
                            d.acquisitionThread?.osThreadId,
                            d.processingThread?.osThreadId,
                            d.storageThread?.osThreadId,
                        ),
                    )
                }
            } finally {
                engine.close()
                withTimeout(5_000) { engine.state.first { it.phase == RecordingPhase.CLOSED } }
            }
        }
    }

    private fun railSample(sequence: Int, utcBaseMillis: Long, elapsedNanos: Long): LocationSample = LocationSample(
        utcTimeMillis = utcBaseMillis + elapsedNanos / 1_000_000L,
        elapsedRealtimeNanos = elapsedNanos,
        latitudeDegrees = 0.0,
        longitudeDegrees = (sequence - 1) * 0.00076, // ~84.5 m per 1 s step at equator (~304 km/h)
        horizontalAccuracyMeters = 4.0,
        speedMetersPerSecond = 84.5,
        speedAccuracyMetersPerSecond = 0.4,
        courseDegrees = 90.0,
        altitude = Altitude(45.0, AltitudeDatum.WGS84_ELLIPSOID),
    )

    private fun percentileMs(sortedNanos: List<Long>, quantile: Double): Double {
        if (sortedNanos.isEmpty()) return 0.0
        val index = ((sortedNanos.size - 1) * quantile).toInt().coerceIn(0, sortedNanos.lastIndex)
        return sortedNanos[index] / 1_000_000.0
    }

    private class EmittingSource(private val thread: HandlerAcquisitionThread) : LocationSource {
        @Volatile private var callback: ((LocationSample) -> Unit)? = null

        override fun subscribe(onFix: (LocationSample) -> Unit): AutoCloseable {
            check(callback == null)
            callback = onFix
            return AutoCloseable { callback = null }
        }

        fun emitOnCurrentThread(sample: LocationSample) {
            check(android.os.Looper.myLooper() === thread.looper)
            callback?.invoke(sample)
        }
    }

    companion object {
        private const val TAG = "MotionAtlasEval"
    }
}
