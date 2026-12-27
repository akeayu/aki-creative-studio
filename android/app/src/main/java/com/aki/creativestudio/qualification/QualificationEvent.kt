package com.aki.creativestudio.qualification

/**
 * Run identity required to correlate instrumentation output with an exact build and fixture.
 * Values are opaque identifiers/digests; do not put media names or personal data here.
 */
data class QualificationRunIdentity(
    val runId: String,
    val testCaseId: String,
    val repetition: Int,
    val deviceProfileId: String,
    val sourceSha: String,
    val apkSha256: String,
    val fixtureManifestSha256: String,
    val settingsSha256: String,
    val traceId: String
) {
    init {
        require(runId.isNotBlank())
        require(testCaseId.isNotBlank())
        require(repetition > 0)
        require(deviceProfileId.isNotBlank())
        require(sourceSha.isNotBlank())
        require(apkSha256.isNotBlank())
        require(fixtureManifestSha256.isNotBlank())
        require(settingsSha256.isNotBlank())
        require(traceId.isNotBlank())
    }
}

/** Correlation envelope shared by scheduler, preview and resource instrumentation. */
data class QualificationEvent(
    val identity: QualificationRunIdentity,
    val eventName: String,
    val sequenceNumber: Long,
    val monotonicTimeNs: Long,
    val wallTimeUtcMs: Long,
    val requestId: String? = null,
    val jobId: String? = null,
    val leaseId: String? = null,
    val interactionId: String? = null,
    val workloadClass: String? = null,
    val processState: String? = null,
    val foregroundState: String? = null,
    val thermalStatus: String? = null,
    val attributes: Map<String, String> = emptyMap()
) {
    init {
        require(eventName.isNotBlank())
        require(sequenceNumber > 0)
        require(monotonicTimeNs >= 0)
        require(wallTimeUtcMs >= 0)
        require(attributes.keys.none(String::isBlank))
    }

    companion object {
        const val SCHEMA_VERSION = 1
    }
}

/** Narrow, observational seam for a future adapter around the unchanged JVM scheduler. */
fun interface QualificationEventSink {
    fun record(event: QualificationEvent)
}

object QualificationEventNames {
    const val RUN_STARTED = "dq.run.started"
    const val RUN_COMPLETED = "dq.run.completed"
    const val RUN_ABORTED = "dq.run.aborted"
    const val SCHEDULER_REQUESTED = "scheduler.requested"
    const val ADMISSION_DECIDED = "scheduler.admission.decided"
    const val JOB_STARTED = "scheduler.job.started"
    const val JOB_COMPLETED = "scheduler.job.completed"
    const val CANCEL_REQUESTED = "scheduler.cancel.requested"
    const val CANCEL_ACKNOWLEDGED = "scheduler.cancel.acknowledged"
    const val LEASE_ACQUIRED = "scheduler.lease.acquired"
    const val LEASE_RELEASED = "scheduler.lease.released"
    const val STATUS_BLOCKED = "scheduler.status.blocked"
    const val STATUS_DEGRADED = "scheduler.status.degraded"
    const val STARVATION_THRESHOLD = "scheduler.starvation.threshold"
    const val PREVIEW_INPUT = "preview.input.received"
    const val FRAME_SUBMITTED = "preview.frame.submitted"
    const val FRAME_PRESENTED = "preview.frame.presented"
    const val FRAME_DROPPED = "preview.frame.dropped"
    const val RESOURCE_SNAPSHOT = "resource.snapshot"
    const val CODEC_OPENED = "codec.session.opened"
    const val CODEC_CLOSED = "codec.session.closed"
    const val GPU_CONTEXT_LOST = "gpu.context.lost"
    const val GPU_CONTEXT_RESTORED = "gpu.context.restored"
    const val THERMAL_CHANGED = "device.thermal.changed"
    const val BATTERY_SAMPLED = "device.battery.sampled"
}
