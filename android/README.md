# AKI CREATIVE STUDIO — Android DQ2 workspace

This directory is a separate Gradle build. It does not replace or restructure the Kotlin/JVM prototype at `prototypes/ucd`.

## Modules

- `:app` — minimal Android application entry point and shared qualification event/metric contracts.
- `:benchmark` — AndroidX Macrobenchmark test module targeting `:app`.

The app is a qualification scaffold, not a creative editor or release candidate. It requests no storage, network, camera, microphone or media permissions.

## Provisional toolchain

- Android Gradle Plugin 9.5.3
- Gradle 9.6.0
- JDK 17
- AGP built-in Kotlin support (no separate Kotlin Android plugin)
- Compile/target SDK 36 (Android 16 stable API level; Android 17/API 37 compatibility remains a later device check)
- Minimum SDK 26 (provisional engineering floor)
- AndroidX Benchmark 1.5.0

The namespace/application ID and SDK levels are engineering defaults for this DQ2 scaffold. They are not a final support policy or distribution commitment and must be ratified before release planning.

## Build

Open this `android/` directory in Android Studio, or use a Gradle 9.6.0 installation with Android SDK Platform 36 and Build Tools 36.0.0:

```bash
gradle --no-daemon -p android :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :benchmark:assemble
```

Run instrumentation on an attached physical device or emulator:

```bash
gradle --no-daemon -p android :app:connectedDebugAndroidTest
```

Run the Macrobenchmark on a supported physical device:

```bash
gradle --no-daemon -p android :benchmark:connectedCheck
```

CI compiles the app, unit tests, instrumentation APK and Macrobenchmark module. CI does not claim physical-device execution; connected-device tasks are intentionally not run on a generic hosted runner.

## Qualification boundary

The event envelope uses monotonic nanoseconds for duration calculations and carries exact run/build/fixture identity. The JSONL recorder currently lives only in the instrumentation test source set and writes to app-private test storage. There is no automatic export or network path.

The Android build registers the exact `RenderResourceCoordinator.kt` policy source from `prototypes/ucd` as generated Java/Kotlin source through the Android Gradle Plugin Variant API; a Gradle Copy task materializes the canonical file into the variant build directory. PR #9 remains the policy authority and its source/tests are unchanged. `AndroidRenderSchedulerAdapter` emits monotonic scheduler request/admission/lease/queue/cancellation events. Initial instrumentation workloads cover interactive admission, reserved-slot behavior, background/export alternation, bounded queue rejection and queued cancellation. Requests use synthetic policy units only: no codecs, GPU contexts or memory are allocated, and no media frames are rendered or presented. Real preview input-to-present/FPS, codec/GPU resource observations, Perfetto correlation, wall-clock starvation qualification and R2 threshold closure remain outstanding. See [DQ1 Android R2 scheduler adapter](../docs/a2/16-dq1-r2-android-scheduler-adapter.md).

See [DQ2 implementation record](../docs/a2/15-dq2-android-app-and-instrumentation.md).
