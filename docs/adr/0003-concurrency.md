# ADR 0003 · Ordered Tracking Workers

**Status** Implemented for synthetic replay. Platform GNSS and durable Room storage are the next milestone.

## Decision

Use the main Looper for UI and service lifecycle, a named acquisition `HandlerThread` for source callbacks, and named single-thread loops for processing and storage. Pass immutable data through a bounded FIFO with protected control and acknowledgement capacity. Keep session state on the processing owner. Keep SQLite writes and acknowledgement production on the storage path. Publish Saved after the final transaction commits. [Ordering and backpressure](../ARCHITECTURE.md#ordering-capacity-and-backpressure)

## Alternatives and consequences

Coroutine channels with explicit dedicated dispatchers can enforce similar ordering. Shared dispatchers simplify plumbing but make fixed OS thread ownership harder to demonstrate. A single background worker serializes the core and simpler lifecycle paths, while letting disk latency hold up processing. The chosen model makes the three worker roles observable, with explicit bounds, generation checks, cancellation and failure tests required.

Use replay with blocked and failed writes to prove the invariant before integrating real GNSS. Capture thread names and actual IDs along with queue and acknowledgement timing. [Concurrency research](../RESEARCH.md#concurrency), [Test plan](../TEST_PLAN.md)

## Replay implementation

The Debug entry uses an Android acquisition HandlerThread and the common processing and storage loops. Host tests supply a single-thread acquisition executor through the same interface. A fixture clock advances after each processed event. Queue and transaction timings use a real monotonic clock.

The acquisition adapter fences retired generations before admitting a fix. The processor also checks generation and phase on dequeue so it can preserve the ordered Stop prefix. A coalesced diagnostic wake counts retired callbacks outside the sample slots. Source reconciliation retains a failed removal handle and makes one retry per reconciliation. If cleanup remains blocked, the engine fences incoming fixes, commits an interrupted result, rejects a new Start and makes a final removal attempt at shutdown.

The storage interface acknowledges each operation after its transaction result. The Debug implementation checks ordered batches and commit totals in memory. Closing the engine retains the last committed outcome in its immutable snapshot. [Replay evidence](../evaluation/README.md#threaded-replay)
