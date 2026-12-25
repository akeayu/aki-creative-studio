package com.aki.creative.ucd

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RenderLifecycleTest {
    @Test fun renderJobMustFollowValidatedLifecycleBeforeSuccess() {
        val machine = RenderJobStateMachine(RenderSpec("job-1", 7, RenderQuality.FINAL))
        listOf(
            RenderPhase.VALIDATING, RenderPhase.QUEUED, RenderPhase.PREPARING,
            RenderPhase.RENDERING, RenderPhase.FINALIZING, RenderPhase.VERIFYING, RenderPhase.SUCCEEDED
        ).forEach { machine.transition(it) }
        assertEquals(RenderPhase.SUCCEEDED, machine.snapshot().phase)
    }

    @Test fun terminalStateCannotBeReopened() {
        val machine = RenderJobStateMachine(RenderSpec("job-2", 1, RenderQuality.FINAL))
        machine.transition(RenderPhase.VALIDATING)
        machine.transition(RenderPhase.BLOCKED, "unsupported codec")
        assertFailsWith<InvalidRenderTransitionException> { machine.transition(RenderPhase.QUEUED) }
    }

    @Test fun cancellationIsIdempotentAndTerminal() {
        val machine = RenderJobStateMachine(RenderSpec("job-3", 1, RenderQuality.PREVIEW))
        machine.transition(RenderPhase.VALIDATING)
        val first = machine.cancel()
        val second = machine.cancel("second request")
        assertEquals(RenderPhase.CANCELLED, first.phase)
        assertEquals(first, second)
    }

    @Test fun previewApproximationsAreExplicitAndFinalRejectsThem() {
        val preview = RenderSpec("preview", 1, RenderQuality.PREVIEW, setOf(PreviewApproximation.PROXY_MEDIA))
        assertEquals(setOf(PreviewApproximation.PROXY_MEDIA), preview.approximations)
        assertFailsWith<IllegalArgumentException> {
            RenderSpec("final", 1, RenderQuality.FINAL, setOf(PreviewApproximation.REDUCED_RESOLUTION))
        }
    }

    @Test fun outputVerificationRequiresReadableMatchingStreamsAndDuration() {
        val expected = OutputExpectation(
            "h264", 1920, 1080, RationalTime.of(30, 1), 900, "aac", 48000
        )
        val valid = OutputProbe(true, "h264", 1920, 1080, RationalTime.of(30, 1), 1000, "aac", 48000)
        assertTrue(RenderOutputValidator.validate(expected, valid).valid)
        val invalid = RenderOutputValidator.validate(
            expected, valid.copy(readable = false, width = 1280, audioCodec = "opus")
        )
        assertFalse(invalid.valid)
        assertEquals(3, invalid.errors.size)
    }
}
