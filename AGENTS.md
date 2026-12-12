# MotionAtlas

MotionAtlas is a DKU COMPSCI 306 final project for measuring and recording Road, Rail, Air and Water journeys on Android.

- Read [the brief](docs/PROJECT_BRIEF.md), [architecture](docs/ARCHITECTURE.md) and [implementation sequence](docs/IMPLEMENTATION_SEQUENCE.md) before changing behavior. Record consequential choices in [ADRs](docs/adr/).
- Use Kotlin, Compose, Material 3 and one Android app module. Keep code comments, documentation and default UI in English. Put UI strings in resources.
- Prioritize replay-driven engine tests, durable trajectory recording and a physical-device walk before map integration or optional features.
- Keep immutable fixes and snapshots across threads. The processing worker owns session state. Preserve bounded queues with reserved control capacity, generation checks and ordered database writes. Publish Saved only after the final commit.
- Keep location, storage and metrics independent of the map SDK. Keep canonical points in WGS84 and measurements in SI units. Treat missing readings as unavailable and retain segment breaks.
- Start recording from visible UI and use the location foreground service design. Preview creates no journey. Treat process death and reboot as interruption.
- Keep credentials, keystores, local configuration and identifiable traces outside version control. Use synthetic or consented redacted data and keep exact locations out of routine logs.
- Run `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` and `./gradlew :app:connectedDebugAndroidTest` when a target is available. Record results and actual thread evidence in [evaluation](docs/evaluation/README.md).
- Package the video, poster PDF, Word manual and source together in one ZIP. Use the [portfolio checklist](docs/portfolio/README.md).
- For a fresh installation of the app or its test package on the real test phone, ask the owner to complete the security scan and confirm that installation has finished before testing. For an in-place update, verify successful installation and proceed directly to device testing.
- If `adb devices -l` fails to detect a connected physical test phone with USB debugging enabled (for example after repeated USB disconnects leave the ADB daemon stale), restart ADB (`adb kill-server`, `adb start-server`, `adb devices -l`, using `$HOME/Library/Android/sdk/platform-tools/adb` if needed) before reporting the device disconnected.
