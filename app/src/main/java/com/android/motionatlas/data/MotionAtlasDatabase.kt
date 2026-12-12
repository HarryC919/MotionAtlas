package com.android.motionatlas.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import com.android.motionatlas.domain.LocationSourceKind
import com.android.motionatlas.domain.SegmentBoundary
import com.android.motionatlas.domain.SpeedSource
import com.android.motionatlas.tracking.JourneySource

internal enum class JourneyStatus { OPEN, SAVED, INTERRUPTED }

@Entity(
    tableName = "journeys",
    indices = [Index(value = ["source", "startedAtUtcMillis"])],
)
internal data class JourneyEntity(
    @PrimaryKey val id: String,
    val modeId: String,
    val subtypeId: String,
    val source: JourneySource,
    val startedAtUtcMillis: Long,
    val checkpointAtUtcMillis: Long,
    val status: JourneyStatus = JourneyStatus.OPEN,
    val endedAtUtcMillis: Long? = null,
    val acceptedPoints: Long = 0,
    val segmentCount: Int = 0,
    val recordedDurationNanos: Long = 0,
    val observedDurationNanos: Long = 0,
    val measuredDistanceMeters: Double? = null,
    val maxSpeedMetersPerSecond: Double? = null,
    val acquisitionDrops: Long = 0,
    val storageBackpressureDrops: Long = 0,
    val metricsVersion: Int = 1,
    val name: String? = null,
    val notes: String? = null,
    val startPlace: String? = null,
    val endPlace: String? = null,
)

@Entity(
    tableName = "track_points",
    primaryKeys = ["journeyId", "sequence"],
    foreignKeys = [
        ForeignKey(
            entity = JourneyEntity::class,
            parentColumns = ["id"],
            childColumns = ["journeyId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
internal data class TrackPointEntity(
    val journeyId: String,
    val sequence: Long,
    val segmentOrdinal: Int,
    val boundary: SegmentBoundary?,
    val utcTimeMillis: Long,
    val elapsedRealtimeNanos: Long,
    val latitudeDegrees: Double,
    val longitudeDegrees: Double,
    val horizontalAccuracyMeters: Double?,
    val courseDegrees: Double?,
    val altitudeMeters: Double?,
    val altitudeDatumId: String?,
    val speedMetersPerSecond: Double?,
    val speedSource: SpeedSource?,
    val speedAccuracyMetersPerSecond: Double?,
    val sourceKind: LocationSourceKind? = null,
)

internal data class TrackCoordinate(
    val segmentOrdinal: Int,
    val latitudeDegrees: Double,
    val longitudeDegrees: Double,
)

internal data class ProfileSample(
    val segmentOrdinal: Int,
    val elapsedRealtimeNanos: Long,
    val speedMetersPerSecond: Double?,
    val altitudeMeters: Double?,
    val speedContinuousRun: Int = segmentOrdinal,
    val altitudeContinuousRun: Int = segmentOrdinal,
)

internal data class ProfileRow(
    val sequence: Long,
    val segmentOrdinal: Int,
    val elapsedRealtimeNanos: Long,
    val speedMetersPerSecond: Double?,
    val altitudeMeters: Double?,
) {
    fun toSample(
        speedContinuousRun: Int = segmentOrdinal,
        altitudeContinuousRun: Int = segmentOrdinal,
    ): ProfileSample = ProfileSample(
        segmentOrdinal = segmentOrdinal,
        elapsedRealtimeNanos = elapsedRealtimeNanos,
        speedMetersPerSecond = speedMetersPerSecond,
        altitudeMeters = altitudeMeters,
        speedContinuousRun = speedContinuousRun,
        altitudeContinuousRun = altitudeContinuousRun,
    )
}

internal data class JourneyModeTotals(
    val modeId: String,
    val journeyCount: Long,
    val measuredDistanceMeters: Double?,
    val incompleteCount: Long,
    val recordedDurationNanos: Long = 0,
    val longestDistanceMeters: Double? = null,
    /** Comma-separated stable subtype IDs that contribute to the measured distance. */
    val measuredSubtypeIds: String? = null,
)

@Dao
internal interface JourneyDao : StatisticsQueries {
    @Insert
    fun insert(journey: JourneyEntity)

    @Insert
    fun insertPoints(points: List<TrackPointEntity>)

    @Update
    fun update(journey: JourneyEntity): Int

    @Query("SELECT * FROM journeys WHERE id = :id")
    fun find(id: String): JourneyEntity?

    @Query(
        """
        SELECT * FROM journeys
        WHERE source = :source AND status <> 'OPEN'
        ORDER BY startedAtUtcMillis DESC, rowid DESC
        LIMIT :limit
        """,
    )
    fun recentClosed(source: JourneySource, limit: Int): List<JourneyEntity>

    @Query(
        """
        SELECT * FROM journeys
        WHERE source = 'LIVE' AND status <> 'OPEN'
            AND startedAtUtcMillis >= :sinceUtcMillis AND startedAtUtcMillis < :untilUtcMillis
            AND (:modeId IS NULL OR modeId = :modeId)
        ORDER BY startedAtUtcMillis DESC, rowid DESC
        LIMIT :limit
        """,
    )
    fun closedLive(modeId: String?, sinceUtcMillis: Long, untilUtcMillis: Long, limit: Int): List<JourneyEntity>

    @Query(
        """
        SELECT * FROM journeys
        WHERE source = 'LIVE' AND status <> 'OPEN' AND acceptedPoints > 0
            AND startedAtUtcMillis >= :sinceUtcMillis AND startedAtUtcMillis < :untilUtcMillis
            AND (:modeId IS NULL OR modeId = :modeId)
        ORDER BY startedAtUtcMillis DESC, rowid DESC
        LIMIT :limit
        """,
    )
    fun recentMapped(modeId: String?, sinceUtcMillis: Long, untilUtcMillis: Long, limit: Int): List<JourneyEntity>

    @Query(
        """
        SELECT modeId, COUNT(*) AS journeyCount,
            SUM(CASE WHEN observedDurationNanos > 0 THEN measuredDistanceMeters END) AS measuredDistanceMeters,
            COALESCE(SUM(recordedDurationNanos), 0) AS recordedDurationNanos,
            MAX(CASE WHEN observedDurationNanos > 0 THEN measuredDistanceMeters END) AS longestDistanceMeters,
            GROUP_CONCAT(DISTINCT CASE
                WHEN observedDurationNanos > 0 AND measuredDistanceMeters IS NOT NULL THEN subtypeId
            END) AS measuredSubtypeIds,
            COUNT(CASE WHEN measuredDistanceMeters IS NULL OR observedDurationNanos = 0
                OR acquisitionDrops > 0 OR storageBackpressureDrops > 0
                OR recordedDurationNanos - observedDurationNanos >= :coverageGapNanos
                OR (segmentCount > 1 AND EXISTS (
                    SELECT 1 FROM track_points AS p WHERE p.journeyId = journeys.id AND p.boundary <> 'PAUSE'
                ))
                THEN 1 END) AS incompleteCount
        FROM journeys
        WHERE source = 'LIVE' AND status = 'SAVED'
            AND startedAtUtcMillis >= :sinceUtcMillis AND startedAtUtcMillis < :untilUtcMillis
        GROUP BY modeId
        ORDER BY modeId
        """,
    )
    fun modeTotals(sinceUtcMillis: Long, untilUtcMillis: Long, coverageGapNanos: Long): List<JourneyModeTotals>

    @Query(
        """
        SELECT * FROM track_points WHERE journeyId = :id AND sequence > :afterSequence
        ORDER BY sequence LIMIT :limit
        """,
    )
    fun points(id: String, afterSequence: Long, limit: Int): List<TrackPointEntity>

    @Query(
        """
        WITH samples AS (
            SELECT p.sequence, p.segmentOrdinal, p.latitudeDegrees, p.longitudeDegrees
            FROM track_points AS p
            WHERE p.journeyId = :id AND p.sequence < :lastSequence AND (
                p.sequence = 1 OR p.sequence % :step = 0 OR p.boundary IS NOT NULL OR EXISTS (
                    SELECT 1 FROM track_points AS p_next
                    WHERE p_next.journeyId = p.journeyId AND p_next.sequence = p.sequence + 1
                        AND p_next.boundary IS NOT NULL
                )
            )
            ORDER BY p.sequence
            LIMIT :prefixLimit
        ), route AS (
            SELECT sequence, segmentOrdinal, latitudeDegrees, longitudeDegrees FROM samples
            UNION ALL
            SELECT sequence, segmentOrdinal, latitudeDegrees, longitudeDegrees FROM track_points
            WHERE journeyId = :id AND sequence = :lastSequence
        )
        SELECT segmentOrdinal, latitudeDegrees, longitudeDegrees FROM route ORDER BY sequence
        """,
    )
    fun routeCoordinates(id: String, lastSequence: Long, step: Long, prefixLimit: Int): List<TrackCoordinate>

    @Query(
        """
        SELECT sequence, segmentOrdinal, elapsedRealtimeNanos, speedMetersPerSecond, altitudeMeters
        FROM track_points
        WHERE journeyId = :id AND sequence > :afterSequence
        ORDER BY sequence
        LIMIT :limit
        """,
    )
    fun profileSamplesPage(id: String, afterSequence: Long, limit: Int): List<ProfileRow>

    @Query(
        """
        SELECT segmentOrdinal, latitudeDegrees, longitudeDegrees
        FROM track_points WHERE journeyId = :id
        ORDER BY sequence ASC LIMIT 1
        """,
    )
    fun firstCoordinate(id: String): TrackCoordinate?

    @Query(
        """
        SELECT segmentOrdinal, latitudeDegrees, longitudeDegrees
        FROM track_points WHERE journeyId = :id
        ORDER BY sequence DESC LIMIT 1
        """,
    )
    fun lastCoordinate(id: String): TrackCoordinate?

    @Query("UPDATE journeys SET status = 'INTERRUPTED', endedAtUtcMillis = checkpointAtUtcMillis WHERE status = 'OPEN'")
    fun recoverInterrupted(): Int

    @Query(
        """
        UPDATE journeys
        SET name = :name,
            notes = :notes,
            startPlace = CASE WHEN :updateStartPlace != 0 THEN :startPlace ELSE startPlace END,
            endPlace = CASE WHEN :updateEndPlace != 0 THEN :endPlace ELSE endPlace END
        WHERE id = :id AND source = 'LIVE' AND status <> 'OPEN'
        """,
    )
    fun updateLiveDetails(
        id: String,
        name: String?,
        notes: String?,
        startPlace: String?,
        endPlace: String?,
        updateStartPlace: Boolean = true,
        updateEndPlace: Boolean = true,
    ): Int

    @Query(
        """
        UPDATE journeys
        SET startPlace = COALESCE(startPlace, :startPlace),
            endPlace = COALESCE(endPlace, :endPlace)
        WHERE id = :id AND source = 'LIVE' AND status <> 'OPEN'
          AND ((startPlace IS NULL AND :startPlace IS NOT NULL)
            OR (endPlace IS NULL AND :endPlace IS NOT NULL))
        """,
    )
    fun fillMissingLivePlaces(id: String, startPlace: String?, endPlace: String?): Int

    @Query("DELETE FROM journeys WHERE id = :id AND source = :source AND status <> 'OPEN'")
    fun deleteClosed(id: String, source: JourneySource): Int

    @Query("SELECT EXISTS(SELECT 1 FROM journeys WHERE source = 'LIVE' AND status = 'OPEN')")
    fun hasOpenLiveJourney(): Boolean

    @Query("DELETE FROM journeys WHERE source = 'LIVE' AND status <> 'OPEN'")
    fun deleteClosedLive(): Int

    @Transaction
    fun clearLiveHistory(): Int? = if (hasOpenLiveJourney()) null else deleteClosedLive()
}

@Database(
    entities = [JourneyEntity::class, TrackPointEntity::class],
    version = 4,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
    ],
)
internal abstract class MotionAtlasDatabase : RoomDatabase() {
    abstract fun journeys(): JourneyDao

    companion object {
        fun open(context: Context, name: String): MotionAtlasDatabase =
            Room.databaseBuilder(context.applicationContext, MotionAtlasDatabase::class.java, name).build()
    }
}
