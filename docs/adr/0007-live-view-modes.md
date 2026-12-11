# ADR 0007 · Live View Modes (Gauge, Data, Map)

**Status** Selected on 2026-12-08 by the project owner. Amends [ADR 0006](0006-ui-usability-revisions.md) for Live coordinate visibility in `Live · Data` while keeping `Live · Gauge` unchanged.

## Context

After comparing MotionAtlas with similar mobility trackers, the owner wanted Live to offer multiple presentation modes without losing the glanceable speedometer or cluttering the screen:

1. **Gauge** — the existing arc speedometer for quick visual reading.
2. **Data** — a numeric telemetry layout highlighting speed, direction of travel, GPS altitude, WGS84 coordinates, accuracy and longitudinal acceleration.
3. **Map** — a map-first live view showing current position, active recording trajectory segments and a floating telemetry card (speed, altitude, and recording distance/duration when active), omitting direction because map orientation provides spatial context.

Turn-by-turn **Navigation** was evaluated and deliberately excluded: it conflicts with the brief's non-navigation multimodal scope (Road, Rail, Air, Water), would require AMap Search/Route/Navi services excluded by [ADR 0005](0005-map-provider.md), and carries unnecessary risk before the December 12 Rail field trial.

## Decisions

- **Title dropdown switcher.** When the Live tab is active and no subpage is open, the `TopAppBar` title acts as a dropdown trigger (`Live · Gauge`, `Live · Data`, `Live · Map`). Keeping the switcher in the app bar preserves vertical height for the speedometer and live map. The selected view mode is stored locally in `live_selection` preferences with `Gauge` as default.
- **Data view telemetry and coordinates.** `Live · Data` presents a large digital speed card (with live pace for Walk and Run), direction of travel, GPS altitude with datum and WGS84 info toggle, GPS horizontal/speed accuracy, GNSS-derived longitudinal acceleration (`Δv / Δt` in `m/s²`), and WGS84 coordinates. Coordinates appear only in `Live · Data` when precise location is fresh and accepted, amending ADR 0006 so `Live · Gauge` stays free of raw coordinates. Acceleration is computed from continuous fixes (`0.5 s <= Δt < 5 s`, bounded by `±50 m/s²`) and becomes unavailable across gaps, pauses or stale fixes.
- **Bounded live trail in the processing worker.** `RecordingEngine` maintains an immutable, bounded `LiveTrailBuffer` (at most 1,024 WGS84 points) owned strictly by `motionatlas-processing`. Compaction preserves segment boundaries, the first point and the latest accepted fix so long Rail or Air journeys stay bounded in memory while keeping segment breaks intact. Preview mode draws no recorded trail and creates no journey.
- **Live map camera and overlay.** `LiveRouteMap` reuses the opt-in AMap 3D adapter and `RouteOnlyPreview` fallback. `AmapLiveBasemap` converts WGS84 coordinates off Main, draws the active trail and current-position puck independently without clearing the map on every fix, follows the user by default, pauses auto-follow when the user pans, and offers a bottom-right recenter button. The floating telemetry card sits at the top of the map so AMap's bottom-left attribution and scale bar remain unobstructed.

## Follow-up layout refinement (Center dock & compact Map)

After testing the initial Live view modes on the OnePlus PLC110 on 2026-12-08, the owner requested three layout improvements:

- **Five-slot bottom dock with dynamic icon controls.** Replaced the separate full-width `Start recording` bottom bar with a centered transport dock integrated directly into the bottom navigation bar (`Live`, `Atlas`, center control, `Journeys`, `Statistics`), always accessible across all four main tabs. Idle shows a single Play button (`▶`); active recording dynamically expands to Pause (`⏸`) + Stop (`⏹`); paused shows Resume (`▶`) + Stop (`⏹`), with Stop still opening the confirmation dialog. Under narrow widths or large fonts, tab labels collapse gracefully to icons while preserving accessibility descriptions.
- **Equal-height telemetry rows in `Live · Data`.** Both two-column telemetry rows (`Direction of travel` / `GPS altitude` and `Acceleration` / `GPS accuracy`) use `IntrinsicSize.Min` with `fillMaxHeight()` and a unified header height so sibling cards align cleanly regardless of info buttons or datum/accuracy subtitles.
- **Maximized `Live · Map` viewport, top-left vertical telemetry card and fullscreen mode for Live & Atlas.** Both `Live · Map` and `Atlas` expose a top-right fullscreen toggle (`map_enter_fullscreen` / `map_exit_fullscreen`) that hides the `TopAppBar`, `BottomDockBar` and surrounding controls edge-to-edge while respecting system status/navigation bar insets on overlays.
  - In `Live · Map`, the floating telemetry card is anchored at top-left as a narrow vertical stack (Speed above GPS altitude, plus Distance and Duration while recording, omitting direction), leaving the center/right map open and clear of the top-right fullscreen button. Fullscreen Live keeps only the top-left card, top-right exit button, bottom-center Play/Pause+Stop controls and bottom-right recenter button, and automatically exits fullscreen when a recording finishes so the saved summary is immediately visible.
  - In `Atlas`, fullscreen shows only the historical routes map and top-right exit button.
  - Default live map zoom is mode-aware: `15.5f` (~200 m scale bar on high-DPI phones) for Road, `14.5f` (~500 m) for Rail and Water, and `11.0f` (~5–10 km) for Air; user pinch-zoom and two-finger rotation preserve auto-follow, while intentional single-finger pan unlocks auto-follow with a bottom-right recenter button. While waiting indoors for a first live GPS lock, visual map centering may use Android `LocationManager`'s last-known/single coarse fix (never passed to `RecordingEngine`, metrics or Room). Both Live Map and Atlas expose a top-right North compass button driven by AMap's camera bearing that resets map rotation to North on tap without overlapping the top-left telemetry card or status bar.

## Consequences

All three Live modes share the same five-slot center-dock recording controls, session/GPS status badges, transport mode selection and single-owner multithreaded pipeline. Switching Live views or tabs never interrupts acquisition, processing or storage. Because `Live · Data` shows WGS84 coordinates and `Live · Map` shows geographic context, screenshots and demo recordings should still avoid filming private residences.

## Field-trial follow-up: Resident maps, monotonic timer anchor and tunnel position holding (2026-12-12)

Physical field testing on the OnePlus PLC110 uncovered three UI/lifecycle defects during active recording:

- **Resident AMap sessions (`ResidentMapPool`).** Switching from `Live · Map` to `Live · Gauge`, `Live · Data`, `Atlas`, `Journeys`, `Statistics` or `Settings` previously destroyed and recreated `TextureMapView`. `MotionAtlasApp` now owns an Activity-scoped `ResidentMapPool` (with a no-op stub in `routeOnly`). Once AMap consent is granted and the map finishes loading, both `Live · Map` and `Atlas` retain their `TextureMapView` sessions across all view and tab switches—calling `view.onPause()` when off-screen and `view.onResume()` on return—and pre-warm `Live · Map` once at app startup if another Live view is open first. Revoking AMap consent or destroying the Activity closes and destroys every resident session immediately.
- **Monotonic snapshot anchor for live duration.** `RecordingEngine` now attaches `capturedAtElapsedRealtimeNanos` (from the same monotonic clock read as `JourneyAccumulator.snapshot()`) to `RecordingSnapshot`. `LiveMapTelemetryCard` and `RecordingMetrics` compute running duration from that authoritative anchor instead of a composition-local `remember(snapshot)` timestamp, eliminating timer resets when switching tabs during recording or signal outages.
- **No snap-back on GPS loss.** When GNSS goes stale in tunnels or trains, `Live · Map` holds the puck and camera at the latest recorded point, active trail endpoint or last live fix rather than falling back to the trip-start `mapCenterFallback`. Cold-start coarse centering is used only before any live fix or trail point exists.
