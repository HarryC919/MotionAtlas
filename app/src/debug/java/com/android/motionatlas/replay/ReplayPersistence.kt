package com.android.motionatlas.replay

import android.content.Context
import android.os.Process
import com.android.motionatlas.data.JourneyEntity
import com.android.motionatlas.data.MotionAtlasDatabase
import com.android.motionatlas.data.RoomJourneyStore
import com.android.motionatlas.tracking.AndroidWorkerTracer
import com.android.motionatlas.tracking.HandlerAcquisitionThread
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.tracking.RecordingSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal object ReplayPersistence {
    private val session = Mutex()
    private var currentDatabase: MotionAtlasDatabase? = null

    suspend fun run(
        context: Context,
        fixture: ReplayFixture,
        observe: (RecordingSnapshot) -> Unit,
    ): RecordingSnapshot = withContext(Dispatchers.IO) {
        session.withLock {
            val database = database(context)
            replayFixture(
                fixture,
                HandlerAcquisitionThread(),
                store = RoomJourneyStore(database),
                osThreadId = Process::myTid,
                tracer = AndroidWorkerTracer,
                observe = observe,
            )
        }
    }

    suspend fun recent(context: Context): List<JourneyEntity> = withContext(Dispatchers.IO) {
        session.withLock {
            val database = database(context)
            RoomJourneyStore(database).recoverInterrupted()
            database.journeys().recentClosed(JourneySource.SIMULATION, limit = 20)
        }
    }

    private fun database(context: Context): MotionAtlasDatabase {
        currentDatabase?.let { return it }
        val opened = MotionAtlasDatabase.open(context, "motionatlas-replay.db")
        currentDatabase = opened
        return opened
    }
}
