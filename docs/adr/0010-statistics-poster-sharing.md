# ADR 0010 · Local Statistics poster sharing

**Status** Implemented on 2026-12-13. See the [Statistics design](../STATS-design.md#6-statistics-poster-sharing).

## Decision

Add a **Share statistics** action to the Statistics top app bar, placed immediately to the left of **Settings**. Tapping it captures a frozen, privacy-sanitized `StatisticsPosterSnapshot` from the active Statistics selection (filters, totals, highlights, lifetime passport status, personal records, units, appearance and visible calendar month). The snapshot strips `JourneyEntity` references so journey IDs, custom names, notes, start/end places and coordinates cannot reach the poster pipeline.

Render the poster off the main thread (`Dispatchers.Default`) through a dedicated standalone Android `Canvas` renderer (`StatisticsPosterRenderer`) at a fixed **1080 px** width with adaptive height bounded by `MAX_POSTER_HEIGHT_PX` (4096 px). Reuse the app's existing `LightColorScheme`/`DarkColorScheme`, `routeColor`, `journeySceneSpec` vector paths, shared Statistics summary/highlight/record logic and display-unit formatters. Display the exact generated `Bitmap` inside the Poster Preview subpage so the preview, saved image and shared image are pixel-identical and never rely on screen capture.

Keep **Include Travel Calendar** off by default in the preview. Preserve the frozen snapshot and toggle state across Activity recreation through a compact `Bundle` `Saver` without placing bitmaps in saved instance state or reloading completed calendar data. If the calendar has not loaded yet, read the selected month in the background. When the calendar is requested, block export until the read succeeds or the user turns it off. Save images to `Pictures/MotionAtlas` via Android `MediaStore` (`IS_PENDING`, minSdk 29) without adding external storage permissions, and share images via `FileProvider` over a dedicated `cache/shared_posters/` directory using `Intent.ACTION_SEND`, `ClipData` and `FLAG_GRANT_READ_URI_PERMISSION` through the Android Sharesheet, with automatic cleanup of stale temporary files.

## Consequences

No new Gradle dependencies, runtime storage permissions, network services or third-party social SDKs are introduced. Recording workers, acquisition queues, Room schema and tracking persistence remain unchanged. Because the poster uses a dedicated `Canvas` layout rather than capturing a Compose hierarchy, future changes to `StatisticsScreen` visuals should keep shared tokens (`journeySceneSpec`, `routeColor`, `ColorScheme`, and summary/highlight/record helpers) synchronized so live UI and exported posters stay aligned.
