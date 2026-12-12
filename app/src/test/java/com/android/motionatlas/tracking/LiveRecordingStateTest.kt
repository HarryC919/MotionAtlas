package com.android.motionatlas.tracking

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveRecordingStateTest {
    @Test
    fun deletingMatchingFinishedJourneyClearsSummaryAndPlaces() {
        val finishedId = UUID.randomUUID()
        val state = LiveRecordingState(
            occupied = false,
            snapshot = RecordingSnapshot(phase = RecordingPhase.SAVED),
            finishedJourneyId = finishedId,
            finishedStartPlace = "Kunshan, Jiangsu, China",
            finishedEndPlace = "Shanghai, China",
        )

        val cleared = state.withoutDeletedJourney(finishedId.toString())
        assertEquals(LiveRecordingState(), cleared)
        assertNull(cleared.finishedJourneyId)
        assertNull(cleared.finishedStartPlace)
        assertNull(cleared.finishedEndPlace)
        assertEquals(RecordingPhase.IDLE, cleared.snapshot.phase)

        // Deleting a different journey leaves the finished summary untouched.
        assertEquals(state, state.withoutDeletedJourney(UUID.randomUUID().toString()))
    }

    @Test
    fun clearingHistoryClearsIdleFinishedSummaryWithoutTouchingActiveRecording() {
        val finished = LiveRecordingState(
            occupied = false,
            snapshot = RecordingSnapshot(phase = RecordingPhase.SAVED),
            finishedJourneyId = UUID.randomUUID(),
            finishedStartPlace = "Los Angeles, CA, US",
        )
        assertEquals(LiveRecordingState(), finished.withoutDeletedJourney(null))

        val active = finished.copy(occupied = true, snapshot = RecordingSnapshot(phase = RecordingPhase.RECORDING))
        assertEquals(active, active.withoutDeletedJourney(null))
        assertEquals(active, active.withoutDeletedJourney(finished.finishedJourneyId.toString()))
    }
}
