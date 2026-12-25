# UCD Kotlin/JVM Prototype (A2-1)

This is a platform-neutral experiment for the Universal Creative Document draft. It is not the Android application and does not freeze schema v0.1.

## Scope
- Kotlin/JVM domain types for project, sequence, track, clip and asset.
- UUID-backed stable entity identifiers.
- Reduced positive rational values for frame rate, timebase and playback rate.
- Strict JSON encode/decode using kotlinx.serialization.
- Structural validation for IDs, references, sequence dimensions, source ranges and schema version.
- Deterministic round-trip and rejection tests.

## Run
Requires JDK 21 and Gradle 8.5+ (or a compatible Gradle installation).

    cd prototypes/ucd
    gradle test

## Deliberate limitations
The prototype does not yet implement package I/O, migration execution, nested sequence graph validation, transaction journal, media probing, collaboration identity or asset checksum verification. Unknown JSON keys are rejected; forward-compatible data must use the explicit extensions object. These constraints are test targets for later A2 iterations, not production-readiness claims.
