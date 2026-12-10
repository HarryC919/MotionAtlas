package com.android.motionatlas.domain

import com.android.motionatlas.tracking.PlaceCoordinate
import com.android.motionatlas.tracking.PlaceResolver
import com.android.motionatlas.tracking.resolveJourneyEndpointPlaces
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceFormattingTest {
    @Test
    fun formatsUsCityStateAbbreviationAndCountry() {
        val label = formatPlaceLabel(
            PlaceComponents(
                locality = "Los Angeles",
                subLocality = "Downtown",
                subAdminArea = "Los Angeles County",
                adminArea = "California",
                countryName = "United States",
                countryCode = "US",
            ),
        )
        assertEquals("Los Angeles, CA, US", label)
    }

    @Test
    fun formatsChinaCountyLevelCityAndProvince() {
        val fromLocality = formatPlaceLabel(
            PlaceComponents(
                locality = "Kunshan",
                subAdminArea = "Suzhou",
                adminArea = "Jiangsu",
                countryName = "China",
                countryCode = "CN",
            ),
        )
        assertEquals("Kunshan, Jiangsu, China", fromLocality)

        val fromRomanizedSubLocality = formatPlaceLabel(
            PlaceComponents(
                subLocality = "Kunshan Shi",
                locality = "Suzhou Shi",
                adminArea = "Jiangsu Sheng",
                countryName = "People's Republic of China",
                countryCode = "CN",
            ),
        )
        assertEquals("Kunshan, Jiangsu, China", fromRomanizedSubLocality)

        val fromChineseSubLocality = formatPlaceLabel(
            PlaceComponents(
                subLocality = "昆山市",
                locality = "苏州市",
                adminArea = "江苏省",
                countryName = "中国",
                countryCode = "CN",
            ),
        )
        assertEquals("昆山市, 江苏省, 中国", fromChineseSubLocality)
    }

    @Test
    fun deduplicatesMunicipalitiesAndCityStates() {
        val shanghai = formatPlaceLabel(
            PlaceComponents(
                locality = "Shanghai",
                adminArea = "Shanghai",
                countryName = "China",
                countryCode = "CN",
            ),
        )
        assertEquals("Shanghai, China", shanghai)

        val shanghaiDistrict = formatPlaceLabel(
            PlaceComponents(
                subLocality = "Pudong",
                locality = "Shanghai",
                adminArea = "Shanghai",
                countryName = "China",
                countryCode = "CN",
            ),
        )
        assertEquals("Pudong, Shanghai, China", shanghaiDistrict)

        val singapore = formatPlaceLabel(
            PlaceComponents(
                locality = "Singapore",
                adminArea = null,
                countryName = "Singapore",
                countryCode = "SG",
            ),
        )
        assertEquals("Singapore", singapore)

        val tokyo = formatPlaceLabel(
            PlaceComponents(
                locality = "Tokyo",
                adminArea = "Tokyo",
                countryName = "Japan",
                countryCode = "JP",
            ),
        )
        assertEquals("Tokyo, Japan", tokyo)
    }

    @Test
    fun returnsNullWhenAddressHasNoAdministrativeComponents() {
        assertNull(formatPlaceLabel(PlaceComponents()))
        assertNull(formatPlaceLabel(PlaceComponents(locality = "   ", countryName = "")))
    }

    @Test
    fun normalizesEditablePlaceStrings() {
        assertNull(normalizeEditablePlace(""))
        assertNull(normalizeEditablePlace("   \t "))
        assertEquals("Kunshan, Jiangsu, China", normalizeEditablePlace("  Kunshan, Jiangsu, China  "))
    }

    @Test
    fun endpointResolutionReusesNearbyStartAndResolvesDistantEndpoints() = runBlocking {
        val calls = mutableListOf<PlaceCoordinate>()
        val kunshan = PlaceCoordinate(31.3851, 120.9812)
        val kunshanNearby = PlaceCoordinate(31.3854, 120.9814)
        val shanghai = PlaceCoordinate(31.2304, 121.4737)
        val resolver = PlaceResolver { coord ->
            calls.add(coord)
            when (coord) {
                kunshan -> "Kunshan, Jiangsu, China"
                shanghai -> "Shanghai, China"
                else -> "Other"
            }
        }

        // Nearby endpoints reuse the cached start place without a second geocoder call.
        val local = resolveJourneyEndpointPlaces(
            startCoordinate = kunshan,
            endCoordinate = kunshanNearby,
            cachedStartPlace = "Kunshan, Jiangsu, China",
            resolver = resolver,
        )
        assertEquals("Kunshan, Jiangsu, China" to "Kunshan, Jiangsu, China", local)
        assertEquals(0, calls.size)

        // Distant endpoints resolve the end coordinate while still reusing the cached start place.
        val intercity = resolveJourneyEndpointPlaces(
            startCoordinate = kunshan,
            endCoordinate = shanghai,
            cachedStartPlace = "Kunshan, Jiangsu, China",
            resolver = resolver,
        )
        assertEquals("Kunshan, Jiangsu, China" to "Shanghai, China", intercity)
        assertEquals(listOf(shanghai), calls)

        // When cached start place was null (e.g. offline at start), both endpoints are resolved.
        calls.clear()
        val retried = resolveJourneyEndpointPlaces(
            startCoordinate = kunshan,
            endCoordinate = shanghai,
            cachedStartPlace = null,
            resolver = resolver,
        )
        assertEquals("Kunshan, Jiangsu, China" to "Shanghai, China", retried)
        assertEquals(listOf(kunshan, shanghai), calls)
    }
}
