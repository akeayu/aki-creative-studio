package com.aki.creativestudio.qualification

import android.os.SystemClock
import com.aki.creative.ucd.RenderAdmission
import com.aki.creative.ucd.RenderResourceBudget
import com.aki.creative.ucd.RenderResourceCoordinator
import com.aki.creative.ucd.RenderResourceLease
import com.aki.creative.ucd.RenderResourceRequest
import com.aki.creative.ucd.RenderSchedulingPolicy
import com.aki.creative.ucd.RenderWorkloadClass
import java.util.concurrent.atomic.AtomicLong

/**
 * Android instrumentation adapter over the exact R2 JVM coordinator source.
 *
 * This adapter measures scheduler decisions and queue residence on-device. Resource
 * requests are synthetic policy units: the coordinator does not allocate Android
 * codecs, GPU contexts, or memory, and this class does not claim to render frames.
 */
class AndroidRenderSchedulerAdapter(
    budget: RenderResourceBudget,
    policy: RenderSchedulingPolicy,
    private val identity: QualificationRunIdentity,
    private val sink: QualificationEventSink,
    private val foregroundState: String = "instrumentation",
    private val monotonicClockNs: () -> Long = SystemClock::elapsedRealtimeNanos,
    private val wallClockUtcMs: () -> Long = System::currentTimeMillis
) {
    private val coordinator = RenderResourceCoordinator(budget, policy)
    private val eventSequence = AtomicLong(0)
    private val pendingSinceNs = mutableMapOf<String, Long>()
    private val activeLeases = linkedMapOf<String, RenderResourceLease>()
    private val activeSinceNs = mutableMapOf<String, Long>()

    fun startRun(deviceAttributes: Map<String, String>) {
        emit(QualificationEventNames.RUN_STARTED, attributes = deviceAttributes)
    }

    fun finishRun(outcome: String, metrics: Map<String, String> = emptyMap()) {
        emit(QualificationEventNames.RUN_COMPLETED, attributes = metrics + ("outcome" to outcome))
    }

    @Synchronized
    fun submit(
        requestId: String,
        workloadClass: RenderWorkloadClass,
        decoderSessions: Int = 1,
        encoderSessions: Int = 0,
        gpuUnits: Int = 1,
        estimatedMemoryBytes: Long = 16L * 1024L * 1024L
    ): RenderAdmission {
        require(requestId.isNotBlank())
        val requestedAt = monotonicClockNs()
        pendingSinceNs[requestId] = requestedAt
        emit(
            QualificationEventNames.SCHEDULER_REQUESTED,
            requestId = requestId,
            workloadClass = workloadClass.name,
            attributes = mapOf(
                "decoderSessions" to decoderSessions.toString(),
                "encoderSessions" to encoderSessions.toString(),
                "gpuUnits" to gpuUnits.toString(),
                "estimatedMemoryBytes" to estimatedMemoryBytes.toString(),
                "resourceModel" to "synthetic-policy-units"
            )
        )

        val result = coordinator.submit(
            requestId,
            RenderResourceRequest(
                workloadClass = workloadClass,
                decoderSessions = decoderSessions,
                encoderSessions = encoderSessions,
                gpuUnits = gpuUnits,
                estimatedMemoryBytes = estimatedMemoryBytes
            )
        )
        when (result) {
            is RenderAdmission.Started -> {
                activeLeases[requestId] = result.lease
                recordStarted(result.lease, requestedAt)
                pendingSinceNs.remove(requestId)
            }
            is RenderAdmission.Queued -> emit(
                QualificationEventNames.ADMISSION_DECIDED,
                requestId = requestId,
                workloadClass = workloadClass.name,
                attributes = mapOf("disposition" to "queued", "queuePosition" to result.position.toString())
            )
            is RenderAdmission.Rejected -> {
                pendingSinceNs.remove(requestId)
                emit(
                    QualificationEventNames.ADMISSION_DECIDED,
                    requestId = requestId,
                    workloadClass = workloadClass.name,
                    attributes = mapOf("disposition" to "rejected", "reason" to result.reason)
                )
                emit(
                    QualificationEventNames.STATUS_BLOCKED,
                    requestId = requestId,
                    workloadClass = workloadClass.name,
                    attributes = mapOf("reason" to result.reason)
                )
            }
        }
        return result
    }

    /** Completes an active synthetic job and records any jobs promoted by the policy. */
    @Synchronized
    fun complete(requestId: String): List<String> {
        val lease = activeLeases.remove(requestId) ?: return emptyList()
        val completedAt = monotonicClockNs()
        val activeDurationNs = (completedAt - (activeSinceNs.remove(requestId) ?: completedAt)).coerceAtLeast(0L)
        emit(
            QualificationEventNames.LEASE_RELEASED,
            requestId = requestId,
            jobId = requestId,
            leaseId = leaseId(lease),
            workloadClass = lease.request.workloadClass.name
        )
        emit(
            QualificationEventNames.JOB_COMPLETED,
            requestId = requestId,
            jobId = requestId,
            leaseId = leaseId(lease),
            workloadClass = lease.request.workloadClass.name,
            attributes = mapOf("activeDurationNs" to activeDurationNs.toString())
        )

        val promoted = coordinator.release(lease)
        promoted.forEach { promotedLease ->
            activeLeases[promotedLease.jobId] = promotedLease
            val requestedAt = pendingSinceNs.remove(promotedLease.jobId) ?: completedAt
            recordStarted(promotedLease, requestedAt)
        }
        return promoted.map { it.jobId }
    }

    @Synchronized
    fun cancelQueued(requestId: String): Boolean {
        emit(QualificationEventNames.CANCEL_REQUESTED, requestId = requestId, jobId = requestId)
        val cancelled = coordinator.cancelQueued(requestId)
        if (cancelled) {
            pendingSinceNs.remove(requestId)
            emit(
                QualificationEventNames.CANCEL_ACKNOWLEDGED,
                requestId = requestId,
                jobId = requestId,
                attributes = mapOf("queued" to "true")
            )
        }
        return cancelled
    }

    @Synchronized
    fun snapshot() = coordinator.snapshot()

    private fun recordStarted(lease: RenderResourceLease, requestedAtNs: Long) {
        val now = monotonicClockNs()
        activeSinceNs[lease.jobId] = now
        val waitNs = (now - requestedAtNs).coerceAtLeast(0L)
        val id = leaseId(lease)
        emit(
            QualificationEventNames.ADMISSION_DECIDED,
            requestId = lease.jobId,
            jobId = lease.jobId,
            leaseId = id,
            workloadClass = lease.request.workloadClass.name,
            attributes = mapOf("disposition" to "started", "queueWaitNs" to waitNs.toString())
        )
        emit(
            QualificationEventNames.LEASE_ACQUIRED,
            requestId = lease.jobId,
            jobId = lease.jobId,
            leaseId = id,
            workloadClass = lease.request.workloadClass.name,
            attributes = mapOf("queueWaitNs" to waitNs.toString())
        )
        emit(
            QualificationEventNames.JOB_STARTED,
            requestId = lease.jobId,
            jobId = lease.jobId,
            leaseId = id,
            workloadClass = lease.request.workloadClass.name,
            attributes = mapOf("queueWaitNs" to waitNs.toString())
        )
    }

    private fun leaseId(lease: RenderResourceLease) = "${lease.jobId}:${lease.admissionSequence}"

    private fun emit(
        eventName: String,
        requestId: String? = null,
        jobId: String? = null,
        leaseId: String? = null,
        workloadClass: String? = null,
        attributes: Map<String, String> = emptyMap()
    ) {
        sink.record(
            QualificationEvent(
                identity = identity,
                eventName = eventName,
                sequenceNumber = eventSequence.incrementAndGet(),
                monotonicTimeNs = monotonicClockNs(),
                wallTimeUtcMs = wallClockUtcMs(),
                requestId = requestId,
                jobId = jobId,
                leaseId = leaseId,
                workloadClass = workloadClass,
                foregroundState = foregroundState,
                attributes = attributes
            )
        )
    }
}
