package com.aki.creative.ucd

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class RenderResourceCoordinatorTest {
    private val budget = RenderResourceBudget(
        maxConcurrentJobs = 2, maxDecoderSessions = 3, maxEncoderSessions = 1,
        gpuUnits = 4, memoryBytes = 1_000, maxQueuedJobs = 2
    )
    private fun request(
        decoders: Int = 1, encoders: Int = 0, gpu: Int = 1, memory: Long = 200,
        kind: RenderWorkloadClass = RenderWorkloadClass.INTERACTIVE_PREVIEW
    ) = RenderResourceRequest(kind, decoders, encoders, gpu, memory)

    @Test fun admitsWithinAllBudgets() {
        val c = RenderResourceCoordinator(budget)
        assertIs<RenderAdmission.Started>(c.submit("a", request()))
        assertEquals(RenderResourceSnapshot(1, 0, 1, 0, 1, 200), c.snapshot())
    }

    @Test fun queuesWhenConcurrencyLimitIsReached() {
        val c = RenderResourceCoordinator(budget)
        val first = assertIs<RenderAdmission.Started>(c.submit("a", request()))
        assertIs<RenderAdmission.Started>(c.submit("b", request()))
        assertEquals(RenderAdmission.Queued(1), c.submit("c", request()))
        assertEquals(1, c.release(first.lease).size)
        assertEquals(2, c.snapshot().activeJobs)
        assertEquals(0, c.snapshot().queuedJobs)
    }

    @Test fun rejectsRequestThatCanNeverFit() {
        val c = RenderResourceCoordinator(budget)
        val result = assertIs<RenderAdmission.Rejected>(
            c.submit("large", request(memory = 1_001))
        )
        assertTrue(result.reason.contains("memory"))
    }

    @Test fun queueIsBounded() {
        val c = RenderResourceCoordinator(budget)
        val a = assertIs<RenderAdmission.Started>(c.submit("a", request()))
        assertIs<RenderAdmission.Started>(c.submit("b", request()))
        assertIs<RenderAdmission.Queued>(c.submit("c", request()))
        assertIs<RenderAdmission.Queued>(c.submit("d", request()))
        assertIs<RenderAdmission.Rejected>(c.submit("e", request()))
        c.release(a.lease)
    }

    @Test fun duplicateJobIdsAreRejected() {
        val c = RenderResourceCoordinator(budget)
        c.submit("same", request())
        assertIs<RenderAdmission.Rejected>(c.submit("same", request()))
    }

    @Test fun staleOrDuplicateLeaseCannotReleaseAnotherJob() {
        val c = RenderResourceCoordinator(budget)
        val lease = assertIs<RenderAdmission.Started>(c.submit("a", request())).lease
        val forged = lease.copy(admissionSequence = lease.admissionSequence + 1)
        assertTrue(c.release(forged).isEmpty())
        assertEquals(1, c.snapshot().activeJobs)
        c.release(lease)
        assertEquals(0, c.snapshot().activeJobs)
    }

    @Test fun queuedCancellationDoesNotConsumeResources() {
        val c = RenderResourceCoordinator(budget)
        c.submit("a", request())
        c.submit("b", request())
        c.submit("c", request())
        assertTrue(c.cancelQueued("c"))
        assertEquals(0, c.snapshot().queuedJobs)
        assertEquals(2, c.snapshot().activeJobs)
    }

    @Test fun boundedBypassAvoidsHeadOfLineBlockingWithoutUnlimitedOvertaking() {
        val constrained = RenderResourceCoordinator(
            RenderResourceBudget(5, 2, 1, 4, 2_000, 5),
            RenderSchedulingPolicy(reservedInteractiveJobSlots = 0, maxBypassesPerRequest = 2)
        )
        val owner = assertIs<RenderAdmission.Started>(
            constrained.submit("encoder-owner", request(decoders = 0, encoders = 1, gpu = 0))
        )
        assertIs<RenderAdmission.Queued>(
            constrained.submit("large-head", request(decoders = 0, encoders = 1, gpu = 0, kind = RenderWorkloadClass.BACKGROUND_PREVIEW))
        )
        val small1 = assertIs<RenderAdmission.Started>(
            constrained.submit("small-1", request(decoders = 1, encoders = 0, gpu = 0, kind = RenderWorkloadClass.BACKGROUND_PREVIEW))
        )
        val small2 = assertIs<RenderAdmission.Started>(
            constrained.submit("small-2", request(decoders = 1, encoders = 0, gpu = 0, kind = RenderWorkloadClass.BACKGROUND_PREVIEW))
        )
        assertIs<RenderAdmission.Queued>(
            constrained.submit("small-3", request(decoders = 0, encoders = 0, gpu = 0, kind = RenderWorkloadClass.BACKGROUND_PREVIEW))
        )
        assertEquals(1, constrained.snapshot().queuedJobs)
        val promoted = constrained.release(owner.lease)
        assertTrue(promoted.any { it.jobId == "large-head" })
        // Once the blocked head is admitted, the remaining small request may use spare capacity.
        assertTrue(promoted.any { it.jobId == "small-3" })
        assertEquals(0, constrained.snapshot().queuedJobs)
        constrained.release(small1.lease)
        constrained.release(small2.lease)
    }

    @Test fun interactivePreviewHasAReservedJobSlotAgainstExportSaturation() {
        val c = RenderResourceCoordinator(
            RenderResourceBudget(2, 4, 2, 4, 2_000, 3),
            RenderSchedulingPolicy(reservedInteractiveJobSlots = 1)
        )
        assertIs<RenderAdmission.Started>(
            c.submit("export-1", request(decoders = 0, encoders = 1, gpu = 1, kind = RenderWorkloadClass.FINAL_EXPORT))
        )
        assertIs<RenderAdmission.Queued>(
            c.submit("export-2", request(decoders = 0, encoders = 1, gpu = 1, kind = RenderWorkloadClass.FINAL_EXPORT))
        )
        val preview = assertIs<RenderAdmission.Started>(
            c.submit("interactive", request(decoders = 1, encoders = 0, gpu = 1))
        )
        assertEquals(2, c.snapshot().activeJobs)
        assertEquals(1, c.snapshot().queuedJobs)
        assertEquals("interactive", preview.lease.jobId)
    }

    @Test fun backgroundAndExportAlternateAfterInteractiveBurst() {
        val c = RenderResourceCoordinator(
            RenderResourceBudget(1, 2, 1, 2, 1_000, 4),
            RenderSchedulingPolicy(reservedInteractiveJobSlots = 0, maxConsecutiveInteractiveAdmissions = 1)
        )
        val active = assertIs<RenderAdmission.Started>(c.submit("preview-active", request()))
        assertIs<RenderAdmission.Queued>(
            c.submit("background", request(kind = RenderWorkloadClass.BACKGROUND_PREVIEW))
        )
        assertIs<RenderAdmission.Queued>(
            c.submit("export", request(kind = RenderWorkloadClass.FINAL_EXPORT))
        )
        val first = c.release(active.lease).single()
        assertEquals("background", first.jobId)
        val second = c.release(first).single()
        assertEquals("export", second.jobId)
    }

    @Test fun newInteractiveArrivalCannotBeBypassedByWaitingExport() {
        val c = RenderResourceCoordinator(
            RenderResourceBudget(2, 4, 2, 4, 2_000, 3),
            RenderSchedulingPolicy(reservedInteractiveJobSlots = 1)
        )
        val first = assertIs<RenderAdmission.Started>(
            c.submit("first-export", request(decoders = 0, encoders = 1, gpu = 1, kind = RenderWorkloadClass.FINAL_EXPORT))
        )
        assertIs<RenderAdmission.Queued>(
            c.submit("waiting-export", request(decoders = 0, encoders = 1, gpu = 1, kind = RenderWorkloadClass.FINAL_EXPORT))
        )
        val preview = assertIs<RenderAdmission.Started>(
            c.submit("new-preview", request(decoders = 1, encoders = 0, gpu = 1))
        )
        assertEquals("new-preview", preview.lease.jobId)
        assertEquals(1, c.snapshot().queuedJobs)
        c.release(first.lease)
    }

    @Test fun releasePromotesOnlyRequestsThatFitRemainingBudgets() {
        val c = RenderResourceCoordinator(budget)
        val first = assertIs<RenderAdmission.Started>(c.submit("a", request(encoders = 1)))
        c.submit("b", request(encoders = 1, kind = RenderWorkloadClass.FINAL_EXPORT))
        assertEquals(1, c.release(first.lease).size)
        assertEquals(1, c.snapshot().activeJobs)
        assertEquals(0, c.snapshot().queuedJobs)
    }
    @Test fun intAggregateOverflowNeverAdmitsOverBudgetRequest() {
        val c = RenderResourceCoordinator(
            RenderResourceBudget(2, Int.MAX_VALUE, 0, 0, 10_000, 1)
        )
        val first = assertIs<RenderAdmission.Started>(
            c.submit("large", request(decoders = Int.MAX_VALUE - 1, gpu = 0, memory = 1))
        )
        assertIs<RenderAdmission.Queued>(
            c.submit("overflow", request(decoders = 10, gpu = 0, memory = 1))
        )
        assertEquals(Int.MAX_VALUE - 1, c.snapshot().decoderSessions)
        assertEquals(1, c.release(first.lease).size)
        assertEquals(10, c.snapshot().decoderSessions)
    }

    @Test fun encoderAndGpuAggregateLimitsAreCheckedBeforeAdmission() {
        val c = RenderResourceCoordinator(
            RenderResourceBudget(2, 0, Int.MAX_VALUE, Int.MAX_VALUE, 10_000, 2)
        )
        val first = assertIs<RenderAdmission.Started>(
            c.submit("first", request(decoders = 0, encoders = Int.MAX_VALUE - 1, gpu = Int.MAX_VALUE - 1, memory = 1))
        )
        assertIs<RenderAdmission.Queued>(
            c.submit("second", request(decoders = 0, encoders = 10, gpu = 10, memory = 1))
        )
        assertEquals(Int.MAX_VALUE - 1, c.snapshot().encoderSessions)
        assertEquals(Int.MAX_VALUE - 1, c.snapshot().gpuUnits)
        c.release(first.lease)
        assertEquals(10, c.snapshot().encoderSessions)
        assertEquals(10, c.snapshot().gpuUnits)
    }

    @Test fun longAggregateOverflowNeverWrapsIntoAvailableMemory() {
        val c = RenderResourceCoordinator(
            RenderResourceBudget(2, 0, 0, 0, Long.MAX_VALUE, 1)
        )
        val first = assertIs<RenderAdmission.Started>(
            c.submit("almost-all-memory", request(decoders = 0, gpu = 0, memory = Long.MAX_VALUE - 100))
        )
        assertIs<RenderAdmission.Queued>(
            c.submit("overflow-memory", request(decoders = 0, gpu = 0, memory = 200))
        )
        assertEquals(Long.MAX_VALUE - 100, c.snapshot().memoryBytes)
        c.release(first.lease)
        assertEquals(200, c.snapshot().memoryBytes)
    }

    @Test fun exactIntAndLongBudgetBoundariesRemainAdmissible() {
        val c = RenderResourceCoordinator(
            RenderResourceBudget(1, Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, Long.MAX_VALUE, 0)
        )
        assertIs<RenderAdmission.Started>(
            c.submit("exact-max", request(
                decoders = Int.MAX_VALUE, encoders = Int.MAX_VALUE,
                gpu = Int.MAX_VALUE, memory = Long.MAX_VALUE
            ))
        )
        assertEquals(
            RenderResourceSnapshot(1, 0, Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, Long.MAX_VALUE),
            c.snapshot()
        )
    }

}
