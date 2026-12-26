# DQ3.1 — Android decode-to-Surface integration contract

**Status:** Architecture contract only; no rendering implementation.
**Parent baseline:** DQ1 Android scheduler adapter PR #12, source SHA `c1352f709f91a8e68f3961b785ab9fa96bc8d4c7`.
**Dependency:** Accepted DQ2 Android app/instrumentation scaffold and canonical R2 scheduler policy.
**First vertical slice:** App-private deterministic MP4 fixture → MediaExtractor → MediaCodec video decoder → app-owned SurfaceView Surface → observed frame-render events → deterministic teardown.
**Explicit non-goals:** Timeline UI, multi-track compositing, effects, audio playback/mixing, video encoding/export, camera, AI, cloud/provider access, user-media browsing, release/deployment.

## 1. Architectural decision

Use Android platform `MediaExtractor` + `MediaCodec` for the first decode-to-Surface vertical slice. This is the narrowest path that exposes codec selection, configure/start, output-surface lifecycle, frame timestamps, codec errors and cancellation directly to qualification instrumentation.

Keep Jetpack Media3 Transformer as a later candidate for selected trim/transcode/export workflows, not as the first preview-renderer abstraction. Transformer is an editing/export API built on MediaCodec and OpenGL; adopting it for export does not remove the need for an explicit preview surface, scheduler/resource lifecycle and device-backed cancellation contract. Re-evaluate after the direct decoder vertical slice.

Do not introduce OpenGL effects, Vulkan, Filament, native C++/NDK, or a general-purpose rendering engine in DQ3.1. The first proof is decode and present an unmodified video frame. A separate GPU-processing increment can follow only after the decoder/surface contract is stable.

## 2. Component boundaries

```text
DQ3 Workload Driver
  └── PreviewDecodeCoordinator
       ├── CapabilityResolver (read-only inventory and exact format decision)
       ├── Canonical R2 Scheduler Adapter (existing admission policy; no fork)
       ├── Android Media Resource Ledger (real session/surface ownership)
       └── VideoDecodeSession
            ├── MediaExtractor (selected video track and compressed samples)
            ├── MediaCodec (selected decoder, asynchronous callbacks)
            └── RenderTarget (SurfaceView Surface; lifecycle owner external)
                 └── Android display compositor
```

Responsibilities:
- **CapabilityResolver:** maps a fixture's actual track format to one concrete advertised decoder and returns `SUPPORTED`, `DEGRADED`, `UNSUPPORTED`, or `UNKNOWN`, with reason codes. No silent format substitution.
- **PreviewDecodeCoordinator:** orchestrates request → admission → session creation → decode → render observation → terminal state. It owns no Android Surface.
- **Canonical R2 Scheduler Adapter:** remains the admission/fairness policy authority. DQ3 maps real resource reservations into the existing request/lease seam; it must not fork or silently alter PR #9 policy.
- **Android Media Resource Ledger:** tracks concrete ownership and release for each codec session, extractor, surface reference and any explicit image/buffer allocation. Estimated bytes and observed process memory are separate measurements.
- **VideoDecodeSession:** owns the extractor and codec lifecycle, callback serialization, input sample queueing, EOS, errors and cleanup.
- **RenderTarget:** owns SurfaceView/Surface lifecycle. The codec borrows a valid Surface while the target generation is active; codec teardown must not release a Surface owned by the view.

## 3. First-slice data contracts

### 3.1 Source and track descriptor
- Source is a checked-in, generated or app-private test fixture only.
- Identify the fixture by stable ID, SHA-256, byte length, container MIME and fixture-manifest digest.
- Resolve tracks using `MediaExtractor`; record selected track index, MIME, width, height, frame rate when present, rotation, duration, profile/level, color metadata and sample count where discoverable.
- Use presentation timestamps from the source samples. Do not synthesize constant frame rate when the file has variable frame timestamps.
- No arbitrary user URI, external storage scan, network URL or provider source in the first slice.

### 3.2 Capability decision
A decision must carry:
- Fixture and track identity/digest.
- Selected codec name and canonical name, encoder=false.
- Hardware/software/vendor/alias classification when API exposes it.
- MIME, profile/level, dimensions, frame-rate request, color format, required features and output-surface mode.
- The exact capability query result and API level.
- Decision status and machine-readable reason.
- Fallback decision, if any, as a separate explicit attempt and event.

The resolver must not infer a hardware guarantee from a codec name. If performance points are null or empty, record unknown/no published guarantee; do not invent a throughput guarantee.

### 3.3 Session contract
A session is created only after scheduler admission and a valid RenderTarget generation.

Required lifecycle:
`NEW → RESERVED → CONFIGURING → CONFIGURED → RUNNING → DRAINING → COMPLETED`
Failure and cancellation may terminate from any nonterminal state:
`FAILED`, `CANCELLED`, or `BLOCKED`.

Rules:
- Configure the selected decoder with the selected track format and current valid Surface.
- Use one explicit asynchronous callback model for the first slice; register callbacks before configure and deliver them on a dedicated HandlerThread/Looper.
- All codec state transitions are serialized on the session's codec thread. Do not block callback threads on UI, storage, or long-running work.
- Feed compressed samples from the selected extractor track, preserving source presentation timestamps and flags.
- Release each output buffer exactly once. Render only while the Surface generation is valid; discard output if the target has been invalidated or cancellation has been requested.
- Detect output-format changes, codec errors, input EOS, output EOS, timeout and unexpected callback after terminal state.
- Treat `MediaCodec.CodecException` diagnostic information as evidence; do not expose vendor-private data as a user-facing guarantee.
- Codec callbacks and frame-render callbacks must be correlated to run, job, session, surface generation and sequence IDs.

### 3.4 Surface ownership and lifecycle
- First slice uses a `SurfaceView`-backed Surface, created/destroyed by the Android view lifecycle.
- The RenderTarget publishes an immutable generation ID and validity state; a stale Surface reference cannot be used after destruction.
- On `surfaceDestroyed`, stop scheduling new output immediately, invalidate the generation, and request session cancellation or a supported surface transition. Do not continue rendering to a destroyed target.
- SurfaceView owns its Surface lifecycle. VideoDecodeSession never releases the view-owned Surface.
- Surface replacement is not assumed to work across different surface usage types or vendor codec implementations. Reconfigure/recreate the decoder if the API/device contract does not guarantee a compatible switch.
- No ImageReader/software pixel-copy path in the first slice; it would change the output usage path and confound the baseline.

## 4. Timing and evidence semantics

Use `SystemClock.elapsedRealtimeNanos()` for event durations and a single monotonic timebase across request, admission, codec callbacks and frame events. Wall-clock time is diagnostic only.

Record separate timestamps:
1. User/test request.
2. Scheduler admission decision and lease acquisition.
3. Extractor open and selected track.
4. Codec create/configure/start.
5. First input sample queued.
6. First output buffer available.
7. First output buffer released for rendering.
8. `MediaCodec.OnFrameRenderedListener` callback with media PTS and callback nanoTime.
9. FrameTimeline/Perfetto display presentation when available.
10. Cancellation requested, codec stop/release completed, resource lease released and terminal acknowledgement.

Do not label these as interchangeable:
- **Decode latency:** first compressed input → decoded output callback.
- **Codec-to-Surface render observation:** output release → codec frame-render callback.
- **Input-to-codec-render:** request/input event → codec frame-render callback.
- **Actual display presentation:** FrameTimeline/SurfaceFlinger trace evidence, if collected.
- **Preview FPS / dropped frames:** derived from source PTS and observed rendered/presented frame sequence with documented denominator and discontinuity handling.

The `OnFrameRenderedListener` is informational and may be delayed/batched; it is not, by itself, a precise physical display scanout timestamp. Keep callback timing and Perfetto FrameTimeline evidence separate. Missing trace support must be reported as unavailable, not silently substituted.

Every event retains the DQ2/DQ1 identity envelope: schema version, run ID, workload/test ID, repetition, device profile/fingerprint, source SHA, installed APK SHA-256, fixture-manifest SHA-256, settings SHA-256, trace ID, monotonic sequence and monotonic timestamp. Preserve the existing DQ2 smoke output and DQ1 event records unchanged.

## 5. Resource accounting and scheduler bridge

Real resources and estimates must not be conflated.

| Resource | Ledger representation | Release evidence |
|---|---|---|
| Decoder session | Actual active codec instance count, selected codec and session ID | codec stop/release returned; terminal state |
| Extractor | Actual open extractor count | extractor release completed |
| Render Surface | Surface generation/reference ownership, validity | target destroyed/released by its owner |
| CPU-side sample/buffer | Actual owned byte count where allocated | buffer returned/discarded and ownership cleared |
| Image/texture/GPU memory | Exact only if platform exposes it; otherwise estimate/unknown | API-specific release plus observed process/trace evidence |
| Process memory | PSS/RSS/native/graphics PSS snapshots | before/during/after comparison; not a per-codec allocation claim |

Rules:
- Scheduler admission must occur before allocating a decoder session or other scarce media resource.
- A lease records both requested resource vector and actual acquired-resource observations.
- Any reservation-to-acquisition mismatch is an explicit failure/adjustment event; do not silently overcommit.
- Resource accounting uses checked arithmetic and bounded counts. Unknown GPU bytes are not represented as zero.
- Release each lease exactly once after all resources covered by that lease have completed cleanup.
- Queue policy remains unchanged in this increment. If the real workload reveals that the current abstract budget cannot model device resources, document the mismatch and propose a separate policy revision rather than changing policy inside the adapter.

## 6. Cancellation and cleanup contract

Cancellation is idempotent and job-scoped. A cancellation request is not a cancellation acknowledgement.

### Queued cancellation
1. Mark cancellation requested.
2. Remove queued request through the canonical scheduler.
3. Confirm exactly one cancellation acknowledgement.
4. Confirm no codec or extractor was created.
5. Confirm queue capacity is available and lease count unchanged.

### Active cancellation
1. Atomically transition the job to cancellation-pending; reject new input samples.
2. On the codec thread, stop feeding extractor samples and prevent new render releases.
3. Release/discard any callback-owned output buffers exactly once.
4. Stop and release the codec according to its current state; capture stop/release exceptions separately.
5. Release the extractor and app-owned resources.
6. Invalidate the session's surface generation reference; do not release a view-owned Surface.
7. Verify resource ledger counts return to baseline and release the scheduler lease exactly once.
8. Emit one terminal `CANCELLED` event and one acknowledgement only after cleanup is complete.

Additional rules:
- If the codec is unresponsive, record a cleanup timeout and keep the job `FAILED`/cleanup-incomplete; do not report successful cancellation or release the lease prematurely.
- Late callbacks after cancellation/terminal state must be ignored safely and counted as late events; they must not resurrect a job or double-release a buffer.
- Surface destruction, Activity recreation, process backgrounding, codec error and repeated cancel requests are independent failure-injection cases.
- No forced process kill is counted as successful cleanup.

## 7. Failure taxonomy and required cases

At minimum test:
- No matching decoder; unsupported MIME/profile/level/size/rate.
- Codec exists but configure/start fails.
- Surface invalid before configure, during decode, and during output.
- Surface destroyed/recreated while active.
- Malformed/truncated fixture, extractor error, corrupt sample, EOS edge.
- Codec error, timeout, device memory pressure and low storage.
- Queue full / reservation unavailable before codec allocation.
- Cancel queued, after admission, during configure, during decode, during frame output, after EOS and repeated cancel.
- Late codec callbacks and duplicate cleanup attempts.
- Process background/foreground and Activity recreation.
- Thermal status change during sustained decode.

Every case records expected state, actual state, cleanup completion, lease disposition and artifact references. Unsupported hardware is a valid explicit outcome, not a test harness crash.

## 8. First-slice acceptance gates

DQ3.1 implementation must not start until the inventory doc (17) is populated with actual device data and a fixture profile is selected.

The vertical slice is accepted only when:
1. Exact device and codec capability inventory is complete, including unknowns and query errors.
2. One fixed, app-private MP4 fixture has a recorded SHA-256 and verified video track metadata.
3. A real MediaExtractor/MediaCodec session configures and decodes the fixture to a valid Surface.
4. At least one output frame is observed by the codec render callback; if claiming actual display presentation, attach FrameTimeline/Perfetto evidence.
5. Input/output/EOS/error event sequence is valid and trace-correlated.
6. Surface destruction and active cancellation terminate without leaks, duplicate release or stale-surface rendering.
7. Decoder, extractor and resource leases return to baseline after success, failure and cancellation.
8. Three repeat runs on the same device/build/fixture produce digest-bound evidence; performance targets are proposed from measurements rather than assumed.
9. DQ2 smoke test and DQ1 five-workload evidence remain unchanged and independently reproducible.

## 9. Explicit exclusions and change control

This contract does not authorize or implement:
- Video encoder/export pipeline or Media3 Transformer integration.
- Audio decode/playback/mixing or A/V sync qualification.
- OpenGL/Vulkan effects, compositing, 3D, camera capture or motion graphics.
- User media access, storage permissions, file picker, network, cloud or provider access.
- Changes to PR #9 canonical scheduler policy or PR #12 synthetic workloads.
- Product minimum SDK/support commitments, production signing, release, merge or deployment.

Any dependency addition, manifest permission, native library, new platform module, scheduler-policy change or access to user content requires a documented decision and explicit scope review.

## 10. Android API references

- `MediaCodecList` and codec discovery: https://developer.android.com/reference/android/media/MediaCodecList
- `MediaCodec` lifecycle, asynchronous callbacks and output Surface: https://developer.android.com/reference/android/media/MediaCodec
- `OnFrameRenderedListener` timing caveat: https://developer.android.com/reference/android/media/MediaCodec.OnFrameRenderedListener
- Codec hardware/software/performance capability metadata: https://developer.android.com/media/optimize/performance/codec
- Media3 Transformer (later export candidate): https://developer.android.com/media/media3/transformer
- Perfetto/system tracing: https://developer.android.com/topic/performance/tracing
