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

    @Test fun fifoHeadOfLineBlockingIsDeterministicAndDocumented() {
        val constrained = RenderResourceCoordinator(
            RenderResourceBudget(2, 2, 1, 2, 500, 2)
        )
        val first = assertIs<RenderAdmission.Started>(
            constrained.submit("first", request(decoders = 1, memory = 200))
        )
        assertIs<RenderAdmission.Started>(
            constrained.submit("second", request(decoders = 1, memory = 200))
        )
        constrained.submit("large", request(decoders = 2, memory = 400))
        constrained.submit("small", request(decoders = 1, memory = 100))
        assertTrue(constrained.release(first.lease).isEmpty())
        assertEquals(2, constrained.snapshot().queuedJobs)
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
