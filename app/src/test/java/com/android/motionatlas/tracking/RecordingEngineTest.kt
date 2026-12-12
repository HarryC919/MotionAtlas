package com.android.motionatlas.tracking

import com.android.motionatlas.domain.FixRejection
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.SegmentBoundary
import com.android.motionatlas.domain.TrackPoint
import com.android.motionatlas.domain.TransportMode
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingEngineTest {
    @Test
    fun stopCommitsOnlyTheOrderedPrefixAndWaitsForFinalCommit() = Harness().use { h ->
        val id = h.start()
        h.store.finalGate = Gate()
        h.send(listOf(100, 200))
        assertEquals(Submission.QUEUED, h.engine.stop(id))
        h.store.finalGate?.awaitEntry()
        h.send(listOf(400), subscriptionIndex = 0)
        val stopping = h.await { it.phase == RecordingPhase.STOPPING && it.diagnostics.staleFixes == 1L }
        assertEquals(2L, stopping.metrics?.acceptedPoints)
        assertNull(h.store.snapshot().commit)
        assertEquals(Submission.COALESCED, h.engine.stop(id))

        h.store.finalGate?.release()
        val saved = h.await { it.phase == RecordingPhase.SAVED }
        assertEquals(listOf(1L, 2L), h.store.snapshot().points.map { it.sequence })
        assertEquals(saved.metrics, h.store.snapshot().commit?.metrics)
        assertEquals(RecordingResult.SAVED, h.store.snapshot().commit?.result)
        val threads = listOfNotNull(
            saved.diagnostics.acquisitionThread,
            saved.diagnostics.processingThread,
            saved.diagnostics.storageThread,
        )
        assertEquals(listOf(ACQUISITION_THREAD, PROCESSING_THREAD, STORAGE_THREAD), threads.map { it.name })
        assertEquals(3, threads.map { it.javaThreadId }.toSet().size)
    }

    @Test
    fun resumedRecordingRejectsTheRetiredSubscription() = Harness().use { h ->
        val id = h.start()
        h.send(listOf(100))
        val first = h.await { it.metrics?.acceptedPoints == 1L }
        assertEquals(MILLISECONDS.toNanos(100), first.firstPoint?.sample?.elapsedRealtimeNanos)
        assertEquals(MILLISECONDS.toNanos(100), first.latestPoint?.sample?.elapsedRealtimeNanos)
        h.advanceTo(200)
        assertEquals(Submission.QUEUED, h.engine.pause(id))
        val paused = h.await { it.phase == RecordingPhase.PAUSED && it.diagnostics.committedPoints == 1L }
        assertNull(paused.generation)
        assertEquals(MILLISECONDS.toNanos(100), paused.firstPoint?.sample?.elapsedRealtimeNanos)

        h.advanceTo(400)
        assertEquals(Submission.QUEUED, h.engine.resume(id))
        val resumed = h.await { it.phase == RecordingPhase.RECORDING && it.acquisitionReady }
        assertNotEquals(h.firstGeneration, resumed.generation)
        assertNull(resumed.latestFix)
        assertNull(resumed.latestPoint)
        assertEquals(MILLISECONDS.toNanos(100), resumed.firstPoint?.sample?.elapsedRealtimeNanos)
        h.send(listOf(500), subscriptionIndex = 0)
        h.send(listOf(600), subscriptionIndex = 1)
        h.await { it.diagnostics.staleFixes == 1L && it.metrics?.acceptedPoints == 2L }
        assertEquals(Submission.QUEUED, h.engine.stop(id))
        val saved = h.await { it.phase == RecordingPhase.SAVED }
        assertEquals(MILLISECONDS.toNanos(100), saved.firstPoint?.sample?.elapsedRealtimeNanos)
        assertEquals(2, saved.metrics?.segmentCount)
        assertEquals(SegmentBoundary.PAUSE, h.store.snapshot().points.last().boundary)
    }

    @Test
    fun retiredCallbacksCannotCrowdOutCurrentFixes() = Harness().use { h ->
        val id = h.start()
        h.send(listOf(100))
        h.await { it.metrics?.acceptedPoints == 1L }
        h.advanceTo(200)
        assertEquals(Submission.QUEUED, h.engine.pause(id))
        h.await { it.phase == RecordingPhase.PAUSED }
        h.advanceTo(400)
        assertEquals(Submission.QUEUED, h.engine.resume(id))
        h.await { it.phase == RecordingPhase.RECORDING && it.acquisitionReady }

        h.advanceTo(1_000)
        val gate = h.blockProcessorOnNextTimeRead()
        h.send(listOf(500), subscriptionIndex = 1)
        gate.awaitEntry()
        h.send((501..757).toList(), subscriptionIndex = 0)
        h.send(listOf(800), subscriptionIndex = 1)
        assertEquals(Submission.QUEUED, h.engine.stop(id))
        gate.release()

        val saved = h.await { it.phase == RecordingPhase.SAVED }
        assertEquals(3L, saved.metrics?.acceptedPoints)
        assertEquals(257L, saved.diagnostics.staleFixes)
        assertEquals(0L, saved.diagnostics.acquisitionDrops)
    }

    @Test
    fun failedRemovalInterruptsAndRetainsTheHandleForShutdown() = Harness().use { h ->
        val id = h.start()
        h.send(listOf(100))
        h.await { it.metrics?.acceptedPoints == 1L }
        h.source.failRemoval = true
        assertEquals(Submission.QUEUED, h.engine.stop(id))
        val interrupted = h.await { it.phase == RecordingPhase.INTERRUPTED }
        assertEquals(RecordingFailure.SOURCE, interrupted.failure)
        assertEquals(RecordingResult.INTERRUPTED, h.store.snapshot().commit?.result)
        assertEquals(Submission.REJECTED, h.engine.start(spec))

        h.source.failRemoval = false
        h.engine.close()
        assertTrue(h.source.detached.await(8, SECONDS))
    }

    @Test
    fun stopWhileOpeningKeepsAnEmptyCommittedJourney() = Harness().use { h ->
        h.store.openGate = Gate()
        assertEquals(Submission.QUEUED, h.engine.start(spec))
        h.store.openGate?.awaitEntry()
        val id = requireNotNull(h.await { it.phase == RecordingPhase.STARTING }.journey).id
        assertEquals(Submission.QUEUED, h.engine.stop(id))
        h.await { it.phase == RecordingPhase.STOPPING }
        h.advanceTo(400)
        h.store.openGate?.release()

        val saved = h.await { it.phase == RecordingPhase.SAVED }
        assertEquals(0L, saved.metrics?.recordedDurationNanos)
        assertEquals(0L, saved.metrics?.acceptedPoints)
        assertEquals(0, h.acquisition.call { h.source.subscriptionCount })
    }

    @Test
    fun aStopAlreadyRequestedWhenStartingNeverSubscribes() = Harness().use { h ->
        val id = UUID.randomUUID()
        assertEquals(Submission.QUEUED, h.engine.start(spec, id, stopOnOpen = RecordingResult.SAVED))

        val saved = h.await { it.phase == RecordingPhase.SAVED }
        assertEquals(id, saved.journey?.id)
        assertEquals(0L, saved.metrics?.acceptedPoints)
        assertEquals(0, h.acquisition.call { h.source.subscriptionCount })
    }

    @Test
    fun stopCanTargetTheQueuedStartBeforeTheFirstSnapshot() = Harness().use { h ->
        val id = UUID.randomUUID()
        val gate = h.blockProcessorOnNextWallTimeRead()
        assertEquals(Submission.QUEUED, h.engine.start(spec, id))
        gate.awaitEntry()
        assertEquals(Submission.QUEUED, h.engine.stop(id))
        assertEquals(Submission.COALESCED, h.engine.stop(id))
        gate.release()

        val saved = h.await { it.phase == RecordingPhase.SAVED }
        assertEquals(id, saved.journey?.id)
        assertEquals(0, h.acquisition.call { h.source.subscriptionCount })
    }

    @Test
    fun secondStartIsBusyWhileTheFirstCommandIsBeingClaimed(): Unit = Harness().use { h ->
        val gate = h.blockProcessorOnNextWallTimeRead()
        assertEquals(Submission.QUEUED, h.engine.start(spec))
        gate.awaitEntry()
        assertEquals(Submission.BUSY, h.engine.start(spec))
        gate.release()
        h.await { it.phase == RecordingPhase.RECORDING && it.acquisitionReady }
    }

    @Test
    fun closingWhileFinalizingRetainsTheCommittedOutcome() = Harness().use { h ->
        val id = h.start()
        h.send(listOf(100))
        h.await { it.metrics?.acceptedPoints == 1L }
        h.store.finalGate = Gate()
        assertEquals(Submission.QUEUED, h.engine.stop(id))
        h.store.finalGate?.awaitEntry()
        h.engine.close()
        h.store.finalGate?.release()

        val closed = h.await { it.phase == RecordingPhase.CLOSED }
        assertEquals(RecordingResult.SAVED, closed.committedResult)
        assertEquals(1L, closed.metrics?.acceptedPoints)
    }

    @Test
    fun reservedStopSlotSurvivesAFullSampleQueue() = Harness().use { h ->
        val id = h.start()
        h.advanceTo(1_000)
        val processorGate = h.blockProcessorOnNextTimeRead()
        h.send(listOf(1))
        processorGate.awaitEntry()
        h.send((2..260).toList())
        assertEquals(Submission.QUEUED, h.engine.stop(id))
        assertEquals(Submission.COALESCED, h.engine.stop(id))
        processorGate.release()

        val saved = h.await { it.phase == RecordingPhase.SAVED }
        assertEquals(256, saved.diagnostics.sampleQueueHighWater)
        assertTrue(saved.diagnostics.inboxHighWater >= 257)
        assertEquals(3L, saved.diagnostics.acquisitionDrops)
        assertEquals(257L, saved.metrics?.acceptedPoints)
        assertEquals(3L, h.store.snapshot().commit?.acquisitionDrops)
        println("Full sample queue: ${saved.diagnostics}")
    }

    @Test
    fun acquisitionOverflowStartsANewSegmentWhenRecordingContinues() = Harness().use { h ->
        val id = h.start()
        h.advanceTo(1_000)
        val gate = h.blockProcessorOnNextTimeRead()
        h.send(listOf(1))
        gate.awaitEntry()
        h.send((2..260).toList())
        gate.release()
        h.await { it.metrics?.acceptedPoints == 257L && it.diagnostics.committedPoints >= 256L }
        h.send(listOf(500))
        assertEquals(Submission.QUEUED, h.engine.stop(id))
        val saved = h.await { it.phase == RecordingPhase.SAVED }
        assertEquals(258L, saved.metrics?.acceptedPoints)
        assertEquals(2, saved.metrics?.segmentCount)
        assertEquals(SegmentBoundary.SOURCE_DROP, h.store.snapshot().points.last().boundary)
    }

    @Test
    fun blockedWriterKeepsProcessingAndBoundsTheHeldBatch() = Harness().use { h ->
        val id = h.start()
        h.advanceTo(1_000)
        h.store.appendGate = Gate()
        h.send((1..32).toList())
        h.store.appendGate?.awaitEntry()
        for (end in listOf(96, 160, 224, 288)) {
            h.send((end - 63..end).toList())
            h.await { it.metrics?.acceptedPoints == end.toLong() }
        }
        h.send(listOf(289))
        val congested = h.await { it.diagnostics.storageBackpressureDrops == 1L }
        assertEquals(8, congested.diagnostics.storageOutstandingHighWater)
        assertEquals(32, congested.diagnostics.heldBatchHighWater)
        assertEquals(0L, congested.diagnostics.committedPoints)
        assertEquals(288L, congested.metrics?.acceptedPoints)
        assertTrue(congested.diagnostics.processingThread?.name == PROCESSING_THREAD)
        assertEquals(STORAGE_THREAD, h.store.snapshot().writerThread)
        println("Blocked writer: ${congested.diagnostics}")

        h.store.appendGate?.release()
        h.await { it.diagnostics.committedPoints == 288L }
        h.send(listOf(300))
        h.await { it.metrics?.acceptedPoints == 289L }
        assertEquals(Submission.QUEUED, h.engine.stop(id))
        val saved = h.await { it.phase == RecordingPhase.SAVED }
        assertEquals(2, saved.metrics?.segmentCount)
        assertEquals(289, h.store.snapshot().points.size)
        assertEquals(SegmentBoundary.STORAGE_BACKPRESSURE, h.store.snapshot().points.last().boundary)
    }

    @Test
    fun aFailedWriteFencesQueuedBatchesForThatJourney() = Harness().use { h ->
        val id = h.start()
        h.advanceTo(1_000)
        h.store.failAppendNumber = 2
        h.send((1..32).toList())
        h.await { it.diagnostics.committedPoints == 32L }
        h.store.appendGate = Gate()
        h.send((33..64).toList())
        h.store.appendGate?.awaitEntry()
        h.send((65..96).toList())
        h.await { it.metrics?.acceptedPoints == 96L }
        assertEquals(Submission.QUEUED, h.engine.stop(id))
        h.store.appendGate?.release()

        val error = h.await { it.phase == RecordingPhase.ERROR }
        assertEquals(RecordingFailure.STORAGE, error.failure)
        assertEquals(32, h.store.snapshot().points.size)
        assertEquals(2, h.store.snapshot().appendCalls)
        assertNull(h.store.snapshot().commit)
        assertEquals(1L, error.diagnostics.writeFailures)
    }

    @Test
    fun failedOpeningNeverSubscribes() = Harness().use { h ->
        h.store.failOpen = true
        assertEquals(Submission.QUEUED, h.engine.start(spec))
        val error = h.await { it.phase == RecordingPhase.ERROR }
        assertEquals(RecordingFailure.STORAGE, error.failure)
        assertNull(error.committedResult)
        assertEquals(0, h.acquisition.call { h.source.subscriptionCount })
    }

    @Test
    fun failedFinalCommitPreservesTheCommittedPointPrefix() = Harness().use { h ->
        val id = h.start()
        h.send(listOf(100, 200))
        h.store.failFinish = true
        assertEquals(Submission.QUEUED, h.engine.stop(id))
        val error = h.await { it.phase == RecordingPhase.ERROR }
        assertNull(error.committedResult)
        assertEquals(2, h.store.snapshot().points.size)
        assertNull(h.store.snapshot().commit)
    }

    @Test
    fun activeSnapshotsExposeLiveTrailSegmentsAndAcceleration() {
        Harness().use { h ->
            val id = h.start()
            h.advanceTo(2_000)
            h.acquisition.call {
                h.source.send(sample(0).copy(speedMetersPerSecond = 5.0), -1)
                h.source.send(sample(1_000).copy(longitudeDegrees = 0.0001, speedMetersPerSecond = 7.0), -1)
            }
            val active = h.await { it.metrics?.acceptedPoints == 2L }
            assertEquals(2, active.liveTrail.size)
            assertEquals(1, active.liveTrail.first().segmentOrdinal)
            assertEquals(2.0, requireNotNull(active.latestAccelerationMetersPerSecondSquared), 1e-6)

            assertEquals(Submission.QUEUED, h.engine.pause(id))
            val paused = h.await { it.phase == RecordingPhase.PAUSED }
            assertEquals(2, paused.liveTrail.size)
            assertNull(paused.latestAccelerationMetersPerSecondSquared)

            assertEquals(Submission.QUEUED, h.engine.stop(id))
            val saved = h.await { it.phase == RecordingPhase.SAVED }
            assertEquals(2, saved.liveTrail.size)
        }
    }

    @Test
    fun diagnosticsReportRejectionReasonsAndLatencyHooks() {
        val handoffs = mutableListOf<Long>()
        val commits = mutableListOf<Pair<Int, Long>>()
        val listener = object : RecordingLatencyListener {
            override fun onFixHandoff(handoffNanos: Long) { handoffs.add(handoffNanos) }
            override fun onBatchCommit(batchSize: Int, commitNanos: Long) { commits.add(batchSize to commitNanos) }
        }
        Harness(listener).use { h ->
            val id = h.start()
            h.advanceTo(1_000)
            h.acquisition.call {
                h.source.send(sample(100), -1)
                h.source.send(sample(200).copy(horizontalAccuracyMeters = 200.0), -1)
                h.source.send(sample(200), -1)
                h.source.send(sample(200), -1)
                h.source.send(sample(300).copy(latitudeDegrees = 5.0), -1)
            }
            h.await { it.diagnostics.dequeuedFixes == 5L }
            assertEquals(Submission.QUEUED, h.engine.stop(id))
            val saved = h.await { it.phase == RecordingPhase.SAVED }
            assertEquals(2L, saved.metrics?.acceptedPoints)
            assertEquals(3L, saved.diagnostics.invalidFixes)
            assertEquals(
                mapOf(
                    FixRejection.NON_INCREASING_TIME to 1L,
                    FixRejection.WEAK_ACCURACY to 1L,
                    FixRejection.IMPLAUSIBLE_JUMP to 1L,
                ),
                saved.diagnostics.rejectionCounts,
            )
            assertEquals(5, handoffs.size)
            assertEquals(1, commits.size)
            assertEquals(2, commits.single().first)
        }
    }

    private class Harness(latencyListener: RecordingLatencyListener? = null) : AutoCloseable {
        val acquisition = HostAcquisitionThread()
        val source = ManualSource()
        val store = TestStore()
        private val elapsed = AtomicLong()
        private val blockClock = AtomicReference<Gate?>()
        private val blockWallTime = AtomicReference<Gate?>()
        private val clockGates = mutableListOf<Gate>()
        val engine = RecordingEngine(
            source,
            store,
            acquisition,
            ::readElapsed,
            ::readWallTime,
            latencyListener = latencyListener,
        )
        var firstGeneration: Long? = null
            private set

        fun start(): UUID {
            assertEquals(Submission.QUEUED, engine.start(spec))
            val snapshot = await { it.phase == RecordingPhase.RECORDING && it.acquisitionReady }
            firstGeneration = snapshot.generation
            return requireNotNull(snapshot.journey).id
        }

        fun advanceTo(ms: Int) {
            elapsed.set(MILLISECONDS.toNanos(ms.toLong()))
        }

        fun send(times: List<Int>, subscriptionIndex: Int = -1) {
            val maxTime = MILLISECONDS.toNanos(times.last().toLong())
            elapsed.accumulateAndGet(maxTime, ::maxOf)
            acquisition.call {
                for (ms in times) source.send(sample(ms), subscriptionIndex)
            }
        }

        fun await(predicate: (RecordingSnapshot) -> Boolean): RecordingSnapshot = runBlocking {
            withTimeout(8_000) { engine.state.first(predicate) }
        }

        fun blockProcessorOnNextTimeRead(): Gate {
            val gate = Gate()
            clockGates.add(gate)
            check(blockClock.compareAndSet(null, gate))
            return gate
        }

        fun blockProcessorOnNextWallTimeRead(): Gate {
            val gate = Gate()
            clockGates.add(gate)
            check(blockWallTime.compareAndSet(null, gate))
            return gate
        }

        private fun readElapsed(): Long {
            if (Thread.currentThread().name == PROCESSING_THREAD) blockClock.getAndSet(null)?.block()
            return elapsed.get()
        }

        private fun readWallTime(): Long {
            blockWallTime.getAndSet(null)?.block()
            return 0L
        }

        override fun close() {
            clockGates.forEach(Gate::release)
            store.releaseGates()
            engine.close()
            await { it.phase == RecordingPhase.CLOSED }
        }
    }

    private class HostAcquisitionThread : AcquisitionThread {
        private val executor = Executors.newSingleThreadExecutor { Thread(it, ACQUISITION_THREAD) }

        override fun post(task: Runnable) = executor.execute(task)

        fun <T> call(action: () -> T): T =
            CompletableFuture.supplyAsync(action, executor).get(8, SECONDS)

        override fun close() = executor.shutdown()
    }

    private class ManualSource : LocationSource {
        private val callbacks = mutableListOf<(LocationSample) -> Unit>()
        private var active = false
        @Volatile var failRemoval = false
        val detached = CountDownLatch(1)
        val subscriptionCount get() = callbacks.size

        override fun subscribe(onFix: (LocationSample) -> Unit): AutoCloseable {
            check(!active)
            active = true
            callbacks.add(onFix)
            return AutoCloseable {
                if (failRemoval) error("Synthetic listener removal failure")
                active = false
                detached.countDown()
            }
        }

        fun send(sample: LocationSample, index: Int) {
            val receiver = if (index < 0) callbacks.last() else callbacks[index]
            receiver(sample)
        }
    }

    private class Gate {
        private val entered = CountDownLatch(1)
        private val unblocked = CountDownLatch(1)

        fun block() {
            entered.countDown()
            check(unblocked.await(8, SECONDS)) { "Worker gate timed out" }
        }

        fun awaitEntry() {
            assertTrue("Worker did not reach the gate", entered.await(8, SECONDS))
        }

        fun release() = unblocked.countDown()
    }

    private class TestStore : JourneyStore {
        @Volatile var openGate: Gate? = null
        @Volatile var appendGate: Gate? = null
        @Volatile var finalGate: Gate? = null
        @Volatile var failAppendNumber: Int? = null
        @Volatile var failOpen = false
        @Volatile var failFinish = false
        private var record: StoreView = StoreView()

        override fun open(header: RecordingHeader) {
            openGate?.block()
            if (failOpen) error("Synthetic opening failure")
            synchronized(this) { record = StoreView(writerThread = Thread.currentThread().name) }
        }

        override fun append(journeyId: UUID, batch: RecordingBatch) {
            val number = synchronized(this) {
                record = record.copy(appendCalls = record.appendCalls + 1)
                record.appendCalls
            }
            appendGate?.block()
            if (number == failAppendNumber) error("Synthetic storage failure")
            synchronized(this) { record = record.copy(points = record.points + batch.points) }
        }

        override fun finish(journeyId: UUID, commit: RecordingCommit) {
            finalGate?.block()
            if (failFinish) error("Synthetic final commit failure")
            synchronized(this) { record = record.copy(commit = commit) }
        }

        @Synchronized fun snapshot(): StoreView = record

        fun releaseGates() {
            openGate?.release()
            appendGate?.release()
            finalGate?.release()
        }
    }

    private data class StoreView(
        val points: List<TrackPoint> = emptyList(),
        val commit: RecordingCommit? = null,
        val appendCalls: Int = 0,
        val writerThread: String? = null,
    )

    companion object {
        private val spec = RecordingSpec(TransportMode.RAIL, "high_speed_rail", JourneySource.SIMULATION)

        private fun sample(ms: Int) = LocationSample(
            utcTimeMillis = ms.toLong(),
            elapsedRealtimeNanos = MILLISECONDS.toNanos(ms.toLong()),
            latitudeDegrees = 0.0,
            longitudeDegrees = 0.0,
            horizontalAccuracyMeters = 3.0,
            speedMetersPerSecond = 0.0,
        )
    }
}
