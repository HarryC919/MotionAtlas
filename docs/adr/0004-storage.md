# ADR 0004 · Local Journey Storage

**Status** Implemented for replay and live recording. Debug replay and the screen-locked Road walk both passed on the OnePlus PLC110.

## Decision

Store journeys and WGS84 track points in the app's private Room database. Use a composite point key, indexed history queries and cascading deletion. The storage worker opens the journey before accepting points, commits each batch together with the checkpoint time and metrics, and commits the final status and totals before the engine publishes Saved. On restart or after a failed write, recover unfinished journeys from their last committed checkpoint. [Data model and consistency](../ARCHITECTURE.md#data-model-and-consistency)

## Alternatives and consequences

`SQLiteOpenHelper` can provide the same consistency guarantees at the cost of more hand-written queries and migration code. Plain GPX/CSV files simplify manual inspection but make crash recovery and indexed aggregation harder. Preferences DataStore is suitable for units or theme after those features arrive.

Debug and Release build with Room 2.8.5 and KSP2 2.3.6. The Gradle plugin exports the versioned schema. Maintain migrations as schema versions change. Database storage is excluded through backup rules. Export through the document picker is a later milestone. [Room release notes](https://developer.android.com/jetpack/androidx/releases/room#2.8.5), [KSP2 release](https://github.com/google/ksp/releases/tag/2.3.6), [Schema version 1](../../app/schemas/com.android.motionatlas.data.MotionAtlasDatabase/1.json), [Storage research](../RESEARCH.md#storage-export-and-privacy)

Debug replay uses a separate database for synthetic journeys. The replay screen reads up to 20 closed journeys and reconciles interrupted rows while holding the same session mutex used by replay. The mutex keeps history recovery outside the lifetime of the active writer. [Verification record](../evaluation/README.md#room-backed-replay)

Live recording uses the same schema in a separate private database. The application reconciles unfinished live rows before the first history read or recording. Journeys shows up to 50 closed live summaries. [Live verification](../evaluation/README.md#live-recording-in-the-android-17-emulator)

Schema version 2 adds nullable names and notes. Room migrates version 1 in place, preserving existing journey summaries and their track points. Metadata edits update only the two new fields. A confirmed deletion applies to a closed live record and uses the point foreign key for cascading deletion. Clear History checks for an open record and deletes only saved or interrupted live rows in the same transaction. [Schema version 2](../../app/schemas/com.android.motionatlas.data.MotionAtlasDatabase/2.json), [Room migration documentation](https://developer.android.com/training/data-storage/room/migrating-db-versions)

Schema version 3 adds nullable `startPlace` and `endPlace` administrative labels via Room `AutoMigration(from = 2, to = 3)`, preserving existing journeys and track points. Closed-journey metadata edits update `name`, `notes`, `startPlace` and `endPlace` (updating place columns only when the user actually edits them), while background place resolution writes only unset columns (`COALESCE`) so user edits are never overwritten. [Schema version 3](../../app/schemas/com.android.motionatlas.data.MotionAtlasDatabase/3.json), [ADR 0008](0008-journey-places.md)

Schema version 4 adds nullable `sourceKind` (`GNSS` / `NETWORK`) to `TrackPointEntity` via Room `AutoMigration(from = 3, to = 4)`, preserving pre-v4 tracks with `null` provenance while recording and exporting (`location_source` in GPX/CSV) exact per-point provenance for all new journeys so distance and gap behavior remain reconstructible from storage. [Schema version 4](../../app/schemas/com.android.motionatlas.data.MotionAtlasDatabase/4.json)

Statistics use the persisted summaries grouped by mode inside SQLite. The time selection uses the existing live-source and start-time index. The query consults segment markers when a journey has more than one segment to identify recorded outages shorter than the unobserved-time threshold. The begin and finalization operations for active recording remain owned by the recording worker, and closed-history mutations publish their refresh after Room returns from the write.
