package com.android.motionatlas.tracking

import android.content.Context
import android.location.LocationManager
import android.os.Process
import android.os.SystemClock
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.TransportMode
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Preview owns a listener only while visible. Recording waits for its removal. */
internal class LiveLocation(private val context: Context, scope: CoroutineScope) {
    private val listenerGate = Mutex()
    private val preview = MutableStateFlow(PreviewState())
    val fix = preview.map { it.fix }.distinctUntilChanged()

    // Preview leases and recording ownership are changed on Main.
    private var visiblePreview: PreviewRequest? = null
    private var recording = false
    private val previewMode = AtomicReference(TransportMode.ROAD)

    init {
        scope.launch {
            preview.map { it.request }.distinctUntilChanged().collectLatest { request ->
                if (request != null) collectPreview(request)
            }
        }
    }

    fun showPreview(provider: String): AutoCloseable {
        val request = PreviewRequest(provider)
        visiblePreview = request
        updatePreview()
        return AutoCloseable {
            if (visiblePreview === request) {
                visiblePreview = null
                updatePreview()
            }
        }
    }

    fun setPreviewMode(mode: TransportMode) {
        previewMode.set(mode)
    }

    fun setRecording(active: Boolean) {
        recording = active
        updatePreview()
    }

    private fun updatePreview() {
        val requested = if (recording) null else visiblePreview
        preview.update { current -> if (current.request === requested) current else PreviewState(requested) }
    }

    private suspend fun collectPreview(request: PreviewRequest) = listenerGate.withLock {
        if (preview.value.request !== request) return@withLock
        var acquisition: HandlerAcquisitionThread? = null
        var registration: AutoCloseable? = null // Accessed only on the acquisition Looper.
        try {
            withContext(Dispatchers.Default) { acquisition = HandlerAcquisitionThread() }
            val thread = checkNotNull(acquisition)
            val failed = CompletableDeferred<Unit>()
            thread.post {
                try {
                    registration = PlatformLocationSource(
                        context = context,
                        provider = request.provider,
                        looper = thread.looper,
                        allowNetworkFallback = request.provider == LocationManager.GPS_PROVIDER,
                        mode = previewMode::get,
                    ).subscribe { sample ->
                        preview.update { current -> if (current.request === request) current.copy(fix = sample) else current }
                    }
                } catch (_: RuntimeException) {
                    failed.complete(Unit)
                }
            }
            failed.await()
        } finally {
            acquisition?.let { thread ->
                val released = CompletableDeferred<Unit>()
                thread.post {
                    try {
                        val active = registration
                        if (active != null && runCatching { active.close() }.isFailure) {
                            runCatching { active.close() }
                        }
                    } finally {
                        thread.close()
                        released.complete(Unit)
                    }
                }
                withContext(NonCancellable) { released.await() }
            }
            preview.update { current -> if (current.request === request) current.copy(fix = null) else current }
        }
    }

    suspend fun createEngine(store: JourneyStore, mode: TransportMode = TransportMode.ROAD): RecordingEngine = listenerGate.withLock {
        var acquisition: HandlerAcquisitionThread? = null
        try {
            withContext(Dispatchers.Default) { acquisition = HandlerAcquisitionThread() }
            val thread = checkNotNull(acquisition)
            RecordingEngine(
                PlatformLocationSource(
                    context = context,
                    provider = LocationManager.GPS_PROVIDER,
                    looper = thread.looper,
                    allowNetworkFallback = true,
                    mode = { mode },
                ),
                store,
                thread,
                SystemClock::elapsedRealtimeNanos,
                System::currentTimeMillis,
                Process::myTid,
                AndroidWorkerTracer,
            )
        } catch (failure: Exception) {
            acquisition?.close()
            throw failure
        }
    }

    private class PreviewRequest(val provider: String)
    private data class PreviewState(val request: PreviewRequest? = null, val fix: LocationSample? = null)
}
