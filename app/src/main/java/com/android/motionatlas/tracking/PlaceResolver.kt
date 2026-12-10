package com.android.motionatlas.tracking

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import com.android.motionatlas.domain.PlaceComponents
import com.android.motionatlas.domain.formatPlaceLabel
import com.android.motionatlas.domain.greatCircleDistanceMeters
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val MAX_GEOCODE_RESULTS = 3
private const val GEOCODE_TIMEOUT_MILLIS = 8_000L
internal const val SAME_PLACE_THRESHOLD_METERS = 100.0

internal data class PlaceCoordinate(
    val latitudeDegrees: Double,
    val longitudeDegrees: Double,
)

internal fun interface PlaceResolver {
    suspend fun resolve(coordinate: PlaceCoordinate): String?
}

/**
 * Resolves administrative place names (e.g. "Kunshan, Jiangsu, China" or "Los Angeles, CA, US")
 * using Android's platform Geocoder off the main thread. Returns null when unavailable or offline.
 */
internal class AndroidPlaceResolver(private val context: Context) : PlaceResolver {
    override suspend fun resolve(coordinate: PlaceCoordinate): String? {
        if (coordinate.latitudeDegrees !in -90.0..90.0 || coordinate.longitudeDegrees !in -180.0..180.0) {
            return null
        }
        if (!Geocoder.isPresent()) return null
        return withTimeoutOrNull(GEOCODE_TIMEOUT_MILLIS) {
            withContext(Dispatchers.IO) {
                try {
                    val geocoder = Geocoder(context.applicationContext, Locale.ENGLISH)
                    val addresses = lookupAddresses(geocoder, coordinate)
                    addresses.firstNotNullOfOrNull { formatPlaceLabel(it.toPlaceComponents()) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    private suspend fun lookupAddresses(geocoder: Geocoder, coordinate: PlaceCoordinate): List<Address> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return suspendCancellableCoroutine { continuation ->
                geocoder.getFromLocation(
                    coordinate.latitudeDegrees,
                    coordinate.longitudeDegrees,
                    MAX_GEOCODE_RESULTS,
                    object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (continuation.isActive) continuation.resume(addresses)
                        }

                        override fun onError(errorMessage: String?) {
                            if (continuation.isActive) continuation.resume(emptyList())
                        }
                    },
                )
            }
        }
        @Suppress("DEPRECATION")
        return geocoder.getFromLocation(
            coordinate.latitudeDegrees,
            coordinate.longitudeDegrees,
            MAX_GEOCODE_RESULTS,
        ).orEmpty()
    }
}

internal suspend fun resolveJourneyEndpointPlaces(
    startCoordinate: PlaceCoordinate?,
    endCoordinate: PlaceCoordinate?,
    cachedStartPlace: String? = null,
    resolver: PlaceResolver,
): Pair<String?, String?> {
    val startPlace = cachedStartPlace ?: startCoordinate?.let { resolveSafely(resolver, it) }
    val endPlace = when {
        endCoordinate == null -> null
        startCoordinate != null && startPlace != null &&
            greatCircleDistanceMeters(
                startCoordinate.latitudeDegrees,
                startCoordinate.longitudeDegrees,
                endCoordinate.latitudeDegrees,
                endCoordinate.longitudeDegrees,
            ) <= SAME_PLACE_THRESHOLD_METERS -> startPlace
        else -> resolveSafely(resolver, endCoordinate)
    }
    return startPlace to endPlace
}

private suspend fun resolveSafely(resolver: PlaceResolver, coordinate: PlaceCoordinate): String? = try {
    resolver.resolve(coordinate)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

private fun Address.toPlaceComponents() = PlaceComponents(
    locality = locality,
    subLocality = subLocality,
    subAdminArea = subAdminArea,
    adminArea = adminArea,
    countryName = countryName,
    countryCode = countryCode,
)
