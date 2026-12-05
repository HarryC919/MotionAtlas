# MotionAtlas Test Plan

The [foundation run](evaluation/FOUNDATION.md) records the scaffold checks that have run. The remainder describes acceptance tests for upcoming milestones. Report fixture, emulator and physical-phone evidence with their applicable scope.

## Scaffold checks

- Run `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest`.
- Run `./gradlew :app:connectedDebugAndroidTest` on a connected Android target. Verify Live is selected on launch, each tab is selectable, Back from Settings restores the selected tab, and Activity recreation retains it.
- Check the merged manifest and APK for the expected ID, SDK levels and initial permission surface. Install a debug APK on the target device before attempting field tests.

## Deterministic replay baseline

Use the four [synthetic cases](../fixtures/replay_baseline.json) and an injected elapsed clock. The source and arrival rate are controlled. Compare durations, counts and segment IDs exactly. Compare distance and max speed within 0.01 m and 0.01 m/s for these fixtures. These tolerances allow the rounding in the fixture oracle and are for model correctness. Physical-device accuracy requires its own measurements.

- **Road.** Four points and one segment. Recorded 4.000 s, observed 3.000 s, distance 6.672 m, max speed 2.300 m/s. The missing provider speed at 2.100 s yields approximately 2.224 m/s.
- **Rail.** Six points and two segments. Recorded 4.600 s, observed 4.000 s, distance 355.824 m, max speed 89.000 m/s. The displacement between the pause and resume segments contributes zero distance.
- **Air.** Six points and two tracking segments. Recorded 10.500 s, observed 4.000 s, distance 889.561 m, max speed 223.000 m/s. The crossing from +179.999° to −179.999° is one approximately 222.390 m edge. Split display geometry at the antimeridian and skip the six-second gap. Preserve missing altitude.
- **Water.** Four points and one segment. Recorded 4.000 s, observed 3.000 s, distance 33.359 m, max speed 11.120 m/s. The first speed is unavailable and later values use displacement divided by elapsed time.

For latitudes of zero, independently derive each expected edge using angular separation in radians times 6,371,008.8 m. Use the shortest longitude difference. Sum edge times and distances only inside each expected segment. See the [measurement contract](ARCHITECTURE.md#measurement-contract).

### Metric and input cases

- **Stationary and slow move.** Provide mock jitter within the accuracy radius and validated speeds under 0.5 m/s. Assert zero measured distance. Follow with a slow, coherent walk to check that the filter retains distance.
- **Acceleration and turns.** Combine known positive time deltas, a turn, changing valid provider speeds and fallback speed. Compare with hand-calculated edges. Assert bearing and altitude are unavailable when fields are absent and that max speed uses accepted unsmoothed measurements.
- **Invalid input.** Inject nonfinite/out-of-range coordinates, invalid or weak accuracy, duplicate and decreasing elapsed time, a future fix and an impossible jump. Assert rejection counts and an unchanged stored sequence. Verify the quality state responds to rejected and stale input and that a legitimate Air fixture passes the shared plausibility check.
- **Gaps and clocks.** Advance the clock to just below and at five seconds, then supply a fresh fix. Check stale UI independently of callbacks and a new segment across loss. Move wall time backward while elapsed time advances and verify duration and ordering. With no usable fixes, verify a no-fix status and unavailable trajectory metrics.

## Concurrency and persistence

Use deterministic barriers and a controllable fake sink for worker tests. Repeat the consistency cases with real Room on Android. Use a latch or explicit worker progress to coordinate the test and a bounded test timeout to detect deadlock.

- **Session transitions.** Issue repeated Start and Stop, Stop during Starting, rapid Pause/Resume and concurrent UI/notification commands. There is at most one opened journey. Commands are executed, coalesced or explicitly rejected. Mode stays fixed while recording.
- **Generation and ordering.** Hold a callback from a previous subscription until after Pause, Resume or a new Start. It contributes no points. Inject accepted samples before and after Stop. Assert only the pre-Stop prefix appears in storage.
- **Acquisition overload.** Stall T2 and fill the 256 sample slots. Offer more fixes and Stop. Verify nonblocking submission, bounded depth, visible loss counters, an ordered terminal result and a gap before the next retained point when recording continues.
- **Write backpressure and failure.** Stall T3 until the storage bound is reached. Check the one-batch memory limit, storage backpressure counts and the next segment boundary. Unblock T3 and confirm exact ordering. Run failure cases for opening, a batch, finalization and recovery. A failed write reports Error/Interrupted and cannot trigger an in-memory Saved result. Assert no later batch advances the failed journey and its durable prefix remains readable.
- **Commit acknowledgement.** Delay finalization and verify a pending UI state, even with a closed source. Once commit succeeds and is acknowledged, reopen the app and verify saved rows, totals, exact point counts and segment boundaries. Simulate termination after the commit and before its acknowledgement. Reconciliation must preserve the committed Saved state.
- **Database integrity.** Attempt invalid foreign keys and duplicate sequence values. Roll back a multi-point insert and checkpoint together. Run bounded history queries during recording. Check storage recovery of an OPEN row, cascade deletion, migrations and date-range edges. Confirm simulation and interrupted records are excluded from ordinary statistics.
- **Lifecycle hygiene.** End preview repeatedly, recreate the Activity and stop a recording. Verify listener removal, orderly worker release and absence of UI or storage work after a stale callback. Assert no main-thread DB work.

## Physical device and Android versions

Use the OnePlus PLC110 as the primary acceptance device. RhythmStep recorded Android 16 (API 36) on that phone. Record the actual OS build, app build variant, provider and permission settings, battery mode and network for MotionAtlas runs. Use a safe walking route with consent and preserve redacted results. On each available OS, test the applicable branch. Include API 29 for the oldest runtime, API 31 for precise/approximate behavior, API 33 for notification denial, API 34+ for location FGS prerequisites, and API 37 for target-version behavior. [Device decision](adr/0001-sdk-and-build.md#primary-course-device)

1. Deny permission, then grant approximate and then precise access. Observe preview states and the trajectory permission gate. Leave Live and confirm preview subscription ends.
2. Start from visible Live and record a walk. Switch apps, lock the screen for several minutes, return and stop. Confirm notification behavior, fresh points during the interval, and a Saved journal and track after the process reopens.
3. Repeat with notifications denied on API 33+, then with Pause/Resume from the displayed notification where available. Check both the active-app indicator and the visible in-app controls.
4. Toggle location, remove location permission, lose signal, and repeat in airplane mode where safe. Verify stale state, segmented recovery and explicit interruption when authorization disappears.
5. Exercise task removal, user Stop from Android's active-app UI, force-stop and reboot as separate cases. Reopen and check durable-prefix recovery and absence of automatic resumption.
6. For map acceptance, check a known local route, a synthetic route abroad, mode filters, route paging, attribution, antimeridian rendering and offline fallback. Verify storage and metrics still work without tiles.

### Journey management and statistics

1. Open a version 1 database containing a saved journey and track points with the current build. Confirm that its summary, track and status survive the upgrade.
2. Rename a synthetic journey and add a note. Verify the new name in Journeys and Atlas and the note in detail after restarting the app. Cancel the deletion once, then confirm it and verify cascade removal and updated totals. Repeat with the confirmed bulk action in Settings. Confirm that recording blocks bulk deletion.
3. Check both rolling date filters and the transport filter. Verify that the start boundary is included and the end boundary excluded. Exclude interrupted, open and simulated records. Distinguish a measured zero from unavailable distance and show incomplete GPS coverage, including a short recorded provider outage.

### Rail field trial

Run this test on the December 12, 2026 train journey in mainland China after verifying the screen-locked walk on the course phone.

1. Select Rail and start recording from visible Live. Observe the initial location quality and speed availability.
2. Lock the screen during the journey. On return, inspect the recording notification and quality state. Record any signal loss and reacquisition. Check that resumed fixes after a qualifying gap begin a new segment and that missing readings stay unavailable.
3. Stop and wait for `Saved`. Reopen the app and verify the Rail journey in history, its summary and the persisted track segments. Record the build, timing, committed point and segment counts, and reception conditions in a redacted run record. Report a no-fix result explicitly if the phone obtains no usable fixes.

## Evidence and acceptance

Trace the named workers and compare admitted, processed, rejected and committed counts. Execute the [evaluation protocol](evaluation/README.md) at ordinary and stress replay rates. For P0, expect zero unexpected losses at the normal replay rate, responsive UI, no main-thread DB operations, commit before Saved, a screen-locked walk saved and reopened on the tested phone, and visible journey, Atlas and Statistics results. Set performance thresholds after measuring the baseline. Optional usability trials use consent, actual participant counts and the tasks of recording, saving, finding history and interpreting totals.
