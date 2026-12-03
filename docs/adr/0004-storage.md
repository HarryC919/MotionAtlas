# ADR 0004 · Local Journey Storage

**Status** Selected design, pending a Room/KSP build and database validation.

## Decision

Store Journey and TrackPoint in a Room database using the app's private database directory. Use composite point identity, indexed history queries and cascade deletion. An opening transaction precedes any points, each batch commits a checkpoint, and a final transaction marks the journey Saved and commits final metrics. Keep unfinished journeys from the last committed checkpoint on process restart. Export through the document picker later. [Data model and consistency](../ARCHITECTURE.md#data-model-and-consistency)

## Alternatives and consequences

`SQLiteOpenHelper` can provide the same consistency guarantees at the cost of more hand-written queries and migration code. Plain GPX/CSV files simplify manual inspection but make crash recovery and indexed aggregation harder. Preferences DataStore is suitable for units or theme after those features arrive.

Validate Room 2.8.5 with a compatible KSP2 release, export schema history, test migrations and verify the actual writer thread. Database storage is excluded through backup rules. Test behavior on the target device. [Storage research](../RESEARCH.md#storage-export-and-privacy)
