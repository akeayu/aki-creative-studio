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

The module contains UCD model/codec/validation tests and transactional persistence/autosave/recovery tests. It is JVM-only and does not claim Android filesystem or Storage Access Framework qualification. A local Gradle installation must match 8.10.2; GitHub Actions installs that exact version automatically.
