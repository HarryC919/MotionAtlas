package com.android.motionatlas.replay

import com.android.motionatlas.tracking.ACQUISITION_THREAD
import com.android.motionatlas.tracking.AcquisitionThread
import com.android.motionatlas.tracking.JourneySource
import com.android.motionatlas.tracking.RecordingPhase
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit.MILLISECONDS
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkerReplayTest {
    @Test
    fun baselineFixturesPassThroughTheWorkersAndCommit() = runBlocking {
        val data = File(requireNotNull(System.getProperty("motionatlas.replayBaseline"))).readText()
        val expectedCases = JSONObject(data).getJSONArray("cases")
        for ((index, fixture) in ReplayFixture.parseAll(data).withIndex()) {
            val expected = expectedCases.getJSONObject(index).getJSONObject("expected")
            val result = replayFixture(fixture, HostReplayThread())
            val metrics = requireNotNull(result.metrics)
            assertEquals(RecordingPhase.SAVED, result.phase)
            assertEquals(JourneySource.SIMULATION, result.journey?.spec?.source)
            assertEquals(expected.getLong("acceptedPoints"), result.diagnostics.committedPoints)
            assertEquals(expected.getInt("segments"), metrics.segmentCount)
            assertEquals(MILLISECONDS.toNanos(expected.getLong("recordedMs")), metrics.recordedDurationNanos)
            assertEquals(MILLISECONDS.toNanos(expected.getLong("observedMs")), metrics.observedDurationNanos)
            assertEquals(expected.getDouble("distanceM"), requireNotNull(metrics.measuredDistanceMeters), 0.01)
            assertEquals(expected.getDouble("maxSpeedMps"), requireNotNull(metrics.maxSpeedMetersPerSecond), 0.01)
        }
    }

    private class HostReplayThread : AcquisitionThread {
        private val executor = Executors.newSingleThreadExecutor { Thread(it, ACQUISITION_THREAD) }
        override fun post(task: Runnable) = executor.execute(task)
        override fun close() = executor.shutdown()
    }
}
