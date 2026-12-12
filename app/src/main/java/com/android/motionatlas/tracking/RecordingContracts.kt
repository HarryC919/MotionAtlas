package com.android.motionatlas.tracking

import com.android.motionatlas.domain.FixRejection
import com.android.motionatlas.domain.JourneyMetrics
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.TrackPoint
import com.android.motionatlas.domain.TrackSpeed
import com.android.motionatlas.domain.TrailPoint
import com.android.motionatlas.domain.TransportMode
import java.util.UUID

internal const val ACQUISITION_THREAD = "motionatlas-acquisition"
internal const val PROCESSING_THREAD = "motionatlas-processing"
internal const val STORAGE_THREAD = "motionatlas-storage"

internal interface AcquisitionThread : AutoCloseable {
    fun post(task: Runnable)
}

/** Platform-neutral section tracer for worker execution; no-op on host JVM tests. */
internal interface WorkerTracer {
    fun <T> section(name: String, block: () -> T): T
}

internal object NoOpWorkerTracer : WorkerTracer {
    override fun <T> section(name: String, block: () -> T): T = block()
}

/** Optional per-event latency hook for reproducible evaluation runs. */
internal interface RecordingLatencyListener {
    fun onFixHandoff(handoffNanos: Long) = Unit
    fun onBatchCommit(batchSize: Int, commitNanos: Long) = Unit
}

/** Registration, callbacks and removal run on the acquisition thread. Failed removal may be retried. */
internal fun interface LocationSource {
    fun subscribe(onFix: (LocationSample) -> Unit): AutoCloseable
}

internal enum class JourneySource { LIVE, SIMULATION }

internal data class RecordingSpec(
    val mode: TransportMode,
    val subtypeId: String,
    val source: JourneySource,
)

internal data class RecordingHeader(val id: UUID, val spec: RecordingSpec, val startedAtUtcMillis: Long)

internal data class RecordingBatch(
    val points: List<TrackPoint>,
    val checkpoint: JourneyMetrics,
    val checkpointAtUtcMillis: Long,
)

internal enum class RecordingResult { SAVED, INTERRUPTED }

internal data class RecordingCommit(
    val result: RecordingResult,
    val metrics: JourneyMetrics,
    val endedAtUtcMillis: Long,
    val acquisitionDrops: Long,
    val storageBackpressureDrops: Long,
)

/** Each operation returns after its transaction commits or throws on failure. */
internal interface JourneyStore {
    /** Reconcile any unfinished journey before opening a new one. */
    fun open(header: RecordingHeader)
    fun append(journeyId: UUID, batch: RecordingBatch)
    fun finish(journeyId: UUID, commit: RecordingCommit)
}

internal enum class RecordingPhase { IDLE, STARTING, RECORDING, PAUSED, STOPPING, SAVED, INTERRUPTED, ERROR, CLOSED }

internal enum class RecordingFailure { SOURCE, STORAGE }

internal enum class Submission { QUEUED, BUSY, COALESCED, REJECTED, CLOSED }

internal data class WorkerIdentity(val name: String, val javaThreadId: Long, val osThreadId: Int?)

@Suppress("DEPRECATION")
internal fun workerIdentity(osThreadId: () -> Int?): WorkerIdentity {
    val thread = Thread.currentThread()
    return WorkerIdentity(thread.name, thread.id, osThreadId())
}

internal data class RecordingDiagnostics(
    val acquisitionThread: WorkerIdentity? = null,
    val processingThread: WorkerIdentity? = null,
    val storageThread: WorkerIdentity? = null,
    val callbacks: Long = 0,
    val admittedFixes: Long = 0,
    val dequeuedFixes: Long = 0,
    val staleFixes: Long = 0,
    val invalidFixes: Long = 0,
    val rejectionCounts: Map<FixRejection, Long> = emptyMap(),
    val acquisitionDrops: Long = 0,
    val storageBackpressureDrops: Long = 0,
    val committedPoints: Long = 0,
    val writeFailures: Long = 0,
    val rejectedCommands: Long = 0,
    val sampleQueueHighWater: Int = 0,
    val inboxHighWater: Int = 0,
    val storageOutstandingHighWater: Int = 0,
    val heldBatchHighWater: Int = 0,
    val maxHandoffNanos: Long = 0,
    val maxBatchCommitNanos: Long = 0,
)

internal data class RecordingSnapshot(
    val phase: RecordingPhase = RecordingPhase.IDLE,
    val journey: RecordingHeader? = null,
    val generation: Long? = null,
    val acquisitionReady: Boolean = false,
    val sourceAvailable: Boolean = true,
    val metrics: JourneyMetrics? = null,
    /** Monotonic elapsedRealtimeNanos when [metrics] was captured, used by UI to tick without resetting on recomposition. */
    val capturedAtElapsedRealtimeNanos: Long? = null,
    val latestFix: LocationSample? = null,
    val firstPoint: TrackPoint? = null,
    val latestPoint: TrackPoint? = null,
    val latestSpeed: TrackSpeed? = null,
    val latestSpeedElapsedRealtimeNanos: Long? = null,
    val latestSpeedValidUntilElapsedRealtimeNanos: Long? = null,
    val latestAccelerationMetersPerSecondSquared: Double? = null,
    val liveTrail: List<TrailPoint> = emptyList(),
    val failure: RecordingFailure? = null,
    val committedResult: RecordingResult? = null,
    val diagnostics: RecordingDiagnostics = RecordingDiagnostics(),
)
