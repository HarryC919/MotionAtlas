package com.android.motionatlas.replay

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.motionatlas.MotionAtlasApplication
import com.android.motionatlas.R
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.tracking.LiveDiagnosticRecord
import com.android.motionatlas.tracking.LiveDiagnosticsRecorder
import com.android.motionatlas.tracking.RecordingPhase
import com.android.motionatlas.tracking.RecordingSnapshot
import com.android.motionatlas.ui.label
import com.android.motionatlas.ui.theme.MotionAtlasTheme
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReplayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appearancePreferences = (application as MotionAtlasApplication).appearancePreferences
        setContent {
            val appearance by appearancePreferences.appearance.collectAsState()
            val dark = appearance.isDark(isSystemInDarkTheme())
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
                onDispose {}
            }
            MotionAtlasTheme(darkTheme = dark) {
                ReplayScreen(onBack = ::finish)
            }
        }
    }

    companion object {
        private val LIGHT_SCRIM = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
        private val DARK_SCRIM = Color.argb(0x80, 0x1B, 0x1B, 0x1B)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReplayScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val fixtures by produceState<Result<List<ReplayFixture>>?>(null, context) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val source = context.assets.open("replay_baseline.json").bufferedReader().use { it.readText() }
                ReplayFixture.parseAll(source)
            }
        }
    }
    val scope = rememberCoroutineScope()
    val updates = remember { MutableStateFlow<RecordingSnapshot?>(null) }
    val snapshot by updates.collectAsState()
    var running by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var historyRevision by remember { mutableIntStateOf(0) }
    val history by produceState<Result<List<JourneyEntity>>?>(null, context, historyRevision) {
        value = try {
            Result.success(ReplayPersistence.recent(context))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }
    val liveDiagnostics by produceState<List<LiveDiagnosticRecord>>(emptyList(), context) {
        value = withContext(Dispatchers.IO) { LiveDiagnosticsRecorder.recent(context) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.replay_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.replay_intro), style = MaterialTheme.typography.bodyLarge)
            if (fixtures == null) Text(stringResource(R.string.replay_loading))
            if (fixtures?.isFailure == true) Text(stringResource(R.string.replay_load_error))
            for (fixture in fixtures?.getOrNull().orEmpty()) {
                OutlinedButton(
                    enabled = !running,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        running = true
                        failed = false
                        updates.value = null
                        scope.launch {
                            try {
                                updates.value = ReplayPersistence.run(context, fixture) {
                                    updates.value = it
                                }
                            } catch (_: TimeoutCancellationException) {
                                failed = true
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                failed = true
                            } finally {
                                running = false
                                historyRevision++
                            }
                        }
                    },
                ) {
                    Text(stringResource(fixture.mode.label))
                }
            }
            if (failed) {
                Text(stringResource(R.string.replay_failed), color = MaterialTheme.colorScheme.error)
            } else {
                snapshot?.let { ReplayStatus(it) }
            }
            if (history?.isFailure == true) {
                Text(stringResource(R.string.replay_history_error), color = MaterialTheme.colorScheme.error)
            }
            val saved = history?.getOrNull().orEmpty()
            if (saved.isNotEmpty()) ReplayHistory(saved)
            LiveDiagnosticsSection(liveDiagnostics)
        }
    }
}

@Composable
private fun ReplayStatus(snapshot: RecordingSnapshot) {
    val phase = when (snapshot.phase) {
        RecordingPhase.IDLE, RecordingPhase.CLOSED -> return
        RecordingPhase.STARTING -> R.string.replay_starting
        RecordingPhase.RECORDING -> R.string.replay_running
        RecordingPhase.PAUSED -> R.string.replay_paused
        RecordingPhase.STOPPING -> R.string.replay_finishing
        RecordingPhase.SAVED -> R.string.replay_complete
        RecordingPhase.INTERRUPTED, RecordingPhase.ERROR -> R.string.replay_failed
    }
    HorizontalDivider()
    Text(stringResource(phase), style = MaterialTheme.typography.titleLarge)
    snapshot.metrics?.let { metrics ->
        Text(replayCounts(metrics.acceptedPoints, metrics.segmentCount))
        metrics.measuredDistanceMeters?.let { Text(stringResource(R.string.replay_distance, it)) }
    }
    val details = snapshot.diagnostics
    for (worker in listOfNotNull(details.acquisitionThread, details.processingThread, details.storageThread)) {
        worker.osThreadId?.let { Text(stringResource(R.string.replay_worker, worker.name, it)) }
    }
    Text(stringResource(R.string.replay_queue, details.sampleQueueHighWater, details.committedPoints))
}

@Composable
private fun ReplayHistory(journeys: List<JourneyEntity>) {
    HorizontalDivider()
    Text(stringResource(R.string.replay_history), style = MaterialTheme.typography.titleLarge)
    for (journey in journeys) {
        val mode = TransportMode.entries.first { it.id == journey.modeId }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(
                    R.string.replay_history_item,
                    stringResource(mode.label),
                    replayCounts(journey.acceptedPoints, journey.segmentCount),
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            journey.measuredDistanceMeters?.let { Text(stringResource(R.string.replay_distance, it)) }
            if (journey.status == JourneyStatus.INTERRUPTED) Text(stringResource(R.string.replay_interrupted))
        }
    }
}

@Composable
private fun replayCounts(acceptedPoints: Long, segmentCount: Int): String {
    val points = pluralStringResource(
        R.plurals.replay_points,
        acceptedPoints.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        acceptedPoints,
    )
    val segments = pluralStringResource(R.plurals.replay_segments, segmentCount, segmentCount)
    return stringResource(R.string.replay_counts, points, segments)
}

@Composable
private fun LiveDiagnosticsSection(records: List<LiveDiagnosticRecord>) {
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM) }
    HorizontalDivider()
    Text(stringResource(R.string.live_diagnostics_title), style = MaterialTheme.typography.titleLarge)
    if (records.isEmpty()) {
        Text(
            stringResource(R.string.live_diagnostics_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    for (record in records) {
        val timestamp = remember(record.recordedAtUtcMillis) { dateFormat.format(Date(record.recordedAtUtcMillis)) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.live_diagnostics_header, record.phase, "${record.modeId}/${record.subtypeId}", timestamp),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(replayCounts(record.acceptedPoints, record.segmentCount))
            Text(
                stringResource(
                    R.string.live_diagnostics_counts,
                    record.callbacks,
                    record.dequeuedFixes,
                    record.invalidFixes,
                    record.committedPoints,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            if (record.rejectionSummary.isNotEmpty()) {
                Text(
                    stringResource(R.string.live_diagnostics_rejections, record.rejectionSummary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                stringResource(
                    R.string.live_diagnostics_queues,
                    record.acquisitionDrops,
                    record.storageBackpressureDrops,
                    record.sampleQueueHighWater,
                    record.inboxHighWater,
                    record.storageOutstandingHighWater,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                stringResource(
                    R.string.live_diagnostics_latencies,
                    record.maxHandoffNanos / 1_000_000.0,
                    record.maxBatchCommitNanos / 1_000_000.0,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            for (worker in record.workers) {
                Text(worker, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
