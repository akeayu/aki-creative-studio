# A2 Additional Feasibility Investigation — Risk Register and Technical Findings

**Status:** Investigation report; candidate decisions only.  
**Research date:** 2026-12-25.  
**Branch baseline:** Prototype 5 head `016d2d0c4e626884354b1217bd6421fbbca358a4`.  
**Scope:** Rendering, 3D/effects, audio, AI, security and storage.  
**Boundary:** Documentation-only investigation. No Android SDK integration, APK, device access, production feature implementation, provider activation, merge, deployment or release.

## Executive assessment

The existing architecture is directionally sound but does not yet prove an integrated creative-production workload on Android. The largest unresolved risks are sustained resource contention across video decode, GPU effects, 3D, AI and audio; preview/final-render semantic parity; audio clock synchronization and route changes; untrusted project/media ingestion; and durable project storage across Android Storage Access Framework (SAF) providers.

A single all-in-one engine is not recommended. Preserve the universal creative document and command boundary, but compose specialized engines behind explicit contracts and a central resource-aware scheduler. Use capability declarations and measured workload profiles rather than device marketing tiers. Do not freeze the UCD schema or promise universal 4K/8K, real-time simulation or full-3D reconstruction before device evidence exists.

## 1. Rendering pipeline and preview/final parity

### Findings

- Android `MediaCodec` is asynchronous and buffer/session oriented; a production adapter must own codec lifecycle, input/output buffers, timestamps, surface ownership, cancellation and cleanup. A format capability match is not a throughput guarantee.
- Media3 Transformer is a useful candidate for conventional trim, transcode, composition and effect paths, but its own guidance notes that encoder throughput can be the limiting factor and that high-resolution input can fail on device resource limits even where capture is supported.
- Preview and final rendering must share document semantics and effect definitions, not necessarily identical execution paths. Every approximation needs an explicit quality label and a deterministic final implementation or a blocking unsupported result.
- Rendering needs bounded decode queues, bounded frame in-flight counts, backpressure, cancellation propagation, memory budgets, cache keys that include source revision/effect version/quality/color space, and cleanup for every terminal job state.
- GPU context loss, surface recreation, thermal throttling, process death and source-permission revocation must be modeled as recoverable or terminal states. Never publish partial output as a successful export.

### Candidate direction

Keep the existing staged pipeline: ingest/probe → decode → timeline evaluation → effect graph → compositing/3D → audio mix → encode → independent output verification. Evaluate Media3 Transformer for supported conventional transforms and direct MediaCodec only where custom frame graph or audio/video synchronization requires it. Treat GPU APIs as replaceable backends.

### Blocking experiments before A2 closure

1. Build a deterministic render fixture matrix: single clip, multi-track, title/effect stack, 2.5D scene, 3D scene, mixed audio, and long export.
2. Compare preview/final semantic output at frame boundaries, alpha, transforms, color conversion, effect ordering and audio timing.
3. Measure encode throughput, dropped frames, peak/steady memory, thermal headroom, cancellation latency and cleanup on a named device/build matrix.
4. Inject codec failure, surface loss, storage exhaustion, permission revocation and process death at each render stage.

**Risk:** High. **Status:** Open; no Android runtime evidence.

## 2. 3D, compositing, materials and effects

### Findings

- Filament is a credible Android real-time PBR candidate with OpenGL ES and Vulkan backends, material authoring, lighting, shadows and post-processing. It is a real-time renderer, not proof of a general offline VFX/simulation pipeline.
- A 2.5D depth/parallax scene and a true 3D scene are different execution classes. Single-image inferred geometry cannot reveal hidden surfaces reliably; the UI and export metadata must disclose estimated depth/geometry.
- Rich materials, particles, fluids, destruction and physics can overwhelm mobile GPU bandwidth, memory and thermal envelopes. Feature names must not imply physical simulation when the implementation is a shader approximation.
- A portable effect graph needs versioned node schemas, typed ports, color-space and timebase declarations, dependency/license metadata, deterministic seed policy, cache identity, preview approximation, final implementation, cancellation and explicit unsupported/fallback states.
- Asset preparation matters: mesh/texture budgets, texture compression, mipmaps, draw-call limits, shader compilation and runtime material compilation need separate qualification. Runtime material compiler size and shader compilation latency are product costs.

### Candidate direction

Evaluate Filament for interactive 3D viewport and product-scene rendering; retain a separate 2D compositor/effect graph and CPU/GPU simulation interfaces. Prefer glTF 2.0 interchange for static/animated scene assets where feasible, while keeping UCD references and editable creative operations engine-neutral. Do not commit to Filament as the only renderer until a representative Android prototype proves lifecycle, asset pipeline, memory and output requirements.

### Blocking experiments

- Prototype a representative product scene with transparent, metallic, rough, emissive and texture-heavy materials.
- Test OpenGL ES and Vulkan on low/mid/high-tier GPUs, including surface recreation and context loss.
- Benchmark particle counts, overdraw, texture memory, shader compile/warmup and thermal soak.
- Define a fidelity ladder: shader effect → screen-space/compositor effect → GPU simulation → true 3D scene; label each capability and fallback.

**Risk:** High. **Status:** Engine candidate identified; workload evidence absent.

## 3. Audio engine, timeline synchronization and export

### Findings

- Oboe is a strong candidate for low-latency interactive monitoring, recording and live input/output, but it is a native C++/NDK dependency with callback lifetime and stream-disconnection complexity. It is not itself a compressed-media decoder or a complete offline multitrack export mixer.
- Real-time callbacks must avoid blocking I/O, allocation, locks, network calls and UI work. Stream routing changes and disconnects require explicit close/reopen handling; callback-owned objects must outlive callback execution.
- Audio sample time, video presentation timestamps and sequence timeline ticks are distinct clocks. Resampling and route changes must not accumulate drift. Use integer sample positions and rational mapping to the sequence timebase.
- Bluetooth and other routes may have materially different latency/buffer behavior. Low-latency monitoring cannot be assumed across all routes.
- Offline export should use a deterministic mixer/render path separate from the interactive audio device callback, with explicit sample rate, channel layout, gain, clipping/limiting policy and encoder capability.

### Candidate direction

Use Android media APIs for compressed audio extraction/decoding and standard playback where sufficient; evaluate Oboe for latency-sensitive monitoring/recording only. Keep a platform-neutral audio graph and deterministic offline mixer contract. Use measured device/route timestamps to align audio and video.

### Blocking experiments

1. Validate drift over 30-minute and 2-hour mixed audio/video sequences.
2. Test wired, built-in speaker/mic, USB and Bluetooth routes, route changes, unplug/reconnect, focus loss and interruption.
3. Measure underruns/xruns, callback duration, input/output latency and resampling behavior.
4. Verify export waveform, channel mapping, sample count, duration, clipping and A/V sync independently.

**Risk:** High. **Status:** Contract only; no audio prototype or route tests.

## 4. AI inference, model lifecycle and consent

### Findings

- MediaPipe Tasks provides packaged task pipelines for common vision/audio/text tasks and is a practical candidate for segmentation, landmarks and related bounded tasks. ONNX Runtime offers a more general model runtime with CPU/XNNPACK and Android accelerator options; NNAPI performance is model/device specific and partitioning can reduce expected acceleration.
- A model fitting on disk does not prove it fits memory or meets latency/thermal targets. Model size, tensor dimensions, delegate support, quantization, preprocessing/postprocessing, concurrent sessions and warmup all affect feasibility.
- Local inference should remain the default for supported offline creative operations. Cloud-assisted processing must be optional, visible and gated by per-task consent, data minimization and explicit transfer details.
- Models, custom operators, prompts, generated files and model metadata are supply-chain inputs. Pin model digests and provenance; validate outputs and bound dimensions, duration, recursion, memory and execution time.
- AI planning must never equal execution authority. Proposed operations require schema validation, project/asset scope checks, user approval and transactional apply. Imported/generated content is untrusted.

### Candidate direction

Adopt provider-neutral inference adapters. Benchmark MediaPipe Tasks for task-specific vision pipelines and ONNX Runtime for custom/portable models; choose per workload, not globally. Add a model catalog with signed/hashed manifests, version compatibility, license/provenance, storage budget, offline availability and explicit removal. Do not make a cloud provider or IROKA runtime dependency mandatory.

### Blocking experiments

- Compare CPU/XNNPACK and available accelerator delegates on the same quantized and non-quantized models.
- Measure cold start, warm inference, peak memory, thermal behavior, battery impact and concurrent video decode.
- Validate segmentation masks, depth estimates and text/brand preservation on representative media.
- Threat-test prompt injection embedded in media/project metadata and malicious generated plans; assert no direct file/network/publish authority.

**Risk:** High. **Status:** Candidate runtimes identified; no model/device benchmark or provider integration.

## 5. Security, privacy and project trust boundaries

### Findings

Threat model must include malicious media parsers, malformed project archives, path traversal, decompression bombs, oversized dimensions, deeply nested graphs, hostile fonts/assets, poisoned model packages, prompt injection in imported content, token leakage, unauthorized cloud transfer, backup leakage and cross-project access.

Security controls should be mapped to OWASP MASVS groups: storage, cryptography, authentication/authorization, network, platform, code, resilience and privacy. MASVS is a verification framework, not a claim of certification.

Use app-private storage for sensitive project state and credentials. Android Keystore can keep key material non-exportable and optionally hardware-backed, but does not remove the need for key rotation, recovery and data-loss policy. Never log secrets, raw consent tokens or unnecessary media contents.

### Candidate direction

- Treat every imported file and project package as untrusted; inspect content signatures, enforce size/count/depth limits, extract into a sandboxed staging area and reject path traversal/symlink escapes.
- Use least-privilege permissions and SAF user-selected grants. Keep external processing behind a consent gateway with provider, purpose, payload scope and retention disclosure.
- Separate project authorization from engine execution; effect/model plugins receive capability-limited asset handles rather than arbitrary filesystem/network access.
- Define encrypted project package policy separately from internal app database encryption; document key loss and user-controlled recovery.
- Establish redacted audit events for consent, model/provider, approval, operation and export, with bounded retention.

### Blocking experiments

Archive/package fuzzing; malicious media corpus; permission revocation; backup/restore leak checks; Keystore invalidation/device-lock behavior; network egress assertions in local-only mode; cross-project isolation tests; dependency/model provenance checks.

**Risk:** Critical. **Status:** Threat model exists at a high level; no security verification evidence.

## 6. Storage, durability, recovery and portability

### Findings

- Android internal app-specific storage is private and suitable for sensitive state, but app-specific files are removed on uninstall. User-owned media and exports must not be stored only there if they are expected to survive uninstall.
- SAF provides user-mediated access to document providers and cloud-backed locations without broad filesystem permission. Provider URIs are not ordinary filesystem paths; operations can fail, become unavailable, or have different rename/write semantics.
- The current JVM transactional prototype uses local filesystem primitives. It does not establish atomic replacement or fsync semantics for SAF providers, removable storage, cross-volume operations or cloud document providers.
- Cache/proxy data must be regenerable and expendable; originals, project documents, recovery journals and exports need different retention and durability rules.
- Keystore-backed encryption introduces recovery dependencies: losing or invalidating the device key can make encrypted project data unrecoverable unless an explicit user-controlled recovery design exists.

### Candidate direction

Use an app-private project working store for transactional editing, with an explicit import/link model for user-owned source assets through SAF. Export final deliverables to user-selected destinations. Keep originals, project documents, generated assets, proxies, cache, temporary render output and recovery data in separate classes. For SAF, implement provider-aware staged writes and verification rather than assuming filesystem atomic rename. Maintain a last-known-good project revision until the new revision and journal validate.

### Blocking experiments

- Fault injection during save at every write/flush/rename/manifest/journal step.
- Test internal storage, removable SD, SAF local provider, cloud provider and low-space conditions.
- Revoke URI permission, remove volume, disconnect provider and restore access.
- Corrupt snapshots/journals and verify deterministic recovery without selecting uncommitted orphan data.
- Test backup/export/import on a second device and schema migration across versions.
- Measure project-open/save time and recovery time for realistic large projects.

**Risk:** Critical. **Status:** JVM local-filesystem prototype only; Android/SAF durability remains unproven.

## Cross-domain risk register

| ID | Risk | Severity | Required exit evidence |
|---|---|---|---|
| A2-R01 | Sustained decode/effect/encode resource contention | High | Device benchmark matrix and thermal soak |
| A2-R02 | Preview/final semantic or color/audio mismatch | Critical | Deterministic parity fixtures and output inspection |
| A2-R03 | 3D/effects exceed mobile GPU/memory envelope | High | Filament candidate benchmark and fidelity tiers |
| A2-R04 | Audio/video clock drift and route interruption | High | Long-duration sync and route-change tests |
| A2-R05 | AI runtime/model memory and delegate variability | High | Per-model/per-device benchmark and provenance |
| A2-R06 | Untrusted media/project/model input | Critical | Fuzzing, archive limits and parser isolation |
| A2-R07 | Unauthorized AI data transfer or operation | Critical | Local-only egress tests and consent/authorization tests |
| A2-R08 | SAF/provider writes violate assumed transaction guarantees | Critical | Provider fault-injection and recovery evidence |
| A2-R09 | Encryption key loss prevents project recovery | High | Key lifecycle and recovery/backup acceptance tests |
| A2-R10 | Dependency/model licensing or provenance gap | High | SBOM, license inventory and pinned artifact digests |

## Recommended architecture decisions (provisional)

1. **Retain engine-neutral UCD and command contracts.** Do not put vendor-specific runtime state into canonical project semantics.
2. **Adopt a resource-aware render coordinator.** It arbitrates decoder, encoder, GPU, AI and audio budgets; applies backpressure; prioritizes interactive work; and cancels cleanly.
3. **Use separate preview and final execution paths with shared semantics.** Unsupported final effects block or explicitly request user action; never silently disappear.
4. **Treat Filament, Media3 Transformer, Oboe, MediaPipe and ONNX Runtime as workload-specific candidates, not mandatory stack decisions.**
5. **Keep AI local-first and consent-gated.** External provider execution remains disabled unless separately authorized.
6. **Keep project working state private and transactional.** Use SAF only through provider-aware adapters and explicit user-granted access.
7. **Require evidence at exact device/build/workload granularity.** A passing JVM test validates contracts, not Android behavior.

## A2 exit criteria

A2 should not be declared complete until the following are either demonstrated or explicitly accepted as deferred product limitations:

- [ ] Render graph and scheduler contract includes bounded queues, memory budgets, backpressure, cancellation, retries and resource cleanup.
- [ ] Preview/final effect semantics and output verification have deterministic fixtures.
- [ ] 3D/effect engine choice is supported by a representative mobile benchmark and a declared fidelity ladder.
- [ ] Audio graph defines clock mapping, sample-rate conversion, route changes, interruption and offline export.
- [ ] AI model/runtime selection has per-task performance, memory, thermal, licensing and provenance evidence.
- [ ] Security threat model maps to MASVS controls with a test plan and no unresolved critical trust-boundary gaps.
- [ ] Storage design distinguishes app-private working state, SAF-linked originals, regenerable cache, exports, backup and recovery; Android provider semantics are tested.
- [ ] UCD schema migration, package portability, dependency resolution and unknown-effect behavior are specified.
- [ ] All provisional performance targets are tied to named devices, fixtures, measurement methods and acceptance thresholds.

## References

- Android MediaCodec API: https://developer.android.com/reference/android/media/MediaCodec
- Media3 Transformer troubleshooting and throughput: https://developer.android.com/media/media3/transformer/troubleshooting
- Android thermal API: https://developer.android.com/games/optimize/adpf/thermal
- Filament overview and supported backends: https://google.github.io/filament/
- Filament material system: https://google.github.io/filament/main/materials.html
- Oboe low-latency audio guidance: https://developer.android.com/games/sdk/oboe/low-latency-audio
- Oboe full guide, stream lifecycle and disconnects: https://github.com/google/oboe/blob/main/docs/FullGuide.md
- ONNX Runtime mobile deployment: https://onnxruntime.ai/docs/tutorials/mobile/
- ONNX Runtime NNAPI execution provider: https://onnxruntime.ai/docs/execution-providers/NNAPI-ExecutionProvider.html
- MediaPipe Android setup: https://developers.google.com/edge/mediapipe/solutions/setup_android
- OWASP MASVS: https://mas.owasp.org/MASVS/
- Android Keystore: https://developer.android.com/privacy-and-security/keystore
- Android app-specific storage: https://developer.android.com/training/data-storage/app-specific
- Android Storage Access Framework: https://developer.android.com/training/data-storage/shared/documents-files
- Android storage overview/scoped storage: https://developer.android.com/training/data-storage
