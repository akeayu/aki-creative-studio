# A2 Rendering Qualification Specification

**Status:** Proposed qualification contract; thresholds are initial engineering gates, not device-wide capability claims.  
**Date:** 2026-12-25  
**Applies to:** A2 rendering architecture qualification (R1–R7)  
**Baseline:** PR #5 head `eddbc268e2b46c645b386485b5c26555fca76dbe`  
**Scope:** Documentation only. This specification does not implement an Android renderer, change prototype code, or authorize device execution.

## 1. Purpose and qualification principles

This specification converts the A2 rendering findings into reproducible qualification gates. It defines what must be demonstrated before rendering architecture decisions can be treated as device-qualified.

Qualification is **profile-specific**. A pass on one device, Android build, codec path, resolution, effect set, or thermal condition does not qualify another. Report the exact tested envelope and unsupported combinations.

The seven gates are independent:

- **R1 — Admission contract:** bounded admission, accounting and lease ownership.
- **R2 — Scheduling policy:** workload-aware scheduling, latency protection and starvation bounds.
- **R3 — Semantic parity:** preview and final represent the same intended timeline operations.
- **R4 — Rendered-output parity:** actual frames, color, timing and audio meet output tolerances.
- **R5 — Device resource qualification:** memory, codecs, GPU, thermal and battery remain within measured limits.
- **R6 — Lifecycle and recovery:** cancellation, interruption, process death and resource loss recover safely.
- **R7 — Multi-studio concurrency:** representative combined workloads remain usable and correct.

A gate is **PASS** only when its mandatory evidence is attached to an exact source revision and all required repetitions meet the thresholds. **CONDITIONAL** means a narrowly documented profile can be supported with an explicit restriction or fallback. **FAIL** means a mandatory threshold or safety invariant is violated. **NOT RUN** is not a pass.

### 1.1 Evidence identity

Every qualification run must record:

- repository, source commit SHA, build variant, APK SHA-256 and build toolchain;
- device manufacturer/model, Android version/build fingerprint, API level, RAM, SoC, GPU and driver where available;
- storage type and free space; battery level/charging state; display mode and refresh rate;
- codec inventory and exact decoder/encoder name, profile, resolution, frame rate, bit depth and hardware/software path;
- fixture ID, asset checksums, project-document checksum, render settings and expected output metadata;
- run ID, test case ID, start/end time, repetition number and cold/warm state;
- raw traces, structured metrics, logs, output files and validation report checksums;
- deviations, environmental interruptions, excluded samples and reason for exclusion.

Do not aggregate results across different APK SHAs or materially different device/build configurations.

## 2. Qualification workload fixtures

Fixtures must be deterministic, versioned, locally available and checksum-pinned. No fixture may depend on a live provider, network download or personal media. Include synthetic source generation instructions or retain the generated fixture set with its manifest.

### 2.1 Core fixture catalogue

| ID | Workload | Fixture definition | Purpose |
|---|---|---|---|
| F01 | Basic 1080p edit | 1920×1080, 30 fps, 60 s SDR H.264 source; one video track; trim, scale and one simple transform | Baseline decode, preview and export |
| F02 | Layered 1080p | Three 1080p/30 fps video layers, 60 s; two overlaps, two transitions, alpha title and one audio bed | Multi-decoder, compositing and encoder contention |
| F03 | 4K proxy | 3840×2160, 30 fps, 120 s source; 1080p proxy; one crop/scale and one color effect | Proxy preview and full-resolution final |
| F04 | Typography/effects | 1080p/30 fps, 30 s; animated 2D text, masks, blend modes, particle layer and three ordered effects | Effect ordering, cache pressure and preview approximation |
| F05 | 2.5D/3D scene | 1080p/30 fps, 30 s; fixed camera path, bounded geometry, four textured materials, two lights and transparent overlay | GPU and scene-compositing contention |
| F06 | Audio stress | 48 kHz stereo, 10 min; four tracks, automation, fades, one resample and defined synchronization markers | Audio timing, mixing and A/V sync |
| F07 | Long timeline | 1080p/30 fps, 10 min; 12 tracks, 100 clips, 40 effect instances, markers and repeated autosave checkpoints | Timeline seek, memory trend and long-session stability |
| F08 | Local AI coexistence | F02 plus a pinned on-device model and fixed 10-minute inference request set; inference outputs fixed by model/version/input checksums | AI/render resource arbitration |
| F09 | Storage pressure | F03 plus controlled free-space levels at 20%, 10%, 5% and a bounded near-full test volume | Export failure handling and cleanup |
| F10 | Lifecycle interruption | F02/F03 with scripted backgrounding, surface recreation, process termination and cancellation points | Recovery and resource release |

### 2.2 Fixture rules

1. Store a manifest with SHA-256 for every source asset, proxy, model, project file and expected output.
2. Fix project frame rate as a rational numerator/denominator; do not use floating-point frame identity.
3. Define exact clip in/out points, transforms, effect IDs/versions/parameters, color-space intent, audio sample boundaries and expected duration.
4. Generate deterministic synthetic assets with fixed seeds. If a platform codec introduces nondeterminism, compare within the output tolerances in R4 and record codec identity.
5. Keep a small smoke subset (F01, F02, F06) and a full qualification subset (F01–F10). A smoke pass does not qualify the full matrix.
6. Reuse the same fixture revision for preview and final comparisons. Never compare outputs from different source or project revisions.
7. Keep fixture media free of personal data and external-service dependencies.

## 3. Device and run matrix

Use representative physical devices, not emulator-only results:

| Class | Minimum representative profile | Required workloads |
|---|---|---|
| Entry-level | 4 GB RAM class, lower-tier SoC/GPU, supported Android API floor | F01, F02 reduced, F06, F07, F09, F10 |
| Mid-range | 6–8 GB RAM class, mainstream SoC/GPU | F01–F07, F09, F10 |
| High-end | 8–12 GB RAM class, capable GPU and hardware codec path | F01–F10 |
| Flagship | 12 GB+ RAM class, current high-tier SoC/GPU | F01–F10 including concurrent F08 |
| Tablet | Large display profile with supported RAM/SoC class | F02, F04, F05, F07, F08 and sustained workspace interaction |

These are sampling categories, not Android compatibility promises. Record the actual hardware. At least two distinct physical models per class are required before making a class-level claim; otherwise state that evidence is device-specific.

For each device/profile, run:
- three cold-start repetitions and three warm repetitions for smoke workloads;
- five complete repetitions for each full qualification workload;
- a 30-minute sustained run for thermal/resource qualification;
- one controlled fault-injection repetition per mandatory R6 case, followed by a clean rerun;
- one baseline idle measurement and one workload measurement under the same screen, battery and ambient conditions.

Do not combine runs from materially different ambient temperature, power mode, battery/charging state or OS build without labeling the difference.

## 4. Instrumentation and telemetry contract

All events must share a monotonic clock domain or include a documented clock-correlation record. Every render operation carries a stable `projectId`, `sequenceId`, `jobId`, `frameRange`, `fixtureId`, `sourceSha` and trace/span ID. Avoid logging media payloads or personal content.

### 4.1 Required instrumentation

| Domain | Required signals | Collection method / evidence |
|---|---|---|
| UI and interaction | Input-to-present latency, seek latency, scrub response, frame deadline misses, UI jank | Android FrameTimeline / Perfetto traces; app-level monotonic event spans |
| Preview | Presented FPS, dropped/repeated frames, decode queue depth, frame age, startup-to-first-frame | Player/render callbacks and frame presentation timestamps |
| Decode/encode | Codec name/type, hardware/software path, configure/start/stop/release times, errors, input/output queue depth, throughput | MediaCodec callbacks and structured codec lifecycle events |
| Memory | PSS, Java heap, native heap, peak and time-series trend, allocation failures, low-memory callbacks | Debug.MemoryInfo, Runtime/Debug counters, ActivityManager memory class, Perfetto where available |
| GPU | GPU duration, queue wait, context create/loss, texture/render-target bytes where exposed | GPU/driver counters when available; app-level GPU spans; Perfetto/vendor tooling |
| Thermal/power | Thermal status transitions, throttling indicators, battery delta, charging state | PowerManager thermal status, BatteryManager, device thermal/performance traces |
| Audio | Sample rate, channel count, submitted/played sample positions, underruns, resampler configuration | AudioTrack/engine callbacks and AudioTimestamp correlation |
| Storage | Bytes read/written, write latency, free space, temp/proxy/cache/export sizes, cleanup result | App storage telemetry and filesystem/statvfs-equivalent measurements where supported |
| Lifecycle | Foreground/background, surface create/destroy, process recreation, cancellation requested/acknowledged, resource release | Lifecycle callbacks, process/session IDs, state-machine events |
| Output | Container, codec, dimensions, frame rate, duration, frame count, color metadata, audio stream metadata and checksums | Independent output inspection, not the renderer's own success flag alone |

### 4.2 Trace and metric definitions

- **Interaction latency:** monotonic time from input event acceptance to the first presented frame reflecting that input. Report P50, P95 and P99.
- **Preview FPS:** unique frames presented divided by elapsed presentation time; repeated frames do not count as new frames.
- **Dropped-frame ratio:** expected presentation slots without a new frame divided by total expected slots.
- **Export speed:** output duration divided by wall-clock render duration (x real time). Also report absolute duration.
- **Peak memory:** highest observed app PSS during the run; separately report native/Java breakdown when available.
- **Memory headroom:** `min(memory-class limit, device low-memory threshold)` minus measured app PSS. If a reliable limit is not exposed, mark the headroom measurement unavailable; do not infer it.
- **A/V sync error:** absolute difference between paired audio and video synchronization markers after accounting for their declared presentation timestamps.
- **Resource leak:** codec, audio, GPU or worker resource that remains owned after terminal completion/cancellation and the cleanup observation window.
- **Thermal stability:** thermal status and performance trend across the sustained test; report every transition, not only the final status.

Retain raw traces and per-run CSV/JSON summaries. Averages alone are insufficient; report percentiles, maxima, minima and time-series plots for sustained tests.

## 5. R1–R7 gates and acceptance criteria

### R1 — Admission contract

**Question:** Can the engine reject impossible work and prevent accounting overcommit?

**Required tests**
- Concurrent admission at exactly each configured limit and one unit above it.
- Decoder, encoder, GPU and memory budget exhaustion independently and in combination.
- Queue capacity boundary, impossible request rejection, duplicate job ID, stale/duplicate lease release.
- Queued cancellation and promotion after a lease is released.
- Overflow-safe aggregate accounting for every count and byte total.

**Acceptance**
- Zero admitted requests whose aggregate reservation exceeds any configured budget.
- 100% of impossible requests rejected before resource acquisition.
- Queue length never exceeds configured capacity.
- Duplicate IDs and stale/duplicate releases rejected deterministically.
- Cancellation removes queued work within 100 ms P95 in the deterministic contract test.
- Integer overflow is explicitly detected/rejected; no wraparound can create apparent free capacity.
- All contract tests pass on the exact source SHA.

**Evidence:** deterministic unit-test results, admission/release event sequence and invariant checker output.

**Current A2 status:** PASS for the existing deterministic contract and tests. The existing coordinator uses estimates; R1 does not prove actual device resource safety.

### R2 — Scheduling policy

**Question:** Does scheduling distinguish interactive preview, background preview and final export without starvation or uncontrolled contention?

**Required tests**
- Interactive preview arrival while background preview and export are queued/running.
- Large request ahead of small request; head-of-line behavior measured.
- Sustained mixed arrival over 30 minutes with randomized but seeded request sizes.
- Cancellation, thermal degradation and reduced-capacity feedback while work is queued.
- Queue saturation and overload behavior.

**Acceptance**
- Interactive preview admission decision P95 ≤ 250 ms when a feasible reservation exists; otherwise a bounded, explicit degraded/blocked response is returned within 100 ms P95.
- Under the qualified mixed workload, interactive input-to-present latency P95 ≤ 100 ms and P99 ≤ 200 ms.
- No interactive request waits more than 2 seconds without an explicit status/degraded response.
- Background jobs cannot consume capacity reserved for the configured interactive safety margin.
- Every queued job either starts, is explicitly rejected/cancelled, or reports a bounded timeout; no silent starvation. Maximum wait is 30 seconds for background preview and 120 seconds for final export in the bounded test profile.
- Scheduling policy and tie-breaking are deterministic for identical inputs.
- Any priority/preemption policy must demonstrate cancellation/cleanup correctness and cannot violate R1 budgets.

**Evidence:** scheduler policy specification, seeded arrival trace, per-class queue/admission latency distributions, starvation counters and overload outcomes.

**Current A2 status:** OPEN. Existing workload-class labels are not yet used to distinguish scheduling behavior; FIFO head-of-line blocking remains.

### R3 — Semantic parity

**Question:** Do preview and final passes describe the same intended edit, despite declared preview-only quality reductions?

**Required tests**
- Same fixture rendered in preview and final modes.
- Alter one semantic field at a time: source identity, frame index/PTS, effect order/version/parameters, transform, blend mode, color-space intent, audio sample boundaries and frame count.
- Canonical serialization round-trip for all compared signatures.
- Unknown signature schema/version and unsupported effect behavior.

**Acceptance**
- Exact match for frame identity, rational presentation timestamps, source sample identity, effect order/version/parameter digest, transform, blend mode, color-space intent and audio sample boundaries unless an explicitly versioned semantic rule states otherwise.
- Preview approximations are explicit, typed and limited to an allowlist; final output rejects every preview-only approximation.
- Any semantic mismatch produces a field-specific diagnostic with frame/range and expected/actual values or digests.
- Canonical signatures are stable across process restarts and supported serialization implementations.
- No unknown effect or schema version is silently treated as equivalent.

**Evidence:** semantic comparison report, canonical signature fixtures, mismatch corpus and exact-SHA tests.

**Current A2 status:** PASS for the current field-level deterministic model and tests. Parameter canonicalization and real renderer equivalence remain open work.

### R4 — Rendered-output parity

**Question:** Do actual preview and final outputs preserve frame, image, color and audio correctness within declared tolerances?

**Required tests**
- Export all applicable F01–F08 fixtures and independently decode the outputs.
- Compare reference and candidate frame count, presentation timestamps, source/effect alignment, crop/transform/alpha and color.
- Compare SDR and HDR only when the device/output path claims those modes.
- Compare audio sample count, waveform, channel layout, resampling and A/V synchronization.
- Verify output readability independently of the render job state.

**Acceptance**
- Frame count: exact match to the fixture's expected frame count.
- Video timing: no missing/duplicate presentation timestamp; per-frame timestamp error ≤ 1/4 frame period against the reference timeline, with cumulative end drift ≤ 1 frame period.
- A/V sync: absolute marker error ≤ 40 ms P95 and ≤ 80 ms maximum over the complete output.
- SDR deterministic reference path: exact pixel match where the same deterministic renderer and lossless output are used. For hardware/codec paths, report both pre-encode frame comparison and decoded-output comparison; decoded lossy output must meet a pre-approved fixture-specific tolerance (initial target: mean ΔE2000 ≤ 2 and P95 ≤ 5 for non-edge reference regions).
- HDR: no claim until metadata and transfer characteristics are independently verified; use an approved HDR reference and a separately calibrated ΔEITP tolerance before qualification.
- Audio: exact sample count and channel layout; no unexplained underruns, clipping or discontinuities. For deterministic PCM reference paths, residual RMS ≤ -60 dBFS; for lossy paths, publish codec-specific listening/measurement criteria before the run.
- Output must open and decode fully; container metadata, codecs, dimensions, frame rate, duration and color metadata must match the declared export profile.
- Renderer success status without independent output inspection is insufficient.

**Evidence:** output files and checksums, independent probe/decode report, frame-diff images/metrics, audio waveform/sample report and A/V sync report.

**Current A2 status:** OPEN. No actual rendered pixels, encoded media or waveform parity has been measured.

### R5 — Device resource qualification

**Question:** Can the tested device sustain the declared workload without unsafe memory, codec, GPU, thermal or power behavior?

**Required tests**
- Run F01–F09 on the appropriate device matrix.
- Measure cold and warm behavior, short burst and 30-minute sustained behavior.
- Exercise simultaneous decode, effects, encode and audio; add F08 on high-end/flagship profiles.
- Repeat with constrained free storage and low-memory pressure.
- Record hardware and software codec fallback separately.

**Acceptance**
- No app crash, ANR, OS low-memory kill, codec exhaustion or unrecovered GPU context loss in required repetitions.
- No resource reservation exceeds the R1 budget; actual measured peak must remain below the device's exposed app memory limit with at least 20% headroom. If the platform does not expose a reliable limit, require no low-memory callback/kill and publish the observed PSS envelope without claiming a percentage headroom.
- Codec sessions never exceed probed capabilities; all sessions are released within 2 seconds of terminal completion/cancellation.
- Preview during export meets R2 latency/FPS limits for the qualified profile, or the product explicitly switches to a documented degraded preview mode.
- 30-minute sustained run does not reach a severe thermal state; if thermal status reaches SEVERE, new heavy work is throttled/blocked within 1 second and the active job transitions safely without corrupt output.
- No unexplained monotonic memory growth greater than 5% of peak PSS across the final 10 minutes after warm-up; explain cache growth and show a stable plateau if this threshold is exceeded.
- Report export speed per profile. Initial target: F01 1080p/30 export ≥ 0.5× real time on entry-level and ≥ 1.0× on mid-range or higher. If the target is missed, classify the profile as restricted rather than hiding the result.
- Battery drain and temperature must be reported; no universal battery percentage threshold is claimed until a product-level session budget is approved.

**Evidence:** Perfetto traces, PSS/heap time series, codec inventory and lifecycle, GPU/thermal telemetry, battery delta, output validation and five-run distributions.

**Current A2 status:** OPEN. Current estimates are not actual memory, codec, GPU or thermal measurements.

### R6 — Lifecycle and recovery

**Question:** Does every interruption produce a safe terminal state, bounded cleanup and recoverable project/output state?

**Required fault-injection cases**
- Cancel while queued, preparing, decoding, effect processing, encoding, finalizing and verifying.
- Background/foreground transition during preview and export.
- Activity recreation and surface destroy/recreate.
- Process kill at each durable checkpoint; force-stop and relaunch.
- Simulated codec configure/start/dequeue/queue/stop/release errors.
- GPU context loss and surface loss.
- Audio route change, audio underrun and audio engine restart.
- Storage full, write failure, permission revocation and destination unavailable.
- Thermal severe transition and memory-pressure callback.
- Corrupt/truncated temporary output and interrupted final publication.
- Duplicate cancellation, late callback and stale completion event.

**Acceptance**
- Every injected failure yields exactly one terminal job state; no job remains indefinitely active.
- Cancellation acknowledgement P95 ≤ 500 ms; resource cleanup completes within 2 seconds for codec/audio/GPU resources after the cancellation signal, unless the OS has already killed the process.
- No partial output is presented as a completed export. Final output is atomically published only after independent verification; otherwise it is clearly marked incomplete and cleaned or retained as recoverable temp data.
- Project document and committed history remain valid after process death; recovery never silently discards a committed revision.
- Reopen/recovery completes within 10 seconds for the bounded F01/F02 project fixture on the qualified device, excluding first-time asset re-indexing.
- Retry is idempotent or creates a new explicit job identity; late callbacks cannot mutate a newer job.
- No leaked codec/audio/GPU resource remains after the cleanup observation window.
- All failure cases leave a diagnostic event with stage, error category, recoverability and cleanup outcome; no media payload or secret is logged.

**Evidence:** fault-injection script and seed, state-transition trace, before/after project checksums, resource census, temp/output directory inventory and recovery report.

**Current A2 status:** OPEN. Existing lifecycle state-machine tests do not exercise Android process death, driver loss or real resource cleanup.

### R7 — Multi-studio concurrency

**Question:** Can combined creative workloads coexist without unacceptable latency, resource overcommit or output corruption?

**Required profiles**
- M1: F02 video + title/effects + audio.
- M2: F03 4K source/proxy preview + export.
- M3: F04 typography/particles + F06 audio mixing.
- M4: F05 2.5D/3D + F02 video compositing.
- M5: F08 local AI inference + F02 preview/edit.
- M6: F07 long timeline + autosave + background proxy generation.
- M7: export + interactive edit + background asset indexing, with storage constrained by F09.

**Acceptance**
- R1 budgets remain valid under every profile; no unbounded queue or unbounded cache growth.
- Interactive latency and preview limits meet R2, or the system activates a documented safe degradation policy (for example, reduce preview resolution/effect fidelity, pause background work, or defer AI inference).
- Degradation never changes canonical timeline semantics or final-export settings silently.
- Final outputs meet R4 after concurrent workload ends.
- No deadlock, starvation beyond R2 limits, crash, ANR or unreleased resource.
- Autosave/recovery invariants meet R6 while rendering and AI tasks are active.
- Every resource arbitration decision is observable and attributable to a workload class.

**Evidence:** concurrent workload trace, per-class latency and throughput, memory/GPU/thermal timelines, degradation decisions, final output validation and recovery checks.

**Current A2 status:** OPEN. No multi-studio Android workload has been measured.

## 6. Failure injection catalogue

Use deterministic fault hooks in test builds. Each injection must identify the exact stage and trigger condition; avoid random unrepeatable device manipulation as the sole evidence.

| ID | Injection | Trigger point | Required observation |
|---|---|---|---|
| FI01 | Cancel queued job | Before admission | Removed once; no lease acquired |
| FI02 | Cancel active job | Each render stage | Terminal state, bounded cleanup, no false success |
| FI03 | Codec configure/start failure | Decoder and encoder setup | Safe fallback or explicit blocked/failed result |
| FI04 | Codec runtime error | During decode/encode | Error surfaced, resources released, output incomplete |
| FI05 | GPU context loss | During effects/3D | Context recreated or job safely fails; no stale surface use |
| FI06 | Surface recreation | Preview active | Renderer rebinds; no leaked surface or stale frame presentation |
| FI07 | Process death | Before/after each commit point | Valid project recovery and no false completed export |
| FI08 | Storage exhaustion | Temp write/final publish | No corrupted committed project; clear storage error |
| FI09 | Permission revocation | Source read/export destination | Safe stop, no infinite retry, explicit user-action requirement |
| FI10 | Thermal severe | Active preview/export | Heavy admission throttled; job state and output remain safe |
| FI11 | Memory pressure | Decode/effects/AI | Controlled cache eviction/degradation or explicit failure |
| FI12 | Audio underrun/route change | Playback/mix | Timing diagnostics and recoverable audio path |
| FI13 | Late/duplicate callback | After cancel/retry | Stale event ignored; new job state unchanged |
| FI14 | Corrupt temporary output | Verify/finalize | Independent validation rejects output; no success publication |
| FI15 | Cache/proxy corruption | Cache read | Rebuild or explicit invalidation; original source preserved |
| FI16 | AI task contention | During interactive preview | Scheduler protects interactive budget; AI work defers or degrades |
| FI17 | Queue saturation | Admission boundary | Bounded rejection/backpressure; no memory growth from queued requests |

For each FI case, capture precondition, injection seed, timestamp, expected state, actual state, resource census, output/project integrity and cleanup result. A test that merely observes an error log without verifying state and cleanup is incomplete.

## 7. Gate execution and decision record

### 7.1 Gate status ledger

| Gate | Existing evidence | Remaining qualification | Status |
|---|---|---|---|
| R1 Admission contract | Overflow-safe deterministic coordinator, checked snapshot totals, invariant checks and boundary tests at Int.MAX_VALUE/Long.MAX_VALUE | Android resource adapter and measured memory/codec/GPU/thermal behavior remain separate | PASS (JVM contract only) |
| R2 Scheduling policy | PR #9 deterministic workload-aware admission policy: interactive reserved job slot, bounded interactive burst, alternating background-preview/final-export service, bounded same-class bypass and no direct arrival bypass; exact-SHA CI run `51835961380`, 80 tests passed | Device-observed admission/input-to-present latency percentiles, wall-clock queue-wait/starvation bounds, real resource feedback and cancellation/cleanup under contention | OPEN (JVM policy contract implemented; device/time-bound qualification outstanding) |
| R3 Semantic parity | PR #7 v1 baseline plus PR #8 schema-v2 golden signature fixture; byte-for-byte verification across two independent JVM processes; typed recursive parameter canonicalization with NFC collision rejection, type tags, length framing and decimal normalization; versioned transforms with explicit coordinate spaces and supported 2D/3D dimensions; exact-SHA CI and 16 R3 tests | Renderer adapter equivalence and actual rendered-output comparison remain outside the semantic contract; R4 independently qualifies pixels, color, timing and audio | PASS (JVM semantic contract only) |
| R4 Rendered-output parity | None | Independent decoded frame/color/audio validation | OPEN |
| R5 Device resource qualification | None | Physical-device memory/codec/GPU/thermal/power evidence | OPEN |
| R6 Lifecycle and recovery | JVM state-machine tests only | Android fault injection, cleanup and crash recovery | OPEN |
| R7 Multi-studio concurrency | None | Combined device workloads and output correctness | OPEN |

**Disposition rationale after PR #8 review (exact head `03d5c8fdd04a4fbb541580d775b0f956e0e21db0`; parent PR #7 head `d4c9380268de1f93c60e5cd807826d1845e81911`):** R1 remains PASS at deterministic JVM contract level only. R3's previously open canonical-contract gaps are closed by PR #8's schema-v2 golden signature fixture, byte-for-byte checks across two separate JVM executions, typed recursive parameter canonicalization (including normalization and collision rejection), and versioned transform representation with declared coordinate spaces and supported dimensions. Exact-SHA workflow run `51831537390` passed on `03d5c8fdd04a4fbb541580d775b0f956e0e21db0`; JUnit evidence reports 77 tests, 0 failures, 0 errors and 0 skipped, including 16 R3 tests. Therefore R3 is PASS at JVM semantic-contract level only. This does not establish renderer-adapter equivalence, pixel/color parity, audio waveform parity, device resource qualification or Android behavior; those remain under R4–R7 and platform qualification.

**R2 disposition after PR #9 implementation (exact head `b2a5e3d2ca134cb5f94412d266bc7d21717e83e7`):** The deterministic JVM scheduler now distinguishes interactive preview, background preview and final export; protects an interactive job slot where the configured concurrency budget permits; bounds consecutive interactive admissions; alternates background/export service; and limits same-class bypass. Exact-SHA workflow run `51835961380` completed successfully with `BUILD SUCCESSFUL in 28s`; JUnit reports 80 tests, 0 failures, 0 errors and 0 skipped. R2 remains OPEN because the qualification contract also requires measured admission/input-to-present latency percentiles, wall-clock wait and starvation bounds, device resource feedback and cleanup under contention. Count-bounded JVM admission tests do not prove time-bounded service or Android performance.

A PASS marked “contract only” is not a device qualification pass. Product capability claims require R1–R7 evidence appropriate to the claimed profile.

### 7.2 Qualification record template

For each gate and device profile, publish:

- Gate ID and test case IDs;
- exact source SHA, APK SHA-256 and fixture manifest SHA-256;
- device/build/codec/driver details;
- test environment and run repetitions;
- threshold, measured value, percentile and pass/fail;
- raw evidence paths/checksums;
- failed cases, exclusions and rationale;
- known limitations and supported/unsupported profile;
- decision owner and date.

### 7.3 Exit and release rules

1. A2 rendering qualification is complete only when R1–R7 have explicit dispositions and the intended initial device profiles have passed their required evidence.
2. A CONDITIONAL result must state the exact restriction, fallback and user-visible capability boundary.
3. Any failure in data integrity, false-success publication, resource leak, crash/ANR or severe thermal handling blocks the affected profile.
4. Pixel/audio tolerance changes require a versioned rationale and fixture-specific reference update; do not loosen thresholds solely to make a failing run pass.
5. A change to renderer, codec path, effect implementation, color pipeline, scheduler or supported Android range invalidates affected qualification evidence.
6. CI/JVM tests verify contracts only. They cannot substitute for physical-device evidence.
7. No release, deployment or broad compatibility claim follows automatically from an A2 gate pass.

## 8. Execution sequence

1. Preserve the current R1/R3 deterministic baselines and close documented correctness gaps (including overflow-safe resource accounting and canonical semantic serialization) in separately authorized implementation work.
2. Define R2 policy and test it deterministically before introducing platform scheduling.
3. Implement Android instrumentation adapters only after the required implementation phase is explicitly authorized.
4. Establish F01/F02/F06 smoke evidence on one entry, one mid-range and one high-end device.
5. Qualify R4 output correctness before making preview/final fidelity claims.
6. Expand to F03–F10 and R5/R6, then run R7 combined workloads.
7. Publish a per-device/profile support matrix with explicit conditional and unsupported states.

## 9. Non-goals and scope boundary

This document does not:
- add or modify Kotlin/JVM prototype source or tests;
- implement Android MediaCodec, Media3, GPU, audio or AI adapters;
- create an Android APK or run device tests;
- choose a universal renderer or promise support for all Android devices;
- qualify HDR, 3D simulation or model inference without the specified evidence;
- change PR #5, Prototype 3, Prototype 4 or Prototype 5 baselines;
- authorize merge, deployment, release, production operations or further prototype phases.

The thresholds in this specification are initial qualification targets. They must be measured and, where hardware/platform constraints require it, explicitly revised through a versioned decision record before being used as product promises.
