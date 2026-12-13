# MotionAtlas · Statistics

**Implemented design · 13 December 2026**

The selected scope includes dynamic illustrations, Your Highlights, Travel Passport, Personal Records, Travel Calendar and poster sharing. This document extends the [original Statistics design](UI-design.md#statistics) to allow the calendar and new summaries. See [ADR 0009](adr/0009-personal-statistics.md) for the data and navigation decisions. The wireframe uses illustrative precision. The Android screen follows the shared measurement formatters.

## Page layout

Keep the Statistics title, Share and Settings actions, shared filters and five-slot recording dock. Use one scrolling column. Put the distance and a personal observation on the first screen. Keep the remaining sections in this order so the user can move from a summary to a specific journey.

```text
Statistics                              Share   ⚙
[ All modes          ▾ ]  [ All dates          ▾ ]

┌───────────────────────────────────────────────┐
│ Measured distance                 mountains   │
│ 70.92 km                            + train   │
│ 7 journeys                                    │
└───────────────────────────────────────────────┘
[ Total time   1h 47m ] [ Longest trip  47.57 km ]
ⓘ GPS coverage was incomplete on 3 journeys.

Your Highlights
You took more trips by road (4), while rail
accounted for 54.30 km of your 70.92 km.

Travel Passport                     2 of 4 modes
     Road        Rail         Air        Water
    Earned      Earned       Locked      Locked

Personal Records
Longest journey      Rail        47.57 km       ›
Top speed            Rail        303.4 km/h     ›
Longest recording    Rail        19m 31s        ›

Travel Calendar
‹                 December 2026                 ›
        [ weekday labels and month grid ]
[ Dec 12 · 4 journeys · 65.36 km               › ]

By transport mode
Road        4 journeys · 58m             16.62 km
━━━━━━━━━━━
Rail        3 journeys · 49m             54.30 km
━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

Live       Atlas        ▶      Journeys     Statistics
```

The wireframe illustrates layout and English copy only. The drawing labels stand for artwork. All values in the app come from local history.

## Shared rules

- Keep **All modes**, **Road**, **Rail**, **Air** and **Water** with **All dates**, **Past 7 days**, **Past 30 days** and **This year**. Use the existing `JourneyPeriod.window` and filter by journey start in the half-open UTC interval. Resolve one time and local zone per refresh.
- Include only saved live journeys. Exclude open, interrupted and simulated journeys. Count a saved journey even when distance is unavailable. Keep the [existing measurement and coverage rules](ARCHITECTURE.md) and show the incomplete GPS count directly below the metrics. Never convert missing readings to zero or bridge gaps.
- Apply both filters to every section except the lifetime passport. Label that scope **All time · All modes** whenever filters are active. Calendar browsing affects only the calendar.
- Preserve the existing summary, **Total time**, **Longest journey** and **By transport mode**. The summary gives the longest distance at a glance. The record row identifies the journey and opens it. Show mode rows only for All modes, in Road, Rail, Air, Water order, with bars relative to the largest measured mode distance.
- Compare unrounded SI values. Reuse the current Statistics distance formatter, common unit selection, duration labels and subtype speed preferences. Use the same distance unit throughout a comparison.

## 1. Dynamic illustrations

Use the right side of the tonal distance panel for a small landscape. The left side always has priority for the full number, unit and journey count.

| Mode | Silhouette | Landscape |
| --- | --- | --- |
| Road | Car on a winding road | Layered hills and low sun |
| Rail | Train crossing a viaduct | Mountain ridges |
| Air | Climbing aircraft | Clouds and a curved horizon |
| Water | Boat and wake | Coastline and waves |

For a single mode, show its scene. For All modes, use the mode with the greatest positive measured distance. Use a neutral horizon for a tie or no positive distance. Change the scene when the selection or saved totals change. Use daylight in light mode and moonlight in dark mode. Keep the artwork static, decorative and independent of maps, real coordinates and network access.

Use the existing theme colors, 16 dp page margins, 12 dp gaps and 20 dp hero padding. Limit the scene to the trailing 48% of the panel. Shrink or hide it before text overlaps. Stack metrics when labels need more room.

## 2. Your Highlights

Show one short, locally generated observation. Use plain English and emphasize mode names with weight and their route colors. Choose the first applicable case.

| Selection | Copy example or behavior |
| --- | --- |
| Different unique leaders for count and measured distance | “You took more trips by road (4), while rail accounted for 54.30 km of your 70.92 km.” |
| One mode leads both measures across multiple modes | “Rail led with 6 of 8 journeys and 82.40 km recorded.” |
| One mode with several journeys and a measured longest trip | “Your longest road trip covered 11.06 km of the 16.62 km recorded.” |
| First saved journey | “You recorded your first rail journey.” Use only when lifetime history confirms it. |
| Ties, sparse data or missing measurements | Use a supported count or time observation. Hide the section if it would only repeat the summary. |

Only compare distance leaders when every represented mode has a usable distance and the maximum is positive. Avoid claims about preferences or unrecorded travel. Use resource strings and plurals for each case.

## 3. Travel Passport

Display four original stamp designs in a single row, wrapping to two columns when needed. Give each stamp an outlined travel emblem, a mode name and an **Earned** or **Locked** label. Use the matching scene silhouette inside a perforated border. Earned stamps use the mode color and a check mark. Locked stamps use a neutral outline and lock icon.

- A mode earns its stamp on its first saved live journey, even if GPS coverage was incomplete. The counter shows distinct earned modes out of four.
- Tap an earned stamp to see its earliest remaining journey date, lifetime count and **View first journey**. A locked stamp explains how to earn it, for example “Save a water journey to earn this stamp.”
- Derive stamps from remaining history. Deleting the earliest journey advances the date to the next one. Deleting the last journey for a mode locks its stamp again. No permanent achievement log is needed.

## 4. Personal Records

Show three compact rows with an outlined icon, record label, winning mode, value and chevron. Use **In this selection** as supporting text when filtered.

| Record | Winner |
| --- | --- |
| Longest journey | Greatest non-null measured distance with positive observed duration |
| Top speed | Greatest finite, non-negative stored maximum speed, formatted for the winning subtype |
| Longest recording | Greatest recorded duration, excluding paused time |

For equal values, select the earliest start, then the stable journey ID. The same journey can win multiple rows. For an unavailable metric, show **Unavailable** without a chevron or tap action. Never estimate a record from missing data.

Open the existing journey detail on tap. Back restores Statistics, filters, scroll position and calendar month. Refresh after edits or deletion. If the record disappears before opening, show the existing unavailable state and allow Back.

## 5. Travel Calendar

Use a seven-column month grid with localized weekday order and previous/next month controls. Start on the month of the latest matching journey. Distinguish today with an outline and the selected date with a filled circle.

- Assign each journey once to its local start date, including overnight trips. Intersect local day boundaries with the active period. Rolling windows can include partial days. Use local calendar boundaries across daylight-saving changes.
- Mark active dates with one, two or three dots for **1**, **2** or **3+ journeys**. Include a visible legend and announce the exact date and count to screen readers. Leave inactive dates unmarked. Disable dates outside the period and future dates.
- Initially select the latest active day in the displayed month. Tapping a day updates the summary beneath the grid. Show the date, exact count and measured distance. An empty day shows zero journeys and zero distance without a detail link. A month with no entries selects the latest eligible date and keeps its navigation controls.
- Tap a populated summary to open a sheet listing the matching journeys with time, mode and distance. Selecting a journey opens detail. Back returns to the same day and list. Keep the global filters unchanged.
- Limit browsing to the earliest eligible month through the current month. On filter changes, reset to the latest matching date. Preserve the visible month and valid selection across recreation.

## 6. Statistics Poster Sharing

Add a **Share statistics** icon button to the Statistics top app bar immediately to the left of **Settings** (disabled while statistics are loading or failed to load). See [ADR 0010](adr/0010-statistics-poster-sharing.md) for the rendering, privacy and sharing architecture.

- Tapping **Share statistics** freezes an immutable, privacy-sanitized snapshot of the active Statistics view (current mode and date-range filters, appearance theme, distance and per-subtype speed units, totals, highlights, passport status, records, mode breakdown and visible calendar month).
- The **Share statistics** preview subpage renders a dedicated **1080 px** wide vertical PNG poster off the main thread rather than capturing the screen. It strips status bars, navigation bars, filter dropdowns, chevrons and tap targets, and adds a top MotionAtlas brand header, active filter pills, static `JourneyScene` artwork and a bottom **Recorded with MotionAtlas** footer.
- **Include Travel Calendar** is off by default. If the selected month has not loaded, the preview fetches it once in the background. With the calendar enabled, Save Image and Share stay disabled until the month loads and the updated poster is ready. After a failed read, turn the calendar off to export without it or turn it back on to retry.
- **Save Image** writes the PNG to `Pictures/MotionAtlas` via MediaStore without extra storage permissions. **Share** writes a temporary PNG to `cache/shared_posters/` and opens the Android Sharesheet via `FileProvider` with temporary read permission for any image-capable app. **Cancel** or Back returns to Statistics with filters intact.
- The poster omits exact coordinates, route maps, start/end places, custom journey names, notes and EXIF/GPS metadata.

## States and implementation boundaries

- Keep loading and failure with **Retry** separate from successful empty results. With zero journeys, retain the illustration, zero summary, lifetime passport, inactive zero records and calendar. Replace highlights with **Go Live** or **Clear filters**. Show zero mode rows for an empty All modes selection. If journeys exist but lack measurements, retain **Unavailable**. An empty calendar month alone does not replace the page.
- Follow the [existing theme and accessibility guidance](UI-design.md). Keep the light teal and dark blue palettes, readable text at large font scales, labeled actions and 48 dp touch targets. At narrow widths, let the seven-day grid scroll horizontally if necessary. Provide full date labels for assistive technology.
- Use [background history reads](ARCHITECTURE.md) and immutable UI state. Reuse mode totals for the hero and highlights. Add bounded queries for lifetime stamp facts, record winners, visible-month counts and a paged day list. Do not load full tracks or rely on the recent journey list limit. Discard stale results when filters, month or history revision change.
- Keep recording, storage writes, map consent, schema and SI measurements unchanged. Keep all UI copy in Android resources. No new permission, external service or user profile is required.

## Design review checklist

- [ ] Check both appearances, all four scenes, a neutral scene, long distances and large text.
- [ ] Compare All modes with a single mode, tied records, missing distance, valid zero distance and incomplete coverage.
- [ ] Verify lifetime stamps under filters and after deleting the first or last journey of a mode.
- [ ] Check overnight trips, rolling-window boundaries, month navigation and empty dates.
- [ ] Open a record and a calendar journey, then return to the same Statistics context.
