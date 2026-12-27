# A2 DQ2 — Android application module and instrumentation foundation

**Status:** Implementation baseline; draft-only.  
**Parent:** DQ1 PR #10, `docs/a2-r2-android-device-qualification-scope`, exact parent SHA `67cc44639cac162da6e42cfa6f9226d36f3c6a84`.  
**Workstream:** `feat/dq2-android-app-instrumentation`.  
**Purpose:** Establish an Android application target and a separate instrumentation/Macrobenchmark foundation for later R2 physical-device qualification.

## 1. Repository boundary

The repository had no root Gradle build or Android application module. The existing `prototypes/ucd` directory is an independent Kotlin/JVM Gradle project. DQ2 adds a separate Gradle build under `android/` and leaves the JVM project, scheduler policy and its verified baselines unchanged.

Modules:
- `android/app`: minimal launcher application, qualification event schema and deterministic latency-summary utility.
- `android/benchmark`: AndroidX Macrobenchmark test module targeting the app; it uses the Android test plugin and library dependency, not the optional benchmark Gradle plugin.
- `android/app/src/androidTest`: instrumentation smoke test and test-only JSONL recorder.
- `.github/workflows/android-dq2.yml`: PR-only Android build verification.

No source dependency or runtime bridge to PR #9's JVM scheduler is added. The `QualificationEventSink` is a narrow observational seam; a future Android adapter must map real scheduler events to it without changing admission policy.

## 2. Toolchain and provisional Android identity

| Setting | DQ2 value | Status |
|---|---|---|
| Android Gradle Plugin | 9.5.3 | Stable patch release |
| Gradle | 9.6.0 | AGP 9.5 minimum/default |
| JDK | 17 | AGP runtime requirement |
| Kotlin compiler | AGP built-in Kotlin support; no separate Android Kotlin plugin | Built into AGP 9.x |
| AndroidX Macrobenchmark | 1.5.0 | Stable instrumentation dependency |
| Compile SDK | 36 | Stable Android platform used for CI qualification |
| Target SDK | 36 | Provisional scaffold target; runtime behavior still requires qualification |
| Minimum SDK | 26 | Provisional engineering floor; not a product support promise |
| Namespace / application ID | `com.aki.creativestudio` | Provisional product namespace |
| Version | `0.1.0-dq2` | Internal qualification scaffold only |

The minSdk/targetSdk and application ID are explicit engineering defaults to make the new app buildable. They are not a final compatibility, distribution or release decision. Confirm the supported device floor and application identity before any release preparation. Release signing uses the local debug signing config solely so a profileable build can be installed for measurement; it is not a production signing identity.

## 3. App behavior and security boundary

The app contains a minimal NEXUS-dark launcher screen to prove the manifest, package and Activity entry point. It does not implement creative editing, media decoding, project storage or AI features.

The manifest declares no permissions. In particular, there is no INTERNET, camera, microphone, media, storage or notification permission. There is no provider connection, analytics upload, background worker or production data path.

The Macrobenchmark test measures cold app startup and frame timing to validate harness wiring. It is not an R2 scheduler performance result.

## 4. Instrumentation contract

`QualificationRunIdentity` binds each event to:
- run ID, test case ID, repetition and device profile;
- source SHA, APK SHA-256, fixture-manifest SHA-256 and settings SHA-256;
- trace ID.

`QualificationEvent` adds:
- schema version, event name, monotonically increasing sequence number;
- monotonic elapsed-realtime timestamp in nanoseconds and wall-clock UTC timestamp for diagnostics only;
- request, job, lease and interaction correlation IDs;
- workload class, process/foreground/thermal state;
- bounded string attributes for reason codes and counters.

Duration calculations must use monotonic nanoseconds. Wall-clock values are not valid latency inputs. Event names cover the DQ1 scheduler, preview, resource, codec, GPU, thermal and battery catalogue.

The JSONL recorder is test-only in `src/androidTest`, writes to app-private test storage and has no upload/export path. The current smoke test verifies ordered sequence numbers, monotonic timestamps and JSONL serialization. It does not establish the overhead, completeness or losslessness of long-running event collection.

`QualificationMetrics` implements deterministic nearest-rank P50/P95/P99 summaries and monotonic duration validation. Raw samples remain authoritative; summaries do not replace evidence arrays.

## 5. Verification plan

The Android PR workflow is intentionally pull-request-only and path-filtered to `android/**` and its workflow definition. It compiles:
- app debug unit tests;
- debug APK;
- debug instrumentation APK;
- Macrobenchmark test APK/module.

The hosted CI job does not execute connected instrumentation or Macrobenchmark tests on a generic runner. Those require an identified emulator/device environment. A successful build is compile evidence only.

Local commands from the repository root:

```bash
gradle --no-daemon -p android :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :benchmark:assemble
gradle --no-daemon -p android :app:connectedDebugAndroidTest
gradle --no-daemon -p android :benchmark:connectedCheck
```

## 6. DQ1 threshold mapping status

| DQ1 requirement | DQ2 implementation status |
|---|---|
| Event envelope and exact run/build/fixture identity | Schema implemented; instrumentation smoke coverage added |
| Monotonic clock contract | Event field and monotonic duration utility implemented |
| P50/P95/P99 reporting | Nearest-rank utility and JVM unit tests added |
| Scheduler request/admission/queue/cancel/lease events | Event names and sink seam defined; real scheduler adapter not connected |
| Preview input/frame timing | Event names defined; no renderer/input source yet |
| Actual codec/GPU/resource observations | Not implemented |
| Macrobenchmark/Perfetto correlation | Macrobenchmark startup smoke exists; Perfetto trace export/correlation not implemented |
| R2-DQ-01…10 deterministic workload drivers | Not implemented |
| Physical device matrix and repeat runs | Not executed |
| Threshold evidence and qualification report | Not produced |

R2 remains OPEN. No P95/P99, queue-wait, starvation, cleanup or device-resource threshold is claimed as passed.

## 7. Explicit exclusions and baseline preservation

- No changes to PR #5, #6, #7, #8 or #9.
- No Android implementation is added to the existing JVM scheduler project.
- No production scheduler policy changes, preemption or resource budget changes.
- No real MediaCodec/GPU/audio adapter, renderer, project persistence or creative studio feature.
- No R4–R7 implementation.
- No device installation, physical-device execution, merge, deployment, release, production operation or external provider activation.

DQ2 exit for this increment is a buildable Android application target, testable instrumentation event schema/sink seam, deterministic metric utility, Macrobenchmark smoke harness and exact-SHA CI evidence. Physical-device qualification remains a later, separately measured activity.

## 8. References

- [Android Gradle Plugin 9.5 release notes](https://developer.android.com/build/releases/agp-9-5-0-release-notes)
- [Gradle compatibility matrix](https://docs.gradle.org/current/userguide/compatibility.html)
- [AndroidX Benchmark release notes](https://developer.android.com/jetpack/androidx/releases/benchmark)
- [Android build configuration](https://developer.android.com/build)


## 9. Exact-SHA CI evidence

**Verified source SHA:** `96535674b571b8a8d8c1df3cd8c680f0f43fee5a`  
**Workflow run:** [51879816793](https://github.com/akeayu/aki-creative-studio/actions/runs/51879816793) — completed successfully.  
**Job:** Android app, unit tests and harness compilation — success.

Executed tasks:
- `:app:testDebugUnitTest`
- `:app:assembleDebug`
- `:app:assembleDebugAndroidTest`
- `:benchmark:assemble`

JUnit inspection:
- `QualificationMetricsTest`: 4 tests, 0 failures, 0 errors, 0 skipped.
- Instrumentation smoke test compiled into the instrumentation APK; it was not executed on a device.
- Macrobenchmark source compiled and the benchmark APK was assembled; the benchmark was not executed on a device.

Artifact:
- ID: `17885471923`
- Name: `android-dq2-build-evidence`
- SHA-256: `f3f9abd5ff8d2c7c8e51a128b223fa571d2f7bfb3b69b03570e94e7f4bda0596`

Built APK SHA-256:
- Debug app: `10be4237f0e75b59097c933e96b7f992fd70ccf8cfd0341d5948af7e5987277b`
- Instrumentation APK: `ab43dbdda8db554793cf5b73a959da55920cd3fc47c3b9582d7ec4cb1dd99861`
- Macrobenchmark APK: `4a2d33ddf9b4505a3126b998d6e8a4070da240121d8d8ebbad91d1c07b4a3a0b`

This is hosted build and JVM unit-test evidence only. It is not physical-device, scheduler, media-rendering, thermal, battery, Perfetto or R2 threshold qualification.
