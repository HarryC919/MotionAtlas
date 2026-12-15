# MotionAtlas

MotionAtlas is a native Android app for recording road, rail, air and water journeys. Track speed and distance in real time, revisit routes and explore your travel history on your device. No account is required.

[Download APK](https://github.com/HarryC919/MotionAtlas/releases) · [4K demo](docs/demo/README.md) · [Poster PDF](docs/demo/MotionAtlas_Poster.pdf) · [User guide](docs/demo/MotionAtlas_User_Guide.docx) · [Changelog](CHANGELOG.md) · [Roadmap](#roadmap) · [Privacy notice](PRIVACY.md) · [Contact](#contact)

## Install on Android

On an ARM device running Android 10 or later, open [GitHub Releases](https://github.com/HarryC919/MotionAtlas/releases) and download the signed APK under **Assets**. Choose the file named `MotionAtlas-v<version>.apk` for the release you want. Open the file on your device and follow the Android installation prompts.

**Switching from a Debug build?** The signed release uses a different certificate. Export any journeys you want to keep before uninstalling the Debug build. Uninstalling removes local history, and MotionAtlas cannot import exported tracks back into the app.

## Explore MotionAtlas

- **Live** shows current readings and lets you start, pause, resume and save a journey.
- **Atlas** displays recorded routes with an optional AMap basemap.
- **Journeys** lets you review tracks, edit names, notes and places, and export GPX or CSV files.
- **Statistics** shows travel highlights, passport stamps, personal records and a calendar. Select a record or a day to revisit a journey.

Journey history stays in app-private storage. Android may use an online service to look up start and end places even when AMap is off. See the [privacy notice](PRIVACY.md) for location use, map requests, exports and deletion.

### Share a statistics poster (v1.1.0)

Choose a travel mode and date range in **Statistics**, then tap **Share statistics** beside Settings. Review the poster before exporting it. Travel Passport shows lifetime stamps even when filters are active. **Include Travel Calendar** is off by default because the dots reveal which days you travelled.

Choose **Save Image** to keep a PNG in `Pictures/MotionAtlas` or **Share** to select a compatible app in the Android Sharesheet. The [poster privacy notice](PRIVACY.md#sharing-a-statistics-poster) explains what the image includes.

## Roadmap

These ideas have no scheduled release date.

- [ ] Attach photos to journey notes.
- [ ] Generate monthly and yearly travel summaries.
- [ ] Import journeys from GPX files.
- [ ] Back up and restore journey history.
- [ ] Offer the interface in more languages.
- [ ] Bring MotionAtlas to iOS.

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

In **Live**, choose a mode and subtype, grant precise location and tap **Start recording**. Pause and resume from the app or the recording notification. **Stop and save** opens a confirmation from either place. After the save finishes, tap **View journey** to open its details. Approximate location can provide a preview when the platform network provider is available.

In **Journeys**, filter by mode or date and tap **Show older journeys** when more results are available. Open a saved or interrupted recording to view its summary and track. Choose **Edit details** to update its name and notes. **Delete journey** asks for confirmation. **Settings → Delete all journeys** clears saved and interrupted live recordings after confirmation while recording is idle. **Statistics** shows measured distance, journey count, recorded time and longest distance for all dates, the past 7 days, the past 30 days or this calendar year.

In the Debug build, open **Settings → Replay a journey** and select a mode. The screen runs the checked-in synthetic route and displays its measured summary, worker thread IDs and queue counts. The Debug Room database retains the route and its summary. Reopen the replay screen to see the latest simulations under **Replay history**. [Replay evidence](docs/evaluation/README.md)

## Location, maps and credentials

Live recording and deterministic replay use distinct acquisition, processing and storage workers and ordered Room transactions on a dedicated writer. The OnePlus PLC110 passed a screen-locked GPS walk and journey readback. [Architecture](docs/ARCHITECTURE.md), [Walk verification](docs/evaluation/README.md#screen-locked-road-walk)

Atlas shows recent recorded routes by mode and date. Tap a route on the map or in its list to open the journey details. Interrupted routes retain their label. The map draws a simplified display trace for longer journeys. Recorded points and measurements remain in private storage. [Map provider ADR](docs/adr/0005-map-provider.md)

### Enable the AMap basemap

1. Download the official all-in-one Android SDK containing full 3D Map 11.3.300 and place it at `local-sdk/AMap_Android_SDK_All.zip`. To use a copy elsewhere, pass `-PamapSdkZip=/absolute/path/to/AMap_Android_SDK_All.zip` to Gradle. [AMap SDK downloads](https://lbs.amap.com/api/android-sdk/download)
2. Add `AMAP_API_KEY=<your Android SDK key>` to the repository-root `.env`. Bind the key to `com.android.motionatlas` and the SHA-1 of the APK's signing certificate. Run `./gradlew :app:signingReport` to find the debug SHA-1. [AMap key binding](https://lbs.amap.com/faq/android/map-sdk/create-project/43260)
3. Rebuild on an ARM Android device, open **Atlas**, choose **Use AMap** and review the privacy disclosure. To switch back to the route-only view, turn off **AMap basemap** in **Settings → Map**. Routes also display without a basemap while it loads or is unavailable.

The project builds with route-only display when the SDK ZIP or key is absent. Build without the SDK archive for x86 and x86_64 emulators. Both the local ZIP and `.env` are ignored by Git. An APK built with the key contains it in its packaged manifest.

## Development references

- [Product and course brief](docs/PROJECT_BRIEF.md)
- [Research and SDK compatibility](docs/RESEARCH.md)
- [Architecture decision records](docs/adr/)
- [Test plan and fixtures](docs/TEST_PLAN.md)
- [Implementation sequence](docs/IMPLEMENTATION_SEQUENCE.md)
- [Technical sources and licenses](docs/REFERENCES.md)
- [Evaluation protocol](docs/evaluation/README.md) and [submission checklist](docs/portfolio/README.md#submission-checklist)

## AI assistance

AI models used in this project include GPT-6.3-Astra, Gemini-4-Neon & Kimi-K3.1-Pro.

## Contact

For bug reports and feature requests, [open a GitHub issue](https://github.com/HarryC919/MotionAtlas/issues/new). For direct questions or privacy concerns, [email the maintainer](mailto:henghao2004@outlook.com). Keep coordinates, route files and identifying screenshots out of public issues.

## Release versioning

MotionAtlas uses three numbers in its Android `versionName`. Each example starts from `1.2.3`.

| Change | When to use it | Next version |
| --- | --- | --- |
| Major | Refactoring, changes to the underlying architecture or core engine, or a major UI redesign | `2.0.0` |
| Minor | New or enhanced features and small UI changes | `1.3.0` |
| Patch | Bug fixes | `1.2.4` |

For a release with several changes, use the highest applicable level and reset all numbers to its right to zero. Documentation-only changes leave both `versionName` and `versionCode` unchanged.

For each release, increment `versionCode` by one in [the app build file](app/build.gradle.kts), update the [changelog](CHANGELOG.md) and tag the release commit as `vMAJOR.MINOR.PATCH`. Use the same tag for the GitHub release and name the signed APK `MotionAtlas-vMAJOR.MINOR.PATCH.apk`.

## Version control

MotionAtlas has its own Git repository. Public release of the project repository is planned after course grading. Keep local SDK configuration, credentials, signing files, instructor examples and identifiable field data out of version control. Use the synthetic fixtures and redacted evaluation records for shared evidence.
