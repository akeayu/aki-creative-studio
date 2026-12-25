# A2 DQ1 — Android R2 Instrumentation and Physical-Device Qualification Scope

**Status:** Documentation-only qualification scope; draft workstream.  
**Gate:** R2 — workload-aware scheduling, interactive latency and queue-service bounds.  
**Parent implementation:** PR #9, `feat/a2-r2-workload-aware-scheduling`, head `b2a5e3d2ca134cb5f94412d266bc7d21717e83e7`.  
**Parent qualification contract:** PR #6, `docs/a2/12-rendering-qualification-specification.md`, head `bc063eb79bf16e1f6d9867b6a879b51603f385ac`.  
**Related platform contract:** `docs/a2/09-android-boundary-qualification-prototype.md`.  
**Scope:** inspect the current Android boundary, specify instrumentation, workload execution and evidence. No Android implementation, APK, device execution, workflow trigger, merge, deployment or release is included.

## 1. Executive decision and current baseline

The repository currently contains a Kotlin/JVM prototype, not an Android application or Android test harness.

Verified repository inventory at PR #9 head:

- Default branch: `main`; current main SHA: `90fa6079e3a8044835ee77495b4c6d7927bad955`.
- PR #9 head: `b2a5e3d2ca134cb5f94412d266bc7d21717e83e7`.
- Repository tree at PR #9 head contains 69 entries and no Android application module, Android Gradle Plugin module, `AndroidManifest.xml`, `src/androidTest`, Macrobenchmark module, APK, or device-test configuration.
- The only Gradle project is `prototypes/ucd`, using Kotlin/JVM 2.0.21, kotlinx.serialization 1.7.3, JUnit 5.11.3 and JDK 21.
- Its GitHub Actions workflow runs JVM tests with Gradle 8.10.2. It is path-filtered to `prototypes/ucd/**` and the workflow file; this DQ1 document is outside those paths.

Existing platform-related code is a contract only:

- `PlatformIdentity`, `CapabilitySnapshot`, `MediaCapabilityAdapter` and `CapabilitySnapshotValidator` define device identity and capability-observation contracts. There is no Android implementation.
- `QualificationRunEvidence`, `QualificationBatch` and `DeviceQualificationEvaluator` validate repeat-run identity, hashes, output verification and generic FPS/drop-frame/interaction-P95/memory/thermal metrics.
- Existing `DeviceQualificationTest` contains nine deterministic JVM tests. `PlatformCapabilityAdapterTest` contains five fixture-backed JVM tests.
- Existing `RenderResourceCoordinatorTest` contains 16 scheduler/resource-policy tests.
- These tests validate JVM contracts and evidence rules; their fixture values are not Android measurements.

**Baseline finding:** DQ1 cannot start with Android instrumentation execution because the repository has no Android app or instrumentation target. The next implementation phase must first establish an explicitly authorized Android harness/app integration boundary. DQ1 defines that boundary and the tests to implement; it does not create it.

## 2. Qualification objective and scope

Demonstrate on named physical Android device/build profiles that the PR #9 scheduling policy:

1. makes bounded admission decisions and reports queued, blocked or degraded state promptly;
2. protects interactive preview responsiveness during background preview and final-export contention;
3. gives background preview and final export measurable service within the bounded workload profile;
4. records reproducible queue waits, admission decisions, resource state and starvation counters;
5. cancels work safely and releases actual Android resources;
6. preserves the exact PR #9 policy semantics while collecting measurements.

R2 qualification is specific to the tested source SHA, APK, device/build, workload fixture, codec path and settings. Results must not be generalized to untested Android devices or media profiles.

### Included

- Android instrumentation and benchmark architecture specification.
- Event schema, monotonic clock contract, metric formulas and trace correlation.
- Physical-device matrix and deterministic workload scenarios.
- Test-to-threshold-to-report mapping.
- Evidence bundle, reproducibility, failure handling and gate decision rules.
- Follow-on implementation sequence and explicit prerequisites.

### Excluded

- Changes to PR #9 scheduler source or tests.
- Changes to PR #5, #6, #7 or #8 baselines.
- Android app/module implementation, runtime permissions, MediaCodec/GPU/audio adapters, preemption or renderer implementation.
- R4 rendered-output parity, R5 broad device-resource qualification, R6 general lifecycle recovery and R7 multi-studio qualification. DQ1 measures only the R2-specific resource/lifecycle observations needed to interpret scheduler behavior.
- APK creation, device installation/execution, merge, deployment, release, production operations, external providers or paid services.

## 3. Instrumentation architecture contract

The eventual Android qualification harness should be a separate Android test/benchmark module connected to the real application scheduler through a narrow, test-build-only instrumentation interface. It must not replace the production scheduler or introduce benchmark-only scheduling behavior.

Recommended separation:

- **Application adapter:** translates Android runtime observations and actual resource acquisition/release into the existing platform-neutral scheduler/evidence contracts.
- **Instrumentation test layer:** drives deterministic scheduler requests, user-like interactions, cancellations and workload fixtures.
- **Macrobenchmark layer:** measures end-to-end frame and interaction performance on a profileable, release-like build.
- **Trace collector:** emits structured scheduler events and Android trace sections with shared correlation IDs.
- **Evidence exporter:** writes machine-readable metrics, raw traces and a signed-off qualification summary. It must not upload automatically.

Instrumentation must be observational: it may attach IDs, timestamps and counters, but it must not change priority, resource budgets, scheduling order, queue limits or workload timing in the production path.

### 3.1 Required event catalogue

Every event carries the common envelope in §3.2.

| Event | Required fields beyond common envelope | Purpose |
|---|---|---|
| `dq.run.started` | workload ID, repetition, cold/warm state, fixture manifest digest | Establishes a reproducible run |
| `dq.run.completed` / `dq.run.aborted` | outcome, abort reason, artifact manifest digest | Closes or invalidates a run |
| `scheduler.requested` | request ID, job ID, workload class, requested resource vector | Admission latency start |
| `scheduler.admission.decided` | decision (started/queued/rejected/blocked), reason, queue position, policy version | Admission latency end and decision audit |
| `scheduler.job.started` | job ID, lease ID, workload class | Queue wait end and service start |
| `scheduler.job.completed` | job ID, terminal outcome | Service completion |
| `scheduler.cancel.requested` | job ID, stage, reason | Cancellation start |
| `scheduler.cancel.acknowledged` | job ID, acknowledgement outcome | Cancellation response latency |
| `scheduler.lease.acquired` / `scheduler.lease.released` | lease ID, actual resource handles/categories, resource counters | Actual resource ownership and cleanup |
| `scheduler.status.degraded` / `scheduler.status.blocked` | request/job ID, reason code, user-visible status category | Proves timely overload response |
| `scheduler.starvation.threshold` | job ID, class, elapsed wait, configured bound | Detects time-bound service violations |
| `preview.input.received` | interaction ID, input kind, sequence/seek target | Input-to-present start |
| `preview.frame.submitted` | interaction ID, frame token, target presentation time | Frame pipeline start |
| `preview.frame.presented` | interaction ID, frame token, actual presentation timestamp | Input-to-present end |
| `preview.frame.dropped` | frame token, drop stage/reason | Dropped-frame accounting |
| `resource.snapshot` | app PSS/RSS where available, Java/native heap, codec session counts, GPU/context state, queue/lease counts | Contention context |
| `codec.session.opened` / `codec.session.closed` | session ID, direction, codec name/profile/path, dimensions, frame rate | Actual decoder/encoder lifecycle |
| `gpu.context.lost` / `gpu.context.restored` | context ID, reason, recovery result | GPU contention/lifecycle context |
| `device.thermal.changed` | Android thermal status and timestamp | Thermal correlation |
| `device.battery.sampled` | level, charging state, temperature if exposed | Environmental context |

Events are append-only within a run. Missing events, non-monotonic timestamps, duplicate terminal events or unmatched resource acquire/release pairs make the affected run incomplete or failed; they must not be silently repaired in analysis.

### 3.2 Common event envelope

Required fields:

- `schemaVersion`: versioned event schema.
- `runId`, `testCaseId`, `repetition`, `deviceProfileId`.
- `sourceSha`, `apkSha256`, `fixtureManifestSha256`, `settingsSha256`.
- `traceId`, `requestId`, `jobId`, `leaseId`, `interactionId` where applicable.
- `eventName`, `workloadClass`, `sequenceNumber`.
- `monotonicTimeNs`: elapsed-realtime monotonic timestamp; authoritative for durations.
- `wallTimeUtc`: diagnostic correlation only; never use for latency calculations.
- `processState`, `foregroundState`, `thermalStatus` when available.

Use a monotonic clock such as Android elapsed realtime for interval measurements. Never subtract wall-clock timestamps to calculate latency. Correlate app events and Perfetto trace sections using trace/run IDs and monotonic time.

Do not log media payloads, filenames containing personal information, document content, credentials, access tokens or raw user data. Use synthetic fixtures and stable opaque IDs.

## 4. Metric definitions and calculation rules

Calculate distributions from raw event pairs, not pre-aggregated averages. Report sample count, P50, P90, P95, P99, maximum, minimum and excluded-sample count for latency metrics. Retain each individual run's distribution; do not pool distinct devices/builds into one percentile.

| Metric | Calculation | Rules |
|---|---|---|
| Interactive admission decision latency | `scheduler.admission.decided.monotonicTimeNs - scheduler.requested.monotonicTimeNs` | Report P50/P95/P99 and max, split started/queued/rejected/blocked |
| Blocked/degraded response latency | `scheduler.status.blocked/degraded - scheduler.requested` | Must include explicit reason; no response is a failure, not a missing sample |
| Queue wait | `scheduler.job.started - scheduler.requested` for requests admitted after queuing | Report by workload class; rejected requests are not queue-wait samples |
| Interactive input-to-present | first matching `preview.frame.presented - preview.input.received` | Match interaction/frame token; report P50/P95/P99 and maximum |
| Preview FPS | presented frames / measured active preview interval | Report target and actual FPS; exclude warm-up only by predeclared rule |
| Dropped-frame percentage | dropped frames / (presented + dropped frames) × 100 | Report by scenario and frame stage |
| Interactive status deadline | elapsed time from request until started or explicit queued/blocked/degraded status | No interactive request may remain silent beyond the threshold |
| Background/export service | request-to-start queue wait by class | Report max and percentiles; also count requests exceeding class bound |
| Cancellation acknowledgement | `cancel.acknowledged - cancel.requested` | Report P95/P99 and max |
| Resource cleanup latency | last matching resource release - cancellation/terminal signal | Report separately for codec, GPU, audio if present; unmatched release is a leak/failure |
| Scheduler starvation | queued age exceeding the configured class bound while request remains eligible | Record each breach and the reason; do not exclude because the job later starts |

For a request that cannot be admitted because its resources are not feasible, record an explicit blocked/degraded response and reason. Do not count it as a successful admission. For a request that is feasible but waits behind policy ordering, queue wait applies.

## 5. Physical-device matrix and controls

Use physical Android devices. Emulator runs may validate event wiring and test mechanics only; they cannot qualify R2 performance.

Minimum initial device set:

| Profile | Minimum device characteristics | Qualification purpose |
|---|---|---|
| Entry | 4 GB RAM class, lower-tier SoC/GPU, supported Android version, at least one hardware decode/encode path | Worst-case interactive protection and constrained resource behavior |
| Mid-range | 6–8 GB RAM class, mainstream SoC/GPU, current supported Android build | Primary target profile and sustained mixed workload |
| High-end | 12 GB+ RAM class or equivalent high-tier SoC/GPU | Throughput ceiling, fairness and concurrency behavior |

For each physical unit, capture manufacturer, model, device codename, exact build fingerprint, Android/API version, supported ABIs, RAM, SoC, GPU/driver where available, display refresh mode, storage type/free space, codec names/profiles and hardware/software path. A device class is a sampling label, not a qualification identity.

Control and record:

- Exact application source SHA, APK SHA-256, build variant and toolchain.
- Same fixture, project, asset manifest, scheduler policy configuration and benchmark settings across repeat runs.
- Battery level and charging state; thermal state before, during and after each run.
- Display refresh rate, brightness policy, orientation and foreground/background state.
- Network disabled unless the test explicitly requires it; all fixtures local.
- Cold and warm run state, cache reset procedure and warm-up duration.
- Other foreground apps and system load; document interruptions and invalidate contaminated repetitions.
- At least three valid repeat runs per workload/device/build profile, consistent with the existing `DeviceQualificationEvaluator` default. Use five runs for final percentile reporting where practical; do not claim a percentile with inadequate samples.

No physical-device result is valid without the exact device build identity and all source/APK/fixture/settings digests.

## 6. R2 physical workload matrix

All workloads use synthetic, checksum-pinned local media and deterministic project fixtures. Each test must emit the event catalogue and evidence bundle in §8.

| Test ID | Scenario | Setup and action | Primary observations |
|---|---|---|---|
| R2-DQ-01 | Idle interactive baseline | F01 1080p/30 single-track project; repeated scrub/seek/play interactions with no competing work | Baseline input-to-present, admission and frame distributions |
| R2-DQ-02 | Export saturation with interactive reservation | Fill all non-interactive job slots with final exports; submit interactive preview requests | Reserved slot behavior, admission decisions, queue status and input-to-present |
| R2-DQ-03 | Sustained interactive burst | Maintain a stream of interactive requests while background preview and export remain eligible | Consecutive interactive admissions, burst cap, non-interactive service and queue age |
| R2-DQ-04 | Background/export alternation | Keep both classes eligible under a one- or two-slot profile; repeatedly release and admit | Alternation trace, per-class queue waits and service counts |
| R2-DQ-05 | Same-class blocked head | Queue an infeasible large request ahead of smaller same-class requests; release resources in controlled steps | Bypass count, head-of-class blocking after limit, eventual service when feasible |
| R2-DQ-06 | Queue saturation and overload | Fill bounded queue, submit additional requests and interactive requests under no-fit conditions | Explicit rejection/blocked/degraded response, bounded memory and no silent wait |
| R2-DQ-07 | Mixed media contention | F02 layered 1080p project: simultaneous decode/effects/preview/export with real Android codec paths | Interactive latency/FPS, codec session use, queue wait, actual memory/resource state |
| R2-DQ-08 | Cancellation and lease cleanup | Cancel queued and active preview/export work at defined stages; submit replacement work | Ack latency, terminal state, matched resource release, reuse and leak counters |
| R2-DQ-09 | Thermal/foreground transition | Run bounded mixed workload while monitoring thermal status; background/foreground the app without process-kill injection | Status response, scheduler behavior and correlation with thermal/foreground state |
| R2-DQ-10 | Repeated sustained contention | Repeat R2-DQ-03/04/07 for a predeclared sustained window, then drain all work | Maximum queue wait, starvation, memory trend, cleanup and repeatability |

Use F01 for baseline, F02 for mixed contention and F06 only when the Android audio path is integrated and explicitly included. R2-DQ-09 records environmental and lifecycle context; it does not close the broader R6 gate. No R4 output parity or R7 multi-studio conclusion may be inferred from these tests.

## 7. Threshold-to-test-to-report mapping

Thresholds below are carried forward from PR #6's Rendering Qualification Specification and PR #9's R2 policy document. They are proposed engineering targets, not current device measurements or product promises.

| Threshold | Executable test(s) | Calculation | Required report field | Failure disposition |
|---|---|---|---|---|
| Interactive admission decision P95 ≤ 250 ms when a feasible reservation exists | R2-DQ-01, 02, 03, 07 | P95 request-to-admission-decision | `interactive_admission_p95_ms`, sample count, max, feasibility context | R2 FAIL for tested profile |
| Blocked/degraded response P95 ≤ 100 ms when no reservation is feasible | R2-DQ-02, 06 | P95 request-to-explicit-blocked/degraded event | `blocked_response_p95_ms`, reason distribution, missing-response count | R2 FAIL if threshold missed or response absent |
| Interactive input-to-present P95 ≤ 100 ms | R2-DQ-01, 02, 03, 07, 10 | P95 matched input-to-first-presented-frame | `input_to_present_p95_ms` by scenario | R2 FAIL for tested profile |
| Interactive input-to-present P99 ≤ 200 ms | R2-DQ-01, 02, 03, 07, 10 | P99 matched input-to-first-presented-frame | `input_to_present_p99_ms`, sample count and max | R2 FAIL for tested profile |
| No interactive request waits >2 s without explicit status/degraded response | R2-DQ-02, 03, 06, 10 | Maximum request-to-start or request-to-explicit-status interval | `interactive_silent_wait_max_ms`, missing-status count | R2 FAIL on any silent wait >2,000 ms |
| Background preview maximum wait ≤30 s for bounded profile | R2-DQ-03, 04, 05, 07, 10 | Maximum eligible request-to-start queue wait | `background_preview_queue_wait_max_ms`, eligible count | R2 FAIL on any eligible wait >30,000 ms |
| Final export maximum wait ≤120 s for bounded profile | R2-DQ-02, 03, 04, 07, 10 | Maximum eligible request-to-start queue wait | `final_export_queue_wait_max_ms`, eligible count | R2 FAIL on any eligible wait >120,000 ms |
| Safe cancellation and lease/resource cleanup under contention | R2-DQ-08, 10 | Cancel ack and per-resource release intervals; acquire/release balance | `cancel_ack_p95_ms`, `cleanup_max_ms`, unmatched lease/resource counts | R2 FAIL on leaked resource, false success or invalid terminal state |
| Deterministic policy traces and overload outcomes | R2-DQ-02 through 08 | Compare normalized decision traces for identical deterministic replay inputs | `policy_trace_digest`, decision counts, rejection/degradation counts | Inconclusive if trace identity cannot be established; FAIL for policy invariant violation |

A request that is resource-infeasible for the complete observation window is not evidence of a scheduler fairness pass. The report must classify it as blocked/infeasible and identify the resource constraint. Queue-wait thresholds apply to eligible requests whose required resources become available under the declared workload profile. The workload must be designed so eligible background and export requests have a release opportunity; otherwise the test is inconclusive for time-bound service.

## 8. Required evidence bundle and report schema

One evidence bundle per device × build × workload × repetition:

1. `run.json`: run ID, test ID, repetition, start/end, outcome, source SHA, APK SHA-256, device identity/build fingerprint, API/ABI, toolchain and benchmark configuration.
2. `fixture-manifest.json`: fixture/project/settings IDs and SHA-256 digests for every source asset and project input.
3. `scheduler-events.jsonl`: complete ordered event stream with monotonic timestamps and correlation IDs.
4. `metrics.json`: raw sample arrays or lossless histogram representation plus P50/P90/P95/P99/max/min/count for each metric.
5. `perfetto-trace.perfetto-trace`: system trace for each measured scenario or a documented representative trace set, with app trace sections correlated to scheduler events.
6. `macrobenchmark/`: Macrobenchmark output, frame timing and trace-section metrics where applicable.
7. `logcat.txt`: filtered test-process logs with timestamps; no private media or secrets.
8. `resource-samples.jsonl`: memory, codec session, GPU/context, thermal, battery and queue/lease samples.
9. `output-validation.json`: output existence/readability and fixture metadata checks needed to establish the workload completed; this is not R4 pixel/audio parity.
10. `junit/`: instrumentation and benchmark test result XML.
11. `checksums.sha256`: SHA-256 for every evidence artifact.
12. `qualification-report.md`: threshold matrix, result, device envelope, exclusions, failure analysis, limitations and R2 disposition.

Aggregate report fields must include:

- device/build profile identity and all exact hashes;
- workload/test/repetition counts and invalid/excluded repetitions with reasons;
- every threshold's target, measured P50/P95/P99/max, sample count and pass/fail;
- eligible, started, queued, rejected, blocked, degraded, cancelled and completed job counts by workload class;
- queue-wait distribution and maximum by class;
- starvation/silent-wait events and durations;
- resource acquire/release counts and unmatched handles;
- thermal transitions and run interruptions;
- raw artifact paths and SHA-256 digests;
- final disposition: PASS, CONDITIONAL, FAIL or INCONCLUSIVE for the exact profile only.

The existing `QualificationRunEvidence` can remain the top-level identity envelope, but its current `QualificationMetrics` does not represent all R2 metrics. A follow-on implementation must extend the evidence model through a versioned extension or a separate R2 report schema; do not silently reinterpret existing fields or mutate the accepted JVM baseline in this scope document.

## 9. Repeatability, exclusions and decision rules

- Minimum three valid repeat runs per workload/device/build profile; five recommended for final percentile summaries.
- Every repeat must use identical source SHA, APK SHA, fixture manifest, project, settings, policy configuration and device build identity.
- A device reboot, thermal state outside the declared envelope, foreground interruption, OS update, APK change or fixture/settings change starts a new batch.
- Warm-up and excluded samples must be defined before execution. Never remove a slow sample after observing the result without a recorded, reproducible exclusion reason.
- Report both cold and warm results where the scenario depends on cache or codec initialization.
- Any missing request status, unmatched lease, duplicate terminal event, resource leak, policy invariant violation or corrupted workload completion is a failure or invalid run; it is not a percentile outlier to discard.
- A test with no eligible service opportunity for a queued class is INCONCLUSIVE for that class's time-bound service threshold.
- PASS is per exact device/build/workload envelope only. CONDITIONAL requires a precise restriction/fallback. FAIL blocks the tested profile. INCONCLUSIVE means evidence is insufficient or invalid.
- CI/JVM success is supporting contract evidence only; it never substitutes for Android instrumentation or physical-device evidence.

## 10. Follow-on implementation sequence and authorization boundary

DQ1 is the scope/specification deliverable. The implementation phase must be separately authorized and should proceed in this order:

1. Confirm the Android application integration target and supported min/target SDK, build variants and existing app scheduler boundary. The current repository has no Android app module; do not invent package IDs or SDK targets.
2. Add a separate Android harness/benchmark module only after the application integration target is selected and authorized.
3. Implement a thin Android instrumentation adapter that reports actual device identity, codec capabilities, resource ownership and monotonic events. Keep the JVM scheduler as the policy authority unless a separately reviewed design changes that boundary.
4. Implement deterministic workload drivers and test-only fault hooks without changing policy behavior.
5. Wire Macrobenchmark/Perfetto and evidence export; validate trace completeness on an emulator or test device for wiring only.
6. Run physical-device qualification on the declared entry, mid-range and high-end devices; collect at least three valid repetitions per workload.
7. Publish per-profile results and update the R2 gate ledger only after exact-source evidence review.

Before any future workflow trigger, inspect queued/running/completed workflow and job state for the exact target SHA. Do not rerun completed or passed jobs. A documentation-only DQ1 change must not trigger the existing JVM workflow because it changes only `docs/**`.

## 11. Baseline preservation record

This workstream is additive and documentation-only.

- PR #9 remains open/draft/unmerged at `b2a5e3d2ca134cb5f94412d266bc7d21717e83e7`.
- PR #5, #6, #7 and #8 remain separate open/draft/unmerged baselines.
- No scheduler source, JVM test, Gradle build, workflow, Android app source or qualification ledger in PR #6 is changed by this document.
- This DQ1 branch is based on the exact PR #9 head and is intended to target the PR #9 branch as a separate draft follow-on.
- No workflow is dispatched by this documentation-only change.
- No Android integration, APK, physical-device run, merge, deployment, release or R4–R7 work is performed.

**DQ1 exit condition:** the instrumentation event contract, metric definitions, physical-device workload matrix, threshold-to-test mapping and evidence bundle are specified and reviewable. DQ1 completion does not mean R2 is qualified. R2 remains OPEN until the separately authorized Android implementation and physical-device evidence satisfy the required thresholds.
