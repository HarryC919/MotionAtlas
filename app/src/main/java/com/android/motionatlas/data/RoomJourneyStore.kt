package com.android.motionatlas.data

import com.android.motionatlas.domain.JourneyMetrics
import com.android.motionatlas.domain.TrackPoint
import com.android.motionatlas.tracking.JourneyStore
import com.android.motionatlas.tracking.RecordingBatch
import com.android.motionatlas.tracking.RecordingCommit
import com.android.motionatlas.tracking.RecordingHeader
import com.android.motionatlas.tracking.RecordingResult
import java.util.UUID

/** Synchronous writes run on the recording storage worker. */
internal class RoomJourneyStore(private val database: MotionAtlasDatabase) : JourneyStore {
    private val journeys = database.journeys()

    override fun open(header: RecordingHeader) {
        database.runInTransaction {
            recoverInterrupted()
            journeys.insert(
                JourneyEntity(
                    id = header.id.toString(),
                    modeId = header.spec.mode.id,
                    subtypeId = header.spec.subtypeId,
                    source = header.spec.source,
                    startedAtUtcMillis = header.startedAtUtcMillis,
                    checkpointAtUtcMillis = header.startedAtUtcMillis,
                ),
            )
        }
    }

    override fun append(journeyId: UUID, batch: RecordingBatch) {
        database.runInTransaction {
            val journey = requireOpen(journeyId)
            check(batch.points.isNotEmpty()) { "A track batch must contain points" }
            val last = batch.points.last()
            val checkpoint = batch.checkpoint
            check(checkpoint.mode.id == journey.modeId &&
                checkpoint.acceptedPoints == last.sequence &&
                checkpoint.segmentCount == last.segmentOrdinal &&
                checkpoint.recordedDurationNanos >= journey.recordedDurationNanos &&
                checkpoint.observedDurationNanos >= journey.observedDurationNanos
            ) { "Checkpoint does not match the track batch" }
            val points = batch.points.mapIndexed { index, point ->
                check(point.sequence == journey.acceptedPoints + index + 1) { "Track sequence is out of order" }
                point.toEntity(journey.id)
            }
            journeys.insertPoints(points)
            val updated = journey.withMetrics(checkpoint).copy(checkpointAtUtcMillis = batch.checkpointAtUtcMillis)
            check(journeys.update(updated) == 1)
        }
    }

    override fun finish(journeyId: UUID, commit: RecordingCommit) {
        database.runInTransaction {
            val journey = requireOpen(journeyId)
            val metrics = commit.metrics
            check(metrics.mode.id == journey.modeId &&
                metrics.acceptedPoints == journey.acceptedPoints &&
                metrics.segmentCount == journey.segmentCount &&
                metrics.recordedDurationNanos >= journey.recordedDurationNanos &&
                metrics.observedDurationNanos == journey.observedDurationNanos
            ) { "Final totals do not match the committed track" }
            val status = when (commit.result) {
                RecordingResult.SAVED -> JourneyStatus.SAVED
                RecordingResult.INTERRUPTED -> JourneyStatus.INTERRUPTED
            }
            val completed = journey.withMetrics(metrics).copy(
                status = status,
                endedAtUtcMillis = commit.endedAtUtcMillis,
                acquisitionDrops = commit.acquisitionDrops,
                storageBackpressureDrops = commit.storageBackpressureDrops,
            )
            check(journeys.update(completed) == 1)
        }
    }

    /** Reconcile unfinished journeys while no recording owns the store. */
    fun recoverInterrupted(): Int = journeys.recoverInterrupted()

    private fun requireOpen(id: UUID): JourneyEntity {
        val journey = journeys.find(id.toString())
        check(journey != null && journey.status == JourneyStatus.OPEN) { "Journey is not open" }
        return journey
    }
}

private fun JourneyEntity.withMetrics(metrics: JourneyMetrics) = copy(
    acceptedPoints = metrics.acceptedPoints,
    segmentCount = metrics.segmentCount,
    recordedDurationNanos = metrics.recordedDurationNanos,
    observedDurationNanos = metrics.observedDurationNanos,
    measuredDistanceMeters = metrics.measuredDistanceMeters,
    maxSpeedMetersPerSecond = metrics.maxSpeedMetersPerSecond,
)

private fun TrackPoint.toEntity(journeyId: String) = TrackPointEntity(
    journeyId = journeyId,
    sequence = sequence,
    segmentOrdinal = segmentOrdinal,
    boundary = boundary,
    utcTimeMillis = sample.utcTimeMillis,
    elapsedRealtimeNanos = sample.elapsedRealtimeNanos,
    latitudeDegrees = sample.latitudeDegrees,
    longitudeDegrees = sample.longitudeDegrees,
    horizontalAccuracyMeters = sample.horizontalAccuracyMeters,
    courseDegrees = sample.courseDegrees,
    altitudeMeters = sample.altitude?.meters,
    altitudeDatumId = sample.altitude?.datum?.id,
    speedMetersPerSecond = speed?.metersPerSecond,
    speedSource = speed?.source,
    speedAccuracyMetersPerSecond = speed?.accuracyMetersPerSecond,
    sourceKind = sample.sourceKind,
)
