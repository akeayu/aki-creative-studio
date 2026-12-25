package com.aki.creative.ucd

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RenderSemanticParityTest {
    private fun frame(index: Long = 0, effects: List<String> = listOf("grade@1", "blur@2")) =
        RenderSemanticFrame(
            frameIndex = index, presentationTimeTicks = index * 1_000,
            sourceSampleIds = listOf("asset-a:sample-$index"),
            orderedEffectVersions = effects,
            transformSignature = "translate(0,0);scale(1,1)",
            blendMode = "normal", outputColorSpace = "BT.709",
            audioSampleStart = index * 1_600, audioSampleEndExclusive = (index + 1) * 1_600
        )

    @Test fun declaredPreviewApproximationDoesNotChangeSemanticParity() {
        val preview = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame()), setOf(RenderApproximation.REDUCED_RESOLUTION))
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        val result = RenderSemanticParity.compare(preview, final)
        assertTrue(result.semanticallyEquivalent)
        assertEquals(1, result.comparedFrames)
        assertEquals(setOf(RenderApproximation.REDUCED_RESOLUTION), result.previewApproximations)
    }

    @Test fun effectOrderingMismatchIsDetected() {
        val preview = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame(effects = listOf("blur@2", "grade@1"))))
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        val result = RenderSemanticParity.compare(preview, final)
        assertFalse(result.semanticallyEquivalent)
        assertTrue(result.mismatches.any { it.field == "orderedEffectVersions" })
    }

    @Test fun timelineTimestampMismatchIsDetected() {
        val preview = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame().copy(presentationTimeTicks = 999)))
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        assertTrue(RenderSemanticParity.compare(preview, final).mismatches.any { it.field == "presentationTimeTicks" })
    }

    @Test fun audioSampleBoundaryMismatchIsDetected() {
        val preview = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame().copy(audioSampleEndExclusive = 1_599)))
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        assertTrue(RenderSemanticParity.compare(preview, final).mismatches.any { it.field == "audioSampleEndExclusive" })
    }

    @Test fun frameCountMismatchIsDetected() {
        val preview = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame(0), frame(1)))
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame(0)))
        val result = RenderSemanticParity.compare(preview, final)
        assertFalse(result.semanticallyEquivalent)
        assertTrue(result.mismatches.any { it.field == "frameCount" })
    }

    @Test fun finalPassCannotDeclarePreviewApproximations() {
        assertFailsWith<IllegalArgumentException> {
            RenderSemanticPass(RenderQuality.FINAL, listOf(frame()), setOf(RenderApproximation.PROXY_SOURCE))
        }
    }

    @Test fun colorSpaceMismatchIsDetected() {
        val preview = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame().copy(outputColorSpace = "Display-P3")))
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        assertTrue(RenderSemanticParity.compare(preview, final).mismatches.any { it.field == "outputColorSpace" })
    }

    @Test fun sourceIdentityAndTransformMismatchAreDetected() {
        val p = frame().copy(sourceSampleIds = listOf("different-source"), transformSignature = "scale(2,2)")
        val result = RenderSemanticParity.compare(
            RenderSemanticPass(RenderQuality.PREVIEW, listOf(p)),
            RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        )
        assertTrue(result.mismatches.any { it.field == "sourceSampleIds" })
        assertTrue(result.mismatches.any { it.field == "transformSignature" })
    }
}
