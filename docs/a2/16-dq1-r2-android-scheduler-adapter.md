# DQ1 R2 Android scheduler adapter and first device workloads

## Purpose

This is a draft-only Android instrumentation workstream layered on the accepted DQ2 Android scaffold. It connects the Android app build to the exact workload-aware scheduler implementation from PR #9 and provides repeatable on-device policy workloads.

This work does not modify the PR #9 scheduler implementation or its JVM tests. It does not change PR #10's qualification specification or PR #11's DQ2 smoke-test source. The branch is based on PR #11's exact head and the follow-on draft PR is intended to target the DQ1 specification branch, so the aggregate PR includes the existing DQ2 foundation plus this additive adapter.

## Exact scheduler source linkage

The Android app compiles the exact file:

`prototypes/ucd/src/main/kotlin/com/aki/creative/ucd/RenderResourceCoordinator.kt`

through the Android Gradle Plugin Variant API's `addGeneratedSourceDirectory` contract. A Gradle `Copy` task materializes the canonical source into a variant-specific generated directory before compilation. The generated file is derived directly from the canonical source on every clean build; no checked-in duplicate scheduler implementation is introduced. The JVM source and tests remain unchanged.

The adapter is:

`android/app/src/main/java/com/aki/creativestudio/qualification/AndroidRenderSchedulerAdapter.kt`

It wraps `RenderResourceCoordinator`, `RenderResourceBudget`, `RenderSchedulingPolicy`, `RenderResourceRequest`, `RenderResourceLease` and `RenderAdmission`. It observes submit, queue, promotion, release and queued-cancellation outcomes and emits the existing DQ1 event envelope with monotonic nanosecond timestamps.

## Measurement boundary

The adapter's resource requests use **synthetic policy units**. The coordinator is an admission-policy model; it does not allocate Android MediaCodec sessions, GPU contexts, or memory. The adapter does not execute a media decoder, render a frame, or present a preview.

Consequently:
- Request-to-admission-decision latency is measured on the physical Android runtime.
- Queue residence is measured from monotonic request to promotion timestamps.
- Policy order, reservation, queue bounds, lease release and queued cancellation are exercised on-device.
- Interactive input-to-present latency, preview FPS, dropped frames, codec/GPU cleanup, measured memory admission, thermal-aware scheduling, and real media workload performance remain **NOT MEASURED**.
- Passing these tests is Android execution evidence for the scheduler contract, not an R2 qualification PASS and not evidence of a usable creative preview pipeline.

## Initial workload mapping

| Test ID | Instrumentation test | Exercised behavior | Explicit exclusions |
|---|---|---|---|
| R2-DQ-01 | `r2Dq01MeasuresRepeatedInteractiveAdmissionOnDevice` | 30 repeated interactive request/admission decisions, monotonic event ordering, P50/P95/P99/max calculation | No scrub UI, decoder, frame render or present event |
| R2-DQ-02 | `r2Dq02InteractivePreviewUsesReservedSlotDuringExportSaturation` | Interactive slot remains available while a second export queues | No actual encoder sessions or export |
| R2-DQ-04 | `r2Dq04BackgroundAndExportAlternateAfterInteractiveBurst` | Background/export service alternation after interactive admission | No wall-clock starvation bound |
| R2-DQ-06 | `r2Dq06QueueSaturationIsExplicitAndBounded` | Bounded queue and explicit rejection | No sustained overload/memory-pressure test |
| R2-DQ-08 | `r2Dq08QueuedCancellationAcknowledgesAndReleasesQueueCapacity` | Queued cancellation acknowledgement and capacity recovery | Active codec/GPU cancellation and cleanup are not exercised |

Each run writes an ordered JSONL event file under app-private storage:

`files/dq1-r2/<test-id-lowercase>/events.jsonl`

The run identity includes exact source SHA, installed target APK SHA-256, fixture-manifest SHA-256, settings SHA-256, device model/API/ABI/fingerprint, run ID, repetition and trace ID. Synthetic fixtures are identified as `synthetic-no-media`.

## Device execution

Build and install the app and instrumentation APK from the same exact CI artifact. Then execute the instrumentation suite with the full source SHA:

```powershell
$serial = "192.168.8.101:34231"
$sourceSha = "<exact-40-character-PR-commit-SHA>"

.\adb.exe -s $serial shell am instrument -w -r `
  -e sourceSha $sourceSha `
  -e repetition 1 `
  -e class com.aki.creativestudio.qualification.R2AndroidSchedulerQualificationTest `
  com.aki.creativestudio.debug.test/androidx.test.runner.AndroidJUnitRunner
```

For repeatability, run the same test suite at least three times with repetition values 1, 2 and 3, keeping the source SHA, APK, device build, fixture identity and scheduler settings fixed. Do not compare runs from different APK hashes as if they were identical builds.

Retrieve each app-private event file without changing the DQ2 smoke-test evidence:

```powershell
.\adb.exe -s $serial shell run-as com.aki.creativestudio.debug `
  cat files/dq1-r2/r2-dq-01/events.jsonl
```

Repeat with `r2-dq-02`, `r2-dq-04`, `r2-dq-06` and `r2-dq-08`. Save each output in the existing DQ1 evidence directory and calculate SHA-256 hashes on the host.

## Implementation safeguards

- PR #9 remains the policy authority and is not changed.
- PR #10 remains the DQ1 specification baseline and is not changed.
- PR #11 remains the accepted DQ2 implementation and smoke-test baseline and is not changed.
- Existing DQ2 smoke output path and event schema are preserved.
- The new test recorder writes only to app-private storage; no network, external provider, cloud upload or shared-storage path is added.
- No Android permissions are added.
- No production media, personal media, or user content is read.
- No R4–R7 implementation, merge, deployment or release is included.

## Exit status and next work

This adapter makes it possible to execute the R2 policy itself on an Android device. It does not close R2. The Android CI gate now includes `lintDebug`, unit tests, app APK assembly, instrumentation APK assembly and Macrobenchmark APK assembly. Evidence artifacts are uploaded only after all build gates succeed, and missing expected artifact files fail the upload step. The first physical run must validate that the app source and instrumentation APK install and that the JSONL evidence is complete and digest-consistent.

Subsequent qualification work still requires:
1. Repeat the initial tests on the identified SM-A165F at least three times.
2. Inspect all JSONL event sequences, source/APK/fixture/settings digests and metric calculations.
3. Add wall-clock queue-age and bounded-starvation workloads without changing policy semantics.
4. Integrate a real preview/render path before measuring input-to-present, FPS, dropped frames, codec/GPU resource usage or preview/final behavior.
5. Run the full device matrix before assigning any R2 device-gate disposition.

**Current disposition: Android scheduler policy integration implemented in source; build and physical-device execution pending. R2 remains OPEN.**
