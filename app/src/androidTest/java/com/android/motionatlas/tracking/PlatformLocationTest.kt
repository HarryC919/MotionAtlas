package com.android.motionatlas.tracking

import android.location.Location
import android.location.LocationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.motionatlas.domain.Altitude
import com.android.motionatlas.domain.AltitudeDatum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlatformLocationTest {
    @Test
    fun aPlatformFixIsCopiedWithItsOptionalFieldsAndClocks() {
        val platform = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 0.1
            longitude = 0.2
            time = 30_000
            elapsedRealtimeNanos = 15_000
            accuracy = 4f
        }
        val original = platform.toLocationSample()
        assertNull(original.speedMetersPerSecond)
        assertNull(original.speedAccuracyMetersPerSecond)
        assertNull(original.courseDegrees)
        assertNull(original.altitude)

        platform.speed = 0f
        platform.speedAccuracyMetersPerSecond = 0.5f
        platform.bearing = 223f
        platform.altitude = 0.0
        platform.longitude = 0.3
        val next = platform.toLocationSample(followsProviderLoss = true)
        assertEquals(0.2, original.longitudeDegrees, 0.0)
        assertEquals(0.3, next.longitudeDegrees, 0.0)
        assertEquals(30_000L, next.utcTimeMillis)
        assertEquals(15_000L, next.elapsedRealtimeNanos)
        assertEquals(4.0, next.horizontalAccuracyMeters)
        assertEquals(0.0, next.speedMetersPerSecond)
        assertEquals(0.5, next.speedAccuracyMetersPerSecond)
        assertEquals(223.0, next.courseDegrees)
        assertEquals(Altitude(0.0, AltitudeDatum.WGS84_ELLIPSOID), next.altitude)
        assertTrue(next.followsProviderLoss)
    }
}
