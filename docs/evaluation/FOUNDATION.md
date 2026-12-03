# Foundation Verification

Run on December 1, 2026, using the MotionAtlas workspace and a temporary local emulator.

## Environment

- Apple Silicon macOS 27.2.1, Android Studio 2026.2, Microsoft OpenJDK 25.0.5.1 on the CLI and Android Studio JBR 25.0.4.1 available locally.
- Gradle 9.6.0 wrapper, AGP 9.5.3, Android SDK 37.0 revision 2, Build Tools 36.0.0, ADB 37.0.1 and Emulator 37.2.13.0.
- ADB initially listed no physical target. A disposable Pixel 7-profile AVD ran Android 17/API 37 with the installed Google Play arm64-v8a system image, revision 7. This validated the application shell and test tooling on that OS.
- The SDK had Platform Tools and the emulator image but no configured AVD or standalone command-line tools. The temporary AVD was created with Android Studio's bundled AVD Manager classes.

## Commands and results

```sh
./gradlew --offline --version
ANDROID_SERIAL=emulator-5560 ./gradlew --offline --console=plain clean :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest :app:connectedDebugAndroidTest
./gradlew --offline --console=plain :app:assembleRelease
```

- Gradle reported launcher JDK 25.0.5.1 and daemon criteria Java 25. Clean debug and instrumentation APK builds passed. The unsigned release build passed.
- JVM tests passed 1/1. This is the template smoke test for the host test harness.
- Emulator tests passed 4/4. They checked the app ID, selection of every tab, system Back from Settings and restoration of the selected tab after Activity recreation.
- Debug lint completed with zero errors and 12 warnings in the offline run. It skipped the inherited Lifecycle library's `UnsafeLifecycleWhenUsage` and `RepeatOnLifecycleWrongUsage` checks because that lint registry used an incompatible Kotlin API. Other warnings covered version updates, a redundant manifest label and unused template colors. Recheck the Lifecycle test/lint stack when adding lifecycle-aware collection.
- ADB installed the debug APK and reported `Status: ok` when launching `com.android.motionatlas/.MainActivity`. The Live screen rendered with four tabs and Settings.
- AAPT verified compile/target API 37, min API 29, the launcher activity and disabled backup. The packaged manifest requested only the app-specific AndroidX dynamic receiver signature permission. It declared neither location nor Internet permission.
- Independent equatorial-arc calculations matched the four synthetic fixture oracles for point counts, segments, duration, distance and max speed within the documented tolerances.

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. The release APK is at `app/build/outputs/apk/release/app-release-unsigned.apk`. Debug lint and test reports remain under `app/build/reports/`.

## Setup findings

The sandbox initially prevented Gradle's wrapper cache lock and ADB's local listener. The authorized host-side commands resolved these constraints. The first offline Gradle build lacked the AGP-specific AAPT2 artifact. The first offline connected test lacked Unified Test Platform artifacts. Standard online runs through the configured repositories populated the caches. The clean verification above ran offline.

With the original Espresso 3.5.1 test dependency, the three Compose tests failed during setup at reflective `InputManager.getInstance()`. Pinning Espresso 3.7.0 confirmed that the tests reached the original template and failed on missing tabs. An automated scroll action stalled in the first run of the new navigation. The final tab test uses Compose accessibility actions, while the Settings and recreation cases still exercise taps. [AndroidX Test release notes](https://developer.android.com/jetpack/androidx/releases/test#espresso_370)

Gradle packaged `libandroidx.graphics.path.so` without stripping symbols and emitted a third-party Protobuf warning on Java 25 during instrumentation. The observed builds and tests completed successfully.

## Pending validation

- Identify the intended physical phone and Android version. Exercise the Android 10 floor and available newer permission/service branches.
- Implement the replay pipeline and measure actual worker execution. The fixture oracles cover planned behavior and have no production tracking execution yet.
- Qualify Room/KSP, physical GNSS and screen-locked recording, recovery and selected map provider integration.
- The parent course Git repository ignores this directory and no independent Git metadata was present during verification. Current files exist in the local project tree.
