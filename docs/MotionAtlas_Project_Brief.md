# MotionAtlas — Final Project Brief

> Status: initial product specification and research handoff, not a finalized architecture. Working name: MotionAtlas. Intended for a coding/research agent (Codex, Claude Code, or equivalent). Use English for repository documentation and the default application UI.

## 1. Agent mission and decision authority

Create a native Android project for a multithreaded multimodal mobility tracker. First inspect the workspace and available Android SDK/JDK/Gradle tooling, research current official documentation, evaluate architecture alternatives, and document decisions. Then scaffold a buildable project and implement incrementally. Do not assume this brief has already settled dependency versions, map provider, minimum SDK, or architecture details. Preserve existing files and Git history; do not overwrite an existing project or commit secrets. Do not claim tests, performance results or device capabilities that have not been observed.

The product requirements and course deliverables below are the constraints. Proposed implementation techniques are hypotheses to validate. Resolve low-risk reversible choices independently and document them; surface consequential trade-offs (map provider costs, coverage, licensing, permissions, data privacy, large scope changes) before locking them in. If the environment prevents building or device testing, report the exact blocker and distinguish verified from unverified work.

## 2. Product identity and objectives

- Working title: **MotionAtlas: A Multithreaded Multimodal Mobility Tracking System**.
- Platform: native Android, Kotlin preferred; physical Android phone is the primary deployment target.
- Product concept: a real-time speedometer and a long-term personal mobility atlas in one application.
- Audience: travelers, transportation enthusiasts, and users who want to understand their own mobility history.
- Value proposition: observe movement in real time, deliberately record journeys, review routes, and aggregate personal movement across road, rail, air and water transportation.
- Local-first by default; no account, backend, social features, navigation/routing, continuous surveillance, or automatic all-day logging in the initial release.
- Not a certified vehicle, aviation or marine navigation instrument. Measurements are informational estimates. Do not encourage interacting with the app while driving.

## 3. Course requirements (provided by student)

Final portfolio must be submitted together in one ZIP containing:

1. Demo video in MP4 or M4V, at least one minute, with a title page, the student's own voice and subtitles. Demonstrate the working app rather than merely reading a poster or slides. Do not put references in the video.
2. High-resolution poster in PDF, with selected references.
3. Detailed user manual in Word format, with full reference list.
4. Source code.

Explicit grading question: **Multithreaded: What task did you assign to each thread?** Other grading considerations include whether the video is interesting, innovative and informative and whether references are properly provided. A foreground service or coroutines alone do not prove multiple threads. Actual thread ownership, synchronization, measurements and observed execution must be documented.

### Reference examples supplied by the instructor

- `Poster Example.pptx`: one portrait slide, approximately 600 × 900 mm (2:3); Introduction, System Design, System Workflow, Key Features, Evaluation, Results, Conclusion and Future Work; real screenshots, workflow diagram, and reported SUS evaluation with 20 participants. Use this as a structural example, not as a mandate for the same dimensions, study design, technologies or sample size.
- `LightBreath User Guide.docx`: 26 pages including cover and contents, introduction, app overview, system/version/platform and permissions, account setup specific to that app, home screen, numbered module-by-module tutorials with screenshots, FAQ. The document contains 28 inline images. Adapt the instructional depth, not its unrelated account or health features.
- Do not copy example content, personal details, screenshots or reported results into this project. The examples do not establish an official poster size, manual page count or required participant count.

## 4. Transport taxonomy

A transport mode is user-selected, not inferred automatically in the MVP. Use stable IDs independent of UI labels.

| Category | Suggested subtypes | Dashboard emphasis | Suggested display units |
|---|---|---|---|
| Road | Walk, Run, Bicycle, Car, Bus, Other | Speed, distance, duration, optional pace | km/h or mph; min/km for walking/running |
| Rail | Metro, Tram, Conventional Train, High-Speed Rail, Other | Ground speed, max speed, distance, duration | km/h or mph |
| Air | Commercial Flight, General Aviation, Other | Ground speed, GNSS altitude, course, distance | km/h or knots; m or ft |
| Water | Ferry, Boat, Cruise, Other | Speed over ground, course, distance | knots, nautical miles |

Mode-dependent UI may alter gauge scale, displayed metrics and units. All modes share one processing pipeline and schema. Store distances in metres, speed in m/s and altitude in metres. Avoid implying GNSS altitude is pressure altitude, course is compass orientation, ground speed is airspeed, or water speed over ground is speed through water. Unknown measurements must remain unknown rather than zero.

MVP: one transport mode per recorded Journey; changing mode during recording is disallowed or requires explicit stop/save and restart. Allow metadata correction after completion. Optional future feature: a Trip groups multiple Journeys or transport legs (walk → rail → walk). Do not add this complexity until MVP is stable.

## 5. Functional scope and acceptance criteria

### P0 — Required for a complete MVP

| ID | Feature | Acceptance criteria |
|---|---|---|
| F01 | Live dashboard | User selects transport category/subtype; displays fresh speed, duration (during recording), location, quality state and available altitude/course; units are consistent; stale speed is visibly unavailable. |
| F02 | Live-only monitoring | Viewing speed does not silently create a journey; stop location requests when monitoring is no longer needed. |
| F03 | Journey recording | Start, pause, resume, stop/save; prevent duplicate sessions and illegal transitions; visible recording status; pause and resume create separate track segments. |
| F04 | Background recording | User starts recording from visible UI; location foreground service and notification show active tracking; supported devices continue tracking when app is backgrounded or screen locked, subject to OS restrictions. |
| F05 | Data processing | Dedicated concurrent acquisition, ordered processing and persistence roles; filter invalid samples; calculate distance and speed statistics consistently; report dropped samples or storage failures. |
| F06 | Journey history | Saved journeys survive app restart; list sorted by date; details show mode, start/end, distance, duration, speed summary and map; rename/edit notes and delete with confirmation. |
| F07 | Map / Atlas | Show a journey polyline and aggregate recorded journeys with mode-specific colours; filter by transport type; distinguish gaps from measured paths. At minimum use bounded/paged rendering. |
| F08 | Statistics | Total recorded distance, journey count and distance by mode; defined date range; exclude test data from personal totals by default. |
| F09 | Replay source | Deterministic synthetic or licensed fixture data runs through the same processing pipeline as live location, clearly labelled as simulation. At least one fixture per mode. |
| F10 | Reliability | Handle denied/revoked permission, unavailable location, empty history, invalid samples, offline map, interrupted recording, and failed writes with explicit user-facing states. |
| F11 | Thread diagnostics | Debug view or structured logs show real thread names/IDs, queue depth, processed and dropped counts and storage activity; no hardcoded fake metrics. |

### P1 — High-value enhancements after P0

- Live speed chart (bounded rolling window); speed and altitude charts in journey details.
- Interactive journey replay: scrub timeline, change playback speed, move marker, display corresponding recorded speed. Never interpolate across unobserved gaps as if measured. Distinguish visualization replay (read-only) from pipeline simulation (test input).
- GPX or CSV export via Android document picker; optional import only after validation and licensing review.
- Rich analytics: month/year/all-time, distance/time by mode, longest journey and calendar heatmap. Define which totals are estimates.
- Map styles, light/dark theme, unit preferences and optional full-screen gauge.
- Zoom-dependent trajectory simplification and background computation of historic aggregates.

### P2 — Deferred / future work

Automatic mode detection (sensor fusion/ML); adaptive sampling; multi-leg trips; visited cities/countries; GPX import if deferred; offline tile packages subject to licensing; 3D flight profile; cloud sync; wearable integration. Do not implement these at the expense of the core OS requirements.

## 6. User experience and interaction design

Four main tabs with a Settings entry:

| Screen | Content | Key interactions |
|---|---|---|
| Live | Large digital speed and optional arc gauge, mode selector, GPS status, small metric cards, live chart if implemented | Select mode, start/pause/resume/stop, show map, inspect signal |
| Atlas | Map-first view, mode legend, recorded routes, date/mode filters | Pan/zoom, select route, open detail |
| Journeys | Chronological history and empty state | Search/filter if feasible, open detail, edit, delete, export |
| Statistics | Summary cards and charts | Switch time window/mode, inspect breakdown |
| Journey Detail | Map, distance/time/speed, metadata, profiles | Replay if implemented, rename, export, delete |
| Settings | Units, theme, privacy, help, debug tools | Change units, clear data with confirmation, access diagnostics |

Visual direction: Material 3-inspired clean instrument dashboard; strong numerical hierarchy, restrained accents, consistent iconography. Proposed category colours: Road green, Rail blue, Air purple, Water amber; always pair colour with text/icon. Dark and light palettes must maintain readable contrast. The map must preserve required provider attribution. English default; keep user-facing strings in resources for future localization. Use realistic empty/loading/error states; no dummy statistics in normal mode.

Typical user workflow:

```mermaid
flowchart TD
 A[Launch app] --> B[Choose transport mode]
 B --> C[Grant location permission if needed]
 C --> D[Live monitoring]
 D --> E[Start recording]
 E --> F[Acquire and process location samples]
 F --> G[Update dashboard and store points]
 G --> H{User action}
 H -->|Pause| I[Pause and close track segment]
 I -->|Resume| F
 H -->|Continue| F
 H -->|Stop| J[Flush storage and finalize journey]
 J --> K[Journey details]
 K --> L[Atlas and statistics]
 C -->|Denied| M[Explain permission and offer retry]
```

## 7. Proposed architecture — research and validate before implementation

Prefer a modest layered architecture rather than unnecessary multi-module complexity. Use a single Gradle app module initially with clean package boundaries unless the agent demonstrates a reason for extra modules.

- UI: Jetpack Compose, Material 3, Navigation, ViewModels, immutable UI state (e.g. StateFlow).
- Domain: platform-neutral models, journey state machine, metrics, filters and interfaces. Unit-testable without a device where practical.
- Data: Android location adapter, replay adapter, Room/SQLite repository, settings persistence (e.g. DataStore), export.
- Tracking engine: service lifecycle, named worker execution, event queue, state ownership, persistence coordination.
- Map: provider adapter for map display; do not couple location collection or canonical storage to a map SDK.

```mermaid
flowchart TD
 GPS[Android GNSS location] --> ACQ[Location acquisition worker]
 REPLAY[Replay location source] --> ACQ
 ACQ --> Q[Bounded ordered event queue]
 UI[Main UI thread] --> CTRL[Session commands]
 CTRL --> Q
 Q --> PROC[Single-owner processing worker]
 PROC --> SNAP[Immutable UI snapshots]
 SNAP --> UI
 PROC --> WQ[Ordered persistence queue]
 WQ --> DBW[Storage worker]
 DBW --> DB[(Room SQLite)]
 DBW --> ACK[Write completion or failure]
 ACK --> PROC
 DB --> ANALYTICS[Background history and analytics]
 ANALYTICS --> UI
 SVC[Location foreground service] -. owns session lifecycle .-> ACQ
 SVC -. coordinates lifecycle .-> PROC
```

Candidate package layout (adapt to actual project):

```text
app/src/main/java/<namespace>/
  ui/{live,atlas,journeys,statistics,settings,components,theme}/
  domain/{model,metrics,tracking,repository}/
  tracking/{service,source,engine,concurrency,diagnostics}/
  data/{local,repository,preferences,export}/
  map/
app/src/test/
app/src/androidTest/
fixtures/
docs/{research,adr,evaluation,portfolio}/
```

### 7.1 Explicit multithreading contract

| Role | Responsibility | Candidate implementation |
|---|---|---|
| T0 Main | Compose rendering, UI interaction, enqueue control commands | Android main Looper |
| T1 Acquisition | Receive location callbacks; copy/normalize into immutable samples; enqueue without blocking UI or vendor callback threads | HandlerThread or dedicated callback Executor supported by selected API |
| T2 Processing | Consume ordered events; sole owner of session state, filtering, metrics, segmentation and immutable snapshot publication | Named single-thread Executor + bounded queue |
| T3 Storage | Ordered batch writes, transactions, finalization acknowledgements | Named single-thread persistence coordinator; verify Room's actual executor behaviour |
| T4 Analytics (optional) | History aggregation, export and map geometry computation | Bounded executor/dispatcher pool; report actual worker threads rather than assuming one fixed thread |

Thread roles are proposed, not a requirement to create exactly five threads. If alternatives are selected, preserve meaningful concurrent execution and observable thread identity. A Service is not automatically a separate thread; a coroutine is not automatically a dedicated thread; Room may execute database work on its own executors. Report these distinctions accurately.

Concurrency invariants:

- Single writer for mutable tracking/session state. Avoid sharing mutable Location objects across threads; use immutable sample/event types.
- Bounded queues, no unbounded accumulation, no busy waiting. Do not block the main thread on queue operations, database writes, worker joins or shutdown.
- Define queue capacity, overflow policy, accounting and recovery. Never silently drop control messages or storage events. If sample overload requires shedding, expose counts, create a gap where needed, and avoid presenting incomplete distances as exact.
- Serialize commands and samples with a defined ordering strategy. Ensure delayed callbacks from paused, stopped or previous sessions cannot mutate the active session (session/generation IDs, sequence or timestamp validation).
- Persistence ordering: create session before child points; on Stop stop accepting samples, drain accepted events, flush writes, wait asynchronously for commit acknowledgement, then publish Saved. A failure must not appear as a successful save.
- Explicit ownership, cancellation, graceful worker shutdown, bounded retry policy, and no callbacks to destroyed UI. Do not use a global lock over database/network operations.
- Use monotonic time for duration and ordering within a recording; wall-clock UTC for display/history. Document reboot/process restart boundaries.
- Debug counters should measure accepted, rejected, processed, queued, persisted and dropped samples with clear definitions. Include actual thread name and ID in logs; avoid logging precise user coordinates by default.

### 7.2 Session state machine

Suggested lifecycle: IDLE → STARTING → RECORDING ↔ PAUSED → STOPPING → SAVED (then IDLE). ERROR/INTERRUPTED states must be recoverable. GPS quality is an orthogonal state (acquiring, valid, weak, stale/lost, disabled), not the recording state. Define which commands are legal, how location callbacks are gated, whether paused acquisition continues for live speed, and how app restart reconciles incomplete sessions. Do not imply seamless continuation after force-stop or device reboot.

### 7.3 Background tracking and permissions

Research Android's actual location permission rules, approximate vs precise location, location foreground service types/permissions, notification requirements, restrictions on starting services from background, process death and battery optimization. Start recording from visible UI by default. Avoid requesting background location unless an explicitly selected use case requires it and current documentation confirms it. Implement a foreground notification with appropriate controls and clear active recording status. No automatic boot-time tracking. Verify behaviour on the actual phone, not solely emulator.

## 8. Location data and measurement definitions

LocationSource abstraction should support real and deterministic replay sources with the same immutable event contract. Prefer Android LocationManager/GNSS as baseline; research fused location alternatives, GMS dependency and availability in China. Do not obtain speed by scraping flight/train tracking services.

Proposed sample fields: source type, wall timestamp UTC, elapsed monotonic timestamp, sequence, latitude/longitude WGS84, nullable altitude/speed/course and accuracy fields, provider/quality flags. Validate finite coordinates, range, timestamp order, duplicates, accuracy and physically implausible jumps; tune thresholds through tests rather than arbitrary mode-specific cutoffs. Avoid discarding legitimate high-speed samples merely because a road threshold was used.

- Speed: prefer valid provider speed when available, retain accuracy and freshness; fallback to geodesic distance / positive monotonic time difference between suitable adjacent points. If insufficient information, show unavailable.
- Distance: sum geodesic distances between consecutive accepted points within a continuous segment; avoid jitter inflation at rest; do not bridge pauses or prolonged GNSS gaps. Report as measured/recorded distance, potentially an underestimate when coverage is lost.
- Duration: elapsed recording time excluding explicit pauses; define separately from observed/moving time. If reporting average speed, name denominator explicitly (e.g. observed-segment average = measured distance / observed segment time); avoid silently treating missing intervals as measured. Max speed derived from accepted valid samples; define whether raw or filtered.
- Smoothing: evaluate EMA, median filtering or no smoothing; preserve raw/accepted values for diagnostics where appropriate, and distinguish display filtering from statistical calculations. Record parameters and test response to acceleration/stationary noise.
- GPS stale handling: use monotonic age threshold; distinguish weak accuracy from no fresh sample. UI cannot keep showing a stale value as current. Start a new continuity segment after a gap. Air mode measures GNSS ground speed only; cabin/tunnel signal loss expected. Altitude datum must be researched and labelled if displayed.
- Sampling: begin with approximately 1 s requested interval for live recording, tune after measuring; Android may deliver at different rates. Optional mode-specific sampling and independent UI refresh rates. Stop unnecessary updates when idle. Never promise battery savings without measurement.
- Map rendering: WGS84 canonical coordinates; provider-specific coordinate conversion at adapter boundary only if required, with documented regional rules. Handle longitude wrap/antimeridian for air routes. Do not use rendering simplification to alter authoritative stored distances.

## 9. Data model and privacy

Suggested relational model, validate Room schema and migration strategy:

| Entity | Important fields |
|---|---|
| Journey | id, name, mode, subtype, source (live/simulation), status, start/end UTC, recorded duration, observed duration, distance, max speed, notes, data completeness flags |
| TrackPoint | id, journeyId FK, sequence, segmentId, UTC timestamp, elapsed monotonic timestamp, lat/lon, nullable altitude/speed/course, quality and accuracy, source flags |
| Segment (optional explicit table) | id, journeyId, reason for boundary, start/end timestamps |

Index journey/time and journey/sequence; enforce uniqueness where appropriate; use transactions for finalization and cascade deletion. Keep derived metrics reproducible and document schema/version. Settings do not need a relational table if DataStore suffices. One transport mode per journey is the MVP assumption. Separate simulated journeys from real data in UI and aggregates. If keeping rejected raw data for experiments, use opt-in fixtures or debug storage rather than indefinite sensitive collection.

Store journey data in app-private storage. Review Android backup rules for sensitive location history; do not promise data never leaves device if map SDK, backups or exports can transmit it. No analytics/telemetry by default. Verify map-provider privacy behaviour, network traffic disclosures and key restrictions. User can delete individual journeys and all history with confirmation; export only on explicit request. Avoid exposing home addresses in screenshots, demo datasets, logs or Git. Use synthetic routes or consented redacted traces. Do not commit keys, signing files, local.properties, private traces or personal exports.

## 10. Technical research work packages (before locking dependencies)

For each topic, record candidate options, current official sources, compatibility constraints, trade-offs, recommendation, fallback and unresolved questions. Pin compatible versions only after verifying them against actual tooling. Avoid relying solely on model recollection.

| Topic | Research questions / candidates |
|---|---|
| Android toolchain | Installed JDK, Gradle wrapper, AGP, Kotlin, Compose BOM, KSP/Room, compile/target/min SDK; choose a compatible stable matrix and document device OS. |
| Location | LocationManager vs Google Fused Location Provider vs map vendor positioning; callback threading, no-GMS operation, accuracy, speed and monotonic time APIs. |
| Map provider | AMap 3D vs Lite (previous project candidate), MapLibre Native with legally usable tile/style service, Google Maps if appropriate; compare China/global coverage, GMS dependency, registration, quotas/cost, SDK size, polylines, gestures, coordinate conversion, attribution, caching terms and airplane/offline behaviour. Do not assume MapLibre supplies free tiles. |
| UI and charts | Compose interoperability with map SDK, chart library vs Canvas, gauge performance and accessibility, licensing and maintenance. |
| Concurrency | HandlerThread/ExecutorService/BlockingQueue vs coroutine channels and explicit dispatcher/executor ownership; Room executor scheduling, cancellation, ordered stop and stress tests. |
| Foreground service | Version-dependent permissions, notification actions, lifecycle and process interruption; test supported versions. |
| Storage/export | Room batch transactions, indexing, migrations, GPX/CSV support, SAF and data deletion/backup policy. |
| Geospatial processing | Geodesic distance, stationary jitter, freshness, gap segmentation, antimeridian, optional simplification. |
| Evaluation | Android Studio Profiler, Perfetto/System Trace, frame timing, queue latency, controlled replay and reproducible test datasets. |

Starting sources to verify (not a completed bibliography):

- https://developer.android.com/reference/android/location/Location
- https://developer.android.com/reference/android/location/LocationManager
- https://developer.android.com/develop/sensors-and-location/location/permissions
- https://developer.android.com/develop/background-work/services/fgs/service-types
- https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- https://developer.android.com/training/data-storage/room
- https://developer.android.com/develop/ui/compose/architecture
- https://developer.android.com/build/releases/gradle-plugin
- https://kotlinlang.org/docs/coroutines-basics.html
- https://developer.android.com/reference/android/os/HandlerThread
- https://developer.android.com/reference/java/util/concurrent/BlockingQueue
- https://lbs.amap.com/
- https://maplibre.org/maplibre-native/
- https://developers.google.com/maps/documentation/android-sdk
- https://developer.android.com/studio/profile

Keep `docs/REFERENCES.md` with title, publisher, URL, access date, relevant API/claim and license where applicable. Cite external algorithms, assets, libraries, sample data and code according to course and license rules. Include selected citations in poster, complete list in manual, none in video. Verify links, don't invent citations or copy unlicensed code/assets.

## 11. Evaluation and test plan

Testing is a graded project asset. Create deterministic fixtures and expected outputs; use true physical device tests for location and lifecycle. Clearly mark simulated Air/Rail/Water if not field tested. Avoid claiming validation across all transportation types based on synthetic inputs alone.

| Test | Method and evidence |
|---|---|
| Metric correctness | Stationary, constant speed, acceleration, turns, invalid fixes, duplicate/out-of-order timestamps, pause/resume and GNSS gaps; assert known expected distance/speed/time with justified tolerances. |
| Concurrency correctness | Repeated start/stop, fast pause/resume, late callbacks, queue overload, injected slow/failing storage, concurrent history queries; assert no duplicate sessions, no silent data loss, no deadlock and correct finalization. |
| Background behaviour | Real device: lock screen, switch apps, return, permission revocation, location disable, process termination; record observations and recovery limitations. |
| Performance | Same deterministic input, multiple runs on same device; report input rate, accepted/dropped samples, processing latency p50/p95, queue high-water mark, persistence throughput and UI frame timing if measured. |
| Thread evidence | Log or trace actual names/IDs and overlapping execution of acquisition, processing and persistence; inspect UI main thread for blocking work. |
| Storage integrity | Saved sessions reopen correctly after restart; verify point counts, deletion, failed writes and recovery. |
| Map correctness | Polylines, gap segments, mode filters, coordinate alignment on real test route, no-network behaviour; antimeridian fixture. |
| Usability | Optional small peer walkthrough with consent; tasks: record, save, locate history, interpret stats. Report actual sample size and feedback only. SUS is optional, not a course requirement supplied by user. |

Optional comparative experiment: compare chosen concurrent pipeline with a controlled serial background-worker baseline under identical replay load; measure processing latency, queue backlog and responsiveness. Do not deliberately block real production UI or fabricate improvement percentages. Label stress rate as synthetic, not hardware GPS capability. Record device model/OS, build type, fixture size, sampling settings, run count and measurement method. Preserve raw measurement files and scripts with redacted locations.

Proposed acceptance targets (not measured results): clean build; all critical deterministic tests pass; no unexpected dropped points at normal replay rate; no main-thread database writes; a recorded walk survives backgrounding on the tested phone; completed journey visible in history, Atlas and statistics; saved state only after commit; diagnostics reflect actual concurrency. Establish numeric performance thresholds after baseline measurement rather than inventing results.

## 12. Milestones and implementation order

1. **Discovery / scaffold:** inspect workspace; verify toolchain; compare key dependencies and map providers; create buildable skeleton, navigation, README and research/ADR notes. Use a map placeholder only if explicitly labelled during development, not as a completed map feature.
2. **Core engine:** immutable models, fake source, state machine, named workers/queues, deterministic metrics tests, thread diagnostics. Demonstrate real concurrency without map dependency.
3. **Android integration:** permissions, actual location callbacks, service/notification, live screen, physical walk test.
4. **Persistence and history:** Room schema, ordered writes, session finalization, interrupted-session recovery, history/detail and deletion.
5. **Atlas and analytics:** selected map provider, segmented routes, filtering, aggregates, mode-aware UI; test real coordinate alignment.
6. **Polish and P1:** replay UI, charts, export in order of available time; accessibility and error states.
7. **Evaluation and portfolio:** tests, traces, measurements, screenshots, documentation, poster, video and final ZIP verification.

At each milestone run build and relevant tests, update documentation and record limitations. Keep the main branch buildable; do not start optional work while core regressions remain.

## 13. Repository and initial deliverables expected from agent

- `README.md`: project description, prerequisites, exact build/test/run steps, map key setup without secrets, architecture summary and limitations.
- `AGENTS.md`: concise durable instructions for coding agents (code style, build/test commands, scope, privacy, thread invariants). Keep this project brief separately in `docs/PROJECT_BRIEF.md`; do not turn the entire brief into always-loaded agent instructions.
- `docs/RESEARCH.md`: evidence-backed technology comparisons and SDK compatibility matrix.
- `docs/ARCHITECTURE.md`: selected architecture, component diagram, data model, thread responsibilities, command ordering, lifecycle and failure handling.
- `docs/adr/`: architecture decision records for map provider, location API, concurrency, storage and SDK matrix.
- `docs/TEST_PLAN.md`: scenarios, fixture provenance, expected metrics, real device test plan.
- `docs/REFERENCES.md`: source and license registry.
- `docs/evaluation/`: measurements, device/environment notes, traces or links, reproducible methodology.
- `docs/portfolio/`: poster outline, manual outline, video storyboard, screenshot inventory and submission checklist.
- A Gradle wrapper, source, resources, tests, synthetic fixtures, appropriate `.gitignore`, and configuration template. Build outputs and secrets excluded.

Initial task completion criteria: create or inspect the project without destructive changes; produce research/architecture documents and ADRs; scaffold a buildable Android app; run available build/tests; report chosen versions, unresolved dependencies, exact commands/results and next milestone. Do not attempt to finish every feature in one pass. If no Android SDK is available, document installation prerequisites and mark scaffold unverified.

## 14. Portfolio production plan

### Poster (PDF)

Use the supplied portrait poster as a structural reference; confirm size with instructor before export. Suggested section order: title/authors/course; introduction and objectives; system design; workflow; key features with 4–6 actual screenshots; **multithreading architecture and thread responsibility table**; evaluation method and measured results; limitations, conclusion, future work; selected references. Make architecture and results visually central. Export vector charts/text where possible and high-resolution raster screenshots. Verify readable labels at intended print size. No hypothetical results presented as measured.

### User manual (DOCX)

Suggested structure, adapting the supplied detailed screenshot-led manual:

1. Cover (MotionAtlas, actual version, author/course/date), table of contents.
2. Introduction, intended users, safety/measurement limitations.
3. System overview: supported Android version, installation, configuration and permissions; explain why each permission is needed and what happens if denied.
4. Getting started: first launch, live monitoring, transport selection, first recording.
5. Module guide: Live, each transport dashboard, recording controls, Atlas, Journey history/detail, Statistics, Settings; optional export/replay only if implemented.
6. Background recording and notification; interrupted-session and weak/no GPS handling.
7. Privacy, data storage, export/delete, network/map limitations.
8. Troubleshooting and FAQ (no GPS, map unavailable, permission denied, screen locked, unexpected termination, no data).
9. Technical appendix: system workflow, actual thread responsibilities, synchronization, data model, test summary and limitations.
10. Complete references and third-party acknowledgements.

For each implemented module include purpose, prerequisites, numbered steps, actual screenshots with captions, expected outcome, edge cases. Use exact labels from release UI; no invented features. Update page numbers and TOC before submitting.

### Demo video (MP4/M4V)

Target approximately 2–3 minutes, not a required duration beyond one minute. Suggested storyboard: 0:00–0:10 title; 0:10–0:35 real walk/live dashboard; 0:35–1:00 recording/background/save; 1:00–1:30 Atlas and journey details; 1:30–1:50 clearly labelled replay for other modes; 1:50–2:20 actual thread diagnostics and a concise explanation of producer-consumer design; 2:20–2:40 results/limitations/conclusion. Use student's own recorded narration and matching subtitles. No bibliography in video. Use safe recorded screen footage; do not film while operating vehicles.

### Packaging

```text
MotionAtlas_Final_Project.zip
  MotionAtlas_Demo.mp4
  MotionAtlas_Poster.pdf
  MotionAtlas_User_Manual.docx
  MotionAtlas_Source/
```

Source directory includes build instructions, wrapper, project source, tests, references and non-sensitive fixtures. Optional APK only if instructor allows. Inspect archive after creation; verify video playback/audio/subtitles, PDF readability, Word TOC/images and clean-source build prerequisites. Exclude generated Gradle caches, secrets, private location data and irrelevant files.

## 15. Open decisions for research

Working name/package ID; target Android device/version; min/target/compile SDK and toolchain versions; final map vendor and geographic coverage; location API and provider settings; exact thread/executor ownership and queue semantics; signal thresholds/metric definitions; UI/chart libraries; data retention/backup strategy; final P1 scope and project deadline; poster dimensions and any additional instructor criteria. Treat these as unresolved unless confirmed by the student or evidence. Document all choices and rationale.

## 16. First instruction to the coding agent

Read this brief completely. Inspect the current directory and available development environment. Start with the technical research packages in Section 10 and document findings with current official sources. Recommend a coherent minimal architecture that satisfies the explicit multithreading rubric, prioritizes native Android and real-device verification, and supports Road/Rail/Air/Water without duplicated tracking engines. Record architecture decisions, scaffold the project, and run the available build/test commands. Start with a deterministic replay-driven tracking engine and a minimal navigable UI, then proceed to true location integration. Report what was created, decisions taken, sources consulted, verification results, blockers and the next milestone. Do not fabricate evaluation data, credentials or device test results.
