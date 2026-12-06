# ADR 0006 · Usability Revisions After User Review

**Status** Selected on 2026-12-06 by the project owner, who asked for every issue raised in a user-perspective review to be fixed. It amends parts of the [UI design](../UI-design.md) and [ADR 0005](0005-map-provider.md). See the [verification record](../evaluation/README.md#usability-revisions).

## Context

A review written from a daily commuter's point of view found problems that the approved UI design either did not cover or deliberately excluded. The most serious were long trips shown in metres ("300000 m"), history quietly capped at 50 journeys and 8 Atlas routes, readings vanishing on pause, no route from a saved recording to its detail, an unguarded Stop, and recording controls that could scroll out of reach.

## Decisions

- **Distance units follow the speed unit.** km/h and m/s show metres and kilometres, mph shows feet and miles, kn shows metres and nautical miles. Precision falls as the value grows (1.24, 12.4, 124, 1,240). This adds no new preference, so the design's "no distance-unit preference" constraint still holds. Statistics uses the user's unit when every included subtype agrees and kilometres otherwise. Stored values remain metres.
- **History is complete.** Journeys loads 50 rows at a time with a **Show older journeys** action and the same mode and date filters as Atlas and Statistics. Atlas draws up to 40 routes (previously 8) at the same 256-point sampling bound, and its limit message suggests narrowing the filters.
- **Stop asks first.** In-app Stop opens a confirmation that offers **Keep recording**. The notification's Stop action opens Live and shows the same confirmation instead of stopping directly, so a stray lock-screen tap cannot end a journey. Pause and Resume remain one-tap actions. This replaces the design's "no new confirmation step".
- **Paused readings come from the preview listener.** The engine still releases its GPS subscription on pause, and paused time and distance are still not recorded. While paused, `LiveRecording` re-enables the visible preview, the same listener used before recording starts. Live keeps showing speed, GPS quality, course and altitude, with a note that nothing is counted. The engine's session state, queues, generation checks and storage ordering are unchanged.
- **Finished sessions link to the journey.** `LiveRecordingState` keeps the finished journey's ID. Live shows a saved or interrupted summary with **View journey** and **Done**.
- **Journey detail is an app-level subpage.** It opens over the tab that requested it (Live, Atlas or Journeys), hides bottom navigation and returns there on Back. This removes the double header and the jump from Atlas to the Journeys tab.
- **Live shows no coordinates.** Precise and approximate coordinates are no longer displayed, which keeps positions out of screenshots and the demo video. Course and altitude use plain labels. The altitude datum explanation sits behind an info button.
- **Settings gains working rows.** Map (the AMap opt-in, moved off the map footer), Permissions (opens Android app settings) and About (version, local-storage statement and measurement disclaimer). No placeholder rows were added.

## Follow-up after visual review

The owner checked the revised UI on the phone and asked for four further changes on the same day.

- **One row of transport modes.** The wrapping chips put Water on a second line at ordinary widths. Live now shows four equal tiles with the icon above the label. Only a font scale too large for the label falls back to a 2 × 2 grid.
- **Half-scale label at its tick.** The gauge's half-scale value sat in a row under the arc, far from the top tick it describes. All three scale labels are now drawn beside their ticks.
- **A gear for Settings.** The previous icon read as a sun. It is now an eight-tooth gear in the same outlined family.
- **Appearance preference.** Settings › Display offers System, Light and Dark, with System as the default. This replaces the design's "no theme preference" constraint. The choice is stored locally, applied through `MotionAtlasTheme`, exposed to UI code as `LocalDarkTheme`, and also sets the status and navigation bar icon contrast.

After that, the owner asked for two more changes:

- **Carbon dark appearance.** The dark scheme had a green cast in its background and surfaces, and its teal accent read as green. Dark now uses neutral carbon greys (`#121212` background, `#161616` surfaces) with blue (`#78A9FF`) as the accent for primary actions, selection and gauge progress. Light is unchanged. Success stays green and warning stays amber because those colors carry meaning. Transport route colors are unchanged. Text and badge pairs measure at least 6.4:1 contrast.
- **One status line.** On Live, the session badge (such as "Ready to record") and the GPS-quality badge now sit side by side. They wrap to two lines only when large text cannot fit.

## Consequences

The Live screen pins its controls above the navigation bar, so scrolling content and actions no longer compete. The notification shows elapsed time and distance and is rebuilt only when that text changes, not on every fix. Course-of-travel wording continues to avoid any compass or heading claim. Altitude remains labeled as GPS altitude above the WGS84 ellipsoid.

Reopening the preview listener during pause briefly overlaps it with the engine listener on resume. Both are independent `LocationManager` listeners, and the engine's generation check still discards any stale callbacks.
