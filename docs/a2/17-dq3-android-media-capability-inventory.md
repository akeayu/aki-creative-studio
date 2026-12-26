# DQ3.1 — Android media capability inventory (SM-A165F)

**Status:** Specification and collection plan only; no media implementation.
**Parent baseline:** DQ1 Android scheduler adapter PR #12, source SHA `c1352f709f91a8e68f3961b785ab9fa96bc8d4c7`.
**Target device:** Samsung SM-A165F, Android 17 / API 37, arm64-v8a.
**Purpose:** Establish a reproducible, device-specific inventory before selecting the first real decode-to-surface path. A codec's presence in the registry is not proof that a format/resolution/frame-rate combination works in an actual session.

## 1. Current known device record

The following values come from the earlier DQ1 device baseline and are not a media-capability inventory.

| Field | Current evidence | Status |
|---|---|---|
| Model | SM-A165F | Observed |
| Android release / API | Android 17 / API 37 | Observed |
| ABI | arm64-v8a | Observed |
| Build fingerprint | `samsung/a16nsxx/a16:17/CP2A.260605.016/A165FXXSCEZL2:user/release-keys` | Observed |
| Display | 1080 × 2340, density 450 dpi | Observed |
| Total RAM | 5,790,040 kB (~5.52 GiB) | Earlier baseline |
| Idle MemAvailable | approximately 1.19–1.45 GiB across 30 samples | Earlier baseline; transient |
| Swap total / free | 10,485,756 / 6,505,076 kB at initial snapshot | Earlier baseline |
| GPU model / driver | Not yet identified | Unknown |
| SoC model | Not yet identified | Unknown |
| Video decoder inventory | Not yet enumerated through MediaCodec API | Unknown |
| Video encoder inventory | Not yet enumerated through MediaCodec API | Unknown |
| Supported codec profiles / levels / performance points | Not yet collected | Unknown |
| Vulkan / GLES renderer and extensions | Not yet collected | Unknown |
| Concurrent codec-session limits | Not yet measured | Unknown |
| Actual decode-to-Surface behavior | Not tested | Not qualified |

Do not infer the SoC, GPU, codec vendor, or codec support from the model name or online device catalogues. The target device's runtime reports and real session tests are authoritative.

## 2. Inventory layers

### 2.1 Platform and device identity
Collect, with timestamp and source:
- Build fingerprint, manufacturer, model, device, product, board, hardware, SoC model (where exposed), API level, security patch, ABI list.
- Physical display dimensions, density, refresh modes and active refresh rate.
- Total RAM, MemAvailable, swap, free internal storage.
- Battery level/temperature/charging state and Android thermal status.
- GLES version, GL vendor, renderer, version and extensions; Vulkan device/API/driver/extensions where queryable.
- Device build fingerprint and all relevant test APK SHA-256 values.

Missing or permission-restricted values must be recorded as `unknown` or `unavailable`, not guessed.

### 2.2 MediaCodec registry inventory
Implement a test-only collector using `MediaCodecList(MediaCodecList.ALL_CODECS)` and `MediaCodecInfo`, not parsing human-readable `dumpsys` output as the primary source.

For every codec record:
- Codec name, canonical name when available, alias flag, encoder/decoder direction.
- Hardware-accelerated, software-only and vendor flags (API 29+); use explicit `not_available_on_api` for older APIs.
- Supported MIME types and codec capabilities for each MIME.
- Profile/level pairs, color formats, bitrate range, width/height ranges and alignments, width/height-for-size ranges, achievable frame-rate ranges.
- Performance points (API 29+), preserving three states: populated list, empty list, and null/not reported.
- Feature flags, including adaptive playback, secure playback and tunneled playback when advertised.
- Encoder surface-input support where advertised, and the selected output-surface configuration used in the real test.
- Enumeration errors and capability-query errors with codec/MIME context.

Do not collapse advertised capabilities into a universal device maximum. Preserve the codec × MIME × profile × size × rate × feature tuple. A format is only a candidate until a real configure/start/decode/output test succeeds.

### 2.3 Initial format matrix
Inventory at least these candidate families when the device advertises them:
- Video decode: AVC/H.264, HEVC/H.265, VP8, VP9, AV1.
- Video encode: AVC/H.264 and HEVC/H.265; add VP9/AV1 only if advertised.
- Audio decode/encode: AAC and Opus; add other advertised formats as inventory data, not as an assumed product promise.
- Containers: MP4 first for the vertical slice; record extractor-discovered track MIME and metadata rather than assuming the container determines codec.

For each advertised video decoder, query candidate profiles at 1280×720 and 1920×1080, 30 fps; query 3840×2160 only as a capability probe and do not treat it as an acceptance target. Record bitrate ranges and performance points. Do not request unsupported profile/level combinations.

### 2.4 Graphics and surface inventory
- Query EGL/GLES renderer and extension strings from a valid GL context; record context creation failures.
- Query Vulkan device properties only if the test implementation can do so without adding broad permissions or native dependencies.
- Record the render target type, pixel dimensions, dataspace/color characteristics when available, surface lifecycle, and whether the codec accepted the target.
- Do not equate a codec's surface output support with proof of GPU effects, compositor presentation, or pixel correctness.

### 2.5 Observability and resource inventory
- Capture baseline and during-test `dumpsys meminfo`, app PSS/RSS, Java/native heap, graphics PSS, process state and system MemAvailable.
- Capture codec name, configured format, session start/stop/release, codec metrics where available, errors, output format changes, EOS and output-frame callbacks.
- Capture thermal status and battery temperature before, during and after workloads.
- Capture Perfetto system traces for selected runs. Preserve trace configuration and trace file digest.
- Treat graphics/codec allocation sizes as unknown unless directly exposed; estimates must be labelled as estimates. PSS and graphics PSS are process accounting, not exact per-codec or VRAM measurements.

## 3. Collection method and evidence

The authoritative inventory is a test-only Android collector in a later DQ3.1 implementation increment. It should write versioned JSON plus JSONL event records into app-private test storage. It must not access personal media, request broad storage permissions, or upload results.

Supplementary ADB snapshots may be collected from the connected SM-A165F. They are diagnostic cross-checks, not substitutes for the API inventory:

```powershell
.\adb.exe -s $serial shell getprop
```
```powershell
.\adb.exe -s $serial shell dumpsys media.codec
```
```powershell
.\adb.exe -s $serial shell dumpsys SurfaceFlinger
```
```powershell
.\adb.exe -s $serial shell dumpsys meminfo com.aki.creativestudio.debug
```
```powershell
.\adb.exe -s $serial shell dumpsys thermalservice
```

These are separate, complete commands. Device builds may redact, omit or restrict portions of their output. Record command exit status and collection time.

Every inventory bundle must include:
- Full source commit SHA and app/test APK SHA-256.
- Device fingerprint, API level, ABI, display and thermal/battery snapshot.
- Collector version, schema version, inventory timestamp and collection method.
- Raw codec capability records and per-field availability state.
- Fixture manifest digest for any subsequent real decode test.
- No personal content, URI grants, filenames from the user's media library, or secrets.

## 4. Inventory acceptance criteria

DQ3.1 inventory is accepted only when:
1. Device identity is exact and stable across the bundle.
2. Codec enumeration is complete for the API's exposed `ALL_CODECS` list, with query failures explicitly counted.
3. Encoder/decoder, MIME, profile/level, color-format and video size/rate capabilities are preserved per codec.
4. Null, empty, unsupported and failed-query states remain distinct.
5. GLES identity is collected; Vulkan is either collected or explicitly marked unavailable/not in this increment.
6. A baseline resource/thermal snapshot is attached.
7. The bundle is digest-bound to exact source and APK identities.
8. No capability is marked `qualified` solely from registry enumeration.

## 5. Known unknowns and decision gates

The current DQ1 baseline does not identify the SoC, GPU, codec inventory, profile/level support, performance points, codec concurrency, or actual output-surface behavior. These must remain open until measured.

DQ3.1 must produce a device-specific capability matrix and a candidate AVC 720p/30 decode-to-Surface test profile. If AVC is not supported by an appropriate decoder, choose the next actually advertised candidate and document the reason. Do not hard-code a Samsung-specific codec name.

No rendering implementation, dependency addition, permission addition, product support promise, or performance threshold ratification is part of this document.

## 6. References

- Android `MediaCodecList`: https://developer.android.com/reference/android/media/MediaCodecList
- Android codec performance and hardware/software identification: https://developer.android.com/media/optimize/performance/codec
- `MediaCodecInfo.VideoCapabilities`: https://developer.android.com/reference/android/media/MediaCodecInfo.VideoCapabilities
- Android system tracing / Perfetto: https://developer.android.com/topic/performance/tracing
