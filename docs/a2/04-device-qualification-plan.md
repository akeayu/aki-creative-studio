# Device Qualification Plan — A2

## Matrix dimensions
Device class (entry, mid-range, high-end, flagship, tablet); model and Android build; RAM; SoC/GPU/driver; storage type/free space; display size/density; hardware decoder/encoder capabilities; thermal state; battery state.

## Workload profiles
1. Simple 1080p single-track trim and export.
2. 1080p multi-track composition with titles, transitions and audio.
3. 4K source with proxy preview and selected effects.
4. Typography/material/particle composition.
5. Moderate 3D scene with texture and lighting budget.
6. Long-session timeline interaction and autosave/recovery.
7. AI local inference with representative model/input sizes.

## Measurements
Cold/warm startup, interaction P50/P95, preview FPS and dropped frames, decode/encode throughput, memory peak and trend, GPU memory where available, thermal throttling, battery drain, storage I/O, autosave latency, recovery time and export correctness.

## Reproducibility
Record exact APK/source SHA, device build, test assets and checksums, project fixture, app settings, test steps, logs and output validation. Repeat runs to distinguish stable behavior from transient thermal/network effects.

## Qualification rules
A capability is supported only for tested profiles and stated settings. A device's marketing tier does not establish support. Report unsupported/degraded combinations and safe fallbacks. Do not generalize a result from one device to all Android devices.
