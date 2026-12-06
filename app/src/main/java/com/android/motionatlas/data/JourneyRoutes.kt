package com.android.motionatlas.data

internal const val ATLAS_ROUTE_LIMIT = 40
internal const val JOURNEY_PAGE_SIZE = 50
internal const val ATLAS_POINT_LIMIT = 256
internal const val DETAIL_POINT_LIMIT = 1_024

internal data class JourneyRoute(val journey: JourneyEntity, val points: List<TrackCoordinate>) {
    val simplified: Boolean get() = points.size < journey.acceptedPoints
}

internal data class AtlasRoutes(val routes: List<JourneyRoute>, val hasMore: Boolean)

internal data class JourneyPage(val journeys: List<JourneyEntity>, val hasMore: Boolean)

internal fun JourneyDao.route(journey: JourneyEntity, pointLimit: Int): JourneyRoute {
    val total = journey.acceptedPoints
    if (total == 0L) return JourneyRoute(journey, emptyList())
    // Leave room for gap edges. The query always reserves the last slot for the final fix.
    val sampleBudget = (pointLimit - 2L * journey.segmentCount).coerceAtLeast(pointLimit / 2L)
    val step = if (total <= pointLimit) 1L else (total - 1) / sampleBudget + 1
    return JourneyRoute(journey, routeCoordinates(journey.id, total, step, prefixLimit = pointLimit - 1))
}
