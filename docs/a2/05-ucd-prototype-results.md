# A2-1 — UCD Kotlin/JVM Prototype

**Status:** Experimental source prototype implemented; execution evidence pending.

## Implemented surface
- Kotlin/JVM module under prototypes/ucd.
- UUID entity identity and canonical positive rational values.
- Project, sequence, track, clip and asset types.
- Strict JSON serialization/deserialization.
- Validation for schema version, project title, globally duplicated IDs, default sequence, dimensions, track ordering, asset references, source ranges and optional SHA-256 syntax.
- Tests for deterministic round-trip, rational reduction, duplicate IDs, missing references, unsupported schema and unknown fields.

## Initial design observations
- Timeline positions and source ranges are integer ticks; frame rate and ticks-per-second are explicit rationals. This avoids floating-point frame identity.
- The codec validates before writing and after reading. It rejects unknown fields rather than silently dropping them; extensibility is currently explicit through the extensions object.
- UUIDs are generated at entity creation and are not derived from list position.

## Evidence status
The repository source and test fixtures are committed, but tests have not yet been executed in this environment because Gradle is not installed and the Gradle distribution download was unavailable. Do not interpret source presence as passing tests. Next verification is a reproducible Gradle test run on JDK 21, followed by adversarial fixtures for overflow, malformed IDs, duplicate nested IDs and large project payloads.

## Open questions
- Whether all time domains should use a single project timebase or per-sequence timebases.
- Whether canonical JSON ordering is sufficient for stable content hashing or a canonicalization specification is needed.
- Whether forward-compatible unknown fields should be retained as raw extension maps rather than rejected.
- Package-level integrity, journal replay, schema migration and crash-safe replacement remain unimplemented.
