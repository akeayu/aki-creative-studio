package com.aki.creative.ucd

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlatformCapabilityAdapterTest {
    private val identity = PlatformIdentity(
        "Example", "Model X", "device-x", "vendor/device-x:15/build:123",
        35, listOf("arm64-v8a")
    )
    private val capabilities = DeviceCapabilities(
        35,
        listOf(
            CodecCapability(
                "h264", MediaDirection.DECODE, setOf("high"), 1920, 1080,
                RationalTime.of(30, 1), setOf(8), setOf(ChromaFormat.YUV420), ProcessingPath.HARDWARE
            )
        ),
        "fixture-adapter"
    )

    private fun snapshot(
        observedAt: Long = 9_500,
        device: PlatformIdentity = identity,
        apiLevel: Int = 35,
        source: String = "fixture-adapter"
    ) = CapabilitySnapshot(
        device, "fixture-adapter", "1.0.0", observedAt,
        DeviceCapabilities(apiLevel, capabilities.entries, source)
    )

    @Test fun acceptsFreshSnapshotForExactDeviceAndAdapter() {
        val adapter = MediaCapabilityAdapter { snapshot() }
        val result = CapabilitySnapshotValidator.validate(
            adapter.captureCapabilities(), identity, 10_000, CapabilitySnapshotPolicy(1_000)
        )
        assertTrue(result.accepted)
    }

    @Test fun rejectsStaleSnapshot() {
        val result = CapabilitySnapshotValidator.validate(
            snapshot(observedAt = 1), identity, 10_000, CapabilitySnapshotPolicy(1_000)
        )
        assertFalse(result.accepted)
        assertTrue(result.issues.any { it.contains("stale") })
    }

    @Test fun rejectsFutureObservation() {
        val result = CapabilitySnapshotValidator.validate(
            snapshot(observedAt = 10_001), identity, 10_000, CapabilitySnapshotPolicy(1_000)
        )
        assertFalse(result.accepted)
        assertTrue(result.issues.any { it.contains("future") })
    }

    @Test fun rejectsDifferentDeviceBuild() {
        val other = identity.copy(buildFingerprint = "vendor/device-x:15/build:456")
        val result = CapabilitySnapshotValidator.validate(
            snapshot(), other, 10_000, CapabilitySnapshotPolicy(1_000)
        )
        assertFalse(result.accepted)
        assertTrue(result.issues.any { it.contains("identity") })
    }

    @Test fun rejectsApiLevelAndAdapterSourceMismatch() {
        val result = CapabilitySnapshotValidator.validate(
            snapshot(apiLevel = 34, source = "another-adapter"),
            identity, 10_000, CapabilitySnapshotPolicy(1_000)
        )
        assertFalse(result.accepted)
        assertTrue(result.issues.size >= 2)
    }
}
