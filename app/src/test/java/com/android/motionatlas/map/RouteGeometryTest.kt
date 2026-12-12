package com.android.motionatlas.map

import com.android.motionatlas.data.TrackCoordinate
import com.android.motionatlas.domain.TransportMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteGeometryTest {
    @Test
    fun aGapNeverBecomesALineAndAnIsolatedFixSurvives() {
        val paths = routePaths(
            listOf(
                TrackCoordinate(1, 31.0, 121.0),
                TrackCoordinate(1, 31.1, 121.1),
                TrackCoordinate(2, 32.0, 121.0),
            ),
        )

        assertEquals(listOf(2, 1), paths.map { it.size })
        assertEquals(RouteCoordinate(32.0, 121.0), paths.last().single())
    }

    @Test
    fun eachDirectionAcrossTheAntimeridianHasTwoShortPiecesAndOneNarrowViewport() {
        val start = RouteCoordinate(10.0, 179.0)
        val end = RouteCoordinate(12.0, -179.0)
        val east = RouteCoordinate(11.0, 180.0)
        val west = RouteCoordinate(11.0, -180.0)

        val eastbound = routePaths(listOf(start.sample(), end.sample()))
        assertEquals(listOf(listOf(start, east), listOf(west, end)), eastbound)
        assertEquals(listOf(listOf(end, west), listOf(east, start)), routePaths(listOf(end.sample(), start.sample())))

        val extent = longitudeExtent(listOf(start.longitude, end.longitude))
        assertEquals(2.0, extent.span, 0.0)
        assertEquals(-180.0, extent.center, 0.0)
        val projection = requireNotNull(RouteProjection.fit(eastbound))
        assertEquals(projection.x(east), projection.x(west), 0.0)
        assertTrue(projection.x(end) - projection.x(start) in 0.0..2.0)
    }

    @Test
    fun theTwoSpellingsOfTheDateLineStayFinite() {
        val start = RouteCoordinate(1.0, 180.0)
        val end = RouteCoordinate(3.0, -180.0)
        val paths = routePaths(listOf(start.sample(), end.sample()))
        assertEquals(listOf(2, 2), paths.map { it.size })
        assertEquals(RouteCoordinate(2.0, 180.0), paths.first().last())
        assertEquals(RouteCoordinate(2.0, -180.0), paths.last().first())
    }

    @Test
    fun projectionNeverWrapsWesternmostPointNear360Degrees() {
        val testLongitudes = listOf(
            -118.199999,
            -73.999985,
            -0.099996,
            174.7,
            120.9807,
            -180.0,
            180.0,
        )
        for (westLon in testLongitudes) {
            val eastLon = if (westLon + 0.02 > 180.0) westLon + 0.02 - 360.0 else westLon + 0.02
            val start = RouteCoordinate(34.0, westLon)
            val end = RouteCoordinate(34.02, eastLon)
            val paths = routePaths(listOf(start.sample(), end.sample()))
            val projection = requireNotNull(RouteProjection.fit(paths))
            val startX = projection.x(start)
            val endX = projection.x(end)
            assertEquals("Westernmost point wrapped for lon=$westLon", 0.0, startX, 1e-9)
            assertTrue("End point outside bounds for lon=$westLon: $endX > ${projection.width}", endX in 0.0..projection.width + 1e-9)
        }
    }

    @Test
    fun defaultLiveMapZoomUsesExpectedScalePerTransportMode() {
        assertEquals(15.5f, defaultLiveMapZoom(TransportMode.ROAD), 0f)
        assertEquals(14.5f, defaultLiveMapZoom(TransportMode.RAIL), 0f)
        assertEquals(14.5f, defaultLiveMapZoom(TransportMode.WATER), 0f)
        assertEquals(11.0f, defaultLiveMapZoom(TransportMode.AIR), 0f)
    }

    private fun RouteCoordinate.sample() = TrackCoordinate(1, latitude, longitude)
}
