package com.aki.creative.ucd

/**
 * Platform identity is evidence, not a marketing-tier label. Android implementations must
 * populate these fields from the running device; this JVM module deliberately has no Android SDK.
 */
data class PlatformIdentity(
    val manufacturer: String,
    val model: String,
    val device: String,
    val buildFingerprint: String,
    val apiLevel: Int,
    val supportedAbis: List<String>
) {
    init {
        require(manufacturer.isNotBlank() && model.isNotBlank() && device.isNotBlank())
        require(buildFingerprint.isNotBlank() && apiLevel >= 1)
        require(supportedAbis.isNotEmpty() && supportedAbis.all { it.isNotBlank() })
    }
}

/** Immutable, timestamped capability observation supplied by a future platform adapter. */
data class CapabilitySnapshot(
    val identity: PlatformIdentity,
    val adapterId: String,
    val adapterVersion: String,
    val observedAtEpochMillis: Long,
    val capabilities: DeviceCapabilities
)

/** Contract only. No Android API implementation is included in this prototype. */
fun interface MediaCapabilityAdapter {
    fun captureCapabilities(): CapabilitySnapshot
}

data class CapabilitySnapshotPolicy(val maximumAgeMillis: Long) {
    init { require(maximumAgeMillis > 0) }
}

data class CapabilitySnapshotValidation(
    val accepted: Boolean,
    val issues: List<String>
)

object CapabilitySnapshotValidator {
    fun validate(
        snapshot: CapabilitySnapshot,
        expectedIdentity: PlatformIdentity,
        nowEpochMillis: Long,
        policy: CapabilitySnapshotPolicy
    ): CapabilitySnapshotValidation {
        val issues = mutableListOf<String>()
        if (snapshot.identity != expectedIdentity) issues += "Snapshot device identity does not match the active device"
        if (snapshot.adapterId.isBlank() || snapshot.adapterVersion.isBlank()) {
            issues += "Adapter identity and version are required"
        }
        if (snapshot.capabilities.apiLevel != snapshot.identity.apiLevel) {
            issues += "Capability API level does not match the device identity"
        }
        if (snapshot.capabilities.source != snapshot.adapterId) {
            issues += "Capability source does not match the reporting adapter"
        }
        if (snapshot.capabilities.entries.isEmpty()) issues += "No codec capabilities were reported"
        if (snapshot.observedAtEpochMillis <= 0 || snapshot.observedAtEpochMillis > nowEpochMillis) {
            issues += "Capability observation timestamp is invalid or in the future"
        } else if (nowEpochMillis - snapshot.observedAtEpochMillis > policy.maximumAgeMillis) {
            issues += "Capability observation is stale"
        }
        return CapabilitySnapshotValidation(issues.isEmpty(), issues)
    }
}
