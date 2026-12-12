package com.android.motionatlas.data

import androidx.room.Query

internal data class PassportStamp(val modeId: String, val count: Long, val firstId: String, val firstStart: Long)

internal data class JourneySpan(val earliest: Long?, val latest: Long?)

internal data class DayTotals(val count: Long, val distance: Double?)

internal data class StatisticsSnapshot(
    val totals: List<JourneyModeTotals>,
    val stamps: List<PassportStamp>,
    val span: JourneySpan,
    val longest: JourneyEntity?,
    val fastest: JourneyEntity?,
    val duration: JourneyEntity?,
)

private const val SAVED = "source = 'LIVE' AND status = 'SAVED'"
private const val RANGE = """ FROM journeys WHERE $SAVED
    AND startedAtUtcMillis >= :start AND startedAtUtcMillis < :end
    AND (:mode IS NULL OR modeId = :mode) """
private const val FIRST = " DESC, startedAtUtcMillis, id LIMIT 1"

internal interface StatisticsQueries {
    @Query("""
        SELECT modeId, COUNT(*) AS count, MIN(startedAtUtcMillis) AS firstStart,
            (SELECT j.id FROM journeys j WHERE j.modeId = outerJourney.modeId
             AND $SAVED ORDER BY j.startedAtUtcMillis, j.id LIMIT 1) AS firstId
        FROM journeys outerJourney WHERE $SAVED GROUP BY modeId
    """)
    fun passport(): List<PassportStamp>

    @Query("SELECT MIN(startedAtUtcMillis) AS earliest, MAX(startedAtUtcMillis) AS latest" + RANGE)
    fun span(mode: String?, start: Long, end: Long): JourneySpan

    @Query("SELECT *" + RANGE + "AND observedDurationNanos > 0 AND measuredDistanceMeters IS NOT NULL ORDER BY measuredDistanceMeters" + FIRST)
    fun longest(mode: String?, start: Long, end: Long): JourneyEntity?

    @Query("SELECT *" + RANGE + "AND maxSpeedMetersPerSecond BETWEEN 0 AND 1.7976931348623157e308 ORDER BY maxSpeedMetersPerSecond" + FIRST)
    fun fastest(mode: String?, start: Long, end: Long): JourneyEntity?

    @Query("SELECT *" + RANGE + "ORDER BY recordedDurationNanos" + FIRST)
    fun longestRecording(mode: String?, start: Long, end: Long): JourneyEntity?

    @Query("SELECT COUNT(*) AS count, SUM(CASE WHEN observedDurationNanos > 0 THEN measuredDistanceMeters END) AS distance" + RANGE)
    fun dayTotals(mode: String?, start: Long, end: Long): DayTotals

    @Query("SELECT *" + RANGE + "ORDER BY startedAtUtcMillis DESC, id LIMIT :limit OFFSET :offset")
    fun dayPage(mode: String?, start: Long, end: Long, limit: Int, offset: Int): List<JourneyEntity>
}
