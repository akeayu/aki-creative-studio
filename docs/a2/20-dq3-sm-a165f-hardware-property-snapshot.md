# DQ3.1 — SM-A165F supplemental hardware-property snapshot

**Collection:** User-executed ADB getprop on the connected physical device.
**Connection result:** adb get-state returned device.
**Target:** Samsung SM-A165F / device codename a16.
**Build fingerprint:** samsung/a16nsxx/a16:17/CP2A.260605.016/A165FXXSCEZL2:user/release-keys.

| Property | Observed value | Interpretation |
|---|---|---|
| ro.product.model | SM-A165F | Device model |
| ro.product.device | a16 | Device codename |
| ro.soc.model | MT6789 | Reported SoC model |
| ro.board.platform | mt6789 | Board platform |
| ro.hardware | mt6789 | Hardware platform property |
| ro.hardware.egl | meow | EGL implementation property; not a GPU model |
| ro.hardware.vulkan | mali | Vulkan implementation property; not an exact GPU model |
| ro.opengles.version | 196610 / 0x30002 | Android encoded GLES 3.2 version property |
| ro.build.version.release | 17 | Android release |
| ro.build.version.sdk | 37 | API level |
| ro.product.cpu.abilist | arm64-v8a,armeabi-v7a,armeabi | Supported ABI list |

The output also confirmed the 64-bit ABI arm64-v8a and fingerprint above.

## Evidence boundaries

This snapshot confirms the platform/SoC property exposed by Android. It does not independently establish the exact Mali GPU SKU, GPU driver version, EGL runtime renderer, Vulkan device properties, MediaCodec inventory, codec profile/level support, or successful decode-to-Surface behavior. The API collector GLES context query is still required to identify the runtime GL renderer/vendor/version. Vulkan remains explicitly unqueried by the current collector.

The earlier DQ1 baseline measurements (RAM, idle memory, battery and thermal readings) remain historical measurements, not values re-measured by this property command.
