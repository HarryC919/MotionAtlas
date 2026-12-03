# ADR 0003 · Ordered Tracking Workers

**Status** Selected design for the replay milestone, pending implementation and measurement.

## Decision

Use the main Looper for UI and service lifecycle, a named acquisition `HandlerThread` for source callbacks, and named single-thread loops for processing and storage. Pass immutable data through a bounded FIFO with protected control and acknowledgement capacity. Keep session state on the processing owner. Keep SQLite writes and acknowledgement production on the storage path. Publish Saved after the final transaction commits. [Ordering and backpressure](../ARCHITECTURE.md#ordering-capacity-and-backpressure)

## Alternatives and consequences

Coroutine channels with explicit dedicated dispatchers can enforce similar ordering. Shared dispatchers simplify plumbing but make fixed OS thread ownership harder to demonstrate. A single background worker serializes the core and simpler lifecycle paths, while letting disk latency hold up processing. The chosen model makes the three worker roles observable, with explicit bounds, generation checks, cancellation and failure tests required.

Use replay with blocked and failed writes to prove the invariant before integrating real GNSS. Capture thread names and actual IDs along with queue and acknowledgement timing. [Concurrency research](../RESEARCH.md#concurrency), [Test plan](../TEST_PLAN.md)
