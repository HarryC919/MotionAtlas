# MotionAtlas Architecture

The app implements live location, foreground recording, editable journey history, Atlas and personal statistics. Debug builds also run synthetic replay through the tracking workers into Room. Road, Rail, Air and Water share one sampling, metrics and persistence pipeline. A journey has one stable mode and subtype ID. Labels and display units belong to the UI.

## Components

- `ui/` owns the Live, Atlas, Journeys, Statistics and Settings destinations. As they gain behavior, screen ViewModels project immutable state and collect it with the screen lifecycle. The application-scoped engine has no Activity or composable references.
- `domain/` owns immutable samples, state transitions, time and distance rules, and storage contracts. It accepts an injected clock and has no Android or vendor types.
- `tracking/` owns source adapters, queues, the processor, the storage coordinator and the recording service. Replay uses the same source contract as `LocationManager`.
- `data/` implements persistence and history queries. `map/` adapts read-only route segments to one renderer. Vendor classes stay inside their adapters.

Create packages as their implementations arrive. Use one app process and one Gradle module.

```mermaid
flowchart LR
    UI["Main Looper · Compose and service lifecycle"]
    SRC["Acquisition · LocationManager or replay"]
    Q["Bounded FIFO · samples, commands, acknowledgements"]
    ENG["Processing · session and metrics owner"]
    WQ["Bounded FIFO · ordered storage operations"]
    STORE["Storage · transaction owner"]
    DB[("Room / SQLite")]
    READ["Background reads · history, Atlas, statistics"]
    UI -->|commands| Q
    SRC -->|immutable samples| Q
    Q --> ENG
    ENG -->|start or stop subscription| SRC
    ENG -->|immutable snapshots| UI
    ENG --> WQ --> STORE --> DB
    STORE -->|commit result| Q
    DB --> READ --> UI
```

## Thread ownership

- **T0 main Looper.** Compose rendering, lifecycle callbacks, permission prompts, notification updates and command submission. Returning from a tap means the command was submitted. Its result arrives through state. Main uses non-waiting queue admission and performs no database calls, blocking waits or worker joins.
- **T1 `motionatlas-acquisition`.** One `HandlerThread` owns platform listener registration, removal and callbacks. Copy Android `Location` fields immediately into an immutable sample with a subscription token and source ordinal. Replay emits the same event type on T1 and uses an injected clock. At most one source subscription is active.
- **T2 `motionatlas-processing`.** One long-lived loop on a named single-thread executor owns mutable session state, validation, metrics, segment IDs, batch formation and published snapshots. `take` or a timed `poll` sleeps until an event, a batch deadline or a freshness deadline. Use `StateFlow` to publish the latest snapshot. It may conflate UI updates.
- **T3 `motionatlas-storage`.** One named single-thread executor owns the write loop and invokes blocking Room transactions on that worker. It sends one acknowledgement per operation. Audit where actual SQLite work runs before recording thread evidence.
- **History access.** The app dispatches closed-journey reads and metadata mutations to `Dispatchers.IO`. A history mutex serializes these operations within the app and a revision wakes visible history, Atlas and statistics readers after a committed change. The recording writer continues to own operations for active sessions. Geometry and other expensive work can use a shared background dispatcher when needed. Trace actual executor threads.

The executors host one loop per worker. Individual fixes and writes go through application queues. A service runs lifecycle callbacks on the main thread, and a coroutine's dispatcher determines where it executes.

## Ordering, capacity and backpressure

1. Use one `ArrayBlockingQueue` FIFO of 272 events between producers and T2. Enqueue order defines ordering between commands, samples and acknowledgements. A semaphore admits at most 256 queued sample events. T2 releases the permit on dequeue. Reserve the remaining capacity for up to eight outstanding storage acknowledgements, a source quiescence acknowledgement and control signals.
2. Limit pending control submissions to one ordinary user command, one terminal request, one source fault and one coalesced preview lifecycle wakeup. Report extra ordinary submissions as busy. Coalesce duplicate Stop or interruption requests for the active journey. Never silently drop a command or acknowledgement. Exceeding the reserved bound is an engine fault that closes acquisition and requires recovery. Queue operations only synchronize the handoff, with no application lock held across callbacks, filtering, database work or waits.
3. A source listener carries the token for its registration. Every preview start, recording start and resume uses a fresh token. T2 accepts recording points only in Recording with the current journey and token and a fix time belonging to that segment. Use the FIFO position of Pause or Stop to finish the preceding samples. Later events cannot append points after that boundary. Keep at most one reconciliation task posted to the acquisition Looper and coalesce changes to the desired token. T1 detaches the retiring listener before attaching the new one. During Stop, T1 acknowledges quiescence so the final record can include any pending loss counts.
4. On sample admission overflow, count the rejected callback and let T1 keep receiving without waiting for capacity. T2 tracks dequeued source ordinals even for fixes that fail validation. An ordinal gap ends continuity before the next accepted point. Record any terminal loss in the completeness flags. Count retired callbacks as stale and keep them out of the active trajectory. When an overflow races with the Stop boundary, conservatively mark completeness if the lost fix cannot be ordered against Stop.
5. The storage FIFO allows up to eight submitted operations, including the one executing and results awaiting acknowledgement. T2 keeps up to one additional batch of 32 points and submits at 32 points, after up to five seconds of pending data, or at a segment/finalization boundary. If all slots are occupied, hold the batch, count further fixes rejected for storage backpressure and open a gap. After an acknowledgement, hand off the held batch in order before admitting new points. Carry pending checkpoint or Stop intent as bounded session state. Never discard a submitted operation or wait for storage on Main or T2.

These capacities and timing values are initial settings. Tune them with measured queue depth, latency, losses and storage throughput for the same replay workload.

## Session and Android lifecycle

- **Idle and preview.** A visible, started Live screen may request one preview lease after permission. It creates no database row. Leaving Live or backgrounding releases the lease. Recording takes precedence over preview.
- **Starting.** A user tap in the visible activity reserves a journey ID after checking precise permission and provider status. The location foreground service promotes itself promptly with a recording notification. T2 claims the session and sends the opening transaction to T3. Acquire recording fixes only once opening commits. The pending ID allows Stop to address the request even before the first engine snapshot. A Stop queued before opening completes finalizes the opened record and skips listener registration.
- **Recording.** Publish immutable snapshots with distinct session and GPS quality states, including acquiring, good, weak, stale and disabled. Pause and Stop are legal. Mode is fixed for the session. Timing uses monotonic time at transitions. Active duration starts after the opening acknowledgement. An in-flight UI command exposes a pending state.
- **Paused.** Close the segment, release acquisition, checkpoint pending data and keep the foreground service and a paused notification active. Resume opens a new token and segment. Stop is also legal. Notification actions target the current session of the running service.
- **Stopping.** Invalidate acquisition, finish the pre-Stop prefix, wait asynchronously for source quiescence and outstanding batches, then submit the finalization transaction. Transition to Saved only after its acknowledgement. A result with no valid fixes has unavailable trajectory metrics and a no-fix flag. Remove the foreground notification and service after a terminal outcome. If a write is slow, expose the pending save without accepting a second session.
- **Error or Interrupted.** Permission loss fences acquisition and preserves the durable prefix. Location disable or a temporary GNSS outage makes quality unavailable and breaks continuity. Continue requesting only while authorized and the user session needs it. Storage failure stops further writes for that journey and reports the failure; reconcile its committed prefix when the database is available.

The service is non-exported and uses `START_NOT_STICKY`. Main owns the notification channel, service calls and permission state. Use explicit, immutable notification intents scoped to the active session. The service owns the recording lease across Activity recreation, Home and screen lock. Live preview uses started lifecycle state plus destination visibility. Implement service-type, runtime location and notification handling by Android version, and launch location recording from visible UI. Approximate permission may show a coarse preview if available. Require precise permission to record a journey. See the [platform findings](RESEARCH.md#foreground-service-and-permissions).

Preview and recording each use a location Looper while they own a listener. A recording request first retires the preview lease and waits asynchronously for its listener removal. The application retains the active engine and its state across Activity recreation while the service owns its lifetime. Live journeys use a private database separate from Debug replay. Journeys reads up to 50 closed summaries off Main and refreshes after recording releases the service lease. [Location implementation decision](adr/0002-location-source.md)

Normal worker shutdown removes the listener and invalidates its token, releases queued work within the ownership rules, completes or reports the storage outcome and closes idle loops off Main. Late events carry their old IDs. The app opens storage and reconciles unfinished rows before accepting another recording. Force-stop, user stopping the app through Android's active-app controls, crashes and reboot can terminate the process without cleanup. The next launch marks open journeys Interrupted from their last durable checkpoints and does not resume collection.

## Data model and consistency

- **Journey.** UUID, stable mode and subtype, live or simulation source, `OPEN` / `SAVED` / `INTERRUPTED`, UTC start and end, name and notes, committed recording and observed durations, measured distance, optional max speed, completeness flags and metric rules version. Keep the last durable checkpoint with the journey.
- **TrackPoint.** Primary key `(journeyId, sequence)`, cascading foreign key, segment ordinal and optional boundary reason on the first point. Store UTC and monotonic timestamps, WGS84 latitude and longitude, optional speed, course, altitude with datum and the available accuracy and provenance fields. Wall time can change and is used for display and date searches. In-process acceptance and duration use elapsed real time. A reboot or process restart always ends the prior recording.
- **Indexes.** The point primary key supports bounded ordered point reads. Index journey start UTC and point `(journeyId, utcTime)` if the implemented history queries need both. Page Atlas by journey and sequence. Start with segment ordinals in TrackPoint. Add a Segment table only if a query requires one.

T3 opens a journey in a transaction after checking that no unfinished journey exists. Point batches insert ordered points and update the checkpoint in one transaction. Use a strict composite key and abort unexpected duplicate writes. Finalization verifies the journey is open and atomically updates the final totals, completeness and Saved status after earlier writes have committed. Room readers see committed data. The UI may show provisional live totals with a pending save. Keep the DB authoritative if the process dies between commit and acknowledgement.

Stop enqueuing writes for a journey on the first transaction failure. T3 fences any queued operations for that same journey and acknowledges them as skipped. MVP automatic retry count is zero. A recovery transaction reads durable state before offering another session. If recovery itself fails, keep the storage error visible and preserve the underlying database. A successfully saved journey must reopen with consistent counts, segment boundaries and summary values. Keep interrupted journeys available to inspect and delete.

Personal statistics select Saved live journeys by start UTC in a half-open date window. The filters use all dates or a rolling 7- or 30-day window. Saved live records contribute to journey count even if no distance is available. The distance sum uses observed intervals and stays unavailable when the selection contains none. The completeness check flags a missing observation, recorded loss, a non-pause segment break or at least five seconds of unobserved active time. Interrupted and simulation records are excluded. Single-journey deletion cascades to track points. Bulk deletion checks for an active journey and removes closed live records in one Room transaction. Keep history in app-private database storage with explicit backup and transfer exclusions. Export through Android's document picker is later work.

## Measurement contract

- Start with a one-second GNSS request and no intentional batching. A quality or sampling interval can differ on real phones. Keep finite WGS84 coordinates, accept strictly increasing elapsed fix times within the active segment, and reject duplicates, invalid fields and implausible jumps. Begin with horizontal accuracy up to 25 m for track points and a 400 m/s displacement sanity bound with both fixes' accuracy radii added. Treat these as testable settings across transport modes.
- Prefer finite provider speed from 0 to 400 m/s, retaining accuracy and source. Use distance divided by positive fix time only from adjacent eligible fixes within a segment, when displacement exceeds the larger fix-accuracy radius and the derived speed is within the same bound. Keep unavailable speed, bearing and altitude nullable. Display GNSS ground speed or speed over ground, and identify ellipsoid or mean-sea-level altitude by the supplied datum.
- Sum spherical great-circle distances between accepted fixes in continuous segments. Use radius 6,371,008.8 m, the shortest longitude delta and a clamped haversine term. Suppress a small step within the larger fix-accuracy radius when both provider speeds are at most 0.5 m/s. Preserve the accepted points. Check this jitter rule on a stationary device and a slow walk. Retain unsmoothed samples for max speed and metrics. Consider display smoothing after validation.
- A gap of at least five seconds, explicit pause, source drop or provider loss breaks continuity. Compute UI freshness using elapsed time even when callbacks stop. Observed duration sums time between accepted neighboring points in segments. Recorded duration includes active tracking time even through outages and excludes explicit pauses. Observed average speed uses measured distance divided by observed duration, when the denominator is positive.
- Atlas draws each segment independently, splitting display geometry at the antimeridian where needed. Preserve canonical points and metrics. An adapter may perform a regional display-coordinate conversion after provider selection. Bound the number of routes and points fetched and drawn. With no basemap, a labeled route-only view and stored details remain available.

## Diagnostic evidence

Use real thread names, process IDs, OS thread IDs from `Process.myTid()`, session-safe operation IDs and monotonic timings. Count callbacks, inbox admissions, overflow drops, dequeues, stale and invalid rejections, accepted points, storage backpressure drops, committed points and write failures. Record queue depth/high-water marks and enqueue-to-process and batch-commit latency. Keep location values out of routine diagnostics. The [evaluation protocol](evaluation/README.md) describes how to observe worker execution and UI responsiveness.
