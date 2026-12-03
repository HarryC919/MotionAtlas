# MotionAtlas

MotionAtlas is a native Android course project for live movement measurements and a local history of recorded journeys across road, rail, air and water. The current Debug app provides a navigable Compose shell and a synthetic replay screen.

## Prerequisites

- Android Studio with support for Android Gradle Plugin 9.5.3.
- JDK 25 for the wrapper's daemon criteria. The workspace run used OpenJDK 25.0.5.1.
- Android SDK Platform 37.0 (Android 17), Build Tools 36.0.0 and Platform Tools.
- Android 10 or newer for installation. Use a physical Android phone for GNSS and background-recording evaluation. An emulator can run the scaffold and UI tests.

Open the `MotionAtlas/` directory in Android Studio and sync. Let Studio set the SDK path, or copy `local.properties.example` to `local.properties` and set `sdk.dir`. Alternatively, set `ANDROID_HOME` to an installed SDK. The first build needs the configured Gradle and Maven repositories. [Compatibility matrix](docs/RESEARCH.md#compatibility-matrix)

## Build, test and run

```sh
./gradlew --version
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest
```

Connect a USB-debugging-enabled phone or boot an Android emulator. Run the `app` configuration from Android Studio, or use the following commands with `adb` from SDK Platform Tools.

```sh
adb devices -l
./gradlew :app:installDebug
adb shell am start -n com.android.motionatlas/.MainActivity
./gradlew :app:connectedDebugAndroidTest
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Build observations, test counts and device scope are recorded separately. [Foundation verification](docs/evaluation/FOUNDATION.md)

In the Debug build, open **Settings → Replay a journey** and select a mode. The screen runs the checked-in synthetic route and displays its measured summary, worker thread IDs and queue counts. This run uses in-memory storage. [Replay evidence](docs/evaluation/README.md#threaded-replay)

## Location, maps and credentials

The proposed pipeline uses platform GNSS and deterministic replay, a single owner for tracking state, and ordered Room transactions on a dedicated writer. Acquisition, processing and storage will be measured on distinct workers. Atlas will use the full AMap 3D Map SDK for the demonstration in mainland China. Keep the map key in ignored local configuration. [Architecture](docs/ARCHITECTURE.md), [Map provider ADR](docs/adr/0005-map-provider.md)

## Development references

- [Product and course brief](docs/PROJECT_BRIEF.md)
- [Research and SDK compatibility](docs/RESEARCH.md)
- [Architecture decision records](docs/adr/)
- [Test plan and fixtures](docs/TEST_PLAN.md)
- [Implementation sequence](docs/IMPLEMENTATION_SEQUENCE.md)
- [Technical sources and licenses](docs/REFERENCES.md)
- [Evaluation protocol](docs/evaluation/README.md) and [course portfolio plan](docs/portfolio/README.md)

## Version control

MotionAtlas has its own Git repository. Public release of the project repository is planned after course grading. Keep local SDK configuration, credentials, signing files, instructor examples and identifiable field data out of version control. Use the synthetic fixtures and redacted evaluation records for shared evidence.
