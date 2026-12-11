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
import com.android.motionatlas.domain.MAX_HORIZONTAL_ACCURACY_METERS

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

private const val GNSS_FALLBACK_DELAY_MILLIS = FIX_GAP_NANOS / 1_000_000L
private const val NETWORK_FALLBACK_INTERVAL_MILLIS = 2_000L

internal class PlatformLocationSource(
    private val context: Context,
    private val provider: String,
    private val looper: Looper,
    private val allowNetworkFallback: Boolean = false,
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
        var closed = false
        var lastGoodGnssNanos = Long.MIN_VALUE
        var fallbackListener: LocationListener? = null

        fun detachFallback() {
            val active = fallbackListener ?: return
            fallbackListener = null
            runCatching { manager.removeUpdates(active) }
        }

        lateinit var fallbackCheck: Runnable
        fallbackCheck = Runnable {
            if (closed || fallbackListener != null) return@Runnable
            if (lastGoodGnssNanos != Long.MIN_VALUE) {
                val sinceGood = SystemClock.elapsedRealtimeNanos() - lastGoodGnssNanos
                if (sinceGood < FIX_GAP_NANOS) {
                    val waitMillis = ((FIX_GAP_NANOS - sinceGood) / 1_000_000L).coerceAtLeast(250L)
                    handler.postDelayed(fallbackCheck, waitMillis)
                    return@Runnable
                }
            }
            val fallbackProvider = when {
                runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.NETWORK_PROVIDER
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    runCatching { manager.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.FUSED_PROVIDER
                else -> {
                    handler.postDelayed(fallbackCheck, GNSS_FALLBACK_DELAY_MILLIS)
                    return@Runnable
                }
            }
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (closed) return
                    if (lastGoodGnssNanos != Long.MIN_VALUE &&
                        SystemClock.elapsedRealtimeNanos() - lastGoodGnssNanos < FIX_GAP_NANOS
                    ) {
                        detachFallback()
                        return
                    }
                    val kind = if (location.provider == LocationManager.GPS_PROVIDER) {
                        LocationSourceKind.GNSS
                    } else {
                        LocationSourceKind.NETWORK
                    }
                    onFix(location.toLocationSample(followsProviderLoss = false, sourceKind = kind))
                }

                override fun onProviderDisabled(provider: String) {
                    detachFallback()
                    if (!closed) handler.postDelayed(fallbackCheck, GNSS_FALLBACK_DELAY_MILLIS)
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
            } else if (!closed) {
                handler.postDelayed(fallbackCheck, GNSS_FALLBACK_DELAY_MILLIS)
            }
        }

        val listener = object : LocationListener {
            private var providerLost = false

            override fun onLocationChanged(location: Location) {
                if (closed) return
                val sample = location.toLocationSample(
                    followsProviderLoss = providerLost,
                    sourceKind = if (provider == LocationManager.GPS_PROVIDER) {
                        LocationSourceKind.GNSS
                    } else {
                        LocationSourceKind.NETWORK
                    },
                )
                providerLost = false
                if (useFallback) {
                    val isGoodGnss = sample.horizontalAccuracyMeters != null &&
                        sample.horizontalAccuracyMeters in 0.0..MAX_HORIZONTAL_ACCURACY_METERS
                    if (isGoodGnss) {
                        lastGoodGnssNanos = SystemClock.elapsedRealtimeNanos()
                        detachFallback()
                        handler.removeCallbacks(fallbackCheck)
                        handler.postDelayed(fallbackCheck, GNSS_FALLBACK_DELAY_MILLIS)
                        onFix(sample)
                    } else if (fallbackListener == null) {
                        onFix(sample)
                    }
                } else {
                    onFix(sample)
                }
            }

            override fun onProviderDisabled(provider: String) {
                providerLost = true
                if (useFallback && !closed) {
                    handler.removeCallbacks(fallbackCheck)
                    handler.post(fallbackCheck)
                }
            }

            override fun onProviderEnabled(provider: String) = Unit

            @Suppress("OVERRIDE_DEPRECATION")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        manager.requestLocationUpdates(provider, 1_000L, 0f, listener, looper)
        if (useFallback) handler.postDelayed(fallbackCheck, GNSS_FALLBACK_DELAY_MILLIS)
        return AutoCloseable {
            closed = true
            handler.removeCallbacks(fallbackCheck)
            detachFallback()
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
