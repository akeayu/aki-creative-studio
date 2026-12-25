package com.aki.creative.ucd

import java.util.concurrent.atomic.AtomicLong

enum class RenderWorkloadClass { INTERACTIVE_PREVIEW, BACKGROUND_PREVIEW, FINAL_EXPORT }

/**
 * Deterministic admission policy, not a wall-clock scheduler.
 *
 * Interactive preview receives a reserved job slot where the device budget has room.
 * A bounded interactive burst gives eligible background/export work service.
 * Background preview and final export alternate when both are eligible.
 * Same-class bypass is bounded to prevent a permanently blocked head request from
 * allowing an unlimited stream of later requests to pass it.
 */
data class RenderSchedulingPolicy(
    val reservedInteractiveJobSlots: Int = 1,
    val maxConsecutiveInteractiveAdmissions: Int = 3,
    val maxBypassesPerRequest: Int = 2
) {
    init {
        require(reservedInteractiveJobSlots >= 0)
        require(maxConsecutiveInteractiveAdmissions > 0)
        require(maxBypassesPerRequest >= 0)
    }
}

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
 * Deterministic resource-budget coordinator and workload-aware admission prototype.
 * It models admission and ownership only; it does not allocate codecs, GPU contexts or memory.
 *
 * Aggregate arithmetic is checked. Overflow is never interpreted as available capacity.
 * Queue order is policy-driven; new arrivals cannot jump ahead of an existing queue.
 */
class RenderResourceCoordinator(
    private val budget: RenderResourceBudget,
    private val policy: RenderSchedulingPolicy = RenderSchedulingPolicy()
) {
    private data class Pending(
        val jobId: String,
        val request: RenderResourceRequest,
        val sequence: Long,
        var bypasses: Int = 0
    )

    private val sequence = AtomicLong(0)
    private val active = linkedMapOf<String, RenderResourceLease>()
    private val pending = mutableListOf<Pending>()
    private var consecutiveInteractiveAdmissions = 0
    private var nextNonInteractiveClass = RenderWorkloadClass.BACKGROUND_PREVIEW

    @Synchronized
    fun submit(jobId: String, request: RenderResourceRequest): RenderAdmission {
        require(jobId.isNotBlank())
        if (jobId in active || pending.any { it.jobId == jobId }) {
            return RenderAdmission.Rejected("Job ID is already active or queued")
        }
        val impossible = capacityViolation(request)
        if (impossible != null) return RenderAdmission.Rejected(impossible)

        // Never admit a new arrival ahead of work already waiting.
        if (pending.isEmpty() && canAdmit(request) && respectsInteractiveReservation(request)) {
            return RenderAdmission.Started(admit(jobId, request))
        }
        if (pending.size >= budget.maxQueuedJobs) {
            return RenderAdmission.Rejected("Render queue is full")
        }
        pending += Pending(jobId, request, sequence.incrementAndGet())
        val promoted = admitPending()
        val started = promoted.firstOrNull { it.jobId == jobId }
        if (started != null) return RenderAdmission.Started(started)
        return RenderAdmission.Queued(pending.indexOfFirst { it.jobId == jobId } + 1)
    }

    /** Releases only the matching active lease and admits newly eligible requests by policy. */
    @Synchronized
    fun release(lease: RenderResourceLease): List<RenderResourceLease> {
        val current = active[lease.jobId] ?: return emptyList()
        if (current != lease) return emptyList()
        active.remove(lease.jobId)
        assertInvariants()
        return admitPending()
    }

    /** Queued cancellation removes the request; active cancellation requires lease release. */
    @Synchronized
    fun cancelQueued(jobId: String): Boolean {
        val removed = pending.removeAll { it.jobId == jobId }
        if (removed) assertInvariants()
        return removed
    }

    @Synchronized
    fun snapshot(): RenderResourceSnapshot {
        val totals = aggregate(active.values.map { it.request })
        return RenderResourceSnapshot(
            activeJobs = active.size,
            queuedJobs = pending.size,
            decoderSessions = totals.decoders,
            encoderSessions = totals.encoders,
            gpuUnits = totals.gpuUnits,
            memoryBytes = totals.memoryBytes
        )
    }

    private data class Totals(
        val decoders: Int,
        val encoders: Int,
        val gpuUnits: Int,
        val memoryBytes: Long
    )

    private fun aggregate(requests: List<RenderResourceRequest>): Totals {
        var decoders = 0
        var encoders = 0
        var gpuUnits = 0
        var memoryBytes = 0L
        for (request in requests) {
            decoders = Math.addExact(decoders, request.decoderSessions)
            encoders = Math.addExact(encoders, request.encoderSessions)
            gpuUnits = Math.addExact(gpuUnits, request.gpuUnits)
            memoryBytes = Math.addExact(memoryBytes, request.estimatedMemoryBytes)
        }
        return Totals(decoders, encoders, gpuUnits, memoryBytes)
    }

    private fun capacityViolation(request: RenderResourceRequest): String? = when {
        request.decoderSessions > budget.maxDecoderSessions -> "Request exceeds decoder-session budget"
        request.encoderSessions > budget.maxEncoderSessions -> "Request exceeds encoder-session budget"
        request.gpuUnits > budget.gpuUnits -> "Request exceeds GPU budget"
        request.estimatedMemoryBytes > budget.memoryBytes -> "Request exceeds memory budget"
        else -> null
    }

    private fun canAdmit(request: RenderResourceRequest): Boolean {
        val current = try {
            aggregate(active.values.map { it.request })
        } catch (_: ArithmeticException) {
            return false
        }
        return active.size < budget.maxConcurrentJobs &&
            fits(current.decoders, request.decoderSessions, budget.maxDecoderSessions) &&
            fits(current.encoders, request.encoderSessions, budget.maxEncoderSessions) &&
            fits(current.gpuUnits, request.gpuUnits, budget.gpuUnits) &&
            fits(current.memoryBytes, request.estimatedMemoryBytes, budget.memoryBytes)
    }

    private fun respectsInteractiveReservation(request: RenderResourceRequest): Boolean {
        if (request.workloadClass == RenderWorkloadClass.INTERACTIVE_PREVIEW) return true
        val reserved = minOf(policy.reservedInteractiveJobSlots, budget.maxConcurrentJobs - 1)
        val nonInteractiveActive = active.values.count {
            it.request.workloadClass != RenderWorkloadClass.INTERACTIVE_PREVIEW
        }
        return nonInteractiveActive < budget.maxConcurrentJobs - reserved
    }

    private fun fits(current: Int, requested: Int, limit: Int): Boolean =
        try { Math.addExact(current, requested) <= limit } catch (_: ArithmeticException) { false }

    private fun fits(current: Long, requested: Long, limit: Long): Boolean =
        try { Math.addExact(current, requested) <= limit } catch (_: ArithmeticException) { false }

    private fun admit(jobId: String, request: RenderResourceRequest): RenderResourceLease {
        val lease = RenderResourceLease(jobId, request, sequence.incrementAndGet())
        active[jobId] = lease
        when (request.workloadClass) {
            RenderWorkloadClass.INTERACTIVE_PREVIEW -> consecutiveInteractiveAdmissions++
            RenderWorkloadClass.BACKGROUND_PREVIEW -> {
                consecutiveInteractiveAdmissions = 0
                nextNonInteractiveClass = RenderWorkloadClass.FINAL_EXPORT
            }
            RenderWorkloadClass.FINAL_EXPORT -> {
                consecutiveInteractiveAdmissions = 0
                nextNonInteractiveClass = RenderWorkloadClass.BACKGROUND_PREVIEW
            }
        }
        assertInvariants()
        return lease
    }

    private fun admitPending(): List<RenderResourceLease> {
        val admitted = mutableListOf<RenderResourceLease>()
        while (pending.isNotEmpty()) {
            val selected = selectNextAdmissibleIndex() ?: break
            val next = pending.removeAt(selected)
            admitted += admit(next.jobId, next.request)
        }
        assertInvariants()
        return admitted
    }

    private fun selectNextAdmissibleIndex(): Int? {
        val interactive = firstAdmissibleIndex(RenderWorkloadClass.INTERACTIVE_PREVIEW)
        val background = firstAdmissibleIndex(RenderWorkloadClass.BACKGROUND_PREVIEW)
        val export = firstAdmissibleIndex(RenderWorkloadClass.FINAL_EXPORT)
        val preferredNonInteractive = if (nextNonInteractiveClass == RenderWorkloadClass.BACKGROUND_PREVIEW) {
            background ?: export
        } else {
            export ?: background
        }
        return when {
            interactive != null && preferredNonInteractive == null -> interactive
            interactive != null && consecutiveInteractiveAdmissions < policy.maxConsecutiveInteractiveAdmissions -> interactive
            preferredNonInteractive != null -> preferredNonInteractive
            interactive != null -> interactive
            else -> null
        }
    }

    /**
     * Selects the oldest feasible request of one class. A later same-class request may
     * bypass an infeasible head only up to maxBypassesPerRequest times.
     */
    private fun firstAdmissibleIndex(workloadClass: RenderWorkloadClass): Int? {
        val classIndices = pending.indices.filter { pending[it].request.workloadClass == workloadClass }
        if (classIndices.isEmpty()) return null
        val head = pending[classIndices.first()]
        if (head.bypasses >= policy.maxBypassesPerRequest && !isAdmissible(head.request)) return null
        for (index in classIndices) {
            val candidate = pending[index]
            if (isAdmissible(candidate.request)) {
                for (priorIndex in classIndices) {
                    if (priorIndex >= index) break
                    pending[priorIndex].bypasses++
                }
                return index
            }
            if (candidate.bypasses >= policy.maxBypassesPerRequest) return null
        }
        return null
    }

    private fun isAdmissible(request: RenderResourceRequest): Boolean =
        canAdmit(request) && respectsInteractiveReservation(request)

    /** Internal invariant: active aggregate is representable and within every configured budget. */
    private fun assertInvariants() {
        check(active.size <= budget.maxConcurrentJobs) { "Active-job budget invariant violated" }
        check(pending.size <= budget.maxQueuedJobs) { "Queue-capacity invariant violated" }
        val totals = aggregate(active.values.map { it.request })
        check(totals.decoders in 0..budget.maxDecoderSessions) { "Decoder-session budget invariant violated" }
        check(totals.encoders in 0..budget.maxEncoderSessions) { "Encoder-session budget invariant violated" }
        check(totals.gpuUnits in 0..budget.gpuUnits) { "GPU budget invariant violated" }
        check(totals.memoryBytes in 0..budget.memoryBytes) { "Memory budget invariant violated" }
    }
}
