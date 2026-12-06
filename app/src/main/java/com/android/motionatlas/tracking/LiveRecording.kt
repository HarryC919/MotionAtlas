package com.android.motionatlas.tracking

import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.net.Uri
import android.os.Process
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.annotation.MainThread
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import com.android.motionatlas.BuildConfig
import com.android.motionatlas.MotionAtlasApplication
import com.android.motionatlas.data.ATLAS_POINT_LIMIT
import com.android.motionatlas.data.ATLAS_ROUTE_LIMIT
import com.android.motionatlas.data.AtlasRoutes
import com.android.motionatlas.data.DETAIL_POINT_LIMIT
import com.android.motionatlas.data.ExportFormat
import com.android.motionatlas.data.JourneyDao
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.JourneyExporter
import com.android.motionatlas.data.JourneyModeTotals
import com.android.motionatlas.data.JourneyPage
import com.android.motionatlas.data.JourneyRoute
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.data.MotionAtlasDatabase
import com.android.motionatlas.data.RoomJourneyStore
import com.android.motionatlas.data.route
import com.android.motionatlas.domain.FIX_GAP_NANOS
import com.android.motionatlas.domain.TransportMode
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class LiveCommand { PAUSE, RESUME, STOP }
internal enum class StartProblem { LOCATION, SERVICE, STORAGE }

internal data class LiveRecordingState(
    val occupied: Boolean = false,
    val snapshot: RecordingSnapshot = RecordingSnapshot(),
    val problem: StartProblem? = null,
    val pendingCommand: LiveCommand? = null,
    val requestedJourneyId: UUID? = null,
    /** The journey the last finished session wrote, kept so Live can link to it until dismissed. */
    val finishedJourneyId: UUID? = null,
)

/** Main owns the service lease. The engine keeps sole ownership of recording state. */
internal class LiveRecording(private val context: MotionAtlasApplication) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val location = LiveLocation(context, scope)
    private val database by lazy { MotionAtlasDatabase.open(context, "motionatlas-live.db") }
    private val recoveryGate = Mutex()
    private var recovered = false // Protected by recoveryGate.
    private val historyAccess = Mutex()
    private val historyRevision = MutableStateFlow(0L)
    val historyChanges = historyRevision.asStateFlow()
    private val mutableState = MutableStateFlow(LiveRecordingState())
    val state = mutableState.asStateFlow()
    val previewFix = location.fix
    private var request: RecordingSpec? = null
    private var engine: RecordingEngine? = null
    private var mirror: Job? = null

    init {
        scope.launch {
            try {
                prepareDatabase()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (!state.value.occupied) mutableState.value = LiveRecordingState(problem = StartProblem.STORAGE)
            }
        }
    }

    @MainThread
    fun preview(provider: String): AutoCloseable = location.showPreview(provider)

    @MainThread
    fun requestStart(activity: ComponentActivity, spec: RecordingSpec) {
        if (state.value.occupied || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (activity.locationAccess() != LocationAccess.PRECISE || !activity.providerEnabled(LocationManager.GPS_PROVIDER)) {
            startFailed(StartProblem.LOCATION)
            return
        }
        request = spec
        mutableState.value = LiveRecordingState(
            occupied = true,
            snapshot = RecordingSnapshot(phase = RecordingPhase.STARTING),
            requestedJourneyId = UUID.randomUUID(),
        )
        location.setRecording(true)
        try {
            val launch = Intent(context, RecordingService::class.java).setAction(RecordingService.ACTION_START)
            ContextCompat.startForegroundService(activity, launch)
        } catch (_: RuntimeException) {
            startFailed(StartProblem.SERVICE)
        }
    }

    /** Clears a finished session's summary from Live. Has no effect while a session is active. */
    @MainThread
    fun dismissOutcome() {
        if (!state.value.occupied) mutableState.value = LiveRecordingState()
    }

    @MainThread
    fun takeRequest(): RecordingSpec? = request.also { request = null }

    @MainThread
    fun startFailed(problem: StartProblem) {
        request = null
        mutableState.value = LiveRecordingState(problem = problem)
        location.setRecording(false)
    }

    @MainThread
    suspend fun begin(spec: RecordingSpec): RecordingEngine {
        prepareDatabase()
        val active = location.createEngine(RoomJourneyStore(database))
        val current = state.value
        val id = checkNotNull(current.requestedJourneyId)
        val earlyStop = if (current.pendingCommand == LiveCommand.STOP) requestedStopResult() else null
        if (active.start(spec, id, stopOnOpen = earlyStop) != Submission.QUEUED) {
            active.close()
            error("The new recording engine refused its start request")
        }
        engine = active
        mirror = scope.launch {
            active.state.collect { snapshot ->
                if (snapshot.phase != RecordingPhase.IDLE && snapshot.phase != RecordingPhase.CLOSED) {
                    val previous = state.value
                    val pending = previous.pendingCommand?.takeIf { it.isAwaiting(snapshot.phase) }
                    mutableState.value = previous.copy(snapshot = snapshot, pendingCommand = pending)
                    // The engine releases GPS while paused, so the visible preview supplies live speed then.
                    location.setRecording(snapshot.phase != RecordingPhase.PAUSED)
                }
            }
        }
        return active
    }

    @MainThread
    fun command(journeyId: UUID, command: LiveCommand) {
        val current = state.value
        if (current.requestedJourneyId != journeyId || !current.occupied) return
        val active = engine
        if (active == null) {
            if (command == LiveCommand.STOP) mutableState.value = current.copy(pendingCommand = LiveCommand.STOP)
            return
        }
        val submission = when (command) {
            LiveCommand.PAUSE -> active.pause(journeyId)
            LiveCommand.RESUME -> active.resume(journeyId)
            LiveCommand.STOP -> if (requestedStopResult() == RecordingResult.SAVED) active.stop(journeyId)
                else active.interrupt(journeyId)
        }
        if (submission == Submission.QUEUED) mutableState.value = state.value.copy(pendingCommand = command)
    }

    private fun requestedStopResult(): RecordingResult = if (context.locationAccess() == LocationAccess.PRECISE) {
        RecordingResult.SAVED
    } else {
        RecordingResult.INTERRUPTED
    }

    @MainThread
    fun release(active: RecordingEngine) {
        active.close()
        scope.launch {
            val completed = active.state.first { it.phase == RecordingPhase.CLOSED }
            val phase = when (completed.committedResult) {
                RecordingResult.SAVED -> RecordingPhase.SAVED
                RecordingResult.INTERRUPTED -> RecordingPhase.INTERRUPTED
                null -> RecordingPhase.ERROR
            }
            if (phase == RecordingPhase.ERROR) {
                try {
                    withContext(Dispatchers.IO) { RoomJourneyStore(database).recoverInterrupted() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    recoveryGate.withLock { recovered = false }
                }
            }
            mirror?.cancel()
            mirror = null
            engine = null
            val finishedId = state.value.requestedJourneyId.takeIf { phase != RecordingPhase.ERROR }
            mutableState.value = LiveRecordingState(snapshot = completed.copy(phase = phase), finishedJourneyId = finishedId)
            location.setRecording(false)
            historyRevision.update { it + 1 }
        }
    }

    suspend fun recentJourneys(mode: TransportMode?, sinceUtcMillis: Long, untilUtcMillis: Long, limit: Int): JourneyPage =
        accessHistory("journey list") { dao ->
            val journeys = dao.closedLive(mode?.id, sinceUtcMillis, untilUtcMillis, limit + 1)
            JourneyPage(journeys.take(limit), journeys.size > limit)
        }

    suspend fun recentRoutes(mode: TransportMode?, sinceUtcMillis: Long, untilUtcMillis: Long): AtlasRoutes = accessHistory("Atlas routes") { dao ->
        val journeys = dao.recentMapped(mode?.id, sinceUtcMillis, untilUtcMillis, ATLAS_ROUTE_LIMIT + 1)
        AtlasRoutes(journeys.take(ATLAS_ROUTE_LIMIT).map { dao.route(it, ATLAS_POINT_LIMIT) }, journeys.size > ATLAS_ROUTE_LIMIT)
    }

    suspend fun journeyRoute(id: String): JourneyRoute? = accessHistory("journey detail") { dao ->
        val journey = dao.find(id)?.takeIf { it.source == JourneySource.LIVE && it.status != JourneyStatus.OPEN }
        journey?.let { dao.route(it, DETAIL_POINT_LIMIT, includeProfile = true) }
    }

    suspend fun journeyTotals(sinceUtcMillis: Long, untilUtcMillis: Long): List<JourneyModeTotals> =
        accessHistory("statistics") { it.modeTotals(sinceUtcMillis, untilUtcMillis, FIX_GAP_NANOS) }

    suspend fun saveJourneyDetails(id: String, name: String, notes: String): Boolean =
        changeHistory("edit journey") { dao ->
            dao.updateLiveDetails(id, name.trim().ifEmpty { null }, notes.trim().ifEmpty { null })
        } == 1

    suspend fun deleteJourney(id: String): Boolean =
        changeHistory("delete journey") { it.deleteClosed(id, JourneySource.LIVE) } == 1

    suspend fun clearJourneys(): Boolean = changeHistory("clear history", JourneyDao::clearLiveHistory) != null

    suspend fun exportJourney(id: String, format: ExportFormat, target: Uri): Boolean = accessHistory("export journey") { dao ->
        val journey = dao.find(id)?.takeIf { it.source == JourneySource.LIVE && it.status != JourneyStatus.OPEN }
            ?: return@accessHistory false
        val stream = context.contentResolver.openOutputStream(target, "wt") ?: return@accessHistory false
        stream.bufferedWriter(Charsets.UTF_8).use { writer ->
            JourneyExporter.write(journey, format, writer) { emit ->
                var cursor = 0L
                while (true) {
                    val page = dao.points(id, afterSequence = cursor, limit = EXPORT_PAGE_SIZE)
                    if (page.isEmpty()) break
                    emit(page)
                    cursor = page.last().sequence
                }
            }
        }
        true
    }

    private suspend fun changeHistory(operation: String, write: (JourneyDao) -> Int?): Int? =
        accessHistory(operation) { dao ->
            write(dao).also { count -> if (count != null && count > 0) historyRevision.update { it + 1 } }
        }

    private suspend fun <T> accessHistory(operation: String, block: (JourneyDao) -> T): T = withContext(Dispatchers.IO) {
        prepareDatabase()
        historyAccess.withLock {
            if (BuildConfig.DEBUG) {
                Log.d("MotionAtlasHistory", "$operation on ${Thread.currentThread().name} (TID ${Process.myTid()})")
            }
            block(database.journeys())
        }
    }

    private suspend fun prepareDatabase() = withContext(Dispatchers.IO) {
        recoveryGate.withLock {
            if (!recovered) {
                RoomJourneyStore(database).recoverInterrupted()
                recovered = true
            }
        }
    }

    companion object {
        private const val EXPORT_PAGE_SIZE = 500

        @MainThread
        fun get(context: Context): LiveRecording = (context.applicationContext as MotionAtlasApplication).liveRecording
    }
}

private fun LiveCommand.isAwaiting(phase: RecordingPhase): Boolean = when (this) {
    LiveCommand.PAUSE -> phase == RecordingPhase.RECORDING
    LiveCommand.RESUME -> phase == RecordingPhase.PAUSED
    LiveCommand.STOP -> phase == RecordingPhase.STARTING || phase == RecordingPhase.RECORDING || phase == RecordingPhase.PAUSED
}
