# UCD Kotlin/JVM prototype

## Toolchain
- JDK: 21
- Gradle: 8.10.2 (pinned in GitHub Actions)
- Kotlin: 2.0.21
- kotlinx.serialization: 1.7.3

## Run tests
From the repository root:

```bash
gradle --no-daemon --stacktrace -p prototypes/ucd clean test
```

JUnit XML reports are written to `prototypes/ucd/build/test-results/test/`.

The module contains UCD model/codec/validation, transactional persistence/autosave/recovery, timeline command/undo/redo, media capability resolution, render lifecycle, output verification, platform capability snapshot contracts and device qualification evidence rules. Prototypes 4 and 5 are JVM-only contract/feasibility harnesses using deterministic fixtures; they do not invoke Android APIs or claim real-device performance, codec support or device qualification. Timeline history remains persisted in the versioned UCD extension `aki.timeline.history.v1` in the same transactional snapshot as each document mutation. The module does not claim Android filesystem or Storage Access Framework qualification. A local Gradle installation must match 8.10.2; GitHub Actions installs that exact version automatically.

The R2 workload-aware render admission policy is documented in `docs/a2/13-r2-workload-aware-scheduling-policy.md`. It extends the deterministic resource coordinator with interactive capacity reservation, bounded interactive bursts, background/export alternation and bounded same-class bypass. These are JVM policy contracts only; latency, starvation-in-time and device qualification require Android instrumentation and physical-device tests.
