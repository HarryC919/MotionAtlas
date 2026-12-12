package com.android.motionatlas.tracking

import com.android.motionatlas.domain.FixRejection
import com.android.motionatlas.domain.FixResult
import com.android.motionatlas.domain.JourneyAccumulator
import com.android.motionatlas.domain.JourneyMetrics
import com.android.motionatlas.domain.LiveTrailBuffer
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.SegmentBoundary
import com.android.motionatlas.domain.TrackPoint
import com.android.motionatlas.domain.TrailPoint
import java.util.Collections
import java.util.EnumMap
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit.NANOSECONDS
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val MAX_QUEUED_FIXES = 256
private const val INBOX_CAPACITY = 272
private const val BATCH_SIZE = 32
private const val BATCH_WAIT_NANOS = 5_000_000_000L

/** Coordinates one recording at a time. Only the processing loop mutates a session. */
internal class RecordingEngine(
    source: LocationSource,
    store: JourneyStore,
    acquisitionThread: AcquisitionThread,
    private val elapsedRealtimeNanos: () -> Long,
    private val utcMillis: () -> Long,
    private val osThreadId: () -> Int? = { null },
    private val tracer: WorkerTracer = NoOpWorkerTracer,
    private val latencyListener: RecordingLatencyListener? = null,
) : AutoCloseable {
    private val mutableState = MutableStateFlow(RecordingSnapshot())
    val state = mutableState.asStateFlow()

    private val inbox = ArrayBlockingQueue<Event>(INBOX_CAPACITY)
    private val fixSlots = Semaphore(MAX_QUEUED_FIXES)
    private val sampleHighWater = AtomicInteger()
    private val inboxHighWater = AtomicInteger()
    private val submissions = Any()
    private var ordinaryPending = false
    private var pendingStartId: UUID? = null
    private var terminalPending: UUID? = null
    private var commandState = RecordingSnapshot()
    private var closing = false

    private val pendingSource = AtomicReference<AcquisitionApplied?>()
    private val retiredWakePending = AtomicBoolean()
    private val acquisition = AcquisitionWorker(
        source, acquisitionThread, osThreadId, ::offerFix, ::sourceApplied, ::retiredFix, tracer,
    )
    private val storage = StorageWorker(store, osThreadId, tracer) { enqueue(Event.Stored(it)) }

    // Processing thread only.
    private var session: Session? = null
    private var terminalSnapshot = RecordingSnapshot()
    private var acquisitionRevision = 0L
    private var sourceState: AcquisitionApplied? = null
    private var closeAfterSession = false
    private var rejectedCommands = 0L
    private var processingIdentity: WorkerIdentity? = null

    init {
        Thread(::processLoop, PROCESSING_THREAD).start()
    }

    fun start(
        spec: RecordingSpec,
        journeyId: UUID = UUID.randomUUID(),
        stopOnOpen: RecordingResult? = null,
    ): Submission = submit(Event.Start(spec, journeyId, stopOnOpen)) {
        it.sourceAvailable && (it.phase == RecordingPhase.IDLE || it.phase == RecordingPhase.SAVED ||
            it.phase == RecordingPhase.INTERRUPTED || it.phase == RecordingPhase.ERROR)
    }

    fun pause(journeyId: UUID): Submission = submit(Event.Pause(journeyId)) {
        it.journey?.id == journeyId && it.phase == RecordingPhase.RECORDING
    }

    fun resume(journeyId: UUID): Submission = submit(Event.Resume(journeyId)) {
        it.journey?.id == journeyId && it.phase == RecordingPhase.PAUSED
    }

    fun stop(journeyId: UUID): Submission = terminal(journeyId, RecordingResult.SAVED)

    fun interrupt(journeyId: UUID): Submission = terminal(journeyId, RecordingResult.INTERRUPTED)

    override fun close() {
        synchronized(submissions) {
            if (closing) return
            closing = true
            enqueue(Event.Close)
        }
    }

    private fun submit(event: Event.Command, allowed: (RecordingSnapshot) -> Boolean): Submission =
        synchronized(submissions) {
            if (closing) return@synchronized Submission.CLOSED
            if (ordinaryPending) return@synchronized Submission.BUSY
            if (!allowed(commandState)) return@synchronized Submission.REJECTED
            ordinaryPending = true
            if (event is Event.Start) {
                pendingStartId = event.journeyId
                if (event.stopOnOpen != null) terminalPending = event.journeyId
            }
            enqueue(event)
            Submission.QUEUED
        }

    private fun terminal(journeyId: UUID, result: RecordingResult): Submission = synchronized(submissions) {
        if (closing) return@synchronized Submission.CLOSED
        val snapshot = commandState
        val opening = pendingStartId == journeyId
        if (!opening && snapshot.journey?.id != journeyId) return@synchronized Submission.REJECTED
        if (terminalPending == journeyId || (!opening && snapshot.phase == RecordingPhase.STOPPING)) {
            return@synchronized Submission.COALESCED
        }
        if (!opening && !canStop(snapshot.phase)) return@synchronized Submission.REJECTED
        if (terminalPending != null) return@synchronized Submission.BUSY
        terminalPending = journeyId
        enqueue(Event.Terminal(journeyId, result))
        Submission.QUEUED
    }

    private fun offerFix(fix: AcquiredFix): Boolean {
        if (!fixSlots.tryAcquire()) return false
        sampleHighWater.accumulateAndGet(MAX_QUEUED_FIXES - fixSlots.availablePermits(), ::maxOf)
        enqueue(Event.Fix(fix))
        return true
    }

    private fun enqueue(event: Event) {
        check(inbox.offer(event)) { "Processing inbox exceeded its reservation" }
        inboxHighWater.accumulateAndGet(inbox.size, ::maxOf)
    }

    private fun sourceApplied(update: AcquisitionApplied) {
        val pending = pendingSource.getAndUpdate { previous ->
            update.copy(failedJourneyId = update.failedJourneyId ?: previous?.failedJourneyId)
        }
        if (pending == null) enqueue(Event.SourceChanged)
    }

    private fun retiredFix() {
        if (retiredWakePending.compareAndSet(false, true)) enqueue(Event.RetiredFixes)
    }

    private fun processLoop() {
        processingIdentity = workerIdentity(osThreadId)
        try {
            while (true) {
                val event = nextEvent()
                if (event != null) handle(event)
                session?.let(::advance)
                publish(event)
                if (closeAfterSession && session == null) break
            }
        } finally {
            try {
                acquisition.shutdown()
            } finally {
                storage.close()
            }
        }
        mutableState.value = mutableState.value.copy(phase = RecordingPhase.CLOSED)
    }

    private fun nextEvent(): Event? {
        val active = session ?: return inbox.take()
        if (active.points.isEmpty() || active.outstanding == MAX_STORAGE_OPERATIONS) return inbox.take()
        val remaining = BATCH_WAIT_NANOS - (System.nanoTime() - active.firstPointQueuedAt)
        return inbox.poll(remaining.coerceAtLeast(0L), NANOSECONDS)
    }

    private fun handle(event: Event) {
        when (event) {
            is Event.Start -> {
                if (session == null) {
                    val header = RecordingHeader(event.journeyId, event.spec, utcMillis())
                    val active = Session(header)
                    session = active
                    write(active, StoreOperation.Open(header))
                    event.stopOnOpen?.let { beginStop(active, it) }
                } else {
                    rejectedCommands++
                }
            }
            is Event.Pause -> {
                withSession(event.journeyId, RecordingPhase.RECORDING) { active ->
                    checkNotNull(active.accumulator).pause()
                    active.phase = RecordingPhase.PAUSED
                    active.flushRequested = active.points.isNotEmpty()
                    setAcquisition(active, enabled = false)
                }
            }
            is Event.Resume -> {
                withSession(event.journeyId, RecordingPhase.PAUSED) { active ->
                    checkNotNull(active.accumulator).resume()
                    active.phase = RecordingPhase.RECORDING
                    setAcquisition(active, enabled = true)
                }
            }
            is Event.Terminal -> {
                val active = session
                if (active?.header?.id == event.journeyId && canStop(active.phase)) {
                    beginStop(active, event.result)
                } else if (active?.header?.id != event.journeyId) {
                    rejectedCommands++
                }
            }
            is Event.Fix -> {
                fixSlots.release()
                record(event.fix)
            }
            is Event.Stored -> onStored(event.acknowledgement)
            Event.SourceChanged -> onSourceChanged()
            Event.RetiredFixes -> retiredWakePending.set(false)
            Event.Close -> {
                closeAfterSession = true
                session?.let { beginStop(it, RecordingResult.INTERRUPTED) }
            }
        }
    }

    private fun withSession(journeyId: UUID, phase: RecordingPhase, action: (Session) -> Unit) {
        val active = session
        if (active?.header?.id == journeyId && active.phase == phase) action(active) else rejectedCommands++
    }

    private fun setAcquisition(active: Session, enabled: Boolean) {
        val revision = ++acquisitionRevision
        val subscription = if (enabled) SubscriptionRequest(active.header.id, revision, active.sourceCounts) else null
        active.requestedRevision = revision
        active.generation = subscription?.generation
        active.lastOrdinal = 0
        active.latestFix = null
        active.latestPoint = null
        acquisition.request(AcquisitionRequest(revision, subscription))
    }

    private fun onSourceChanged() {
        val update = checkNotNull(pendingSource.getAndSet(null))
        sourceState = update
        val active = session ?: return
        if (update.failedJourneyId == active.header.id && active.failure != RecordingFailure.STORAGE) {
            active.failure = RecordingFailure.SOURCE
            beginStop(active, RecordingResult.INTERRUPTED)
            active.stopResult = RecordingResult.INTERRUPTED
        }
    }

    private fun record(fix: AcquiredFix) = tracer.section("MA:processFix") {
        val active = session ?: return@section
        if (fix.journeyId != active.header.id) return@section
        active.dequeued++
        val handoffNanos = System.nanoTime() - fix.queuedAtNanos
        active.maxHandoffNanos = maxOf(active.maxHandoffNanos, handoffNanos)
        latencyListener?.onFixHandoff(handoffNanos)
        if (active.phase != RecordingPhase.RECORDING || fix.generation != active.generation) {
            active.stale++
            return@section
        }
        val accumulator = checkNotNull(active.accumulator)
        val latest = active.latestFix
        if (latest == null || fix.sample.elapsedRealtimeNanos > latest.elapsedRealtimeNanos) {
            active.latestFix = fix.sample
        }
        if (fix.ordinal != active.lastOrdinal + 1L) {
            accumulator.breakContinuity(SegmentBoundary.SOURCE_DROP)
        }
        active.lastOrdinal = fix.ordinal
        flushDueBatch(active)
        if (active.flushRequested) {
            active.storageDrops++
            accumulator.breakContinuity(SegmentBoundary.STORAGE_BACKPRESSURE)
            return@section
        }
        when (val result = accumulator.record(fix.sample)) {
            is FixResult.Rejected -> {
                active.invalid++
                active.rejectionCounts[result.reason] = (active.rejectionCounts[result.reason] ?: 0L) + 1L
            }
            is FixResult.Accepted -> {
                if (active.firstPoint == null) active.firstPoint = result.point
                active.latestPoint = result.point
                active.liveTrail.add(
                    TrailPoint(
                        segmentOrdinal = result.point.segmentOrdinal,
                        latitudeDegrees = result.point.sample.latitudeDegrees,
                        longitudeDegrees = result.point.sample.longitudeDegrees,
                    ),
                )
                active.liveTrailSnapshot = active.liveTrail.snapshot()
                if (active.points.isEmpty()) active.firstPointQueuedAt = System.nanoTime()
                active.points.add(result.point)
                active.heldBatchHighWater = maxOf(active.heldBatchHighWater, active.points.size)
                active.flushRequested = active.points.size == BATCH_SIZE ||
                    (result.point.boundary != null && active.points.size > 1)
            }
        }
    }

    private fun beginStop(active: Session, result: RecordingResult) {
        if (active.phase == RecordingPhase.STOPPING) return
        active.phase = RecordingPhase.STOPPING
        active.stopResult = result
        active.endedAtUtcMillis = utcMillis()
        active.finalMetrics = active.accumulator?.finish() ?: JourneyMetrics(
            mode = active.header.spec.mode,
            acceptedPoints = 0L,
            segmentCount = 0,
            recordedDurationNanos = 0L,
            observedDurationNanos = 0L,
            measuredDistanceMeters = null,
            maxSpeedMetersPerSecond = null,
        )
        active.flushRequested = active.points.isNotEmpty()
        setAcquisition(active, enabled = false)
    }

    private fun onStored(acknowledgement: StoreAcknowledgement) {
        val active = checkNotNull(session)
        val operation = acknowledgement.operation
        check(operation.journeyId == active.header.id && active.outstanding > 0)
        active.outstanding--
        active.storageThread = acknowledgement.thread
        when (acknowledgement.outcome) {
            StoreOutcome.FAILED -> {
                active.writeFailures++
                active.failure = RecordingFailure.STORAGE
                beginStop(active, RecordingResult.INTERRUPTED)
                active.points.clear()
                active.flushRequested = false
                return
            }
            StoreOutcome.SKIPPED -> return
            StoreOutcome.COMMITTED -> Unit
        }
        when (operation) {
            is StoreOperation.Open -> {
                if (active.phase == RecordingPhase.STARTING) {
                    active.accumulator = JourneyAccumulator(active.header.spec.mode, elapsedRealtimeNanos)
                    active.phase = RecordingPhase.RECORDING
                    setAcquisition(active, enabled = true)
                }
            }
            is StoreOperation.Append -> {
                active.committed += operation.batch.points.size
                active.maxBatchCommitNanos = maxOf(active.maxBatchCommitNanos, acknowledgement.elapsedNanos)
                latencyListener?.onBatchCommit(operation.batch.points.size, acknowledgement.elapsedNanos)
            }
            is StoreOperation.Finish -> {
                val phase = if (operation.commit.result == RecordingResult.SAVED) RecordingPhase.SAVED
                    else RecordingPhase.INTERRUPTED
                complete(active, phase, operation.commit.result)
            }
        }
    }

    private fun advance(active: Session) {
        if (active.failure != RecordingFailure.STORAGE) flushDueBatch(active)
        val sourceSettled = sourceState?.let {
            it.revision >= active.requestedRevision &&
                (it.attachedGeneration == null || (it.cleanupBlocked && active.failure != null))
        } == true
        if (active.phase != RecordingPhase.STOPPING || !sourceSettled ||
            active.outstanding != 0 || active.points.isNotEmpty()
        ) {
            return
        }
        if (active.failure == RecordingFailure.STORAGE) {
            complete(active, RecordingPhase.ERROR)
        } else {
            write(active, StoreOperation.Finish(active.header.id, RecordingCommit(
                result = active.stopResult,
                metrics = checkNotNull(active.finalMetrics),
                endedAtUtcMillis = active.endedAtUtcMillis,
                acquisitionDrops = active.sourceCounts.dropped.get(),
                storageBackpressureDrops = active.storageDrops,
            )))
        }
    }

    private fun flushDueBatch(active: Session) {
        if (active.points.isEmpty()) return
        if (System.nanoTime() - active.firstPointQueuedAt >= BATCH_WAIT_NANOS) active.flushRequested = true
        if (!active.flushRequested || active.outstanding == MAX_STORAGE_OPERATIONS) return
        tracer.section("MA:flushBatch") {
            val finalMetrics = active.finalMetrics
            val batch = RecordingBatch(
                points = Collections.unmodifiableList(ArrayList(active.points)),
                checkpoint = finalMetrics ?: checkNotNull(active.accumulator).snapshot(),
                checkpointAtUtcMillis = if (finalMetrics == null) utcMillis() else active.endedAtUtcMillis,
            )
            write(active, StoreOperation.Append(active.header.id, batch))
            active.points.clear()
            active.flushRequested = false
        }
    }

    private fun write(active: Session, operation: StoreOperation) {
        check(active.outstanding < MAX_STORAGE_OPERATIONS)
        active.outstanding++
        active.outstandingHighWater = maxOf(active.outstandingHighWater, active.outstanding)
        storage.submit(operation)
    }

    private fun complete(active: Session, phase: RecordingPhase, committed: RecordingResult? = null) {
        terminalSnapshot = snapshot(active).copy(phase = phase, committedResult = committed)
        session = null
    }

    private fun publish(event: Event?) {
        val snapshot = session?.let(::snapshot) ?: terminalSnapshot.copy(
            diagnostics = terminalSnapshot.diagnostics.copy(rejectedCommands = rejectedCommands),
        )
        synchronized(submissions) {
            commandState = snapshot
            if (event is Event.Command) ordinaryPending = false
            if (event is Event.Start) {
                pendingStartId = null
                if (event.stopOnOpen != null) terminalPending = null
            }
            if (event is Event.Terminal) terminalPending = null
        }
        mutableState.value = snapshot
    }

    private fun snapshot(active: Session): RecordingSnapshot {
        val capturedAt = if (active.finalMetrics == null && active.accumulator != null) elapsedRealtimeNanos() else null
        return RecordingSnapshot(
            phase = active.phase,
            journey = active.header,
            generation = active.generation,
            acquisitionReady = active.generation != null && sourceState?.attachedGeneration == active.generation,
            sourceAvailable = sourceState?.cleanupBlocked != true,
            metrics = active.finalMetrics ?: active.accumulator?.snapshot(requireNotNull(capturedAt)),
            capturedAtElapsedRealtimeNanos = capturedAt,
            latestFix = active.latestFix,
            firstPoint = active.firstPoint,
            latestPoint = active.latestPoint,
            latestSpeed = active.accumulator?.latestSpeed,
            latestSpeedElapsedRealtimeNanos = active.accumulator?.latestSpeedElapsedRealtimeNanos,
            latestSpeedValidUntilElapsedRealtimeNanos = active.accumulator?.latestSpeedValidUntilElapsedRealtimeNanos,
            latestAccelerationMetersPerSecondSquared = active.accumulator?.latestAccelerationMetersPerSecondSquared,
            liveTrail = active.liveTrailSnapshot,
            failure = active.failure,
            diagnostics = RecordingDiagnostics(
                acquisitionThread = sourceState?.thread,
                processingThread = processingIdentity,
                storageThread = active.storageThread,
                callbacks = active.sourceCounts.callbacks.get(),
                admittedFixes = active.sourceCounts.admitted.get(),
                dequeuedFixes = active.dequeued,
                staleFixes = active.stale + active.sourceCounts.retired.get(),
                invalidFixes = active.invalid,
                rejectionCounts = if (active.rejectionCounts.isEmpty()) emptyMap() else Collections.unmodifiableMap(EnumMap(active.rejectionCounts)),
                acquisitionDrops = active.sourceCounts.dropped.get(),
                storageBackpressureDrops = active.storageDrops,
                committedPoints = active.committed,
                writeFailures = active.writeFailures,
                rejectedCommands = rejectedCommands,
                sampleQueueHighWater = sampleHighWater.get(),
                inboxHighWater = inboxHighWater.get(),
                storageOutstandingHighWater = active.outstandingHighWater,
                heldBatchHighWater = active.heldBatchHighWater,
                maxHandoffNanos = active.maxHandoffNanos,
                maxBatchCommitNanos = active.maxBatchCommitNanos,
            ),
        )
    }

    private class Session(val header: RecordingHeader) {
        val sourceCounts = SourceCounts()
        val points = ArrayList<TrackPoint>(BATCH_SIZE)
        val liveTrail = LiveTrailBuffer()
        var liveTrailSnapshot: List<TrailPoint> = emptyList()
        var phase = RecordingPhase.STARTING
        var accumulator: JourneyAccumulator? = null
        var generation: Long? = null
        var requestedRevision = 0L
        var lastOrdinal = 0L
        var latestFix: LocationSample? = null
        var firstPoint: TrackPoint? = null
        var latestPoint: TrackPoint? = null
        var firstPointQueuedAt = 0L
        var flushRequested = false
        var outstanding = 0
        var stopResult = RecordingResult.SAVED
        var finalMetrics: JourneyMetrics? = null
        var endedAtUtcMillis = 0L
        var failure: RecordingFailure? = null
        var storageThread: WorkerIdentity? = null
        var dequeued = 0L
        var stale = 0L
        var invalid = 0L
        val rejectionCounts = EnumMap<FixRejection, Long>(FixRejection::class.java)
        var storageDrops = 0L
        var committed = 0L
        var writeFailures = 0L
        var outstandingHighWater = 0
        var heldBatchHighWater = 0
        var maxHandoffNanos = 0L
        var maxBatchCommitNanos = 0L
    }

    private sealed interface Event {
        sealed interface Command : Event
        data class Start(val spec: RecordingSpec, val journeyId: UUID, val stopOnOpen: RecordingResult?) : Command
        data class Pause(val journeyId: UUID) : Command
        data class Resume(val journeyId: UUID) : Command
        data class Terminal(val journeyId: UUID, val result: RecordingResult) : Event
        data class Fix(val fix: AcquiredFix) : Event
        data class Stored(val acknowledgement: StoreAcknowledgement) : Event
        data object SourceChanged : Event
        data object RetiredFixes : Event
        data object Close : Event
    }
}

private fun canStop(phase: RecordingPhase): Boolean =
    phase == RecordingPhase.STARTING || phase == RecordingPhase.RECORDING || phase == RecordingPhase.PAUSED
