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
import android.os.Trace
import java.util.concurrent.Executors
import com.android.motionatlas.domain.Altitude
import com.android.motionatlas.domain.AltitudeDatum
import com.android.motionatlas.domain.LocationSample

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

internal class PlatformLocationSource(
    private val context: Context,
    private val provider: String,
    private val looper: Looper,
) : LocationSource {
    @SuppressLint("MissingPermission")
    override fun subscribe(onFix: (LocationSample) -> Unit): AutoCloseable {
        check(Looper.myLooper() === looper)
        val access = context.locationAccess()
        check(access != LocationAccess.NONE &&
            (provider != LocationManager.GPS_PROVIDER || access == LocationAccess.PRECISE))
        val manager = context.getSystemService(LocationManager::class.java)
        val listener = object : LocationListener {
            private var providerLost = false

            override fun onLocationChanged(location: Location) {
                val sample = location.toLocationSample(providerLost)
                providerLost = false
                onFix(sample)
            }

            override fun onProviderDisabled(provider: String) {
                providerLost = true
            }

            override fun onProviderEnabled(provider: String) = Unit

            @Suppress("OVERRIDE_DEPRECATION")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        manager.requestLocationUpdates(provider, 1_000L, 0f, listener, looper)
        return AutoCloseable { manager.removeUpdates(listener) }
    }
}

internal fun Location.toLocationSample(followsProviderLoss: Boolean = false): LocationSample = LocationSample(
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
)
