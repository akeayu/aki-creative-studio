# A2-4 — Media Capability and Render Feasibility Prototype

**Status:** JVM contract prototype. It is not an Android media implementation and does not claim codec, GPU, throughput, thermal, or device qualification.

## Objective

Make media support decisions explicit and testable before any Android adapter or editor integration is selected. A capability is supported only when the reported codec, direction, profile, dimensions, frame rate, bit depth, and chroma format satisfy the requested workload.

## Implemented

- Normalized media workload descriptors for codec/profile/direction, dimensions, rational frame rate, bit depth, and chroma.
- Device capability snapshots with separate decoder/encoder and hardware/software entries.
- Deterministic capability resolution. Hardware is preferred; software is an explicit fallback and can be disabled. No profile or format is guessed.
- A render feasibility planner that requires every source decoder and the selected output encoder to be supported before returning a plan.
- A render-job state machine with validated transitions, terminal-state protection, and idempotent cancellation.
- Explicit preview approximations. Final-render specifications reject proxy, reduced-resolution, simplified-effect, or reduced-sample flags.
- Output verification that checks readability, codec, dimensions, frame rate, minimum duration, and configured audio properties before success.

## Verification

Run:

```bash
gradle --no-daemon --stacktrace -p prototypes/ucd clean test
```

Tests cover hardware preference, software fallback policy, unsupported profiles, resolution/frame-rate/bit-depth/chroma rejection, rational frame-rate comparisons, decoder+encoder planning, render lifecycle, terminal states, cancellation, preview/final separation, and output verification.

## Platform boundary and limitations

- This prototype uses deterministic fixtures. It does not call Android `MediaCodec`, `MediaExtractor`, `MediaMuxer`, Media3 Transformer, OpenGL ES, Vulkan, Filament, or device drivers.
- Reported capability snapshots must later be populated by a platform adapter and include source/API/device identity and observation time before they can be treated as device evidence.
- It does not decode frames, render effects, mix audio, encode media, measure FPS/latency/memory/thermal behavior, or prove preview/final pixel parity.
- It does not yet implement bounded render queues, frame backpressure, proxy generation, GPU context recovery, checkpoint/resume, or export-file inspection against real media.
- A planner match means only that a reported capability entry satisfies the declared request. It is not proof that a device will sustain the workload.
- Android adapter work, representative media fixtures, real-device codec probing, rendering benchmarks, and device qualification remain separate follow-on work. Prototype 5 remains held.

## Decision record

Keep media capability resolution and render lifecycle platform-neutral. Add Android-specific adapters only after the platform boundary can report exact codec/profile/size/rate/bit-depth/chroma support and the device test matrix is available. Keep Media3 Transformer as a possible selected-transform utility, not as a claim of a complete non-linear editor engine.
