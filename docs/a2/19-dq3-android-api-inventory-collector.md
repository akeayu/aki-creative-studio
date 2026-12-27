# DQ3.1 — Isolated Android API media inventory collector

**Implementation:** test-only instrumentation; no production app behavior changes.
**Source:** `android/app/src/androidTest/java/com/aki/creativestudio/MediaCapabilityInventoryTest.kt`
**Purpose:** Capture a digest-bound device snapshot and the Android framework's advertised MediaCodec capability registry before any real decode/render path is introduced.

## Scope and non-goals

The instrumentation test:
- Captures Build identity, supported ABIs, display metrics, RAM/storage, battery and thermal status.
- Creates a temporary EGL ES2 pbuffer context to record GLES vendor/renderer/version/extensions, then destroys it.
- Enumerates `MediaCodecList.ALL_CODECS`, preserving codec direction, names/alias/classification, MIME types, profile/level, color formats, feature flags, video size/rate/bitrate ranges, 720p/1080p/2160p capability probes and performance-point state.
- Records query failures with codec/MIME context rather than dropping failed records.
- Hashes the installed app and instrumentation APKs; binds the report to the source SHA passed as an instrumentation argument.
- Writes JSON only to app-private internal storage and logs its path/digest.

It does **not** instantiate MediaCodec or MediaExtractor, open media, create a playback Surface, measure decode throughput, establish codec concurrency, access user files, request permissions, upload data, or change scheduler behavior. Vulkan is explicitly marked not queried in this dependency-free increment.

## Build and run on the SM-A165F

Build the debug app and instrumentation APKs from this branch with the repository's Android DQ2 Gradle workflow. Install both APKs, then run the test against the connected target device:

```powershell
$serial="adb-R58Y905ZCAV-kafdkx._adb-tls-connect._tcp"; .\adb.exe -s $serial shell am instrument -w -r -e sourceSha 533e6e5d0710c06330201221b084fecb5a98f0f7 com.aki.creativestudio.debug.test/androidx.test.runner.AndroidJUnitRunner
```

The ADB serial may change after reconnecting; obtain the current value from `.\adb.exe devices -l` rather than reusing a stale serial. Expected instrumentation result is one passing test. The report is written to:

`/data/user/0/com.aki.creativestudio.debug/files/dq3-inventory/media-capability-inventory.json`

Retrieve the report without broad storage permissions:

```powershell
$serial="adb-R58Y905ZCAV-kafdkx._adb-tls-connect._tcp"; .\adb.exe -s $serial exec-out run-as com.aki.creativestudio.debug cat files/dq3-inventory/media-capability-inventory.json > .\media-capability-inventory.json; Get-FileHash .\media-capability-inventory.json -Algorithm SHA256
```

The source SHA passed to the test must be the exact tested commit. The JSON includes installed app and instrumentation APK SHA-256 values. Preserve the report and its digest with the device fingerprint and run output.

## Interpretation rules

- Codec registry entries are advertised capabilities, not successful runtime qualification.
- Null, empty, unavailable-on-API, and query-failed states are distinct.
- A codec's name is not used to infer hardware acceleration.
- Performance points are retained as platform-reported values; no throughput guarantee is inferred from an empty or null list.
- Process memory is not a per-codec allocation measurement; GPU/VRAM allocation and concurrency remain unmeasured.
- A real fixture-backed MediaExtractor/MediaCodec-to-Surface test remains a separate, explicitly gated phase.
