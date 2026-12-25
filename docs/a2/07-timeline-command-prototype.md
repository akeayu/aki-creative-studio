# A2-3 — Timeline Command, Undo and Redo Prototype

**Status:** Implemented as a Kotlin/JVM prototype; CI execution evidence pending.  
**Compatibility:** Uses the existing provisional UCD schema v1 and integer timeline ticks. It does not freeze schema v0.1.

## Scope

This prototype establishes a deterministic command boundary over `ProjectDocument`. UI code must submit commands; it must not mutate serialized project state directly.

Implemented command types:

- `AddClipCommand`: insert a clip at an explicit track index.
- `RemoveClipCommand`: remove a clip; its inverse retains the exact clip and original index.
- `MoveClipCommand`: move a clip to an absolute timeline tick with an expected prior position.
- `TrimClipCommand`: change source in/out ticks with an expected prior range.
- `SetClipEnabledCommand`: enable or disable a clip with an expected prior state.

Every command has a stable caller-supplied operation ID. Commands reject missing targets, invalid ranges, stale preconditions, duplicate operation IDs and no-op changes. The command layer does not silently ripple neighboring clips or invent ordering; insertion index and resulting timeline position are explicit.

## Transaction and history model

The command bus stores a versioned history record in the UCD `extensions` object under `aki.timeline.history.v1`. Each record contains the original serializable command, its exact inverse and a timestamp. A cursor separates applied entries from redoable entries.

The project mutation and updated history/cursor are encoded into one `ProjectDocument` and committed through `TransactionalProjectStore.commit(expectedRevision)`. Therefore:

- A failed command or validation leaves both document and history unchanged.
- A failed revision compare-and-swap leaves both unchanged; callers must reload and decide whether to re-issue the intent.
- Undo applies the recorded inverse and decrements the cursor in the same commit.
- Redo reapplies the original command and increments the cursor in the same commit.
- A new command after undo discards the redo branch.
- History is bounded (default 100 entries); the oldest entries are discarded when the configured limit is exceeded.
- Malformed persisted history is surfaced as an error. It is never silently reset.

History metadata lives in the same immutable snapshot as the document. This prototype does not introduce a second sidecar file or a second commit protocol.

## Determinism and concurrency

Timeline positions and source ranges remain integer ticks from the existing UCD model; no floating-point frame identity is introduced. Commands are immutable data, carry explicit expected state, and have serializable type identifiers. The transactional store's revision check is the concurrency boundary: a competing writer cannot silently overwrite a newer revision.

The timestamp is audit metadata only and does not affect command evaluation. Tests inject a fixed clock to keep snapshots reproducible.

## Verification plan

The test suite covers:

- Add, remove, move, trim and enabled-state commands.
- Exact inverse behavior and original clip-index restoration.
- Undo/redo across a newly constructed command bus (history is reloaded from the project snapshot).
- Redo-branch invalidation after a new command.
- History truncation at the configured bound.
- Stale preconditions, invalid ranges, duplicate operation IDs and missing snapshots.
- Corrupt history rejection rather than silent reset.
- UCD codec round-trip of the versioned history extension.
- No commit/revision change when command preconditions fail.

Run from the repository root:

```bash
gradle --no-daemon --stacktrace -p prototypes/ucd clean test
```

JUnit XML is written to `prototypes/ucd/build/test-results/test/`.

## Deliberate limitations

- This is a JVM domain prototype, not Android UI or editor integration.
- The command set is intentionally narrow: no split, ripple, slip, roll, group, multi-select, keyframe, nested-sequence or cross-track move commands yet.
- No collaborative editing, actor authorization, distributed operation ordering or merge/rebase protocol is implemented.
- History stores command/inverse payloads; it does not yet implement compaction, checkpoint snapshots or a separate append-only audit journal.
- The underlying UCD schema and extension contract remain provisional.
- Android Storage Access Framework behavior, device performance and crash/power-loss behavior require later qualification.

Prototype 4 (media capability/rendering feasibility) and Prototype 5 (device qualification) remain out of scope.
