package com.android.motionatlas.tracking

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import com.android.motionatlas.MainActivity
import com.android.motionatlas.MotionAtlasApplication
import com.android.motionatlas.R
import com.android.motionatlas.ui.distanceUnitFor
import com.android.motionatlas.ui.formatDistance
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RecordingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val live by lazy { LiveRecording.get(this) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var engine: RecordingEngine? = null
    private var claimed = false
    private var startProblem = StartProblem.SERVICE

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when {
            intent?.action == ACTION_START && !claimed -> open()
            claimed -> intent?.let(::applyAction)
            else -> stopSelfResult(startId)
        }
        return START_NOT_STICKY
    }

    private fun open() {
        val spec = live.takeRequest()
        claimed = spec != null
        try {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.recording_channel), NotificationManager.IMPORTANCE_LOW),
            )
            startForeground(
                NOTIFICATION_ID,
                recordingNotification(RecordingPhase.STARTING, live.state.value.requestedJourneyId),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } catch (_: RuntimeException) {
            stopSelf()
            return
        }
        if (spec == null) {
            finishService()
            return
        }
        if (locationAccess() != LocationAccess.PRECISE || !providerEnabled(LocationManager.GPS_PROVIDER)) {
            startProblem = StartProblem.LOCATION
            finishService()
            return
        }
        scope.launch {
            val active = try {
                live.begin(spec)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                startProblem = StartProblem.STORAGE
                finishService()
                return@launch
            }
            engine = active
            val watchPermission = launch {
                while (isActive) {
                    if (locationAccess() != LocationAccess.PRECISE) {
                        active.state.value.journey?.let { active.interrupt(it.id) }
                    }
                    delay(1_000)
                }
            }
            var lastStatus: NotificationStatus? = null
            var chronometerBase: Long? = null
            val terminal = active.state.first { snapshot ->
                val phase = snapshot.phase
                val id = snapshot.journey?.id
                val finished = phase == RecordingPhase.SAVED || phase == RecordingPhase.INTERRUPTED ||
                    phase == RecordingPhase.ERROR || phase == RecordingPhase.CLOSED
                // Rebuild only when the visible text changes, so the notification is not refreshed per fix.
                val status = NotificationStatus(phase, id, notificationDistance(snapshot))
                if (!finished && phase != RecordingPhase.IDLE && lastStatus != status && notifications.areNotificationsEnabled()) {
                    if (phase != lastStatus?.phase) {
                        val recorded = snapshot.metrics?.recordedDurationNanos ?: 0L
                        val elapsedSinceSnapshot = if (phase == RecordingPhase.RECORDING) {
                            snapshot.capturedAtElapsedRealtimeNanos?.let {
                                (SystemClock.elapsedRealtimeNanos() - it).coerceAtLeast(0L)
                            } ?: 0L
                        } else {
                            0L
                        }
                        chronometerBase = System.currentTimeMillis() - (recorded + elapsedSinceSnapshot) / 1_000_000L
                    }
                    lastStatus = status
                    notifications.notify(NOTIFICATION_ID, recordingNotification(phase, id, snapshot, status.distance, chronometerBase))
                }
                finished
            }
            watchPermission.cancel()
            reportOutcome(terminal)
            withContext(Dispatchers.IO) { LiveDiagnosticsRecorder.record(this@RecordingService, terminal) }
            finishService()
        }
    }

    private fun applyAction(intent: Intent) {
        val command = LiveCommand.entries.firstOrNull { it.name == intent.action } ?: return
        val id = intent.data?.lastPathSegment?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return
        live.command(id, command)
    }

    private data class NotificationStatus(val phase: RecordingPhase, val id: UUID?, val distance: String?)

    /** Distance in the subtype's own unit system, or null before a distance is measured. */
    private fun notificationDistance(snapshot: RecordingSnapshot): String? {
        val metrics = snapshot.metrics ?: return null
        val meters = metrics.measuredDistanceMeters?.takeIf { metrics.observedDurationNanos > 0 } ?: return null
        val spec = snapshot.journey?.spec ?: return null
        val preferences = (application as MotionAtlasApplication).speedUnitPreferences
        val formatted = formatDistance(meters, distanceUnitFor(preferences.unitFor(spec.mode, spec.subtypeId)))
        return getString(R.string.measurement_value, formatted.value, getString(formatted.unit))
    }

    private fun recordingNotification(
        phase: RecordingPhase,
        id: UUID?,
        snapshot: RecordingSnapshot? = null,
        distance: String? = null,
        chronometerBase: Long? = null,
    ): Notification {
        val recorded = snapshot?.metrics?.recordedDurationNanos ?: 0L
        val seconds = recorded / 1_000_000_000L
        val clock = getString(R.string.recording_clock, seconds / 3_600, seconds / 60 % 60, seconds % 60)
        val text = when (phase) {
            RecordingPhase.PAUSED -> if (distance != null) {
                getString(R.string.recording_notification_paused, clock, distance)
            } else {
                getString(R.string.recording_paused)
            }
            RecordingPhase.STARTING -> getString(R.string.recording_starting)
            RecordingPhase.STOPPING -> getString(R.string.recording_saving)
            else -> distance?.let { getString(R.string.recording_notification_active, it) } ?: getString(R.string.recording_active)
        }
        val showLive = Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_SHOW_LIVE)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val contentIntent = PendingIntent.getActivity(this, 0, showLive, PendingIntent.FLAG_IMMUTABLE)
        val running = phase == RecordingPhase.RECORDING && chronometerBase != null
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_recording)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setShowWhen(running)
            .setUsesChronometer(running)
            .apply { if (running) setWhen(requireNotNull(chronometerBase)) }
            .apply {
                if (id != null) {
                    when (phase) {
                        RecordingPhase.RECORDING -> addControl(id, LiveCommand.PAUSE, R.string.recording_pause)
                        RecordingPhase.PAUSED -> addControl(id, LiveCommand.RESUME, R.string.recording_resume)
                        else -> Unit
                    }
                    if (phase != RecordingPhase.STOPPING) addStopConfirmation()
                }
            }
            .build()
    }

    private fun NotificationCompat.Builder.addControl(id: UUID, command: LiveCommand, label: Int) {
        val action = Intent(this@RecordingService, RecordingService::class.java)
            .setAction(command.name)
            .setData("motionatlas://recording/$id".toUri())
        val pending = PendingIntent.getService(this@RecordingService, 0, action, PendingIntent.FLAG_IMMUTABLE)
        addAction(0, getString(label), pending)
    }

    /** Stop opens Live and asks first, so a stray tap on the lock screen cannot end a journey. */
    private fun NotificationCompat.Builder.addStopConfirmation() {
        val confirm = Intent(this@RecordingService, MainActivity::class.java).setAction(MainActivity.ACTION_CONFIRM_STOP)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(this@RecordingService, 1, confirm, PendingIntent.FLAG_IMMUTABLE)
        addAction(0, getString(R.string.recording_stop), pending)
    }

    private fun reportOutcome(snapshot: RecordingSnapshot) {
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        val diagnostics = snapshot.diagnostics
        val threads = listOfNotNull(diagnostics.acquisitionThread, diagnostics.processingThread, diagnostics.storageThread)
        val workers = threads.joinToString { "${it.name} (TID ${it.osThreadId})" }
        val rejections = diagnostics.rejectionCounts.entries
            .sortedBy { it.key.ordinal }
            .joinToString(",") { "${it.key.name}:${it.value}" }
            .ifEmpty { "none" }
        Log.i(
            "MotionAtlasLive",
            "${snapshot.phase} points=${diagnostics.committedPoints} segments=${snapshot.metrics?.segmentCount} " +
                "callbacks=${diagnostics.callbacks} processed=${diagnostics.dequeuedFixes} invalid=${diagnostics.invalidFixes} " +
                "rejections=$rejections acquisitionDrops=${diagnostics.acquisitionDrops} " +
                "storageDrops=${diagnostics.storageBackpressureDrops} " +
                "sampleQueuePeak=${diagnostics.sampleQueueHighWater} storageQueuePeak=${diagnostics.storageOutstandingHighWater} " +
                "maxHandoffMs=${diagnostics.maxHandoffNanos / 1_000_000.0} maxCommitMs=${diagnostics.maxBatchCommitNanos / 1_000_000.0} $workers",
        )
    }

    private fun finishService() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        val active = engine
        if (active != null) live.release(active)
        else if (claimed && live.state.value.occupied) live.startFailed(startProblem)
        super.onDestroy()
    }

    companion object {
        internal const val ACTION_START = "com.android.motionatlas.action.START_RECORDING"
        private const val CHANNEL = "journey-recording"
        private const val NOTIFICATION_ID = 101
    }
}
