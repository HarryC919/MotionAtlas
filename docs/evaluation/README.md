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

## December 6 regression check

On December 6, 2026, Debug revision `1a25034` built with the local AMap SDK. All 32 JVM tests passed. Lint reported zero errors and 13 warnings. The Debug and test APKs updated in place on the OnePlus PLC110 (Android 16, API 36). All 19 connected tests passed. The result XML reported zero failures and zero skipped tests.

The synthetic Rail UI replay committed six points in two segments. In process 23765, it reported `motionatlas-acquisition` at OS TID 25009, `motionatlas-processing` at OS TID 25011 and `motionatlas-storage` at OS TID 25010. The separate Room reopen test in the same process reported a SQLite writer at OS TID 25043. See the [Rail field-trial protocol](../TEST_PLAN.md#rail-field-trial) for the planned live route.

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

## UI refinement verification

On December 6, 2026, the final UI-refinement working tree passed the standard host checks and the complete connected suite on the OnePlus PLC110 running Android 16 (API 36). Both packages were updated in place; neither the app nor its test package was uninstalled, and app data was not cleared.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain
./gradlew :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true --console=plain
```

Both commands finished with `BUILD SUCCESSFUL`. Result XML reported 39 JVM tests and 36 connected Android tests, with zero failures, errors or skipped tests. The connected suite included navigation and Back/recreation state, independent speed-unit preferences, gauge semantics, synthetic Rail replay, no-fix journey presentation, stale/rejected/provider-off auxiliary readings, and focused layout regressions.

Rendered inspection covered Live, Atlas, Journeys empty state, Statistics empty state, Settings and Speed units in light and dark appearances at the phone's normal 1080 × 2378 size. Live, Atlas and Speed units were also inspected at 1.3× font scale with a temporary 720 × 2378 window. The review corrected clipped transport labels, a zero-width unit-label column, oversized navigation/filter text, auxiliary readings from invalid fixes, and Atlas map collapse under surrounding content. Final inspection showed complete Water, navigation and `km/h` labels, readable wrapped status copy, and a usable route-only Atlas map. The phone was restored to 1.0× font scale, its original resolution and dark mode.

No real route screenshots or exact coordinates were retained. AMap-ready rendering, non-empty journey edit/delete visuals, and physical-GPS above-scale behavior were not re-inspected in this pass; existing automated and earlier device evidence remains separately recorded above. No new thread trace was collected for this UI-only run.

### Independent UI review

On December 6, 2026, a fresh Debug and test APK build of the UI-refinement working tree passed all 39 JVM tests. Lint reported zero errors and 28 warnings. All 36 connected tests passed after an in-place update on the OnePlus PLC110 (Android 16, API 36).

- **Threads.** The synthetic Rail replay in process 22213 logged `motionatlas-acquisition` at OS TID 22959, `motionatlas-processing` at OS TID 22961 and `motionatlas-storage` at OS TID 22960. The Room reopen test in the same process logged a SQLite writer at OS TID 22995.
- **Recording and readback.** An isolated Android 17 (API 37) arm64 emulator with synthetic GPS fixes recorded Rail, paused and resumed, then saved. The detail page reopened after a process restart and the route-only map retained two separate segments.
- **Display findings.** Selecting mph for Walk left the displayed unit at km/h until the Speed units page was reopened. A saved journey with one accepted fix and zero observed nanoseconds showed `0 m` on Live and in the history row. Its detail showed `Unavailable`. The Live GPS badge also stayed in the waiting state after approximate coordinates became available from a synthetic network fix.
- **Test isolation.** `emptyJourneysCanGoToLive` failed when rerun on the emulator after a synthetic journey was saved. The test uses the application's live history and expects it to be empty.

### UI review fixes

On December 6, 2026, the Debug build and all 39 JVM tests passed. Lint reported zero errors and 28 warnings. All 39 connected tests passed both on the Android 17 emulator with saved synthetic journeys and on the OnePlus PLC110 (Android 16, API 36) after an in-place update.

- **Display behavior.** The selected speed unit updates immediately and the test run confirmed that it survived an emulator process restart. A synthetic one-fix journey showed `Unavailable` for distance on Live, in history and in the reopened detail. An instrumented fixture verified that an observed zero still displays as `0 m`.
- **Location, accessibility and test isolation.** Instrumented checks covered approximate location before a fix, after a valid fix and after it expired. Gauge semantics include the reading, unit, range and any unavailable or above-scale status. The empty-history test ran with an isolated fixture on both targets.
- **Threads.** The OnePlus synthetic Rail replay in process 26674 reported `motionatlas-acquisition` at OS TID 27295, `motionatlas-processing` at OS TID 27297 and `motionatlas-storage` at OS TID 27296. The Room reopen test in that process reported a SQLite writer at OS TID 27375.

## Usability revisions

On December 6, 2026, the working tree implementing [ADR 0006](../adr/0006-ui-usability-revisions.md) built in Debug with the local AMap SDK. All 45 JVM tests passed, including new distance, pace, course and calendar-year checks. Debug lint reported zero errors and 20 warnings. None of the warnings came from the changed code: they cover unused template colors, a redundant label and dependency-version notices. All 42 connected tests passed on a temporary Android 17 (API 37) arm64 emulator. The physical phone was not attached, so this pass has no OnePlus run.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:lintDebug --console=plain
./gradlew :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true --console=plain
```

- **Automated coverage.** New connected checks cover side-by-side recording controls at phone width, a 300 km journey shown as `300 km`, **Show older journeys**, clearing filters from an empty result, Live selection surviving recreation, and course/altitude placeholders. The navigation and Settings tests were updated for the pinned Start button and the longer Settings page.
- **Synthetic GPS walk-through.** Emulator `geo fix` input recorded a Rail · Metro journey. Live showed average and top speed with no coordinates. While paused, speed, GPS quality and course stayed visible from the preview listener, with the "not counted" note. The notification read `Paused · 0:00:25 · 250 m`. In-app Stop and the notification's Stop both opened the confirmation. **Keep recording** preserved the session, and confirming saved it. The saved card opened the journey detail, and Back returned to Live. Opening the route from Atlas and pressing Back returned to Atlas. Journeys grouped the trip under Today, and Statistics showed total time and longest journey.
- **Not verified in this pass.** The AMap-rendered basemap, map-drag behavior on a real device, mph and knot distances on screen (covered by JVM tests only), large-font rendering of the new screens, dark appearance, and lock-screen notification behavior on the OnePlus. No new thread trace was collected. Recording ownership and the worker threads are unchanged.

### Visual follow-up

On December 6, 2026, the owner reviewed the revised UI and asked for four changes, recorded in [ADR 0006](../adr/0006-ui-usability-revisions.md#follow-up-after-visual-review): one row of transport modes, the half-scale gauge label at its tick, a gear Settings icon, and an Appearance preference. The Debug build, all 46 JVM tests and lint (zero errors, 20 warnings, none from the changed files) passed. All 44 connected tests passed on the temporary Android 17 (API 37) arm64 emulator. The physical phone was not attached.

- **Automated coverage.** New checks confirm that the four mode tiles share one row at phone width and that **Dark** and **Light** override the device theme, including status bar icon contrast. A JVM test covers how each appearance resolves against the system setting.
- **Visual check.** On the emulator with synthetic fixes, the four modes fit one row at font scales 1.0 and 1.3 and fell back to a 2 × 2 grid at 2.0. The half-scale label sat under the top tick, and the speed reading sat inside the arc. At 2.0 the reading moved below the arc as designed. Choosing **Dark** in Settings switched the app and its status bar while the device stayed in light mode.
- **Not verified in this pass.** The OnePlus phone, the AMap basemap in dark appearance, and the remaining screens at 2.0 font scale.

### Carbon dark appearance and status line

On December 6, 2026, the dark scheme moved to neutral carbon greys with a blue accent, and the Live session and GPS badges moved onto one line (see [ADR 0006](../adr/0006-ui-usability-revisions.md#follow-up-after-visual-review)). The Debug build, all 46 JVM tests and lint (zero errors, 20 warnings, none from the changed files) passed. All 45 connected tests passed on the temporary Android 17 emulator, including a new check that the two badges share a line. The physical phone was not attached.

- **Visual check.** Screenshots in dark appearance showed Live, Settings and Statistics on neutral black with blue for the Start button, selected tile, navigation indicator and summary panel. Light appearance was unchanged. Computed contrast for text and badge pairs ranged from 6.4:1 to 17:1. The quiet outline against the surface measured 3.6:1.
- **Not verified in this pass.** The OnePlus phone, and the AMap basemap and route-only map in the new dark scheme.

### OnePlus verification and review

On December 6, 2026, the final candidate built in Debug and passed all 46 JVM tests. Lint reported zero errors and 20 warnings. All 46 connected tests passed on the OnePlus PLC110 (Android 16, API 36) after an in-place update. The installed APK SHA-256 prefixes matched the local builds (`93b3c37e7a2b` for the app and `940e98d82a15` for the test package).

- **Review fixes.** The Statistics summary uses only subtypes that contribute a measured distance to choose the display unit. A regression on the phone verified that a walking result uses miles with an mph preference and that adding a measured car journey with a different unit falls back to kilometres. Compact GPS status labels keep both Live badges on one line at the phone's normal font size, including when location permission is absent. The appearance and transport selection tests restore their prior preferences.
- **Rendered checks.** In Light and Dark on the phone, all four transport tiles shared one row, both status badges stayed together, the middle gauge label aligned with its tick and Start remained visible. The Journeys **This year** and Statistics **Past 7 days** filters applied and cleared. Atlas reported **AMap 3D** with an empty route list. Speed units opened and returned to Settings. The manual pass restored its starting appearance.
- **Threads.** The synthetic Rail UI replay in process 31720 reported `motionatlas-acquisition` at OS TID 32369, `motionatlas-processing` at OS TID 32372 and `motionatlas-storage` at OS TID 32370. The Room reopen test in that process reported a SQLite writer at OS TID 32479.

## Pre-field-trial benchmarks and trace verification

On December 6, 2026, the pre-Rail-trial build added Atlas half-open date-window alignment (`[since, until)`), AMap night basemap styling (`AMap.MAP_TYPE_NIGHT`) synced with the app's dark appearance, Debug-only offline live-recording diagnostics persistence (redacted, without coordinates, including per-reason `FixRejection` counts), platform-neutral `WorkerTracer` markers (`android.os.Trace` on Android), and reproducible on-device evaluation tests.

```sh
./gradlew --offline --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest :app:assembleRelease
./gradlew --offline --console=plain -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true :app:connectedDebugAndroidTest
```

- **Build and suite summary.** Debug, unsigned Release (R8) and Android test APKs built cleanly. All 47 JVM tests passed. Debug lint reported zero errors and 20 warnings (zero new warnings). On the OnePlus PLC110 (Android 16, API 36, build `PLC110_16.0.10.500(CN01)`), both APKs updated in place and matched local SHA-256 prefixes (`9b6c2e9f1bcb` for `com.android.motionatlas` and `451d6e78d80c` for `com.android.motionatlas.test`). All 50 connected Android tests passed with zero failures, errors or skipped tests.
- **Reproducible 1 Hz and 100 Hz synthetic Rail replay (OnePlus PLC110, 1 warm-up + 3 measured runs each, 0 drops, 0 invalid fixes, 0 write failures).**
  - `1Hz_6pts` (6 points at 1,000 ms spacing, triggering the 5 s batch timer + final flush, 2 batches/run, sample/inbox/store queue peaks `1/1/2`):
    - Run 1 (TIDs `11534`/`11536`/`11535`): wall `5020.2 ms`, handoff p50/p95/max `0.319`/`0.472`/`0.566 ms`, batch commit p50/p95/max `6.925`/`6.925`/`9.878 ms`.
    - Run 2 (TIDs `11541`/`11546`/`11545`): wall `5013.3 ms`, handoff p50/p95/max `0.447`/`0.469`/`0.663 ms`, batch commit p50/p95/max `4.025`/`4.025`/`4.113 ms`.
    - Run 3 (TIDs `11548`/`11550`/`11549`): wall `5017.9 ms`, handoff p50/p95/max `0.274`/`0.789`/`1.643 ms`, batch commit p50/p95/max `3.903`/`3.903`/`4.258 ms`.
  - `100Hz_320pts` (320 points at 10 ms spacing, 10 full 32-point batches/run, synthetic stress rate):
    - Run 1 (TIDs `11568`/`11570`/`11569`): wall `3209.4 ms` (`99.7 pts/s`), peaks `1/1/1`, handoff p50/p95/max `0.396`/`0.835`/`1.417 ms`, batch commit p50/p95/max `10.278`/`16.544`/`17.383 ms`.
    - Run 2 (TIDs `11572`/`11574`/`11573`): wall `3215.5 ms` (`99.5 pts/s`), peaks `1/1/1`, handoff p50/p95/max `0.398`/`0.803`/`1.152 ms`, batch commit p50/p95/max `9.470`/`13.972`/`21.952 ms`.
    - Run 3 (TIDs `11580`/`11583`/`11582`): wall `3221.8 ms` (`99.3 pts/s`), peaks `1/2/1`, handoff p50/p95/max `0.389`/`0.795`/`1.447 ms`, batch commit p50/p95/max `9.944`/`17.763`/`20.234 ms`.
- **Long Rail route (5,000 points, 4 segments).** Ingesting 5,000 synthetic High-Speed Rail points with three multi-second gaps through the full 3-worker Room pipeline completed in `537.7 ms` (`9,299 pts/s`, zero drops, max handoff `11.33 ms`, max batch commit `21.14 ms`). Bounded SQLite route sampling retained all four segments and the final fix, taking `15.95 ms` for Journey detail (`1,004` sampled points, limit `1,024`) and `4.80 ms` for Atlas (`246` sampled points, limit `256`).
- **System trace and worker overlap (`atrace -a com.android.motionatlas database`).** Running the blocked-writer overlap test in OnePlus process `12479` recorded `MA:reconcileSource` (2) and `MA:acquireFix` (160) on `motionatlas-acquisition` (OS TID `12531`), `MA:processFix` (160) and `MA:flushBatch` (5) on `motionatlas-processing` (OS TID `12536`), and `MA:storeOpen` (1), `MA:storeAppend` (5) and `MA:storeFinish` (1) on `motionatlas-storage` (OS TID `12534`), with zero tracking or SQLite slices on the main thread (`oid.motionatlas`, TID `12479`). Strictly inside the first held `MA:storeAppend` interval (`643798.069228 s` to `643798.604974 s`, `535.75 ms`), `motionatlas-acquisition` executed 67 `MA:acquireFix` slices and `motionatlas-processing` executed 67 `MA:processFix` slices plus 2 `MA:flushBatch` slices concurrently. In the suite run (process `10286`), the Rail UI replay logged TIDs `11385`/`11387`/`11386` and the Room reopen test logged SQLite writer TID `11489`.
- **OEM background freezer observation (ColorOS).** When a headless benchmark ran with no foreground Activity or foreground service, ColorOS `OplusHansManager` froze the app process after ~6 seconds (`freeze uid: 10458 com.android.motionatlas`). Keeping an Activity foregrounded resolved the headless benchmark, and confirms the importance of testing extended screen-locked location foreground-service recording and checking ColorOS battery policy on the OnePlus PLC110 before the December 12 Rail field trial.

### Profile charts, GPX/CSV export and adaptive icon

On December 6, 2026, Journey detail gained bounded Compose Canvas speed and GPS altitude (WGS84) profile charts (splitting on segment breaks and missing values without interpolating across gaps), Android Storage Access Framework (`ACTION_CREATE_DOCUMENT`) streaming export to GPX 1.1 and RFC 4180 CSV off the main thread, a custom vector adaptive launcher icon with an Android 13+ monochrome layer, and a race fix in `SpeedUnitPreferences` so `SharedPreferences` updates before notifying `StateFlow`.

- **Source-only (`routeOnly`) and full AMap builds.** Both `-PamapSdkZip=nonexistent.zip :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` and the full AMap Debug + unsigned Release (R8) builds succeeded. All 53 JVM tests passed (including `JourneyProfileChartTest` and `JourneyExporterTest`, verified under a comma-decimal locale). Debug lint reported zero errors and 19 warnings.
- **OnePlus PLC110 verification.** Both APKs updated in place and matched local SHA-256 prefixes (`61009196132d` for `com.android.motionatlas` and `2c039d3a331e` for `com.android.motionatlas.test`). All 51 connected Android tests passed with zero failures, errors or skipped tests, including profile chart unit conversion (`km/h`/`m` to `mph`/`ft`) and export-button gating. In process `24862`, the Rail UI replay reported `motionatlas-acquisition` (TID `26178`), `motionatlas-processing` (TID `26181`) and `motionatlas-storage` (TID `26179`), and the Room reopen test reported SQLite writer TID `26273`. The phone's battery allowlist (`user,com.android.motionatlas,10458`) and persistent precise location/notification grants were confirmed active ahead of the December 12 Rail field trial.

### Live view modes (Gauge, Data, Map), center dock and fullscreen maps

On December 8, 2026, Live gained a `TopAppBar` dropdown view switcher (`Live · Gauge`, `Live · Data`, `Live · Map`), recorded in [ADR 0007](../adr/0007-live-view-modes.md). `Live · Data` presents digital speed (with live pace for Walk and Run), direction of travel, GPS altitude with datum and WGS84 info toggle, GNSS-derived longitudinal acceleration (`m/s²`), GPS horizontal/speed accuracy and WGS84 coordinates in equal-height two-column rows. `Live · Map` renders the live position puck and bounded active trajectory segments (`LiveTrailBuffer`, up to 1,024 points owned by `motionatlas-processing`) over AMap 3D or the route-only fallback, with mode-aware default zoom (~200 m Road, ~500 m Rail/Water, ~5–10 km Air), single-finger pan detection for follow-me camera, bottom-right recenter control, indoor last-known/single-fix visual centering fallback, a top-right North compass button and a top-left vertical floating telemetry card (speed, altitude, plus distance and duration while recording).

A same-day follow-up replaced the separate bottom `Start recording` bar with a five-slot bottom dock (`Live`, `Atlas`, dynamic centered `Play` / `Pause+Stop`, `Journeys`, `Statistics`) accessible across all four main tabs, and added zero-reload fullscreen mode (single `TextureMapView` call site) to both `Live · Map` (auto-exiting fullscreen on stop) and `Atlas`.

- **Initial Live view modes verification.** Both the full AMap Debug build and source-only fallback build (`-PamapSdkZip=nonexistent.zip :app:assembleDebug`) succeeded with all 59 JVM tests and 0 lint errors (21 warnings). All 54 connected Android tests passed on the OnePlus PLC110 (Android 16, API 36) after an in-place update with zero failures, errors or skipped tests.
- **Follow-up refinement build and device check.** After adding the five-slot center dock, equal-height Data rows, fullscreen Live/Atlas maps, top-left vertical overlay, North compass, Rail 500 m default scale, indoor map-center fallback and single-call-site fullscreen reuse, `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest` succeeded with all 60 JVM tests (including `defaultLiveMapZoom`) and 0 lint errors. The updated AMap Debug APK was installed in place on the OnePlus PLC110 for interactive verification; re-running the connected Android test suite on the follow-up UI remains pending test-package reinstall on the phone. Worker thread ownership and queue contracts are unchanged.

### Journey start and end places

On December 11, 2026, MotionAtlas added automatic start/end administrative place capture and history editing ([ADR 0008](../adr/0008-journey-places.md)), bumping Room to schema version 3 (`AutoMigration(from = 2, to = 3)`).

- **Build, unit tests and lint.** `./gradlew --no-daemon -Porg.gradle.java.installations.auto-detect=false -Porg.gradle.java.installations.paths=/Users/harry/.local/share/mise/installs/java/microsoft-25.0.5.1 -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true --offline --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:connectedDebugAndroidTest` and `:app:assembleRelease` (R8 + `lintVitalRelease`) succeeded. Room exported [schema version 3](../../app/schemas/com.android.motionatlas.data.MotionAtlasDatabase/3.json). All 67 JVM tests passed (0 failed, 0 skipped), including new tests in `PlaceFormattingTest` (US/China/municipality/city-state formatting and nearby/distant endpoint resolution), `JourneyExporterTest` (GPX place escaping) and `RecordingEngineTest` (`firstPoint` retention across Pause/Resume). Debug lint reported zero errors and 19 pre-existing warnings (zero warnings in new or changed files).
- **OnePlus PLC110 verification.** Tested on the OnePlus PLC110 (Android 16, API 36, build `PLC110_16.0.10.500(CN01)`). Both installed APKs matched local SHA-256 prefixes (`136d16f9c6cc` for `com.android.motionatlas` and `ced89212dc62` for `com.android.motionatlas.test`). All 58 connected Android tests passed with zero failures, errors or skipped tests, covering Room v1→v2→v3 auto-migration, `startPlace`/`endPlace` edits and `fillMissingLivePlaces` protection, ordered endpoint queries (`firstCoordinate`/`lastCoordinate`), history row place rendering, journey detail display, and `EditJourneyDialog` manual editing plus GPS detection. `PlaceSummaryRow` merges descendant semantics for TalkBack and testing, and navigation/layout tests temporarily switch to `Live · Gauge` and restore the phone's saved view mode.
- **Threads (OnePlus PLC110, PID `14396`).** The Rail UI replay recorded `motionatlas-acquisition` (OS TID `15580`), `motionatlas-processing` (OS TID `15582`) and `motionatlas-storage` (OS TID `15581`) via `Process.myTid()`. The separate Room reopen test recorded SQLite writes on `motionatlas-storage` (OS TID `15611`), and the blocked-writer overlap test accepted 96 fixes while the first write was held (`committed=0`, `storageOutstandingPeak=3`). Worker thread ownership and queue contracts are unchanged.

### Field-trial audit and fixes (network fallback, resident maps, timer and tunnel hold)

On December 11, 2026, physical field trials on the OnePlus PLC110 (Android 16, API 36) exercised Road Walk (`547` pts, `827.2 m`, `549.6 s`), two Road Bicycle rides (`941` pts / `2.26 km` and `910` pts / `2.48 km`, zero acquisition/storage drops, max batch commit `31.6–46.6 ms`, worker TIDs `4428`/`4430`/`4429`, `4092`/`4094`/`4093`, `24082`/`24084`/`24083`), Rail Metro (`397` pts, `4` segments, `4.60 km`, interrupted when ColorOS `o-kill(40)` terminated `uid=10495` after 7 minutes underground with the app absent from `deviceidle whitelist`), and two High-Speed Rail carriage runs (`174.4 s` and `142.3 s`, both `callbacks = 0` under pure `GPS_PROVIDER`).

On December 12, 2026, the following fixes were implemented and recorded in [ADR 0002](../adr/0002-location-source.md#field-trial-update-gps-primary-with-automatic-network-fallback-2026-12-12) and [ADR 0007](../adr/0007-live-view-modes.md#field-trial-follow-up-resident-maps-monotonic-timer-anchor-and-tunnel-position-holding-2026-12-12):

- **GPS primary with automatic network fallback.** `PlatformLocationSource` keeps `GPS_PROVIDER` primary and activates `NETWORK_PROVIDER` (or `FUSED_PROVIDER` on API 31+) on `motionatlas-acquisition` after 5 s without a good GNSS fix (`hAcc <= 25 m`), detaching immediately when good GNSS returns. `JourneyAccumulator` accepts `LocationSourceKind.NETWORK` up to `200 m` accuracy with a `15 s` network gap limit and suppresses stationary drift within the accuracy radius. Live displays `Network · ±N m` (warning tone) while on fallback.
- **No snap-back on GPS loss.** `resolveLiveMapPosition` holds `Live · Map` at the latest recorded point, active trail endpoint or last live fix during signal outages instead of falling back to the trip-start `mapCenterFallback`.
- **Monotonic duration anchor.** `RecordingSnapshot.capturedAtElapsedRealtimeNanos` anchors live duration display across tab and view switches so `LiveMapTelemetryCard` and `RecordingMetrics` never reset to zero.
- **Resident AMap views.** `ResidentMapPool` retains Activity-scoped `AmapLiveSession` and `AmapSession` `TextureMapView` instances across `Live · Gauge`, `Live · Data`, `Live · Map`, `Atlas`, `Journeys`, `Statistics` and `Settings` (pausing off-screen, resuming on return, pre-warming `Live · Map` on startup when AMap consent is enabled, and destroying on consent revocation or Activity destruction).
- **Verification.** Both the full AMap Debug build and the source-only `routeOnly` build (`-PamapSdkZip=nonexistent.zip`) succeeded. All 71 JVM unit tests passed (0 failed, 0 skipped), including new tests in `JourneyAccumulatorTest` and `LiveStateHelpersTest`. Debug lint reported zero errors and zero new warnings. After an in-place update on the OnePlus PLC110 (and restoring `com.android.motionatlas` to `deviceidle whitelist`), all 58 connected Android tests passed (0 failed, 0 skipped), interactive tab switching (`Live · Map` → `Atlas` → `Journeys` → `Live · Map` → `Atlas` → `Live · Map`) showed zero `Map view destroyed` or re-initialization events in `MotionAtlasMap` logs, and indoor verification confirmed `network` fallback activation and live `TextureMapView` rendering. Worker thread ownership and queue contracts are unchanged.

### Pre-rail-trial audit fixes (2026-12-12)

Following a code audit across commits `f12778b`–`48f7eea`, eight defects were fixed and verified before the next Rail field trial:

- **Network fallback distance anchor & derived speed ([ADR 0002](../adr/0002-location-source.md#field-trial-update-gps-primary-with-automatic-network-fallback-2026-12-12)).** `JourneyAccumulator` anchors coarse network displacement to the last confirmed point (`distanceAnchor`) so steady moving rail/metro trips with sub-radius 2 s steps accumulate full distance and derived speed while stationary oscillating indoor jitter adds `0 m` and no spurious derived speed.
- **Shared provider-loss continuity ([ADR 0002](../adr/0002-location-source.md#field-trial-update-gps-primary-with-automatic-network-fallback-2026-12-12)).** `FallbackLocationRelay` shares `providerLost` across primary GNSS and fallback listeners, ignores stale detached fallback callbacks, and never consumes `providerLost` on suppressed weak GNSS fixes, ensuring `SegmentBoundary.PROVIDER_LOST` breaks continuity across outages shorter than the 15 s network gap.
- **Track provenance persistence & export ([ADR 0004](../adr/0004-storage.md)).** Room schema v4 (`AutoMigration(from = 3, to = 4)`) adds nullable `TrackPointEntity.sourceKind` (`GNSS` / `NETWORK`), written by `RoomJourneyStore` and exported as `<ma:location_source>` (GPX) and `location_source` (CSV).
- **Route-only projection wraparound.** `RouteGeometry` removes redundant `+ 360.0` rounding in `wrappedLongitude` and `longitudeExtent` and computes `RouteProjection.x` directly from `wrappedLongitude(point.longitude) - west`, preventing westernmost points in the Western Hemisphere and eastern longitudes ≥ 152° from wrapping near `360°`.
- **Peak- and gap-preserving profile downsampling.** `JourneyDao.profileSamplesPage` + fixed-bucket streaming reducer `downsampleProfile` replace naive modulo sampling with strict `O(limit)` intermediate memory (≤ 512 retained rows even across 32,768 points / 16,384 segments). Each emitted `ProfileSample` carries per-channel continuity run IDs (`speedContinuousRun`, `altitudeContinuousRun`) computed over the full raw stream, and `buildProfileSeries` splits on those run IDs so downsampled charts never bridge across segment boundaries or multiple missing readings inside a bucket.
- **History deletion, edit race and privacy disclosure ([ADR 0008](../adr/0008-journey-places.md)).** `LiveRecording.deleteJourney` and `clearJourneys` clear any stale finished-journey card on Live; `EditJourneyDialog` + `updateLiveDetails` sync late-arriving detected places into untouched fields and update place columns only when edited; `settings_about_privacy` discloses platform `Geocoder` endpoint lookups even when AMap is off.
- **Verification.** `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug` passed (`BUILD SUCCESSFUL`). All **83/83** JVM unit tests passed (0 failed, 0 skipped; +12 regression tests across `JourneyAccumulatorTest`, `FallbackLocationRelayTest`, `LiveRecordingStateTest`, `RouteGeometryTest`, `JourneyProfileChartTest`, and updated `JourneyExporterTest`, including 513-point alternating missing-altitude gaps and 32,768-point / 16,384-segment bounded intermediate memory checks). Debug lint reported **0 errors** and **0 new warnings** (21 baseline warnings, none in modified files). Instrumentation test APK compiled cleanly with new Room v4 migration/provenance and Edit dialog race tests (`RoomJourneyStoreTest`, `JourneyHistoryStoreTest`, `JourneyDetailTest`); `connectedDebugAndroidTest` was not run because no device or emulator was attached (`adb devices` empty).

#### Follow-up verification on OnePlus PLC110 (2026-12-12)

- The Debug app and instrumentation APKs built successfully. All 83 JVM tests passed on rerun. Debug lint reported 0 errors and 21 warnings.
- Independent host checks used synthetic data. With 513 points and missing altitudes at points 2, 4 and 6, the altitude chart produced four separate runs. With 32,768 points split into 16,384 two-point segments, a weak-reference check after garbage collection found 179 retained input rows before the last page, down from 32,256 in the earlier implementation. Another 250 synthetic journeys checked both channels for gaps, extrema, endpoints and the 512-sample limit.
- On the OnePlus PLC110 (Android 16, API 36), both packages were updated in place with no active recording. The installed app and test APKs matched the local SHA-256 prefixes `4ad9025f32d64fc6` and `f7691385c05c8e5a` before and after testing. All 61 connected tests passed with no skips, including the Room upgrade, source provenance after reopen and late place detection during editing.
- Rail replay in PID `16589` logged `motionatlas-acquisition` (TID `17464`), `motionatlas-processing` (TID `17466`) and `motionatlas-storage` (TID `17465`). The separate Room test logged SQLite writes on `motionatlas-storage` (TID `17493`). With the first write blocked, the engine accepted 96 points with zero committed and three outstanding storage operations. Three measured runs each at 1 Hz and 100 Hz reported zero acquisition and storage drops. These measurements used synthetic replay.

### Mode-aware weak-GNSS & unified preview speed verification (2026-12-12)

Following [ADR 0002](../adr/0002-location-source.md#mode-aware-weak-gnss-thresholds-unified-preview-speed-estimation-and-coarse-speed-hold-2026-12-12), `JourneyAccumulator`, `FallbackLocationRelay`, `LivePreviewTracker` and Live UI were updated with per-mode horizontal accuracy ceilings (GNSS `25 / 50 / 150 / 250 m` and Network `200 / 300 / 1,000 / 1,500 m` for Road / Water / Rail / Air), `15 s` weak-GNSS continuity/freshness for accepted weak GNSS fixes while preserving the `5 s` strong-GNSS baseline, unified anchor-based preview speed derivation, non-flickering coarse speed hold (`resolveLiveTrackSpeed`) and explicit `Weak GPS · ±N m` / `Estimated from movement` disclosure.

- **Host checks.** `./gradlew --offline --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` passed (`BUILD SUCCESSFUL`). All **99/99** JVM unit tests passed (0 failed, 0 skipped; +16 regression tests across `JourneyAccumulatorTest`, `LiveTelemetryTest`, `FallbackLocationRelayTest` and `LiveStateHelpersTest`, covering weak-GNSS/network mode ceilings, non-resurrecting strong-GNSS speed expiry across strong→weak transitions, 120 s station dwell vs 0 s dwell departure speed parity, sustained low-speed derivation at 2 s cadence for Road `1.4 m/s @ ±200 m` and Rail `6 m/s @ ±1,000 m`, `+120 m` dwell offset followed by 280 m `1.4 m/s` walk, 0 / 120 / 600 s dwells with `±0.5 m` micro-drift before `1.4 m/s` walk, rejected 5 km preview map jumps, and delayed / out-of-order / 5 km jump / `NaN` GNSS fixes as well as `±5,000 m` rejected network fixes during active network fallback; `RecordingEngineTest` updated for Rail's `150 m` GNSS threshold). Debug lint reported **0 errors** and **0 new warnings** (21 pre-existing baseline warnings, none in modified files).
- **OnePlus PLC110 verification.** Updated both packages in place on the OnePlus PLC110 (Android 16, API 36; local APK SHA-256 prefixes `eec9ec50fea4` and `5b913467e115`). `./gradlew --offline --console=plain -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true :app:connectedDebugAndroidTest` passed all **61/61** connected Android tests (0 failed, 0 skipped).
- **Threads (PID `24866`).** Synthetic Rail UI replay logged `motionatlas-acquisition` (TID `26344`), `motionatlas-processing` (TID `26346`) and `motionatlas-storage` (TID `26345`) via `Process.myTid()`; the Room reopen test logged SQLite writes on `motionatlas-storage` (TID `26378`). Worker ownership and queue contracts are unchanged.

### Accuracy recovery, continuous stops and GNSS handoff (2026-12-12)

The three new regression tests for transient accuracy loss, continuous offset stops and GNSS takeover failed before the fixes. A fourth test covers a poor initial fix. The stop tests now supply fixes every 2 s throughout each stop so a 15 s gap cannot reset the estimator.

- **Synthetic replay.** Rail traveled 720 m at 6 m/s without provider speed. One network reading changed from ±30 m to ±1,000 m and the next returned to ±30 m. Preview and recording each produced the same 20 speed estimates as the control. A separate initial ±1,000 m fix followed by a tighter ±30 m fix 10 m away counted 720 m of travel and excluded the position correction.
- **Departure.** Road held a 10 m offset for 120 or 600 s with no provider speed, then traveled 280 m at 1.4 m/s. Each run stayed in one segment and reported 1.4 m/s. A separate local sweep of 324 synthetic combinations varied mode, sampling interval (1, 2 or 4 s), dwell duration (60, 120 or 600 s), offset (0, 10 or 20 m), direction and accuracy. Preview and recorded point speeds agreed, with no speed during the stops and maximum speeds within 0.01 m/s of the inputs.
- **Handoff.** A strong GPS fix displaced by 5 km after 6 s left the network subscription active. The next network fix was accepted. A plausible GPS fix still took over and began a new segment. A separate check rejected a jump at 14.999 s and allowed reacquisition at the 15 s reference expiry.
- **Build and device.** Offline Debug assembly, JVM tests (103/103) and lint (0 errors, 21 existing warnings) passed. The OnePlus PLC110 (Android 16, API 36) passed 61/61 connected tests with no skips. The installed app and test APK SHA-256 prefixes matched `5c1fc4523992` and `5b913467e115` after the in-place update.
- **Thread evidence.** In PID `3317`, the Rail UI replay logged `motionatlas-acquisition` (TID `5386`), `motionatlas-processing` (TID `5390`) and `motionatlas-storage` (TID `5387`). The separate Room reopen test recorded SQLite writes on `motionatlas-storage` (TID `5427`). The new location cases used synthetic input. No new physical journey was recorded.
