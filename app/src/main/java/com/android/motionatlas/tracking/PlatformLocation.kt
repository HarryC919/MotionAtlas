package com.android.motionatlas.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Trace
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
