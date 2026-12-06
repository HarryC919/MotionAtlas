package com.android.motionatlas.tracking

import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue

internal const val MAX_STORAGE_OPERATIONS = 8

internal sealed interface StoreOperation {
    val journeyId: UUID

    data class Open(val header: RecordingHeader) : StoreOperation {
        override val journeyId get() = header.id
    }
    data class Append(override val journeyId: UUID, val batch: RecordingBatch) : StoreOperation
    data class Finish(override val journeyId: UUID, val commit: RecordingCommit) : StoreOperation
}

internal enum class StoreOutcome { COMMITTED, FAILED, SKIPPED }

internal data class StoreAcknowledgement(
    val operation: StoreOperation,
    val outcome: StoreOutcome,
    val elapsedNanos: Long,
    val thread: WorkerIdentity,
)

internal class StorageWorker(
    private val store: JourneyStore,
    private val osThreadId: () -> Int?,
    private val tracer: WorkerTracer = NoOpWorkerTracer,
    private val acknowledge: (StoreAcknowledgement) -> Unit,
) : AutoCloseable {
    private val requests = ArrayBlockingQueue<Request>(MAX_STORAGE_OPERATIONS)
    private val worker = Thread(::writeLoop, STORAGE_THREAD).apply { start() }

    fun submit(operation: StoreOperation) {
        check(requests.offer(Request(operation, System.nanoTime()))) { "Storage queue exceeded its reservation" }
    }

    private fun writeLoop() {
        val thread = workerIdentity(osThreadId)
        var failedJourneyId: UUID? = null
        while (true) {
            val request = try {
                requests.take()
            } catch (_: InterruptedException) {
                return
            }
            val operation = request.operation
            val outcome = if (operation.journeyId == failedJourneyId) {
                StoreOutcome.SKIPPED
            } else {
                try {
                    when (operation) {
                        is StoreOperation.Open -> tracer.section("MA:storeOpen") { store.open(operation.header) }
                        is StoreOperation.Append -> tracer.section("MA:storeAppend") { store.append(operation.journeyId, operation.batch) }
                        is StoreOperation.Finish -> tracer.section("MA:storeFinish") { store.finish(operation.journeyId, operation.commit) }
                    }
                    failedJourneyId = null
                    StoreOutcome.COMMITTED
                } catch (_: Exception) {
                    failedJourneyId = operation.journeyId
                    StoreOutcome.FAILED
                }
            }
            acknowledge(StoreAcknowledgement(operation, outcome, System.nanoTime() - request.submittedAtNanos, thread))
        }
    }

    override fun close() = worker.interrupt()

    private data class Request(val operation: StoreOperation, val submittedAtNanos: Long)
}
