# A2 Bounded Rendering Feasibility Experiment

**Status:** JVM contract experiment; not an Android renderer or benchmark.  
**Baseline:** Prototype 5 plus the A2 investigation report.  
**Scope:** Bounded resource admission and preview/final semantic parity.  
**Date:** 2026-12-25.

## Question and hypothesis

Can the rendering architecture express enforceable resource limits and detect semantic divergence between preview and final render without coupling the canonical creative document to a particular Android media engine?

Hypothesis: a resource admission coordinator can prevent overcommitment against explicit decoder, encoder, GPU-unit, concurrent-job, queue and estimated-memory budgets; a separate semantic signature can detect timeline/effect/audio/color differences while allowing explicitly declared preview-only quality approximations.

## Implemented experiment

### 1. Resource admission

`RenderResourceCoordinator` accepts requests with:
- workload class (interactive preview, background preview, final export);
- decoder-session count;
- encoder-session count;
- GPU budget units;
- estimated memory bytes.

It enforces:
- maximum concurrent jobs;
- per-resource aggregate budgets;
- per-request hard limits;
- bounded FIFO queue;
- duplicate job-ID rejection;
- explicit lease ownership;
- stale/duplicate lease rejection;
- queued cancellation;
- deterministic promotion after release.

The queue is intentionally FIFO. This avoids silently starving older jobs but can cause head-of-line blocking when a large request precedes a smaller request that could otherwise fit. This is an exposed policy tradeoff, not a solved scheduling policy. No priority preemption or fairness guarantee is claimed.

Resource values are estimates supplied by a caller. The coordinator does not measure or allocate actual memory, codec sessions, GPU contexts or device resources. It is a contract and deterministic model only.

### 2. Preview/final semantic parity

`RenderSemanticFrame` captures canonical semantic identity:
- frame index and presentation timestamp in project ticks;
- source sample identities;
- ordered effect IDs and versions;
- transform signature and blend mode;
- output color space;
- audio sample start/end boundaries.

`RenderSemanticParity` compares preview and final frame sequences and reports mismatched fields and frame indices. Preview passes may declare proxy source, reduced resolution, simplified effect or lower sample quality approximations. Final passes reject preview approximations.

This detects semantic contract drift. It does **not** compare rendered pixels, perceptual quality, GPU shader output, HDR tone mapping, codec quantization, audio waveform equivalence or visual color error. Those require real render outputs and device fixtures.

## Deterministic test matrix

Added 17 tests:
- 9 resource admission tests: all budgets, concurrency queueing, impossible requests, bounded queue, duplicate IDs, stale leases, queued cancellation, FIFO head-of-line behavior and promotion.
- 8 semantic parity tests: allowed preview approximation, effect ordering, timestamp drift, audio sample boundary, frame-count mismatch, final approximation rejection, color-space mismatch and source/transform identity.

The pre-experiment Prototype 5 suite contained 48 tests. Expected total after this addition: 65 tests. CI results must be inspected before claiming that total as passed.

## Findings and limits

1. Explicit resource budgets and leases can be modeled deterministically without Android dependencies.
2. A bounded queue is necessary; unbounded render submission is unsafe as a default.
3. FIFO is simple and predictable but can block smaller jobs behind a large request. A future scheduler decision needs measured interactive latency and export throughput objectives.
4. Memory estimates alone are not sufficient. Real adapters need measured peak memory, codec session limits, GPU budget, thermal state, device loss and cleanup.
5. Preview/final parity should be defined at the semantic layer before pixel-level tolerances are specified.
6. Preview approximations must be declared. They must not silently change frame timing, effect order, transform, source identity, color-space intent or audio sample boundaries.
7. Media3 CompositionPlayer is currently documented as early preview/experimental. Its published support includes single-asset, single-sequence and one video plus one audio sequence; multi-asset layouts and custom graphics engine integration are described as in active development. It is therefore a candidate for limited preview experiments, not a proven universal editor backend.
8. Media3 Transformer documentation warns that hardware codec/RAM limits can prevent high-resolution export and that encoder throughput can be the limiting factor in common workloads. This supports device/workload qualification rather than resolution promises.

## Exit criteria for this bounded experiment

- [x] Add deterministic budget admission model with bounded queue and explicit lease ownership.
- [x] Add semantic parity model with field-level mismatch reporting.
- [x] Add deterministic tests for queue and semantic mismatch behavior.
- [ ] Obtain exact-SHA CI results and inspect JUnit XML.
- [ ] Record the result and remaining limits after CI.

## Explicit non-goals

No Android SDK, MediaCodec, Media3, OpenGL ES, Vulkan, Filament, native code, APK, device execution, pixel renderer, audio engine, benchmark, production scheduler, workflow-dispatch trigger, merge, deployment or release is included. No claim of real device throughput, peak memory, thermal safety, sustained frame rate or pixel parity is made.

## Technical references

- Android Media3 Transformer troubleshooting: https://developer.android.com/media/media3/transformer/troubleshooting
- Media3 CompositionPlayer preview and current limitations: https://developer.android.com/media/media3/transformer/compositionplayer
- Media3 Composition model: https://developer.android.com/media/media3/transformer/composition
- Media3 transformations: https://developer.android.com/media/media3/transformer/transformations


## R1/R3 correctness correction (A2 follow-up)

The initial experiment established the admission and comparison contracts, but review identified correctness gaps. The separately scoped R1/R3 follow-up closes the deterministic JVM-model gaps below; it does not qualify Android resources or rendered pixels.

### R1 — overflow-safe accounting

- Aggregate decoder, encoder, GPU-unit and memory-byte totals use checked arithmetic.
- An addition overflow is treated as non-admissible capacity; it can never wrap into apparent free capacity.
- Snapshot aggregation uses checked arithmetic rather than `sumOf` with wrapping primitive addition.
- Active-job, queue and resource-budget invariants are asserted after admission, release, queued cancellation and promotion.
- Boundary tests exercise near-`Int.MAX_VALUE` session/GPU totals, `Long.MAX_VALUE` memory totals, exact maximum-budget admission and promotion after release.
- The coordinator remains an estimate-based ownership model; it does not allocate or measure device resources.

### R3 — canonical versioned semantic identity

- The earlier schema-v1 signature was superseded by schema version 2 in the R3-only follow-up and deterministic compact JSON encoding with a fixed declaration order.
- Presentation time includes a positive, reduced rational timebase and integer ticks.
- Transform identity uses fixed-point integer fields, avoiding platform-dependent floating-point string formatting.
- Effect identity includes canonical effect ID, implementation version and a SHA-256 digest of NFC-normalized, key-sorted, length-prefixed parameter data.
- Blend-mode and color-space identifiers use constrained canonical lowercase identifiers.
- Unknown schema versions and unknown quality/approximation identifiers are rejected rather than silently accepted.
- Round-trip, map-order invariance, rational-timebase, transform, effect-parameter and field-mismatch tests establish deterministic model behavior.

### Remaining qualification boundary

R1 remains a contract-only pass until Android adapters are measured against actual memory, codec, GPU and thermal behavior. R3 remains a semantic-model pass; it does not establish pixel, colorimetric, audio-waveform or encoded-output parity. Those remain R4/R5 device qualification work. R2 scheduling remains a separate implementation phase and is not included here.


### R3-only correction — schema v2 (this follow-up)

The R3 correction makes the canonical contract independently testable:

- **Golden signatures:** a checked-in canonical JSON fixture and fixed SHA-256 parameter digest pin the exact bytes. The test launches two fresh JVM processes and requires each output to match the fixture byte-for-byte; same-process encode/decode round trips are not used as a substitute for this cross-process check.
- **Typed parameters:** EffectParameterValue distinguishes NFC-normalized text, signed 64-bit integer, canonical decimal, Boolean, canonical enum ID, ordered arrays and recursively canonical objects. The versioned binary encoding uses explicit type tags, UTF-8 byte lengths, deterministic unsigned UTF-8 key ordering and nested object collision rejection. Decimal trailing zeros and negative/positive zero normalize; arrays preserve order. Parameter canonicalization version 2 is included in effect identity.
- **Collision and normalization tests:** Unicode NFC key collisions are rejected at top-level and nested-object scope; equivalent Unicode and decimal values normalize identically; distinct types, arrays and length-framed structures remain distinguishable.
- **Versioned transforms:** transform schema v2 explicitly declares coordinate space (CANVAS_NORMALIZED, CANVAS_PIXELS, WORLD_UNITS) and dimensions (TWO_D, THREE_D). Canvas spaces are 2D-only; world space supports 2D/3D. Translation, pivot and skew use integer micro-units, scale uses integer micro-scale, and rotation uses millidegrees. Unsupported versions and incompatible coordinate-space/dimension combinations are rejected.

These tests validate deterministic semantic serialization and transform contract shape only. They do not prove cross-language canonicalization, renderer adapter equivalence, pixel/color/audio parity or device qualification. Any future change to the canonical encoding requires a new explicit version and new golden fixture; do not silently rewrite schema-v2 goldens.
