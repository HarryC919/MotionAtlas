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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import com.android.motionatlas.MainActivity
import com.android.motionatlas.R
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
            var lastStatus: Pair<RecordingPhase, UUID?>? = null
            val terminal = active.state.first { snapshot ->
                val phase = snapshot.phase
                val id = snapshot.journey?.id
                val finished = phase == RecordingPhase.SAVED || phase == RecordingPhase.INTERRUPTED ||
                    phase == RecordingPhase.ERROR || phase == RecordingPhase.CLOSED
                if (!finished && phase != RecordingPhase.IDLE && lastStatus != (phase to id) && notifications.areNotificationsEnabled()) {
                    lastStatus = phase to id
                    notifications.notify(NOTIFICATION_ID, recordingNotification(phase, id))
                }
                finished
            }
            watchPermission.cancel()
            reportOutcome(terminal)
            finishService()
        }
    }

    private fun applyAction(intent: Intent) {
        val command = LiveCommand.entries.firstOrNull { it.name == intent.action } ?: return
        val id = intent.data?.lastPathSegment?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return
        live.command(id, command)
    }

    private fun recordingNotification(phase: RecordingPhase, id: UUID?): Notification {
        val text = when (phase) {
            RecordingPhase.PAUSED -> R.string.recording_paused
            RecordingPhase.STARTING -> R.string.recording_starting
            RecordingPhase.STOPPING -> R.string.recording_saving
            else -> R.string.recording_active
        }
        val showLive = Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_SHOW_LIVE)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val contentIntent = PendingIntent.getActivity(this, 0, showLive, PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(text))
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .apply {
                if (id != null) {
                    when (phase) {
                        RecordingPhase.RECORDING -> addControl(id, LiveCommand.PAUSE, R.string.recording_pause)
                        RecordingPhase.PAUSED -> addControl(id, LiveCommand.RESUME, R.string.recording_resume)
                        else -> Unit
                    }
                    if (phase != RecordingPhase.STOPPING) addControl(id, LiveCommand.STOP, R.string.recording_stop)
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

    private fun reportOutcome(snapshot: RecordingSnapshot) {
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        val diagnostics = snapshot.diagnostics
        val threads = listOfNotNull(diagnostics.acquisitionThread, diagnostics.processingThread, diagnostics.storageThread)
        val workers = threads.joinToString { "${it.name} (TID ${it.osThreadId})" }
        Log.i(
            "MotionAtlasLive",
            "${snapshot.phase} points=${diagnostics.committedPoints} segments=${snapshot.metrics?.segmentCount} " +
                "callbacks=${diagnostics.callbacks} processed=${diagnostics.dequeuedFixes} invalid=${diagnostics.invalidFixes} " +
                "acquisitionDrops=${diagnostics.acquisitionDrops} storageDrops=${diagnostics.storageBackpressureDrops} " +
                "sampleQueuePeak=${diagnostics.sampleQueueHighWater} storageQueuePeak=${diagnostics.storageOutstandingHighWater} $workers",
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
