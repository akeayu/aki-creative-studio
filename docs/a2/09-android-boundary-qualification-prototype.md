# A2-5 — Platform Adapter Boundary and Device Qualification Prototype

**Status:** JVM-only contract and evidence prototype. No Android SDK dependency or Android media API integration is included.

## Objective

Define a testable boundary for future Android capability adapters and make device qualification evidence reproducible. Prototype 5 consumes the Prototype 4 capability model without changing its implementation or verified commit.

## Implemented

- PlatformIdentity binds observations to manufacturer, model, device, exact build fingerprint, API level and supported ABIs.
- CapabilitySnapshot binds a DeviceCapabilities report to an adapter ID/version and observation timestamp.
- MediaCapabilityAdapter defines the platform-neutral capture contract. A future Android implementation must be a separate adapter and must report actual platform observations; fixtures are not device evidence.
- CapabilitySnapshotValidator rejects device/build mismatches, API/source mismatches, missing codec reports, future timestamps and stale snapshots.
- QualificationRunEvidence binds each workload execution to source SHA, APK SHA-256, device identity, asset-manifest/project-fixture/settings/log digests, output-verification result and measured metrics.
- DeviceQualificationEvaluator requires three repeat runs by default, identical inputs and device identity, valid evidence digests, output verification, and explicit per-workload performance thresholds.
- Decisions are QUALIFIED, DEGRADED, UNSUPPORTED or INCONCLUSIVE. Qualification is workload- and exact-device-specific; marketing tiers do not establish support.

## Verification

Run the following from the repository root:

    gradle --no-daemon --stacktrace -p prototypes/ucd clean test

Tests cover adapter snapshot freshness/provenance, exact device/build identity, API/source mismatch, repeated-run requirements, reproducibility, evidence hash validation, output correctness, performance thresholds and thermal policy.

## Strict platform and operational boundary

- This is a Kotlin/JVM contract harness. It does not import Android classes or call MediaCodec, MediaExtractor, MediaMuxer, Media3, CameraX, OpenGL ES, Vulkan, Filament, device drivers or Android storage APIs.
- It does not build an APK, install an app, access a connected device, run real media, collect hardware metrics or qualify any Android model.
- No Android module, application UI, manifest, runtime permission, service, device adapter implementation or production integration is created.
- No production operations, cloud/provider activation, paid infrastructure, merge, deployment or release.
- Prototype 4 source and PR remain unchanged and unmerged. Prototype 5 is stacked on the exact Prototype 4 SHA.

## Qualification interpretation

A passing JVM test validates only the evidence rules. A future real-device qualification requires a separately authorized Android adapter and test execution with exact source/APK hashes, device build identity, checked-in or hashed test assets, project fixture/settings digests, repeated measurements, logs and verified output. Results must not be generalized beyond the tested device/build/workload combination.

## Deferred

Real Android adapter implementation, APK/device execution, SAF/storage qualification, decoder/encoder sessions, render throughput, GPU lifecycle, thermal soak, battery and long-session tests remain outside this prototype and require separate authorization.
