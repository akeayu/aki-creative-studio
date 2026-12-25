package com.aki.creative.ucd

import java.util.concurrent.atomic.AtomicLong

enum class RenderWorkloadClass { INTERACTIVE_PREVIEW, BACKGROUND_PREVIEW, FINAL_EXPORT }

data class RenderResourceBudget(
    val maxConcurrentJobs: Int,
    val maxDecoderSessions: Int,
    val maxEncoderSessions: Int,
    val gpuUnits: Int,
    val memoryBytes: Long,
    val maxQueuedJobs: Int
) {
    init {
        require(maxConcurrentJobs > 0 && maxDecoderSessions >= 0 && maxEncoderSessions >= 0)
        require(gpuUnits >= 0 && memoryBytes > 0 && maxQueuedJobs >= 0)
    }
}

data class RenderResourceRequest(
    val workloadClass: RenderWorkloadClass,
    val decoderSessions: Int,
    val encoderSessions: Int,
    val gpuUnits: Int,
    val estimatedMemoryBytes: Long
) {
    init {
        require(decoderSessions >= 0 && encoderSessions >= 0 && gpuUnits >= 0)
        require(estimatedMemoryBytes > 0)
    }
}

data class RenderResourceLease internal constructor(
    val jobId: String,
    val request: RenderResourceRequest,
    val admissionSequence: Long
)

sealed interface RenderAdmission {
    data class Started(val lease: RenderResourceLease) : RenderAdmission
    data class Queued(val position: Int) : RenderAdmission
    data class Rejected(val reason: String) : RenderAdmission
}

data class RenderResourceSnapshot(
    val activeJobs: Int,
    val queuedJobs: Int,
    val decoderSessions: Int,
    val encoderSessions: Int,
    val gpuUnits: Int,
    val memoryBytes: Long
)

/**
 * Deterministic resource-budget coordinator prototype.
 * It models admission and ownership only; it does not allocate codecs, GPU contexts or memory.
 */
class RenderResourceCoordinator(private val budget: RenderResourceBudget) {
    private data class Pending(
        val jobId: String,
        val request: RenderResourceRequest,
        val sequence: Long
    )

    private val sequence = AtomicLong(0)
    private val active = linkedMapOf<String, RenderResourceLease>()
    private val pending = mutableListOf<Pending>()

    @Synchronized
    fun submit(jobId: String, request: RenderResourceRequest): RenderAdmission {
        require(jobId.isNotBlank())
        if (jobId in active || pending.any { it.jobId == jobId }) {
            return RenderAdmission.Rejected("Job ID is already active or queued")
        }
        val impossible = capacityViolation(request)
        if (impossible != null) return RenderAdmission.Rejected(impossible)
        if (canAdmit(request)) return RenderAdmission.Started(admit(jobId, request))
        if (pending.size >= budget.maxQueuedJobs) {
            return RenderAdmission.Rejected("Render queue is full")
        }
        pending += Pending(jobId, request, sequence.incrementAndGet())
        return RenderAdmission.Queued(pending.size)
    }

    /** Releases only the matching active lease and admits any newly fitting FIFO requests. */
    @Synchronized
    fun release(lease: RenderResourceLease): List<RenderResourceLease> {
        val current = active[lease.jobId] ?: return emptyList()
        if (current != lease) return emptyList()
        active.remove(lease.jobId)
        return admitPending()
    }

    /** Queued cancellation removes the request; active cancellation requires its lease to be released. */
    @Synchronized
    fun cancelQueued(jobId: String): Boolean = pending.removeAll { it.jobId == jobId }

    @Synchronized
    fun snapshot(): RenderResourceSnapshot {
        val requests = active.values.map { it.request }
        return RenderResourceSnapshot(
            activeJobs = active.size,
            queuedJobs = pending.size,
            decoderSessions = requests.sumOf { it.decoderSessions },
            encoderSessions = requests.sumOf { it.encoderSessions },
            gpuUnits = requests.sumOf { it.gpuUnits },
            memoryBytes = requests.sumOf { it.estimatedMemoryBytes }
        )
    }

    private fun capacityViolation(request: RenderResourceRequest): String? = when {
        request.decoderSessions > budget.maxDecoderSessions -> "Request exceeds decoder-session budget"
        request.encoderSessions > budget.maxEncoderSessions -> "Request exceeds encoder-session budget"
        request.gpuUnits > budget.gpuUnits -> "Request exceeds GPU budget"
        request.estimatedMemoryBytes > budget.memoryBytes -> "Request exceeds memory budget"
        else -> null
    }

    private fun canAdmit(request: RenderResourceRequest): Boolean {
        val current = snapshot()
        return current.activeJobs < budget.maxConcurrentJobs &&
            current.decoderSessions + request.decoderSessions <= budget.maxDecoderSessions &&
            current.encoderSessions + request.encoderSessions <= budget.maxEncoderSessions &&
            current.gpuUnits + request.gpuUnits <= budget.gpuUnits &&
            current.memoryBytes + request.estimatedMemoryBytes <= budget.memoryBytes
    }

    private fun admit(jobId: String, request: RenderResourceRequest): RenderResourceLease {
        val lease = RenderResourceLease(jobId, request, sequence.incrementAndGet())
        active[jobId] = lease
        return lease
    }

    private fun admitPending(): List<RenderResourceLease> {
        val admitted = mutableListOf<RenderResourceLease>()
        while (pending.isNotEmpty()) {
            val next = pending.first()
            // Strict FIFO avoids hidden priority starvation; a large head request may cause head-of-line blocking.
            if (!canAdmit(next.request)) break
            pending.removeAt(0)
            admitted += admit(next.jobId, next.request)
        }
        return admitted
    }
}
