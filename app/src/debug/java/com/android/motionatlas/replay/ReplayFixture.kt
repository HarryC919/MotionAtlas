package com.android.motionatlas.replay

import com.android.motionatlas.domain.Altitude
import com.android.motionatlas.domain.AltitudeDatum
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.tracking.AcquisitionThread
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.tracking.JourneyStore
import com.android.motionatlas.tracking.LocationSource
import com.android.motionatlas.tracking.NoOpWorkerTracer
import com.android.motionatlas.tracking.RecordingBatch
import com.android.motionatlas.tracking.RecordingCommit
import com.android.motionatlas.tracking.RecordingEngine
import com.android.motionatlas.tracking.RecordingHeader
import com.android.motionatlas.tracking.RecordingLatencyListener
import com.android.motionatlas.tracking.RecordingPhase
import com.android.motionatlas.tracking.RecordingSnapshot
import com.android.motionatlas.tracking.RecordingSpec
import com.android.motionatlas.tracking.Submission
import com.android.motionatlas.tracking.WorkerTracer
import java.time.Instant
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

internal class ReplayFixture private constructor(
    val mode: TransportMode,
    val subtypeId: String,
    val utcBaseMillis: Long,
    val steps: List<ReplayStep>,
) {
    companion object {
        fun parseAll(json: String): List<ReplayFixture> {
            val data = JSONObject(json)
            require(data.getInt("version") == 1 && data.getString("source") == "simulation")
            require(data.getString("coordinateReferenceSystem") == "WGS84")
            val utcBase = Instant.parse(data.getString("utcBase")).toEpochMilli()
            val cases = data.getJSONArray("cases")
            return List(cases.length()) { index ->
                val fixture = cases.getJSONObject(index)
                val events = fixture.getJSONArray("events")
                val steps = List(events.length()) { readStep(events.getJSONObject(it), utcBase) }
                require(steps.first().action == ReplayAction.START && steps.last().action == ReplayAction.STOP)
                require(steps.zipWithNext().all { (first, second) -> first.elapsedMillis <= second.elapsedMillis })
                ReplayFixture(
                    mode = TransportMode.entries.single { it.id == fixture.getString("mode") },
                    subtypeId = fixture.getString("subtype"),
                    utcBaseMillis = utcBase,
                    steps = steps,
                )
            }
        }

        private fun readStep(event: JSONObject, utcBase: Long): ReplayStep {
            val elapsed = event.getLong("tMs")
            val action = ReplayAction.valueOf(event.getString("type").uppercase(Locale.ROOT))
            val sample = if (action == ReplayAction.FIX) LocationSample(
                utcTimeMillis = utcBase + elapsed,
                elapsedRealtimeNanos = MILLISECONDS.toNanos(elapsed),
                latitudeDegrees = event.getDouble("lat"),
                longitudeDegrees = event.getDouble("lon"),
                horizontalAccuracyMeters = event.getDouble("horizontalAccuracyM"),
                speedMetersPerSecond = if (event.isNull("speedMps")) null else event.getDouble("speedMps"),
                altitude = if (event.isNull("altitudeM")) null else Altitude(
                    event.getDouble("altitudeM"),
                    AltitudeDatum.entries.single { it.id == event.getString("altitudeDatum") },
                ),
            ) else null
            return ReplayStep(elapsed, action, sample)
        }
    }
}

internal enum class ReplayAction { START, FIX, PAUSE, RESUME, STOP }

internal data class ReplayStep(val elapsedMillis: Long, val action: ReplayAction, val sample: LocationSample?)

/** Advance the fixture clock only after the previous event reached the processing worker. */
internal suspend fun replayFixture(
    fixture: ReplayFixture,
    acquisition: AcquisitionThread,
    store: JourneyStore = ReplayStore(),
    osThreadId: () -> Int? = { null },
    tracer: WorkerTracer = NoOpWorkerTracer,
    latencyListener: RecordingLatencyListener? = null,
    observe: (RecordingSnapshot) -> Unit = {},
): RecordingSnapshot = coroutineScope {
    val elapsed = AtomicLong(fixture.steps.first().elapsedMillis)
    val source = ReplaySource(acquisition)
    val engine = RecordingEngine(
        source,
        store,
        acquisition,
        { MILLISECONDS.toNanos(elapsed.get()) },
        { fixture.utcBaseMillis + elapsed.get() },
        osThreadId,
        tracer,
        latencyListener,
    )
    val observer = launch { engine.state.collect(observe) }
    try {
        withTimeout(10_000) {
            check(engine.start(RecordingSpec(fixture.mode, fixture.subtypeId, JourneySource.SIMULATION)) == Submission.QUEUED)
            val id = requireNotNull(engine.awaitReplay { it.acquisitionReady }.journey).id
            for (step in fixture.steps.drop(1)) {
                elapsed.set(step.elapsedMillis)
                when (step.action) {
                    ReplayAction.FIX -> {
                        val expected = engine.state.value.diagnostics.dequeuedFixes + 1
                        source.emit(checkNotNull(step.sample))
                        engine.awaitReplay { it.diagnostics.dequeuedFixes >= expected }
                    }
                    ReplayAction.PAUSE -> {
                        check(engine.pause(id) == Submission.QUEUED)
                        engine.awaitReplay { it.phase == RecordingPhase.PAUSED }
                    }
                    ReplayAction.RESUME -> {
                        check(engine.resume(id) == Submission.QUEUED)
                        engine.awaitReplay { it.acquisitionReady }
                    }
                    ReplayAction.STOP -> check(engine.stop(id) == Submission.QUEUED)
                    ReplayAction.START -> error("Fixture contains a second start")
                }
            }
            engine.awaitReplay { it.phase == RecordingPhase.SAVED }
        }
    } finally {
        observer.cancel()
        engine.close()
        withContext(NonCancellable) {
            engine.state.first { it.phase == RecordingPhase.CLOSED }
        }
    }
}

private suspend fun RecordingEngine.awaitReplay(predicate: (RecordingSnapshot) -> Boolean): RecordingSnapshot {
    val snapshot = state.first {
        predicate(it) || it.phase == RecordingPhase.ERROR || it.phase == RecordingPhase.INTERRUPTED ||
            it.phase == RecordingPhase.CLOSED
    }
    check(predicate(snapshot)) { "Replay ended before all steps completed" }
    return snapshot
}

private class ReplaySource(private val acquisition: AcquisitionThread) : LocationSource {
    private var callback: ((LocationSample) -> Unit)? = null

    override fun subscribe(onFix: (LocationSample) -> Unit): AutoCloseable {
        check(callback == null)
        callback = onFix
        return AutoCloseable { callback = null }
    }

    fun emit(sample: LocationSample) = acquisition.post { callback?.invoke(sample) }
}

private class ReplayStore : JourneyStore {
    private var active: UUID? = null
    private var committedPoints = 0L

    override fun open(header: RecordingHeader) {
        check(header.spec.source == JourneySource.SIMULATION && active == null)
        active = header.id
    }

    override fun append(journeyId: UUID, batch: RecordingBatch) {
        check(active == journeyId)
        for ((index, point) in batch.points.withIndex()) {
            check(point.sequence == committedPoints + index + 1)
        }
        val lastSequence = committedPoints + batch.points.size
        check(batch.checkpoint.acceptedPoints == lastSequence)
        committedPoints = lastSequence
    }

    override fun finish(journeyId: UUID, commit: RecordingCommit) {
        check(active == journeyId && commit.metrics.acceptedPoints == committedPoints)
        active = null
    }
}
