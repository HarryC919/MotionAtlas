# MotionAtlas Implementation Sequence

The foundation reuses the native Compose starter and adds navigation, fixtures and engineering documentation. The next milestones implement [the architecture](ARCHITECTURE.md) in vertical slices. Each slice should pass the relevant checks in the [test plan](TEST_PLAN.md).

## Course dates

- **Before December 12, 2026.** Complete all planned functionality, UI work and their verification. Prepare a build that can select Rail, record with the screen locked, save the journey and reopen it from history on the OnePlus PLC110.
- **December 12, 2026.** Run the [Rail field trial](TEST_PLAN.md#rail-field-trial) on the OnePlus PLC110 in mainland China.
- **After the Rail field trial.** Record the demo and finish the poster, Word manual and other submission files using the verified build and field results.
- **December 17, 2026.** Submit the demo video, poster PDF, Word manual and source in one ZIP. Use the [portfolio plan and checklist](portfolio/README.md).

## 1. Foundation

- Keep the wrapper, version catalog, application ID and single app module. Add a resource-backed shell in `ui/` with Live, Atlas, Journeys, Statistics and Settings.
- Exercise tab selection, Settings navigation and saved UI state with Compose instrumentation. Verify the build, JVM test harness, lint and Android test APK.
- Record the SDK and provider decisions, introduce synthetic fixtures and document the physical device acceptance criteria.

## 2. Replay-driven engine

The [threaded replay milestone](evaluation/README.md#threaded-replay) passed on the host and Android 17 emulator on December 3, 2026.

- Add immutable `LocationSample`, stable mode IDs, an injected monotonic clock and a `LocationSource` that sends samples with the subscription generation. Use the [baseline fixtures](../fixtures/replay_baseline.json) and a fake store through the same event contract that live recording will use.
- Implement the state machine and pure metric accumulator in `domain/`, plus the named acquisition, processing and storage workers in `tracking/`. Wire a simple debug replay entry and immutable UI snapshots. Label every simulated journey.
- Assert expected fixture totals, stale and invalid fixes, generation fencing, ordered Stop and queue saturation. Run replay with a deliberately slow store and record actual thread IDs and queue high-water marks.

## 3. Durable recording and live location

The [Room-backed replay milestone](evaluation/README.md#room-backed-replay) and [screen-locked Road walk](evaluation/README.md#screen-locked-road-walk) passed on the OnePlus PLC110 on December 4, 2026. The live walk retained fixes while the screen was off and reopened from Journeys after a process restart.

- Verify Room/KSP with a minimal database compile and Android test. Implement versioned schema, ordered batch transactions, finalization and interrupted-session recovery in `data/`. Verify rollback, reopen, cascade deletion and commit-before-Saved on the real SQLite path.
- Integrate `LocationManager`, precise/coarse permission states and a user-started location foreground service with notification controls. Record a walk with the screen locked, return to the app, save and reopen the journey on the target phone.
- Persisted history and detail support bounded point reads, name and notes editing, and confirmed single or bulk deletion. Interrupted journeys remain identified in live history. Debug simulation history uses a separate store.

## 4. Atlas and statistics

- The [full AMap 3D Map SDK](adr/0005-map-provider.md) is integrated. Atlas and journey details display segmented paths, with bounded reads, filters and a route-only fallback. The [map verification record](evaluation/README.md#atlas-and-amap) covers OnePlus tile loading and emulator network-loss behavior.
- Statistics show date-range and mode aggregates over saved live records. Coverage and history verification are recorded in [evaluation](evaluation/README.md#journey-management-and-statistics), and the completed [December 12 Rail and Road field trials](evaluation/README.md#december-12-physical-field-trials-rail-and-road) provide physical-device Metro, High-Speed Rail and Car evidence on the OnePlus PLC110.

## 5. Evaluation and submission

- Measure the replay baseline and background behavior using the [evaluation protocol](evaluation/README.md). Capture anonymized evidence from the release candidate.
- Build the [course portfolio](portfolio/README.md) from working functionality and measured results. Revisit P1 only after the P0 criteria and a clean source build pass.
