# ADR 0001 · SDK and Build Matrix

**Status** Adopted for the scaffold on 2026-12-01.

## Decision

Keep one `app` module, namespace and application ID `com.android.motionatlas`, Gradle 9.6.0, AGP 9.5.3, Java 25 as the daemon runtime, built-in Kotlin and Compose compiler plugin 2.2.10, and Compose BOM 2026.02.01. Keep the template's Java 11 compilation settings, min SDK 29, and compile/target SDK 37 with Build Tools 36.0.0. Pin Espresso 3.7.0 in the test configuration because the 3.5.1 runner failed on Android 17. [Compatibility rationale](../RESEARCH.md#android-toolchain), [Verification results](../evaluation/FOUNDATION.md)

## Primary course device

The project owner selected the RhythmStep test phone on 2026-12-03. The Verified devices table in `RhythmStep/docs/debugging-log.md` records a OnePlus PLC110 running Android 16 (API 36), firmware `PLC110_16.0.10.500(CN01)`, on November 26 and 27, 2026. Record the actual OS build and MotionAtlas results for each run on that phone. [Physical-device test plan](../TEST_PLAN.md#physical-device-and-android-versions)

## Alternatives and consequences

A lower compile/target SDK could suit a different SDK installation or release policy. The documented AGP matrix and local builds support SDK 37. Lowering min SDK could reach more devices at the cost of more compatibility paths and testing. Validate the API 29 floor separately from the primary phone. A separate Kotlin Android plugin adds duplication with AGP's built-in Kotlin.

Keep Room/KSP, a navigation framework and map SDKs out of the scaffold. Recheck coordinated compatibility when each is needed. Confirm application ID ownership before any public distribution and before registering release map keys.
