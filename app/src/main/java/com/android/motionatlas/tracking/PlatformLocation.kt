package com.android.motionatlas.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.os.Trace
import java.util.concurrent.Executors
import com.android.motionatlas.domain.Altitude
import com.android.motionatlas.domain.AltitudeDatum
import com.android.motionatlas.domain.FIX_GAP_NANOS
import com.android.motionatlas.domain.LocationSample
import com.android.motionatlas.domain.LocationSourceKind
import com.android.motionatlas.domain.MAX_SPEED_METERS_PER_SECOND
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.domain.greatCircleDistanceMeters
import com.android.motionatlas.domain.maxAccuracyMetersFor
import com.android.motionatlas.domain.maxGapNanosFor

internal enum class LocationAccess(val previewProvider: String?) {
    NONE(null),
    APPROXIMATE(LocationManager.NETWORK_PROVIDER),
    PRECISE(LocationManager.GPS_PROVIDER),
}

internal fun Context.locationAccess(): LocationAccess = when {
    checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PERMISSION_GRANTED -> LocationAccess.PRECISE
    checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PERMISSION_GRANTED -> LocationAccess.APPROXIMATE
    else -> LocationAccess.NONE
}

internal fun Context.providerEnabled(provider: String): Boolean =
    getSystemService(LocationManager::class.java).isProviderEnabled(provider)

/**
 * Best available cached fix for visual map centering only (never fed to RecordingEngine or metrics).
 */
@SuppressLint("MissingPermission")
internal fun Context.lastKnownMapLocation(): LocationSample? {
    val access = locationAccess()
    if (access == LocationAccess.NONE) return null
    val manager = getSystemService(LocationManager::class.java) ?: return null
    val providers = buildList {
        if (access == LocationAccess.PRECISE) {
            add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        }
        add(LocationManager.NETWORK_PROVIDER)
    }
    var best: Location? = null
    for (provider in providers) {
        val candidate = runCatching {
            if (manager.isProviderEnabled(provider)) manager.getLastKnownLocation(provider) else null
        }.getOrNull() ?: continue
        if (candidate.latitude !in -90.0..90.0 || candidate.longitude !in -180.0..180.0) continue
        if (best == null || candidate.elapsedRealtimeNanos > best.elapsedRealtimeNanos) {
            best = candidate
        }
    }
    return best?.toLocationSample()
}

/**
 * One-shot coarse/fused location lookup for initial visual map centering indoors when GPS has not
 * yet locked. Never written to Room or used for speed/altitude/distance calculations.
 */
@SuppressLint("MissingPermission")
internal fun Context.requestSingleMapCenterFix(onResult: (LocationSample) -> Unit): AutoCloseable {
    val access = locationAccess()
    if (access == LocationAccess.NONE || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        return AutoCloseable {}
    }
    val manager = getSystemService(LocationManager::class.java) ?: return AutoCloseable {}
    val provider = when {
        access == LocationAccess.PRECISE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { manager.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false) ->
            LocationManager.FUSED_PROVIDER
        runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
            LocationManager.NETWORK_PROVIDER
        else -> return AutoCloseable {}
    }
    val signal = CancellationSignal()
    val executor = Executors.newSingleThreadExecutor()
    runCatching {
        manager.getCurrentLocation(provider, signal, executor) { location ->
            if (location != null && location.latitude in -90.0..90.0 && location.longitude in -180.0..180.0) {
                onResult(location.toLocationSample())
            }
            executor.shutdown()
        }
    }.onFailure { executor.shutdown() }
    return AutoCloseable {
        signal.cancel()
        executor.shutdown()
    }
}

internal object AndroidWorkerTracer : WorkerTracer {
    override fun <T> section(name: String, block: () -> T): T {
        Trace.beginSection(name)
        return try {
            block()
        } finally {
            Trace.endSection()
        }
    }
}

internal class HandlerAcquisitionThread : AcquisitionThread {
    private val thread = HandlerThread(ACQUISITION_THREAD).apply { start() }
    private val handler = Handler(thread.looper)
    val looper: Looper get() = handler.looper

    override fun post(task: Runnable) {
        check(handler.post(task))
    }

    override fun close() {
        thread.quitSafely()
    }
}

internal const val GNSS_FALLBACK_DELAY_MILLIS = FIX_GAP_NANOS / 1_000_000L
private const val NETWORK_FALLBACK_INTERVAL_MILLIS = 2_000L

/**
 * Coordinates primary GNSS and automatic network fallback on the acquisition thread while keeping
 * provider-disconnection continuity flags intact across primary/fallback handoffs.
 */
internal class FallbackLocationRelay(
    private val useFallback: Boolean,
    private val elapsedRealtimeNanos: () -> Long,
    private val onFix: (LocationSample) -> Unit,
    private val onAttachFallback: (generation: Long) -> Boolean,
    private val onDetachFallback: () -> Unit,
    private val onScheduleCheck: (delayMillis: Long) -> Unit,
    private val onCancelCheck: () -> Unit,
    private val mode: () -> TransportMode = { TransportMode.ROAD },
) {
    private var closed = false
    private var lastGoodGnssNanos = Long.MIN_VALUE
    private var lastEmittedFix: LocationSample? = null
    private var fallbackGeneration = 0L
    private var activeFallbackGeneration: Long? = null
    private var providerLost = false

    fun start() {
        if (useFallback && !closed) {
            onScheduleCheck(GNSS_FALLBACK_DELAY_MILLIS)
        }
    }

    fun onPrimaryLocation(sample: LocationSample) {
        if (closed) return
        if (useFallback) {
            val now = elapsedRealtimeNanos()
            val currentMode = mode()
            if (isPlausiblePrimaryGnss(sample, now, currentMode)) {
                val fixAgeNanos = now - sample.elapsedRealtimeNanos
                lastGoodGnssNanos = sample.elapsedRealtimeNanos
                detachFallback()
                onCancelCheck()
                val remainingMillis = ((FIX_GAP_NANOS - fixAgeNanos) / 1_000_000L).coerceAtLeast(250L)
                onScheduleCheck(remainingMillis)
                emit(sample)
            } else if (activeFallbackGeneration == null) {
                emit(sample)
            }
        } else {
            emit(sample)
        }
    }

    fun onPrimaryProviderDisabled() {
        if (closed) return
        providerLost = true
        if (useFallback) {
            onCancelCheck()
            onScheduleCheck(0L)
        }
    }

    fun onFallbackCheck() {
        if (closed || activeFallbackGeneration != null) return
        if (lastGoodGnssNanos != Long.MIN_VALUE) {
            val sinceGood = elapsedRealtimeNanos() - lastGoodGnssNanos
            if (sinceGood < FIX_GAP_NANOS) {
                val waitMillis = ((FIX_GAP_NANOS - sinceGood) / 1_000_000L).coerceAtLeast(250L)
                onScheduleCheck(waitMillis)
                return
            }
        }
        val nextGeneration = ++fallbackGeneration
        activeFallbackGeneration = nextGeneration
        if (!onAttachFallback(nextGeneration)) {
            if (activeFallbackGeneration == nextGeneration) activeFallbackGeneration = null
            if (!closed) onScheduleCheck(GNSS_FALLBACK_DELAY_MILLIS)
        }
    }

    fun onFallbackLocation(generation: Long, sample: LocationSample) {
        if (closed || activeFallbackGeneration != generation) return
        if (lastGoodGnssNanos != Long.MIN_VALUE &&
            elapsedRealtimeNanos() - lastGoodGnssNanos < FIX_GAP_NANOS
        ) {
            detachFallback()
            return
        }
        emit(sample)
    }

    fun onFallbackProviderDisabled(generation: Long) {
        if (closed || activeFallbackGeneration != generation) return
        providerLost = true
        detachFallback()
        onScheduleCheck(GNSS_FALLBACK_DELAY_MILLIS)
    }

    fun close() {
        closed = true
        onCancelCheck()
        detachFallback()
    }

    private fun emit(sample: LocationSample) {
        val hadProviderLoss = providerLost
        val emitted = if (providerLost && !sample.followsProviderLoss) {
            sample.copy(followsProviderLoss = true)
        } else {
            sample
        }
        providerLost = false
        val now = elapsedRealtimeNanos()
        if (shouldUpdateReferenceFix(emitted, now, mode(), hadProviderLoss)) {
            lastEmittedFix = emitted
        }
        onFix(emitted)
    }

    private fun isPlausiblePrimaryGnss(sample: LocationSample, now: Long, currentMode: TransportMode): Boolean {
        if (sample.latitudeDegrees !in -90.0..90.0 || sample.longitudeDegrees !in -180.0..180.0) return false
        val maxAccuracy = maxAccuracyMetersFor(LocationSourceKind.GNSS, currentMode)
        val accuracy = sample.horizontalAccuracyMeters?.takeIf { it.isFinite() && it in 0.0..maxAccuracy } ?: return false
        val fixAgeNanos = now - sample.elapsedRealtimeNanos
        if (fixAgeNanos !in 0L until FIX_GAP_NANOS) return false
        val previous = lastEmittedFix ?: return true
        if (sample.elapsedRealtimeNanos <= previous.elapsedRealtimeNanos) return false
        return isDisplacementPlausible(previous, sample, accuracy, currentMode, providerLost || sample.followsProviderLoss)
    }

    private fun shouldUpdateReferenceFix(
        sample: LocationSample,
        now: Long,
        currentMode: TransportMode,
        broken: Boolean,
    ): Boolean {
        if (sample.latitudeDegrees !in -90.0..90.0 || sample.longitudeDegrees !in -180.0..180.0) return false
        val maxAccuracy = maxAccuracyMetersFor(sample.sourceKind, currentMode)
        val accuracy = sample.horizontalAccuracyMeters?.takeIf { it.isFinite() && it in 0.0..maxAccuracy } ?: return false
        if (sample.elapsedRealtimeNanos > now) return false
        val previous = lastEmittedFix ?: return true
        if (sample.elapsedRealtimeNanos <= previous.elapsedRealtimeNanos) return false
        return isDisplacementPlausible(previous, sample, accuracy, currentMode, broken || sample.followsProviderLoss)
    }

    private fun isDisplacementPlausible(
        previous: LocationSample,
        current: LocationSample,
        currentAccuracy: Double,
        currentMode: TransportMode,
        broken: Boolean,
    ): Boolean {
        if (broken) return true
        val deltaNanos = current.elapsedRealtimeNanos - previous.elapsedRealtimeNanos
        val previousAccuracy = checkNotNull(previous.horizontalAccuracyMeters)
        // A strong GNSS fix can start a new segment after 5 s. It must still agree with
        // a fresh network reference before the relay can retire the fallback listener.
        val referenceLifetime = maxGapNanosFor(previous.sourceKind, currentMode, previousAccuracy)
        if (deltaNanos >= referenceLifetime) return true
        val seconds = deltaNanos / 1_000_000_000.0
        val distance = greatCircleDistanceMeters(
            previous.latitudeDegrees,
            previous.longitudeDegrees,
            current.latitudeDegrees,
            current.longitudeDegrees,
        )
        return distance <= MAX_SPEED_METERS_PER_SECOND * seconds + previousAccuracy + currentAccuracy
    }

    private fun detachFallback() {
        if (activeFallbackGeneration == null) return
        activeFallbackGeneration = null
        onDetachFallback()
    }
}

internal class PlatformLocationSource(
    private val context: Context,
    private val provider: String,
    private val looper: Looper,
    private val allowNetworkFallback: Boolean = false,
    private val mode: () -> TransportMode = { TransportMode.ROAD },
) : LocationSource {
    @SuppressLint("MissingPermission")
    override fun subscribe(onFix: (LocationSample) -> Unit): AutoCloseable {
        check(Looper.myLooper() === looper)
        val access = context.locationAccess()
        check(access != LocationAccess.NONE &&
            (provider != LocationManager.GPS_PROVIDER || access == LocationAccess.PRECISE))
        val manager = context.getSystemService(LocationManager::class.java)
        val useFallback = allowNetworkFallback && provider == LocationManager.GPS_PROVIDER && access == LocationAccess.PRECISE
        val handler = Handler(looper)
        var fallbackListener: LocationListener? = null

        fun detachFallbackListener() {
            val active = fallbackListener ?: return
            fallbackListener = null
            runCatching { manager.removeUpdates(active) }
        }

        lateinit var relay: FallbackLocationRelay
        val fallbackCheck = Runnable { relay.onFallbackCheck() }
        relay = FallbackLocationRelay(
            useFallback = useFallback,
            elapsedRealtimeNanos = SystemClock::elapsedRealtimeNanos,
            onFix = onFix,
            onAttachFallback = { generation ->
                val fallbackProvider = when {
                    runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                        LocationManager.NETWORK_PROVIDER
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        runCatching { manager.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false) ->
                        LocationManager.FUSED_PROVIDER
                    else -> null
                } ?: return@FallbackLocationRelay false

                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        val kind = if (location.provider == LocationManager.GPS_PROVIDER) {
                            LocationSourceKind.GNSS
                        } else {
                            LocationSourceKind.NETWORK
                        }
                        relay.onFallbackLocation(
                            generation,
                            location.toLocationSample(followsProviderLoss = false, sourceKind = kind),
                        )
                    }

                    override fun onProviderDisabled(provider: String) {
                        relay.onFallbackProviderDisabled(generation)
                    }

                    override fun onProviderEnabled(provider: String) = Unit

                    @Suppress("OVERRIDE_DEPRECATION")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                }
                val registered = runCatching {
                    manager.requestLocationUpdates(fallbackProvider, NETWORK_FALLBACK_INTERVAL_MILLIS, 0f, listener, looper)
                }.isSuccess
                if (registered) {
                    fallbackListener = listener
                }
                registered
            },
            onDetachFallback = ::detachFallbackListener,
            onScheduleCheck = { delayMillis ->
                if (delayMillis <= 0L) handler.post(fallbackCheck)
                else handler.postDelayed(fallbackCheck, delayMillis)
            },
            onCancelCheck = { handler.removeCallbacks(fallbackCheck) },
            mode = mode,
        )

        val primarySourceKind = if (provider == LocationManager.GPS_PROVIDER) {
            LocationSourceKind.GNSS
        } else {
            LocationSourceKind.NETWORK
        }
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                relay.onPrimaryLocation(
                    location.toLocationSample(
                        followsProviderLoss = false,
                        sourceKind = primarySourceKind,
                    ),
                )
            }

            override fun onProviderDisabled(provider: String) {
                relay.onPrimaryProviderDisabled()
            }

            override fun onProviderEnabled(provider: String) = Unit

            @Suppress("OVERRIDE_DEPRECATION")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        manager.requestLocationUpdates(provider, 1_000L, 0f, listener, looper)
        relay.start()
        return AutoCloseable {
            relay.close()
            manager.removeUpdates(listener)
        }
    }
}

internal fun Location.toLocationSample(
    followsProviderLoss: Boolean = false,
    sourceKind: LocationSourceKind = if (provider == LocationManager.GPS_PROVIDER) {
        LocationSourceKind.GNSS
    } else {
        LocationSourceKind.NETWORK
    },
): LocationSample = LocationSample(
    utcTimeMillis = time,
    elapsedRealtimeNanos = elapsedRealtimeNanos,
    latitudeDegrees = latitude,
    longitudeDegrees = longitude,
    horizontalAccuracyMeters = if (hasAccuracy()) accuracy.toDouble() else null,
    speedMetersPerSecond = if (hasSpeed()) speed.toDouble() else null,
    speedAccuracyMetersPerSecond = if (hasSpeed() && hasSpeedAccuracy()) speedAccuracyMetersPerSecond.toDouble() else null,
    courseDegrees = if (hasBearing()) bearing.toDouble() else null,
    altitude = if (hasAltitude()) Altitude(altitude, AltitudeDatum.WGS84_ELLIPSOID) else null,
    followsProviderLoss = followsProviderLoss,
    sourceKind = sourceKind,
)
