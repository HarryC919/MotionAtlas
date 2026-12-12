# MotionAtlas UI Design

## Status and decisions

This is the implementation design for the UI refinement of the existing Android app. The primary usage scenario is real-device operation: quick outdoor reading, clear recording state, and reachable controls. Course demonstration and screenshots remain important, but do not override usability.

The user has selected **Approach A: Precision Journey Instrument**. The per-subtype speed-gauge ranges and overflow behavior in this document have also been reviewed and approved. The user subsequently requested and confirmed **an independent speed-unit preference for every transport subtype**, selectable from km/h, m/s, mph (mi/h), and kn. After a user-perspective review, the owner asked for every finding to be fixed. [ADR 0006](adr/0006-ui-usability-revisions.md) records those changes, and they take precedence over conflicting lines below.

## Intent

MotionAtlas combines a live movement instrument with a local-first personal mobility atlas. The interface should make the current speed, recording state, and primary action understandable at a glance, then make saved routes and aggregates easy to inspect without pretending that missing measurements are available.

The design refines presentation and interaction layout only. It preserves the existing acquisition, processing, persistence, map-provider, privacy, and recovery behavior.

## Goals

- Establish one recognizable, restrained Material 3 visual system across all destinations.
- Make Live readable at a glance, with large tabular numerals, a subtype-aware gauge, and explicit recording and GPS states.
- Put the four primary destinations in a thumb-reachable bottom navigation bar.
- Give maps, journey history, journey details, and statistics clear information hierarchy rather than undifferentiated stacks of text.
- Provide consistent loading, empty, error, disabled, pending, interrupted, and unavailable states.
- Preserve readable contrast, meaningful non-color labels, accessible touch targets, font scaling, and light/dark appearances.
- Let every transport subtype independently display speed in km/h, m/s, mph, or kn, persisted locally and applied consistently.
- Keep the design practical for course screenshots and demonstration without adding decorative motion or dashboard clutter.

## Non-goals and anti-goals

- No accounts, backend, cloud sync, automatic mode detection, all-day logging, or new recording behavior.
- No new export, journey-replay visualization, distance-unit preference, or settings controls that do not have working implementations. (An Appearance preference was added later; see ADR 0006.)
- No replacement of AMap or the route-only renderer, and no coupling of UI gauge values to domain validation.
- No chart, font, icon-pack, or animation dependency is required for this refinement.
- No speed-limit, safety, legal, airspeed, or navigation claim is implied by a gauge range.
- No decorative gradients, glass effects, autoplay entrances, oversized marketing headlines, or a generic grid of identical cards.
- Unknown or stale measurements must never appear as zero.

## Constraints

- Native Android, one app module, Kotlin, Jetpack Compose, and Material 3.
- Default UI and repository documentation remain in English; all user-facing copy is resource-backed.
- Canonical data and calculations remain in SI units. Speed-unit preferences and display conversion stay outside the tracking engine and database.
- Each of the 18 existing subtype IDs has its own locally persisted display-unit preference. Defaults preserve current behavior: Water subtypes use kn and all other subtypes use km/h.
- Transport mode and subtype remain stable IDs and remain fixed while a journey is active. Changing a display unit is safe during recording and does not alter the session.
- Preview never creates a journey. Start, pause, resume, stop/save, pending commands, and terminal outcomes keep their current semantics.
- AMap consent, attribution, offline behavior, and route-only fallback remain visible and usable.
- Existing history filters, editing, deletion, statistics definitions, and debug replay remain available.
- Local vector assets or small in-code `ImageVector` definitions are preferred. Do not assume an icon library is present without checking the resolved dependencies.

## Approaches considered

### A. Precision Journey Instrument — selected

A quiet cool-neutral surface, deep-teal primary actions, a large numeric speed display with a semicircular gauge, bottom navigation, compact status indicators, and disciplined metric panels. Transport colors remain attached to categories, routes, and statistics rather than decorating every control.

This gives the best outdoor scanability and one-handed operation while still producing distinctive screenshots. It requires reorganizing every screen but does not change the tracking or data architecture.

### B. Moving Atlas

A deep-indigo measurement panel and cartographic framing would give the app a stronger brand block and a more presentation-led appearance. It was not selected because the large colored area is less restrained for frequent real-device use.

### C. Native Lightweight Refinement

The existing scrollable top tabs and vertical layouts would remain, with improved typography, spacing, and components. This has the lowest implementation and regression cost, but weaker reachability and a smaller improvement to information hierarchy, so it was not selected.

## Design principles

1. **The reading leads.** Speed is the largest Live element; units and supporting measurements remain subordinate.
2. **Session and signal are different.** Recording state and GPS quality are adjacent but separate indicators, matching the domain model.
3. **Color has a job.** Teal identifies primary actions and selection. Transport colors identify categories and data series. Semantic colors identify status. None is the sole carrier of meaning.
4. **Familiar controls, precise details.** Use standard Material buttons, dropdowns, dialogs, navigation, and scrolling. Spend visual identity on the gauge, typography, and measured spacing.
5. **States are designed content.** Empty screens explain the next action; errors say what failed and offer the available recovery; unavailable data stays unavailable.

## Visual system

### Core palette

Light appearance:

| Token | Value | Use |
|---|---|---|
| Instrument background | `#F5F8F7` | Main app background |
| Instrument surface | `#FFFFFF` | Cards, navigation, and raised panels |
| Deep teal | `#145C66` | Primary action, selected navigation, gauge progress |
| Primary text | `#142422` | Headings and important readings |
| Secondary text | `#5C6B68` | Supporting labels and metadata |
| Quiet outline | `#DCE5E2` | Dividers, gauge track, and card boundaries |

Dark appearance (revised in ADR 0006: neutral carbon greys with a blue accent, replacing the green-tinted teal set):

| Token | Value | Use |
|---|---|---|
| Carbon background | `#121212` | Main app background |
| Carbon surface | `#161616` | Cards, navigation, and panels; containers step up through `#1A1A1A`–`#333333` |
| Accent blue | `#78A9FF` | Primary action, selected navigation, gauge progress |
| Primary text | `#F4F4F4` | Headings and important readings |
| Secondary text | `#C6C6C6` | Supporting labels and metadata |
| Quiet outline | `#393939` | Dividers and boundaries |

Use Material color roles rather than scattering literal colors through screens. Disable wallpaper-driven dynamic color by default so the selected identity and transport colors remain stable. Follow the system light/dark setting by default. Settings › Appearance can override it with Light or Dark (ADR 0006); UI code reads the app-level dark flag rather than the device setting, and system bar icons follow the same choice.

### Transport colors

Keep the existing light-appearance route identities and pair them with text and an icon or pattern:

| Mode | Light | Dark adaptation |
|---|---|---|
| Road | `#16804B` | `#69D79A` |
| Rail | `#2868D5` | `#8FB5FF` |
| Air | `#8B4BCD` | `#D2A4FF` |
| Water | `#BC6B05` | `#F0B45F` |

The gauge itself uses the primary color (teal in light, blue in dark), not the transport color. Water amber is not used for small text on white where contrast would be insufficient. Errors use the Material error role; warning and success states always include wording and an icon or shape in addition to color.

### Typography

Use the existing system sans family; do not add a display font. Numeric styles use tabular figures where supported.

| Role | Suggested style |
|---|---|
| Live speed | 64 sp, semibold, tight line height, tabular figures |
| Screen title | 28 sp, semibold |
| Section title | 20 sp, semibold |
| Card title | 16 sp, medium |
| Body | 16 sp / 24 sp line height |
| Supporting body | 14 sp / 20 sp line height |
| Metric value | 22–24 sp, medium, tabular figures |
| Label and unit | 12–14 sp, medium |

The speed unit is a separate line below the number. Air uses “Ground speed”; Water uses “Speed over ground.” The unit text reflects the selected subtype preference. Do not place display typography in buttons or routine labels. Layouts must tolerate system font scaling without clipping or fixed-height text containers.

### Spacing, shape, and icons

- Use a 4 dp base rhythm with 8, 12, 16, 20, 24, and 32 dp steps.
- Default screen horizontal padding is 20 dp; compact map and filter regions may use 16 dp.
- Interactive targets are at least 48 dp, including icon buttons, chips, dropdowns, and list actions.
- Metric and content surfaces use 16 dp corners; maps may use 20 dp; buttons and selected navigation indicators use the Material full/pill family.
- Prefer tonal separation and thin outlines over identical shadows on every card.
- Use one consistent outlined icon family for Live, Atlas, Journeys, Statistics, Settings, Back, transport modes, status, and empty states. Local vector paths are sufficient.
- Left-align content and numbers. Center only the speed reading and its gauge.

### Motion

- Gauge and selection changes may use a short 150–200 ms response animation.
- Pause, resume, save, and error feedback animate only the affected state or control.
- No page-load choreography, pulsing GPS indicator, looping gauge animation, or motion that delays recording controls.
- Respect disabled/reduced system animation settings. A static gauge must remain fully understandable.

## App shell and navigation

- Replace the scrollable top tab row with a Material 3 bottom `NavigationBar` containing **Live, Atlas, Journeys, Statistics**, each with an icon and label.
- The main top app bar shows the current destination title. Settings is a labeled icon action with an accessible content description.
- Preserve the selected tab and each tab's saved state across recreation using the existing state-holder approach.
- Settings is a subpage with a Back navigation action and no bottom navigation. System Back returns to the previously selected tab.
- Journey detail is a Journeys subpage with its own Back action. System Back returns to the journey list without losing the selected tab.
- Respect status-bar, navigation-bar, and display-cutout insets. Bottom navigation must not cover recording controls or scrollable content.
- The existing notification intent continues to open Live.

## Live screen

### Hierarchy

1. Current destination and Settings.
2. Transport category selector and subtype selector.
3. Separate session and GPS-quality status indicators, side by side on one line (wrapping only when large text cannot fit).
4. Semicircular speed gauge, large numeric reading, unit, and measurement label.
5. Distance and duration, then average speed (or pace for Walk and Run) and top speed, during an occupied session.
6. Direction of travel and GPS altitude, with explicit unavailable treatment when absent. Coordinates are not displayed.
7. Point/segment or diagnostic counts as quiet supporting text.
8. Contextual permission, provider, notification, storage, and save feedback, including a saved/interrupted summary with **View journey**.
9. Recording controls pinned above bottom navigation, with the reason Start is unavailable shown directly above it.

### Transport selection

- Show Road, Rail, Air, and Water as four equal tiles on one row, each with its icon above its label.
- Place the subtype in a full-width Material exposed dropdown below the category selector.
- Idle selection behaves as it does now. During an occupied session, show the selected mode and subtype as a fixed summary rather than allowing edits.
- Only when a large font scale leaves a tile too narrow for its label do the choices fall back to a 2 × 2 grid; they never split three-and-one or shrink their text or touch targets.

### Speed gauge

- Use a Compose `Canvas` semicircular arc with a quiet track, teal progress, rounded caps, and quartile tick marks.
- Label only the zero, half-scale, and full-scale values to avoid clutter. Each sits beside its tick: zero and full scale under the arc ends, half scale just inside the arc under the top tick. The large numeric reading remains the authoritative display.
- The gauge is display-only. It does not change sampling, filtering, the domain `400 m/s` sanity bound, stored values, or statistics.
- Each approved maximum defines a fixed physical range. Convert both the measurement and the maximum from m/s into the selected display unit; changing units never changes the underlying range or progress fraction.
- Calculate progress in the UI as `speedMetersPerSecond / approvedMaximumMetersPerSecond`, clamped to `0..1` for drawing only. Equivalent conversion in display units is acceptable when it preserves the same fraction.
- Use the exact conversion definitions 1 km/h = 0.277777… m/s, 1 mph = 0.44704 m/s, and 1 kn = 1852/3600 m/s. For example, Car remains exactly the same 240 km/h range when shown as approximately 66.7 m/s, 149.1 mph, or 129.6 kn.
- Format scale labels with at most one decimal and remove trailing zeros. Keep the current numeric speed precision unless a value needs shorter formatting to fit; never round the stored measurement.
- When the actual value exceeds the scale, keep the actual numeric reading visible in the selected unit, pin the arc to 100%, and show a small resource-backed **Above scale** caption.
- When speed is unknown, stale, rejected, disabled, or otherwise unavailable, show an em dash with the existing explanatory status and an empty track. Do not draw a zero reading.
- Switching an idle subtype updates the scale immediately. An active journey retains its fixed subtype and scale.
- Implement scale selection and clamping as pure UI helpers so every subtype and boundary can be unit-tested.

### Approved subtype scales

These are presentation choices, not operational or certified limits. The table defines each range in its default unit: Water values are knots and all other values are kilometres per hour. These defaults do not restrict the user's per-subtype unit choice.

| Mode | Subtype ID and label | Gauge maximum |
|---|---|---:|
| Road | `walk` — Walk | 12 km/h |
| Road | `run` — Run | 24 km/h |
| Road | `bicycle` — Bicycle | 60 km/h |
| Road | `car` — Car | 240 km/h |
| Road | `bus` — Bus | 140 km/h |
| Road | `other` — Other | 200 km/h |
| Rail | `high_speed_rail` — High-speed rail | 400 km/h |
| Rail | `conventional_rail` — Conventional train | 200 km/h |
| Rail | `metro` — Metro | 120 km/h |
| Rail | `tram` — Tram | 100 km/h |
| Rail | `other` — Other | 240 km/h |
| Air | `commercial_flight` — Commercial flight | 1,200 km/h |
| Air | `general_aviation` — General aviation | 400 km/h |
| Air | `other` — Other | 1,200 km/h |
| Water | `ferry` — Ferry | 40 kn |
| Water | `boat` — Boat | 60 kn |
| Water | `cruise` — Cruise | 30 kn |
| Water | `other` — Other | 60 kn |

The builder may choose the internal representation, provided it is keyed by stable mode/subtype IDs and the approved displayed maxima remain exact. An unknown future subtype falls back to that mode's `other` scale; an entirely unknown mode uses a generic 240 km/h display scale without rejecting the measurement.

### Metrics and status

- Distance and duration use two equally weighted metric panels. Preserve the existing recorded-duration and measured-distance definitions.
- Course and GNSS altitude form a quieter secondary row. Keep the WGS84 ellipsoid explanation for altitude available without crowding the primary reading.
- Point/segment counts and dropped-fix counts are supporting metadata, not primary metrics.
- GPS good, acquiring, weak, stale, rejected, approximate, disabled, and permission-denied states use concise text plus a status icon or dot.
- Starting, recording, paused, stopping/saving, saved, interrupted, and error states remain visually distinct from GPS quality.

### Controls and recovery

- Idle: one full-width filled **Start recording** button. It remains disabled when precise location or the provider is unavailable.
- Recording: outlined **Pause** and filled **Stop and save** actions side by side where space permits.
- Paused: **Resume** becomes the primary action; **Stop and save** remains available.
- Starting, stopping, and pending commands expose busy/disabled states and prevent duplicate submission as they do now.
- On short or font-scaled screens, controls stack rather than clip. If controls are pinned above bottom navigation, scrolling content receives equivalent bottom padding.
- Permission, provider, and notification actions appear as contextual inline panels with direct action buttons, not isolated text links.
- No confirmation dialog is added to Pause. Stop asks for confirmation in the app, and the notification's Stop opens that confirmation on Live (ADR 0006).

## Atlas

- Keep a map-first layout with the largest practical map area, rounded map boundary, intact provider attribution, and existing AMap/route-only status controls.
- Use the same mode and date filter component as Statistics. Selected filters remain visible and survive recreation.
- Provide a compact transport legend using color plus icon or label.
- Place loading, empty, offline, unavailable, simplified-trace, and route-limit messages in a reserved status region rather than covering route geometry or attribution.
- Show matching journeys in a compact route list below the map. Each row contains a mode marker, journey title, date, distance, and interrupted status where applicable.
- Route selection opens journey detail over Atlas; Back returns to Atlas. No new map gesture, replay, or editing feature is introduced.
- On tall screens the map fills the remaining height and only the route list scrolls, so map drags never scroll the page.

## Journeys list

- Use a lazy chronological list grouped under Today, Yesterday or full-date headers, with the shared mode and date filters, 50 rows per page and a **Show older journeys** action.
- Each journey surface shows the title (its name, or the subtype when unnamed), start time, duration, distance, and an explicit Interrupted badge when applicable.
- The entire row opens detail; avoid nested competing click targets.
- Loading uses lightweight row placeholders rather than a spinner isolated in otherwise empty content.
- Empty content explains that saved journeys appear after recording and provides a direct **Go to Live** action.
- Load failures show the failure and a Retry action using the existing history-request boundary.

## Journey detail

- Journey detail is an app-level subpage: the top app bar shows Back and "Journey", bottom navigation is hidden, and Back returns to the tab that opened it. The page shows the journey title, transport summary and start time, and Saved/Interrupted status.
- Keep Edit details discoverable in the top area. Delete journey is a separated destructive action near the bottom and retains confirmation.
- Display the existing segmented route map at a readable height, including route-only, offline, consent, simplification, and retry states.
- Use a two-column metric grid for measured distance, recorded duration, average speed or pace, top speed, and time with GPS when available. Missing values display an em dash or Unavailable rather than disappearing in a way that changes the grid unexpectedly.
- Place start/end times, points/segments, dropped fixes, and completeness context in a secondary details section.
- Notes remain readable body text. The existing edit dialog keeps name and notes fields, busy state, and failure feedback.

## Statistics

- Reuse the mode and date filters without changing their definitions.
- Lead with one tonal summary panel containing total measured distance and journey count, followed by total recorded time and longest journey. Unavailable distance remains Unavailable.
- Show incomplete-coverage wording directly below the summary when present.
- Under **By transport mode**, use ordered rows with mode icon/label, journey count, distance, and the existing proportional horizontal bars.
- Bars use transport colors with dark-theme adaptations. Values and labels remain available without reading color.
- Loading, no matching journeys, and failure states use the shared state component; failure includes Retry.
- The [Statistics extension](STATS-design.md) adds mode artwork, highlights, a lifetime passport, personal records and a local start-date calendar. Keep the calendar **This year** range alongside the rolling ranges (ADR 0006).

## Settings, speed units, and dialogs

### Main Settings

- Add a **Speed units** entry above Journey storage. Its supporting text is “Choose a unit for each transport subtype.” The row opens a dedicated subpage and uses a chevron rather than a switch.
- Group the existing Journey storage content into a clear section with explanatory body text and a separated destructive **Delete all journeys** action.
- Show the active-recording restriction, success, and failure states inline.
- In debug builds, place **Replay a journey** in a separate Developer section. Release builds remain unchanged and show no debug entry.
- Do not add placeholder Help or distance-unit rows. Appearance (System, Light, Dark; System by default), Map (AMap opt-in), Permissions and About rows have working implementations (ADR 0006).

### Speed units subpage

- The top app bar shows **Speed units** and Back; system Back returns to Settings. Primary bottom navigation remains hidden.
- Show four scrollable sections in the existing order: Road, Rail, Air, Water. Each section lists every existing subtype, including Other, with its icon and resource-backed label.
- Every subtype row has its own Material dropdown containing **km/h**, **m/s**, **mph (mi/h)**, and **kn (nautical miles per hour)**. All four choices are available for every subtype; there are no mode-based restrictions.
- Defaults are km/h for Road, Rail, and Air subtypes and kn for Water subtypes. There is no global or category-wide override and no reset button in this iteration.
- Save each choice immediately on selection. Preferences survive Activity recreation and process restart.
- Use the existing `SharedPreferences` idiom rather than adding DataStore or another dependency. A small application-scoped preference wrapper exposes immutable unit state to Compose and accepts writes off the critical recording path. Suggested keys are stable-ID based, such as `speed_unit.road.car`; never key preferences by translated labels.
- Changes apply immediately to the Live gauge and numeric speed, journey-detail top speed, and any other future speed presentation for that subtype. Statistics distances and all stored values remain unchanged.
- Unit changes are allowed while a journey is recording because they affect presentation only. They do not unlock the mode selector or alter recording commands.
- The main Settings row does not need to enumerate 18 current values; the dedicated page owns those controls.

### Dialogs

- Keep the existing map-consent and destructive-confirmation dialogs, with consistent button hierarchy and busy/disabled behavior.

## Shared components and implementation boundaries

The builder may extract focused Compose components such as `SpeedGauge`, `MetricPanel`, `StatusBadge`, `FilterDropdown`, `StateMessage`, and shared list/detail layouts. Keep them in the UI layer and avoid a large generic component abstraction.

The existing `LiveRecording` state, history requests, route models, service calls, and database contracts remain the sources of truth. The application-scoped speed-preference wrapper is the source of truth for display units. UI changes must not move work onto the main thread or introduce blocking database/location calls.

Use resource-backed labels for any new copy, including Above scale, unit names, measurement labels, icon content descriptions, empty-state actions, and section headings. Update existing instrumentation tests where navigation semantics change, while preserving the tested workflows.

## Accessibility and resilience checks

- Verify text and essential icon contrast in both appearances; transport color is never the only identifier.
- Verify 48 dp targets, visible focus/selected states, meaningful screen-reader labels, and gauge content descriptions that include the actual value, unit, and scale state.
- Exercise narrow phone width and enlarged fonts. No speed, button label, filter, dialog action, or bottom-navigation label may clip.
- Exercise idle preview, no permission, approximate permission, provider off, acquiring, weak/stale GPS, recording, paused, pending stop, saved, interrupted, and storage failure.
- Exercise gauge zero, exact maximum, above maximum, unavailable speed, every subtype scale, and Water/Air terminology.
- For every unit, verify conversion and label formatting. Verify that two subtypes can retain different units, defaults survive a fresh read, edits survive recreation and restart, and a recording-session unit change affects display only.
- Exercise the Speed units page at enlarged fonts with all 18 rows and all four choices. Verify that km/h, m/s, mph, and kn produce the same physical gauge fraction and Above scale result.
- Exercise empty/loading/error history and statistics, long journey names/notes, no-fix journeys, interrupted journeys, map consent/offline/unavailable/route-only states, and debug replay navigation.

## Verification

Run the project checks after implementation:

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
./gradlew :app:connectedDebugAndroidTest
```

Run connected tests when a target is available. For a fresh installation on the real phone, follow the project instruction to let the owner complete the security scan and confirm installation before testing; an in-place update may proceed after installation succeeds.

Add focused tests to the existing test suites for scale selection, all four unit conversions, formatting, independent subtype preferences and defaults, persistence, clamping, above-scale and unavailable states, Settings subpage navigation, and revised primary navigation. Existing replay, engine, persistence, and metric tests should pass without behavioral changes.

Visually inspect the rendered app at the available phone size in light and dark appearances. Review Live and representative states on Atlas, Journeys, detail, Statistics, and Settings. Record actual verification and thread evidence in `docs/evaluation/README.md`; do not claim an unavailable device or visual state was verified.

## Builder discretion

The builder may settle exact vector paths, internal gauge geometry, component file organization, preference-wrapper implementation details, and small spacing adjustments needed for accessibility or device rendering. Any change to the approved maxima, independent per-subtype unit choices, primary A direction, existing measurement semantics, provider consent, or functional workflow requires user review.
