package com.android.motionatlas.tracking

import android.content.Context
import androidx.core.content.edit
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal data class LiveDiagnosticRecord(
    val recordedAtUtcMillis: Long,
    val modeId: String,
    val subtypeId: String,
    val phase: String,
    val acceptedPoints: Long,
    val segmentCount: Int,
    val recordedDurationNanos: Long,
    val observedDurationNanos: Long,
    val measuredDistanceMeters: Double?,
    val callbacks: Long,
    val admittedFixes: Long,
    val dequeuedFixes: Long,
    val staleFixes: Long,
    val invalidFixes: Long,
    val rejectionSummary: String,
    val acquisitionDrops: Long,
    val storageBackpressureDrops: Long,
    val committedPoints: Long,
    val writeFailures: Long,
    val sampleQueueHighWater: Int,
    val inboxHighWater: Int,
    val storageOutstandingHighWater: Int,
    val heldBatchHighWater: Int,
    val maxHandoffNanos: Long,
    val maxBatchCommitNanos: Long,
    val workers: List<String>,
)

/** Stores redacted live-recording diagnostics in Debug builds for offline field trials. */
internal object LiveDiagnosticsRecorder {
    private const val PREFERENCES = "motionatlas_live_diagnostics"
    private const val KEY_RECORDS = "records"
    private const val MAX_RECORDS = 10

    @Synchronized
    fun record(context: Context, snapshot: RecordingSnapshot) {
        val journey = snapshot.journey ?: return
        val metrics = snapshot.metrics
        val diagnostics = snapshot.diagnostics
        val entry = LiveDiagnosticRecord(
            recordedAtUtcMillis = System.currentTimeMillis(),
            modeId = journey.spec.mode.id,
            subtypeId = journey.spec.subtypeId,
            phase = snapshot.phase.name,
            acceptedPoints = metrics?.acceptedPoints ?: 0L,
            segmentCount = metrics?.segmentCount ?: 0,
            recordedDurationNanos = metrics?.recordedDurationNanos ?: 0L,
            observedDurationNanos = metrics?.observedDurationNanos ?: 0L,
            measuredDistanceMeters = metrics?.measuredDistanceMeters,
            callbacks = diagnostics.callbacks,
            admittedFixes = diagnostics.admittedFixes,
            dequeuedFixes = diagnostics.dequeuedFixes,
            staleFixes = diagnostics.staleFixes,
            invalidFixes = diagnostics.invalidFixes,
            rejectionSummary = diagnostics.rejectionCounts.entries
                .sortedBy { it.key.ordinal }
                .joinToString(", ") { "${it.key.name.lowercase(Locale.ROOT)}=${it.value}" },
            acquisitionDrops = diagnostics.acquisitionDrops,
            storageBackpressureDrops = diagnostics.storageBackpressureDrops,
            committedPoints = diagnostics.committedPoints,
            writeFailures = diagnostics.writeFailures,
            sampleQueueHighWater = diagnostics.sampleQueueHighWater,
            inboxHighWater = diagnostics.inboxHighWater,
            storageOutstandingHighWater = diagnostics.storageOutstandingHighWater,
            heldBatchHighWater = diagnostics.heldBatchHighWater,
            maxHandoffNanos = diagnostics.maxHandoffNanos,
            maxBatchCommitNanos = diagnostics.maxBatchCommitNanos,
            workers = listOfNotNull(
                diagnostics.acquisitionThread,
                diagnostics.processingThread,
                diagnostics.storageThread,
            ).map { worker ->
                val tid = worker.osThreadId?.let { "TID $it" } ?: "JVM ${worker.javaThreadId}"
                "${worker.name} ($tid)"
            },
        )
        val existing = recent(context)
        val updated = (listOf(entry) + existing).take(MAX_RECORDS)
        val serialized = JSONArray().apply { updated.forEach { put(it.toJson()) } }.toString()
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit(commit = true) {
            putString(KEY_RECORDS, serialized)
        }
    }

    @Synchronized
    fun recent(context: Context): List<LiveDiagnosticRecord> {
        val raw = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(KEY_RECORDS, null)
            ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index -> array.getJSONObject(index).toRecord() }
        }.getOrDefault(emptyList())
    }

    private fun LiveDiagnosticRecord.toJson(): JSONObject = JSONObject().apply {
        put("recordedAtUtcMillis", recordedAtUtcMillis)
        put("modeId", modeId)
        put("subtypeId", subtypeId)
        put("phase", phase)
        put("acceptedPoints", acceptedPoints)
        put("segmentCount", segmentCount)
        put("recordedDurationNanos", recordedDurationNanos)
        put("observedDurationNanos", observedDurationNanos)
        if (measuredDistanceMeters != null) put("measuredDistanceMeters", measuredDistanceMeters)
        put("callbacks", callbacks)
        put("admittedFixes", admittedFixes)
        put("dequeuedFixes", dequeuedFixes)
        put("staleFixes", staleFixes)
        put("invalidFixes", invalidFixes)
        put("rejectionSummary", rejectionSummary)
        put("acquisitionDrops", acquisitionDrops)
        put("storageBackpressureDrops", storageBackpressureDrops)
        put("committedPoints", committedPoints)
        put("writeFailures", writeFailures)
        put("sampleQueueHighWater", sampleQueueHighWater)
        put("inboxHighWater", inboxHighWater)
        put("storageOutstandingHighWater", storageOutstandingHighWater)
        put("heldBatchHighWater", heldBatchHighWater)
        put("maxHandoffNanos", maxHandoffNanos)
        put("maxBatchCommitNanos", maxBatchCommitNanos)
        put("workers", JSONArray(workers))
    }

    private fun JSONObject.toRecord(): LiveDiagnosticRecord {
        val workerArray = optJSONArray("workers")
        val workers = if (workerArray == null) emptyList() else List(workerArray.length()) { workerArray.getString(it) }
        return LiveDiagnosticRecord(
            recordedAtUtcMillis = optLong("recordedAtUtcMillis"),
            modeId = optString("modeId"),
            subtypeId = optString("subtypeId"),
            phase = optString("phase"),
            acceptedPoints = optLong("acceptedPoints"),
            segmentCount = optInt("segmentCount"),
            recordedDurationNanos = optLong("recordedDurationNanos"),
            observedDurationNanos = optLong("observedDurationNanos"),
            measuredDistanceMeters = if (has("measuredDistanceMeters") && !isNull("measuredDistanceMeters")) {
                optDouble("measuredDistanceMeters")
            } else {
                null
            },
            callbacks = optLong("callbacks"),
            admittedFixes = optLong("admittedFixes"),
            dequeuedFixes = optLong("dequeuedFixes"),
            staleFixes = optLong("staleFixes"),
            invalidFixes = optLong("invalidFixes"),
            rejectionSummary = optString("rejectionSummary"),
            acquisitionDrops = optLong("acquisitionDrops"),
            storageBackpressureDrops = optLong("storageBackpressureDrops"),
            committedPoints = optLong("committedPoints"),
            writeFailures = optLong("writeFailures"),
            sampleQueueHighWater = optInt("sampleQueueHighWater"),
            inboxHighWater = optInt("inboxHighWater"),
            storageOutstandingHighWater = optInt("storageOutstandingHighWater"),
            heldBatchHighWater = optInt("heldBatchHighWater"),
            maxHandoffNanos = optLong("maxHandoffNanos"),
            maxBatchCommitNanos = optLong("maxBatchCommitNanos"),
            workers = workers,
        )
    }
}
