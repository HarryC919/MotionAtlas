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
import com.android.motionatlas.data.StatisticsSnapshot
import com.android.motionatlas.data.JourneyPage
import com.android.motionatlas.data.JourneyRoute
import com.android.motionatlas.data.JourneyStatus
import com.android.motionatlas.data.MotionAtlasDatabase
import com.android.motionatlas.data.RoomJourneyStore
import com.android.motionatlas.data.route
import com.android.motionatlas.domain.FIX_GAP_NANOS
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.domain.normalizeEditablePlace
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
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
    val finishedStartPlace: String? = null,
    val finishedEndPlace: String? = null,
)

/** Main owns the service lease. The engine keeps sole ownership of recording state. */
internal class LiveRecording(
    private val context: MotionAtlasApplication,
    private val placeResolver: PlaceResolver = AndroidPlaceResolver(context),
) {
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
    private var startPlaceSessionId: UUID? = null
    private var startPlaceCoordinate: PlaceCoordinate? = null
    private var startPlaceJob: Deferred<String?>? = null
    private val finishPlaceJobs = ConcurrentHashMap<String, Job>()
    private val manuallyEditedStartPlaces = ConcurrentHashMap.newKeySet<String>()
    private val manuallyEditedEndPlaces = ConcurrentHashMap.newKeySet<String>()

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
    fun setPreviewMode(mode: TransportMode) = location.setPreviewMode(mode)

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
        val active = location.createEngine(RoomJourneyStore(database), spec.mode)
        val current = state.value
        val id = checkNotNull(current.requestedJourneyId)
        val earlyStop = if (current.pendingCommand == LiveCommand.STOP) requestedStopResult() else null
        if (active.start(spec, id, stopOnOpen = earlyStop) != Submission.QUEUED) {
            active.close()
            error("The new recording engine refused its start request")
        }
        engine = active
        startPlaceJob?.cancel()
        startPlaceSessionId = id
        startPlaceCoordinate = null
        startPlaceJob = null
        mirror = scope.launch {
            active.state.collect { snapshot ->
                if (snapshot.phase != RecordingPhase.IDLE && snapshot.phase != RecordingPhase.CLOSED) {
                    val previous = state.value
                    val pending = previous.pendingCommand?.takeIf { it.isAwaiting(snapshot.phase) }
                    mutableState.value = previous.copy(snapshot = snapshot, pendingCommand = pending)
                    if (startPlaceJob == null) {
                        snapshot.firstPoint?.let { first ->
                            val coordinate = PlaceCoordinate(
                                latitudeDegrees = first.sample.latitudeDegrees,
                                longitudeDegrees = first.sample.longitudeDegrees,
                            )
                            startPlaceCoordinate = coordinate
                            startPlaceJob = scope.async(Dispatchers.IO) {
                                try {
                                    placeResolver.resolve(coordinate)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    null
                                }
                            }
                        }
                    }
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
            val capturedStartSessionId = startPlaceSessionId
            val capturedStartCoordinate = startPlaceCoordinate
            val capturedStartJob = startPlaceJob
            startPlaceSessionId = null
            startPlaceCoordinate = null
            startPlaceJob = null
            val finishedId = state.value.requestedJourneyId.takeIf { phase != RecordingPhase.ERROR }
            mutableState.value = LiveRecordingState(snapshot = completed.copy(phase = phase), finishedJourneyId = finishedId)
            location.setRecording(false)
            historyRevision.update { it + 1 }
            if (finishedId != null) {
                launchFinishPlaceResolution(
                    finishedId = finishedId,
                    capturedStartSessionId = capturedStartSessionId,
                    capturedStartCoordinate = capturedStartCoordinate,
                    capturedStartJob = capturedStartJob,
                )
            } else {
                capturedStartJob?.cancel()
            }
        }
    }

    private fun launchFinishPlaceResolution(
        finishedId: UUID,
        capturedStartSessionId: UUID?,
        capturedStartCoordinate: PlaceCoordinate?,
        capturedStartJob: Deferred<String?>?,
    ) {
        val id = finishedId.toString()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val (first, last) = try {
                    accessHistory("journey endpoints") { dao ->
                        dao.firstCoordinate(id) to dao.lastCoordinate(id)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    capturedStartJob?.cancel()
                    return@launch
                }
                if (first == null && last == null) {
                    capturedStartJob?.cancel()
                    return@launch
                }
                val startCoordinate = first?.let { PlaceCoordinate(it.latitudeDegrees, it.longitudeDegrees) }
                    ?: capturedStartCoordinate
                val endCoordinate = last?.let { PlaceCoordinate(it.latitudeDegrees, it.longitudeDegrees) }
                    ?: startCoordinate
                val cachedStartPlace = if (capturedStartSessionId == finishedId &&
                    capturedStartCoordinate != null &&
                    capturedStartCoordinate == startCoordinate
                ) {
                    capturedStartJob?.await()
                } else {
                    capturedStartJob?.cancel()
                    null
                }
                val (startPlace, endPlace) = resolveJourneyEndpointPlaces(
                    startCoordinate = startCoordinate,
                    endCoordinate = endCoordinate,
                    cachedStartPlace = cachedStartPlace,
                    resolver = placeResolver,
                )
                val effectiveStart = startPlace.takeUnless { id in manuallyEditedStartPlaces }
                val effectiveEnd = endPlace.takeUnless { id in manuallyEditedEndPlaces }
                if (effectiveStart != null || effectiveEnd != null) {
                    var appliedStart: String? = null
                    var appliedEnd: String? = null
                    val updated = try {
                        changeHistory("save journey places") { dao ->
                            val writeStart = startPlace.takeUnless { id in manuallyEditedStartPlaces }
                            val writeEnd = endPlace.takeUnless { id in manuallyEditedEndPlaces }
                            appliedStart = writeStart
                            appliedEnd = writeEnd
                            if (writeStart == null && writeEnd == null) 0
                            else dao.fillMissingLivePlaces(id, writeStart, writeEnd)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                    if (updated != null && updated > 0) {
                        mutableState.update { current ->
                            if (current.finishedJourneyId == finishedId && !current.occupied) {
                                current.copy(
                                    finishedStartPlace = current.finishedStartPlace ?: appliedStart,
                                    finishedEndPlace = current.finishedEndPlace ?: appliedEnd,
                                )
                            } else {
                                current
                            }
                        }
                    }
                }
            } finally {
                val current = currentCoroutineContext()[Job]
                if (current != null) finishPlaceJobs.remove(id, current)
            }
        }
        finishPlaceJobs.put(id, job)?.cancel()
        job.start()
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

    suspend fun statistics(mode: String?, start: Long, end: Long) = accessHistory("statistics") { dao ->
        database.runInTransaction<StatisticsSnapshot> {
            StatisticsSnapshot(
                dao.modeTotals(start, end, FIX_GAP_NANOS).filter { mode == null || it.modeId == mode },
                dao.passport(),
                dao.span(mode, start, end),
                dao.longest(mode, start, end),
                dao.fastest(mode, start, end),
                dao.longestRecording(mode, start, end),
            )
        }
    }

    suspend fun calendarDays(mode: String?, days: Map<Long, LongRange>) = accessHistory("statistics month") { dao ->
        days.mapValues { (_, range) -> dao.dayTotals(mode, range.first, range.last + 1) }
    }

    suspend fun calendarPage(mode: String?, range: LongRange, offset: Int, limit: Int) =
        accessHistory("statistics day") { dao -> dao.dayPage(mode, range.first, range.last + 1, limit, offset) }

    suspend fun saveJourneyDetails(
        id: String,
        name: String,
        notes: String,
        startPlace: String = "",
        endPlace: String = "",
        updateStartPlace: Boolean = true,
        updateEndPlace: Boolean = true,
    ): Boolean {
        if (updateStartPlace) manuallyEditedStartPlaces.add(id)
        if (updateEndPlace) manuallyEditedEndPlaces.add(id)
        if (id in manuallyEditedStartPlaces && id in manuallyEditedEndPlaces) {
            finishPlaceJobs.remove(id)?.cancel()
        }
        val cleanName = name.trim().ifEmpty { null }
        val cleanNotes = notes.trim().ifEmpty { null }
        val cleanStart = if (updateStartPlace) normalizeEditablePlace(startPlace) else null
        val cleanEnd = if (updateEndPlace) normalizeEditablePlace(endPlace) else null
        val saved = changeHistory("edit journey") { dao ->
            dao.updateLiveDetails(
                id = id,
                name = cleanName,
                notes = cleanNotes,
                startPlace = cleanStart,
                endPlace = cleanEnd,
                updateStartPlace = updateStartPlace,
                updateEndPlace = updateEndPlace,
            )
        } == 1
        if (saved && (updateStartPlace || updateEndPlace)) {
            mutableState.update { current ->
                if (current.finishedJourneyId?.toString() == id && !current.occupied) {
                    current.copy(
                        finishedStartPlace = if (updateStartPlace) cleanStart else current.finishedStartPlace,
                        finishedEndPlace = if (updateEndPlace) cleanEnd else current.finishedEndPlace,
                    )
                } else {
                    current
                }
            }
        }
        return saved
    }

    suspend fun detectJourneyPlaces(id: String): Pair<String?, String?> {
        val endpoints = accessHistory("detect journey endpoints") { dao ->
            val journey = dao.find(id)?.takeIf { it.source == JourneySource.LIVE && it.status != JourneyStatus.OPEN }
                ?: return@accessHistory null
            if (journey.acceptedPoints <= 0L) return@accessHistory null
            dao.firstCoordinate(id) to dao.lastCoordinate(id)
        } ?: return null to null
        val startCoordinate = endpoints.first?.let { PlaceCoordinate(it.latitudeDegrees, it.longitudeDegrees) }
        val endCoordinate = endpoints.second?.let { PlaceCoordinate(it.latitudeDegrees, it.longitudeDegrees) }
            ?: startCoordinate
        return resolveJourneyEndpointPlaces(
            startCoordinate = startCoordinate,
            endCoordinate = endCoordinate,
            resolver = placeResolver,
        )
    }

    suspend fun deleteJourney(id: String): Boolean {
        finishPlaceJobs.remove(id)?.cancel()
        manuallyEditedStartPlaces.remove(id)
        manuallyEditedEndPlaces.remove(id)
        val deleted = changeHistory("delete journey") { it.deleteClosed(id, JourneySource.LIVE) } == 1
        if (deleted) {
            mutableState.update { it.withoutDeletedJourney(id) }
        }
        return deleted
    }

    suspend fun clearJourneys(): Boolean {
        val cleared = changeHistory("clear history", JourneyDao::clearLiveHistory) != null
        if (cleared) {
            finishPlaceJobs.keys.toList().forEach { key -> finishPlaceJobs.remove(key)?.cancel() }
            manuallyEditedStartPlaces.clear()
            manuallyEditedEndPlaces.clear()
            mutableState.update { it.withoutDeletedJourney(null) }
        }
        return cleared
    }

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

internal fun LiveRecordingState.withoutDeletedJourney(deletedId: String?): LiveRecordingState =
    if (!occupied && finishedJourneyId != null && (deletedId == null || finishedJourneyId.toString() == deletedId)) {
        LiveRecordingState()
    } else {
        this
    }

private fun LiveCommand.isAwaiting(phase: RecordingPhase): Boolean = when (this) {
    LiveCommand.PAUSE -> phase == RecordingPhase.RECORDING
    LiveCommand.RESUME -> phase == RecordingPhase.PAUSED
    LiveCommand.STOP -> phase == RecordingPhase.STARTING || phase == RecordingPhase.RECORDING || phase == RecordingPhase.PAUSED
}
