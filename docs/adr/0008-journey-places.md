# ADR 0008 · Journey Start and End Places

**Status** Implemented on 2026-12-11. Extends [ADR 0004](0004-storage.md) with schema version 3 while keeping location acquisition, storage and metrics independent of the AMap SDK.

## Context

Users want each recorded journey to capture the administrative affiliation of its start and end points — such as `Kunshan, Jiangsu, China` or `Los Angeles, CA, US` — automatically when recording starts and ends, and to be able to view and edit those places in journey history.

## Decision

- **Schema version 3 (`startPlace`, `endPlace`).** `JourneyEntity` adds nullable `startPlace` and `endPlace` text columns migrated automatically from version 2. Existing journeys and track points are preserved with `null` places.
- **Administrative formatting without street addresses.** Pure-Kotlin `formatPlaceLabel` in `domain/` formats reverse-geocoded administrative fields as concise `City, State/Province, Country` labels (abbreviating US states and country to e.g. `Los Angeles, CA, US`, normalizing China county-level cities and provinces to e.g. `Kunshan, Jiangsu, China`, and deduplicating municipalities and city-states such as `Shanghai, China` or `Singapore`). Street numbers and exact coordinates are never written to place labels or routine logs.
- **Platform `Geocoder` off the tracking pipeline.** `AndroidPlaceResolver` uses Android's built-in `android.location.Geocoder` (async `GeocodeListener` on API 33+, `Dispatchers.IO` with an 8-second timeout on API 29–32) so tracking and storage remain independent of the AMap SDK and work in both `amap` and `routeOnly` builds. Unavailable or offline lookups return `null` without blocking recording or failing save.
- **Start-of-trip and end-of-trip capture without blocking workers.** `RecordingSnapshot` exposes immutable `firstPoint` (set once on the first accepted fix and preserved across Pause/Resume). `LiveRecording` resolves `startPlace` asynchronously on `Dispatchers.IO` as soon as `firstPoint` arrives (capturing the origin while network signal may still be available before a flight or tunnel). After `RecordingEngine` commits `SAVED` or `INTERRUPTED` on `motionatlas-storage`, `LiveRecording` reads the authoritative first and last track coordinates from Room, resolves any missing start/end places outside `historyAccess` (reusing `startPlace` when the endpoints are within 100 m), and persists them via `fillMissingLivePlaces` (`COALESCE` on closed `LIVE` rows only). `EditJourneyDialog` syncs late-arriving detected places into untouched fields and tracks per-field place edits, so saving only a journey name or notes never erases or cancels automatic place resolution. Settings > About discloses that start and end coordinates may be sent to Android's platform geocoder even when AMap is disabled.
- **History display, editing and export.** Journeys, Atlas route rows, Journey detail and the Live finished-journey card display the route places (`Start → End`, collapsed to one label when both match). `EditJourneyDialog` allows editing `Start location` and `End location` alongside `Name` and `Notes`, and offers **Detect from GPS** for any journey with recorded points so offline or pre-upgrade journeys can also be populated on demand. GPX 1.1 exports include start and end places in `<metadata><desc>` when present.

## Consequences

- `motionatlas-acquisition`, `motionatlas-processing` and `motionatlas-storage` perform zero network or geocoding work; queue bounds, generation checks and commit-before-Saved semantics are unchanged.
- On devices or regions where the platform `Geocoder` is unavailable, offline, or returns localized names, automatic lookup degrades gracefully to `null` (or the platform-returned script) and the user remains in full control via **Edit details**.
