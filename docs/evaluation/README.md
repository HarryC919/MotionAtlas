# Evaluation Protocol

The [foundation record](FOUNDATION.md) covers toolchain and scaffold verification. The runs below cover replay, worker execution and the foreground service with synthetic GPS input. Field tests will measure live GNSS, background recording and device performance on the target phone.

## Initial repository baseline

On December 3, 2026, `./gradlew --offline --console=plain --rerun-tasks :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` executed 52 actionable tasks successfully. The debug APK built, the JVM smoke test passed, and lint reported zero errors and 12 warnings. ADB detected zero connected targets for this run.

## Journey measurement replay

On December 3, 2026, the JVM tests advanced an injected elapsed clock through the four version 1 [synthetic fixtures](../../fixtures/replay_baseline.json). Road, Rail, Air and Water matched the expected point counts, segments and durations exactly. Distance and maximum speed matched within 0.01 m and 0.01 m/s. Seven additional tests covered invalid fixes, stationary jitter, continuity breaks, pause and stop, and UTC clock changes.

`./gradlew --offline --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest` succeeded. All 12 JVM tests passed, both APKs built, and lint reported zero errors and 12 warnings. ADB detected zero connected targets. This run exercised the accumulator synchronously on the host JVM. The worker integration milestone will supply thread and queue evidence.

## Threaded replay

On December 3, 2026, the final Debug and unsigned Release builds succeeded. All 26 JVM tests and all five Android tests passed. Debug lint reported zero errors and 12 warnings. The Debug APK contains the canonical replay JSON, and the replay screen and fixture are scoped to Debug. The Android tests ran on a temporary Pixel 7-profile Android 17 (API 37) arm64 emulator.

```sh
./gradlew --offline --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:connectedDebugAndroidTest :app:assembleRelease
```

- **Fixture replay.** The threaded pipeline committed all four synthetic routes with the expected counts, segment breaks, durations, measured distance and highest speed. The emulator test opened the replay screen from Settings and completed Rail with six points in two segments.
- **Android thread evidence.** The Rail replay in process 8039 reported `motionatlas-acquisition` at OS TID 8126, `motionatlas-processing` at OS TID 8128 and `motionatlas-storage` at OS TID 8127. Each worker captured its TID with `Process.myTid()`.
- **Storage overlap on the host.** Acquisition, processing and storage ran on JVM thread IDs 67, 66 and 65. With the first append blocked, processing dequeued 289 fixes and accepted 288 while committed points stayed at zero. The writer reached eight outstanding operations and processing held 32 points. The extra fix was counted as a storage backpressure drop. After the gate opened, recording resumed in a new segment and the store committed 289 points.
- **Reserved Stop capacity on the host.** With processing blocked, the sample queue reached 256 and the inbox reached 257 entries. Stop was admitted, 257 points were committed in order, and the final record reported three acquisition drops. The companion case verified a new segment when fixes resumed after overflow.
- **Failure handling.** The worker tests covered retired callbacks, blocked listener removal, failed opening, append and finalization, and a shutdown during finalization. The Stop test held the final commit and observed Stopping until storage acknowledged it.

These results use the Debug in-memory store and the controllable JVM store. Durable Room transactions, real GNSS and physical-device background recording remain the next acceptance stage.

## OnePlus physical replay

On December 4, 2026, Debug revision `08bda8c` ran on the OnePlus PLC110 with Android 16 (API 36), build `PLC110_16.0.10.500(CN01)`. The owner completed the phone's installation confirmation before instrumentation. Both APKs remained installed after the run.

`./gradlew --offline --console=plain -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true :app:connectedDebugAndroidTest` completed with five tests run, five passed and zero skipped in the phone's result XML. The suite covered app identity, tab selection, Settings navigation, Activity recreation and the Rail replay from the Debug UI. Rail finished with six points in two segments.

The Rail replay ran in Android process 5545. The acquisition, processing and storage workers recorded OS TIDs 6554, 6556 and 6555 respectively through `Process.myTid()`. The build uses synthetic samples and the in-memory replay store for this scenario.

## Room-backed replay

On December 4, 2026, Room 2.8.5 and KSP2 2.3.6 generated the initial schema and built with the project's AGP and Kotlin configuration. The Debug APK and Android test APK built, the unsigned Release built, all 26 JVM tests passed, and Debug lint reported zero errors and 12 warnings. The synthetic replay fixture is packaged in Debug only. [Storage decision and schema](../adr/0004-storage.md)

```sh
./gradlew --offline --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest :app:assembleRelease
```

The OnePlus PLC110 ran Android 16 (API 36), build `PLC110_16.0.10.500(CN01)`. Both APKs updated in place and matched the local Debug APK (`e3cdda004874`) and test APK (`53976cc1810c`) SHA-256 prefixes. The device XML reports 10 tests run, 10 passed and zero skipped. Both APKs remained installed after the run.

```sh
./gradlew --offline --console=plain -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true :app:connectedDebugAndroidTest
```

- **Durable Rail replay.** The fixture passed through the acquisition, processing and storage workers. Closing and reopening the SQLite file preserved the Saved row, six ordered points, two segments, the pause boundary, recorded and observed durations, measured distance and canonical point coordinates. Reopening the Debug replay screen displayed the saved Rail entry in Replay history.
- **Final commit.** A test held the outer SQLite transaction open after staging the final status. The engine stayed Stopping with no committed result. Releasing the transaction allowed the engine to publish Saved and the database to return a Saved row.
- **Rollback and recovery.** A forced checkpoint failure rolled back its point insert and retained the previous checkpoint. Recovery exposed the committed prefix as Interrupted, used its committed checkpoint time and rejected late writes. A mismatched final point count was rejected, and deleting a closed journey cascaded to its points.
- **Android thread evidence.** In process 13602 the replay UI run recorded acquisition OS TID 14144, processing OS TID 14152 and storage OS TID 14151. The SQLite close-and-reopen test in the same process recorded `motionatlas-storage` at OS TID 14209. The workers captured their TIDs through `Process.myTid()`.

This run used synthetic Rail input. Platform GNSS, location foreground service behavior and a screen-locked walk are the next acceptance checks.

## Live recording in the Android 17 emulator

On December 4, 2026, Debug, the Android test APK and unsigned Release built successfully. All 29 JVM tests and 12 Android tests passed. Lint reported zero errors and 12 warnings. The connected suite ran on a temporary Pixel 7-profile Android 17 (API 37) arm64 emulator. The JVM suite includes Stop on an already-queued startup and Stop before the processing worker publishes the journey ID. Both cases commit an empty journey while the recording listener stays detached.

```sh
./gradlew --offline --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest :app:assembleRelease
./gradlew --offline --console=plain -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true :app:connectedDebugAndroidTest
```

- **Permission and preview.** The Live screen disabled Start with location ungranted and with approximate-only access. Precise access enabled Start. Preview kept the journey count at zero and used only its visible-screen listener.
- **Live Rail pipeline.** The emulator console supplied synthetic fixes through Android's GPS provider. The app started a location foreground service from Live, paused, resumed, went to Home and turned the screen off. The foreground service remained active. Stop saved 65 ordered points in two segments with a Pause boundary. Nine persisted fix timestamps fell within the measured screen-off interval. After a force-stop and relaunch, Journeys reopened the saved Rail summary.
- **Notification controls.** Pause, Resume and Stop from the notification reached the service while the app was at Home. Stop committed the journey and removed the foreground service.
- **Notification denial and interruption.** With notification permission revoked, a subsequent Metro journey recorded through the foreground service. Force-stop followed by app relaunch recovered four committed points as Interrupted and left recording idle.
- **Android threads.** The service run in process 7244 recorded acquisition OS TID 7577, processing OS TID 7579 and storage OS TID 7578 through `Process.myTid()`. It processed 65 callbacks with zero acquisition or storage backpressure drops. The sample queue peak and storage queue peak were both one. The test used synthetic GPS input for the platform path.

The physical walk and Rail field trial are evaluated independently of the simulator.

## OnePlus live build

On December 4, 2026, the OnePlus PLC110 ran Android 16 (API 36), build `PLC110_16.0.10.500(CN01)`. The Debug APK and Android test APK both updated in place. The installed APKs matched the local SHA-256 prefixes `c7a650af69af` and `6700372742f3` respectively. All 29 JVM tests and all 12 connected Android tests passed. Lint reported zero errors and 12 warnings.

The connected suite exercised navigation, Rail subtype selection, simulated Rail replay, Room transactions and conversion of synthetic Android `Location` values. In process 11313 the Rail replay recorded acquisition OS TID 11774, processing OS TID 11776 and storage OS TID 11775. The separate SQLite reopen test recorded storage OS TID 11808.

### Screen-locked Road walk

Location services were off before setup. For the first attempt, the owner enabled location and granted precise access. Battery saver and airplane mode were off, and notification permission was disabled.

The owner reported locking the screen during the first walk and stopping from Live. An on-device read-only aggregate query found the saved Road / Walk record with 48.323 seconds of recorded time, zero track points and zero segments. Live displayed **No usable location fixes**. Android's GPS event history contained a permitted registration and an active request during the recorded interval. It contained zero reported GPS receives or deliveries in that interval. The later preview still showed **Finding GPS signal**. This attempt verifies that the app saved the empty session.

For the retry, the owner waited for usable fixes and observed the point count increase across screen lock. The saved Road / Walk record had 242.522 seconds of recorded time, 88 contiguous points, two segments and zero reported acquisition or storage backpressure drops. Android recorded a 61-second screen-off interval. Twenty-three persisted fix timestamps fell within a 60-second window wholly inside that interval, after excluding the first second to account for timestamp display resolution. A process restart followed by opening **Journeys → Road · Walk** displayed **Journey saved** and the same 88 points and two segments. [Android screen state events](https://developer.android.com/reference/android/app/usage/UsageEvents.Event#SCREEN_NON_INTERACTIVE)

The screen-locked OnePlus walk passed. The December 12 Rail field trial is pending.

## Atlas and AMap

On December 4, 2026, the full AMap 3D Map 11.3.300 build passed 32 JVM tests and 15 Android tests on the OnePlus PLC110 (API 36). Debug, its Android test APK and unsigned Release built successfully. Lint reported zero errors and 13 warnings. The Android suite verified map filter restoration after Activity recreation, live-route selection by date and mode, exclusion of simulations and open sessions, and bounded point sampling with gap edges and the final fix. The JVM suite also verified display splits in both directions across the antimeridian.

- **OnePlus.** Both packages updated in place. The owner enabled AMap and observed the online basemap. Atlas drew the saved Road walk and opened it with its route in Journey detail. Returning to Atlas and reopening it from Live both succeeded with a warm map cache. A cached view previously waited for a fresh tile event and timed out. The fixed build recorded the SDK's completed-frame callback during each transition. View creation, resume and destruction were observed on the activity main thread. No exact route coordinates or route screenshots were retained.
- **Android 17 arm64 emulator.** With synthetic Road and Rail recordings, Atlas showed both route colors, segment gaps and AMap attribution. The final build also displayed a synthetic Air track in a mainland-China viewport. Disabling network access changed that view to the route-only preview and preserved the track. Restoring network access reloaded AMap. The overseas synthetic viewport did not show detailed streets. Local street alignment against a known mainland-China reference route is still pending.
- **Source-only build.** A copy of the source without the local SDK archive or key built, passed the JVM suite and completed lint with the route-only renderer.

## Journey management and statistics

On December 5, 2026, Debug, the Android test APK and unsigned Release built successfully. All 32 JVM tests and 19 Android tests passed on an Android 17 (API 37) arm64 emulator. Lint reported zero errors and 13 warnings. The source-only Debug build without the local AMap configuration also passed its build, JVM tests and lint.

- **Upgrade.** The test created an actual version 1 SQLite database from the exported schema and seeded a saved journey with two points. Room upgraded it in place to version 2. The summary, state and points survived. The test added a name and note, reopened the database and then reset the optional fields.
- **Deletion and totals.** Room tests checked cascade removal, rejection of edits and deletes on open and simulation rows, and the transactional guard on clearing history. Statistics included the lower date boundary and excluded the upper one. Only saved live journeys contributed to count or distance. The tests distinguished measured zero from unavailable distance and exercised a short provider loss, an explicit pause, and the change in totals after deletion.
- **UI verification.** Two emulator GPS recordings populated Road and Rail totals. Statistics showed the mode breakdown, rolling date filter and incomplete-coverage message. A name change appeared in Journeys and Atlas, and its note reopened after process restart. Canceling deletion preserved the totals. Confirming it removed the route from Atlas and reduced the statistics count. Settings blocked clearing history during an active recording. Confirmed clearing after stopping returned Journeys and Statistics to their empty states.
- **OnePlus update.** Both APKs were updated in place on the OnePlus PLC110 (API 36), matched the local build hashes and passed all 19 Android tests. The visible journey counts matched before and after the upgrade. The previously saved Road walk reopened with 88 points and two segments, and Statistics loaded the existing live history. Device-side checks used read-only access to real journeys. Editing and deletion were exercised with synthetic data.
- **Threads.** In emulator process 7597, debug traces showed statistics queries on `DefaultDispatcher-worker-1` (OS TID 7628) and `DefaultDispatcher-worker-2` (OS TID 7629). The replay test in the same run captured `motionatlas-acquisition` (OS TID 7715), `motionatlas-processing` (OS TID 7717) and `motionatlas-storage` (OS TID 7716) through `Process.myTid()`. The UI run recorded the edit on OS TID 7829 in process 7807. Single deletion and clearing ran on OS TID 8989 in process 8960. The history and recording paths used background threads separate from the activity main thread.

## Reproducible run

1. Record device model/API, build ID and type, fixture version, input rate, thresholds, batch settings, network and battery mode. Keep these consistent across compared runs.
2. Run the four small fixtures for correctness. Run a repeatable longer replay at 1 Hz and at a documented synthetic stress rate such as 100 Hz. Record duration, point count and generator inputs. Use one warm-up and at least three measured runs per condition, recording each run. Include a blocked writer case to produce observable queue pressure.
3. Log enqueue-to-processing latency and batch submit-to-commit latency with monotonic time. Record processed and committed fixes, counts by rejection/drop reason, max queue depth and commits or points per second. Compute the latency median and p95 per condition and retain the per-run raw observations.
4. Capture Android Studio System Trace or Perfetto. Mark acquisition, process and transaction sections on their actual threads. Record worker names, OS thread IDs and scheduling overlap, including an interval where storage is busy and processing or acquisition keeps making progress. Inspect the main thread for unexpected database work or waits. Capture frame timing when available on the same device and build.
5. If comparing to a serial background baseline, keep input, workload, database, device and warm-up the same. Measure both with the same instrumentation. Treat stress replay rates as synthetic.
6. Run the physical-device scenarios and record the observed background start/stop, lock-screen retention and recovery behavior independently of replay.

## Run record

For each run retain the date, revision or build identifier, device/OS, fixture name and size, replay/field label, input rate, settings, worker IDs, counts, queue peaks, latency percentiles, persistence and frame timing where captured, result and any deviation. Link to redacted traces or exported summaries. Keep private recordings, precise coordinates and account data outside the project. Label every reported result with its method and scope.

Sources for the tooling are in the [references](../REFERENCES.md#measurement-and-evaluation).
