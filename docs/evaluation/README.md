# Evaluation Protocol

The [foundation record](FOUNDATION.md) covers toolchain and scaffold verification. No live trajectory, thread overlap, battery or frame timing data has been measured yet.

## Initial repository baseline

On December 3, 2026, `./gradlew --offline --console=plain --rerun-tasks :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` executed 52 actionable tasks successfully. The debug APK built, the JVM smoke test passed, and lint reported zero errors and 12 warnings. ADB detected zero connected targets for this run.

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
