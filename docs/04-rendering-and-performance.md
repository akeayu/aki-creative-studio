# Rendering, Media & Performance

## Pipeline
Source ingestion → metadata/probe → decode → timeline evaluation → effect processing → compositing → 2D/3D rendering → audio mix → encode → output verification.

Engine boundaries: timeline evaluation; media decode/encode and proxy; 2D graphics/compositing; animation/keyframes; 3D scene/render; effects/simulation; audio; AI inference/orchestration; export coordinator/validators.

## Preview versus final
Preview may use lower resolution, proxies, simplified effects, fewer samples, cached frames or approximate simulation. Identify each approximation. Final render uses the selected output profile and validated implementations. Never silently treat preview as final.

## Scheduling
Bounded queues, frame deadlines, backpressure, cancellation, memory budgets, cache invalidation, GPU lifecycle, thermal awareness and priority separation between interactive preview and background jobs. A render coordinator owns job state and cleanup.

## Export integrity
Validate output existence/readability, streams, duration, dimensions, frame rate, audio sample rate, loudness where configured, color metadata and representative frame/audio checks. Report unsupported operations; encoder exit alone is not success.

## Performance and device qualification
Qualify entry, mid-range, high-end, flagship and tablet devices by actual RAM, GPU/driver, codecs, storage throughput, thermal behavior, Android version and display. Detect hardware codec support; use proxies/adaptive preview; bound memory/caches; evict only regenerable cache; stream large assets; adapt to thermal/battery/background limits; provide safe cancellation.

Provisional targets (hypotheses, not guarantees): workspace P95 below 300 ms and basic timeline interaction P95 below 100 ms on a defined reference device; autosave never blocks main interaction; recovery returns to last validated commit plus valid journal; 30 FPS preview for a specified mid-range reference composition; no uncontrolled memory growth in a defined long-session test. A2 must define workloads, devices, measurements and thresholds.

No universal unlimited-track, real-time 4K/8K, desktop-class simulation or full-3D-from-one-image promise. Unsupported codecs/effects must be explicit.
