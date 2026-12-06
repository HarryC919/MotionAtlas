package com.android.motionatlas.tracking

import com.android.motionatlas.domain.LocationSample
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

internal class SourceCounts {
    val callbacks = AtomicLong()
    val admitted = AtomicLong()
    val dropped = AtomicLong()
    val retired = AtomicLong()
}

internal data class SubscriptionRequest(
    val journeyId: UUID,
    val generation: Long,
    val counts: SourceCounts,
)

internal data class AcquisitionRequest(val revision: Long, val subscription: SubscriptionRequest?)

internal data class AcquiredFix(
    val journeyId: UUID,
    val generation: Long,
    val ordinal: Long,
    val queuedAtNanos: Long,
    val sample: LocationSample,
)

internal data class AcquisitionApplied(
    val revision: Long,
    val attachedGeneration: Long?,
    val cleanupBlocked: Boolean,
    val failedJourneyId: UUID?,
    val thread: WorkerIdentity,
)

internal class AcquisitionWorker(
    private val source: LocationSource,
    private val thread: AcquisitionThread,
    private val osThreadId: () -> Int?,
    private val offerFix: (AcquiredFix) -> Boolean,
    private val applied: (AcquisitionApplied) -> Unit,
    private val retiredFix: () -> Unit,
    private val tracer: WorkerTracer = NoOpWorkerTracer,
) {
    private val desired = AtomicReference(AcquisitionRequest(0L, null))
    private val scheduled = AtomicBoolean()
    private val shuttingDown = AtomicBoolean()
    private var active: Registration? = null

    fun request(request: AcquisitionRequest) {
        desired.set(request)
        schedule()
    }

    fun shutdown() {
        shuttingDown.set(true)
        thread.post {
            try {
                active?.let(::tryRemove)
            } finally {
                thread.close()
            }
        }
    }

    private fun schedule() {
        if (scheduled.compareAndSet(false, true)) thread.post(Runnable(::reconcile))
    }

    private fun reconcile() = tracer.section("MA:reconcileSource") {
        val request = desired.get()
        val subscription = request.subscription
        var failure: UUID? = null
        try {
            if (active?.token?.generation != subscription?.generation) {
                val retiring = active
                if (retiring != null) {
                    if (tryRemove(retiring) || tryRemove(retiring)) {
                        active = null
                    } else {
                        failure = retiring.token.journeyId
                    }
                }
                if (subscription != null) {
                    if (active != null) {
                        failure = subscription.journeyId
                    } else {
                        try {
                            active = attach(subscription)
                        } catch (_: Exception) {
                            failure = subscription.journeyId
                        }
                    }
                }
            }
            applied(AcquisitionApplied(
                revision = request.revision,
                attachedGeneration = active?.token?.generation,
                cleanupBlocked = active != null && active?.token?.generation != subscription?.generation,
                failedJourneyId = failure,
                thread = workerIdentity(osThreadId),
            ))
        } finally {
            scheduled.set(false)
            if (desired.get() != request) schedule()
        }
    }

    private fun attach(token: SubscriptionRequest): Registration {
        var ordinal = 0L
        val closeable = source.subscribe { sample ->
            if (shuttingDown.get()) return@subscribe
            tracer.section("MA:acquireFix") {
                token.counts.callbacks.incrementAndGet()
                if (desired.get().subscription?.generation != token.generation) {
                    token.counts.retired.incrementAndGet()
                    retiredFix()
                    return@section
                }
                val fix = AcquiredFix(token.journeyId, token.generation, ++ordinal, System.nanoTime(), sample)
                if (offerFix(fix)) token.counts.admitted.incrementAndGet() else token.counts.dropped.incrementAndGet()
            }
        }
        return Registration(token, closeable)
    }

    private fun tryRemove(registration: Registration): Boolean = try {
        registration.closeable.close()
        true
    } catch (_: Exception) {
        false
    }

    private data class Registration(val token: SubscriptionRequest, val closeable: AutoCloseable)
}
