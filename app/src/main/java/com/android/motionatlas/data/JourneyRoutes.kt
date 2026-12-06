package com.android.motionatlas.data

internal const val ATLAS_ROUTE_LIMIT = 40
internal const val JOURNEY_PAGE_SIZE = 50
internal const val ATLAS_POINT_LIMIT = 256
internal const val DETAIL_POINT_LIMIT = 1_024
internal const val PROFILE_POINT_LIMIT = 512

internal data class JourneyRoute(
    val journey: JourneyEntity,
    val points: List<TrackCoordinate>,
    val profile: List<ProfileSample> = emptyList(),
) {
    val simplified: Boolean get() = points.size < journey.acceptedPoints
}

internal data class AtlasRoutes(val routes: List<JourneyRoute>, val hasMore: Boolean)

internal data class JourneyPage(val journeys: List<JourneyEntity>, val hasMore: Boolean)

internal fun JourneyDao.route(journey: JourneyEntity, pointLimit: Int, includeProfile: Boolean = false): JourneyRoute {
    val total = journey.acceptedPoints
    if (total == 0L) return JourneyRoute(journey, emptyList())
    // Leave room for gap edges. The query always reserves the last slot for the final fix.
    val sampleBudget = (pointLimit - 2L * journey.segmentCount).coerceAtLeast(pointLimit / 2L)
    val step = if (total <= pointLimit) 1L else (total - 1) / sampleBudget + 1
    val coords = routeCoordinates(journey.id, total, step, prefixLimit = pointLimit - 1)
    val profile = if (includeProfile) {
        val profileBudget = (PROFILE_POINT_LIMIT - 2L * journey.segmentCount).coerceAtLeast(PROFILE_POINT_LIMIT / 2L)
        val profileStep = if (total <= PROFILE_POINT_LIMIT) 1L else (total - 1) / profileBudget + 1
        profileSamples(journey.id, total, profileStep, prefixLimit = PROFILE_POINT_LIMIT - 1)
    } else {
        emptyList()
    }
    return JourneyRoute(journey, coords, profile)
}
