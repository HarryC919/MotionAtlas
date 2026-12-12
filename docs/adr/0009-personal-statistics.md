# ADR 0009 · Personal statistics from saved journeys

**Status** Implemented on 2026-12-12. See the [Statistics design](../STATS-design.md).

## Decision

Derive the passport, personal records and calendar from saved live journeys. Reuse the existing start-time filters, coverage rules, SI values and display preferences. Keep the passport independent of the current selection. It reflects remaining saved history, so deleting the first or last qualifying journey changes its date or removes its stamp. Do not persist a second achievement history.

Read totals, stamp counts, date bounds and record winners together under the existing history access boundary in a Room transaction. Break record ties by earliest start and then ID. Compare speeds before converting to the winning subtype's display unit. Render highlights from those aggregates on the device. Artwork represents a transport mode and contains no route data.

For each visible month, intersect local midnight boundaries with the active UTC window. Use at most 31 indexed time-range aggregates and fetch selected-day rows in pages of 20. A journey belongs to its start date even across midnight. This keeps the result bounded and handles local clock changes without assuming a fixed UTC offset. Reopening a different month can incur another batch of reads. History revisions invalidate the displayed results.

## Consequences

The page needs no schema migration, new permission, geocoding or network request. Neither the recent-history row limit nor route sampling affects a record. Statistics shares the existing journey detail destination and preserves tab state on return. The recording worker, acquisition queue, storage commands and final commit acknowledgement are unchanged.
