# Evaluation Protocol

The [foundation record](FOUNDATION.md) covers toolchain and scaffold verification. The replay runs below cover measurement and worker execution. Field tests will measure live GNSS, background recording and device performance.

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
