package com.android.motionatlas.data

import android.content.Context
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
import androidx.room.Update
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
)

internal data class TrackCoordinate(
    val segmentOrdinal: Int,
    val latitudeDegrees: Double,
    val longitudeDegrees: Double,
)

@Dao
internal interface JourneyDao {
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
        WHERE source = 'LIVE' AND status <> 'OPEN' AND acceptedPoints > 0
            AND startedAtUtcMillis BETWEEN :sinceUtcMillis AND :untilUtcMillis
            AND (:modeId IS NULL OR modeId = :modeId)
        ORDER BY startedAtUtcMillis DESC, rowid DESC
        LIMIT :limit
        """,
    )
    fun recentMapped(modeId: String?, sinceUtcMillis: Long, untilUtcMillis: Long, limit: Int): List<JourneyEntity>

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

    @Query("UPDATE journeys SET status = 'INTERRUPTED', endedAtUtcMillis = checkpointAtUtcMillis WHERE status = 'OPEN'")
    fun recoverInterrupted(): Int

    @Query("DELETE FROM journeys WHERE id = :id AND status <> 'OPEN'")
    fun deleteClosed(id: String): Int
}

@Database(entities = [JourneyEntity::class, TrackPointEntity::class], version = 1)
internal abstract class MotionAtlasDatabase : RoomDatabase() {
    abstract fun journeys(): JourneyDao

    companion object {
        fun open(context: Context, name: String): MotionAtlasDatabase =
            Room.databaseBuilder(context.applicationContext, MotionAtlasDatabase::class.java, name).build()
    }
}
