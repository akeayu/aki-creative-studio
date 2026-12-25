package com.aki.creative.ucd

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RenderSemanticParityTest {
    private val timebase = RationalTimebase.of(30_000, 1_001)

    private fun effect(
        id: String = "grade",
        version: String = "v1",
        parameters: Map<String, String> = mapOf("exposure" to "1.0", "contrast" to "1.2")
    ) = EffectSemanticIdentity.fromParameters(id, version, parameters)

    private fun frame(
        index: Long = 0,
        effects: List<EffectSemanticIdentity> = listOf(effect(), effect("blur", "v2", mapOf("radius" to "4")))
    ) = RenderSemanticFrame(
        frameIndex = index,
        presentationTimeTicks = index * 1_001,
        timebase = timebase,
        sourceSampleIds = listOf("asset-a:sample-$index"),
        orderedEffects = effects,
        transform = CanonicalTransform(0, 0, 1_000_000, 1_000_000, 0),
        blendModeId = "normal",
        outputColorSpaceId = "bt709",
        audioSampleStart = index * 1_600,
        audioSampleEndExclusive = (index + 1) * 1_600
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
        val preview = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame(effects = listOf(effect("blur", "v2", mapOf("radius" to "4")), effect()))))
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        assertTrue(RenderSemanticParity.compare(preview, final).mismatches.any { it.field == "orderedEffects" })
    }

    @Test fun effectParameterDigestMismatchIsDetected() {
        val preview = RenderSemanticPass(
            RenderQuality.PREVIEW,
            listOf(frame(effects = listOf(effect(parameters = mapOf("exposure" to "1.0", "contrast" to "1.3")))))
        )
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        val report = RenderSemanticParity.compare(preview, final)
        assertFalse(report.semanticallyEquivalent)
        assertTrue(report.mismatches.any { it.field == "orderedEffects" })
    }

    @Test fun parameterDigestIsIndependentOfMapInsertionOrder() {
        val first = effect(parameters = linkedMapOf("exposure" to "1.0", "contrast" to "1.2"))
        val second = effect(parameters = linkedMapOf("contrast" to "1.2", "exposure" to "1.0"))
        assertEquals(first, second)
    }

    @Test fun timestampAndRationalTimebaseMismatchAreDetected() {
        val preview = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame().copy(presentationTimeTicks = 999)))
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        assertTrue(RenderSemanticParity.compare(preview, final).mismatches.any { it.field == "presentationTimeTicks" })

        val otherTimebase = frame().copy(timebase = RationalTimebase.of(24, 1))
        val report = RenderSemanticParity.compare(
            RenderSemanticPass(RenderQuality.PREVIEW, listOf(otherTimebase)),
            RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        )
        assertTrue(report.mismatches.any { it.field == "timebase" })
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

    @Test fun colorSpaceBlendModeAndTransformMismatchesAreDetected() {
        val changed = frame().copy(
            outputColorSpaceId = "display-p3",
            blendModeId = "multiply",
            transform = CanonicalTransform(10, 0, 2_000_000, 1_000_000, 90_000)
        )
        val report = RenderSemanticParity.compare(
            RenderSemanticPass(RenderQuality.PREVIEW, listOf(changed)),
            RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        )
        assertTrue(report.mismatches.any { it.field == "outputColorSpaceId" })
        assertTrue(report.mismatches.any { it.field == "blendModeId" })
        assertTrue(report.mismatches.any { it.field == "transform" })
    }

    @Test fun canonicalCodecRoundTripsAndProducesStableBytes() {
        val pass = RenderSemanticPass(
            RenderQuality.PREVIEW,
            listOf(frame(0), frame(1)),
            setOf(RenderApproximation.REDUCED_RESOLUTION, RenderApproximation.PROXY_SOURCE)
        )
        val encoded = RenderSemanticCodec.encode(pass)
        val decoded = RenderSemanticCodec.decode(encoded)
        assertEquals(pass, decoded)
        assertEquals(encoded, RenderSemanticCodec.encode(decoded))
    }

    @Test fun equivalentParameterMapsProduceIdenticalCanonicalSignatures() {
        val a = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame(effects = listOf(
            effect(parameters = linkedMapOf("a" to "1", "b" to "2"))
        ))))
        val b = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame(effects = listOf(
            effect(parameters = linkedMapOf("b" to "2", "a" to "1"))
        ))))
        assertEquals(RenderSemanticCodec.encode(a), RenderSemanticCodec.encode(b))
    }

    @Test fun rationalTimebaseFactoryReducesAndConstructorRejectsNonCanonicalValues() {
        assertEquals(RationalTimebase(30_000, 1_001), RationalTimebase.of(60_000, 2_002))
        assertFailsWith<IllegalArgumentException> { RationalTimebase(60_000, 2_002) }
    }

    @Test fun unknownSignatureSchemaIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame()), signatureSchemaVersion = 99)
        }
    }

    @Test fun sourceIdentityMismatchIsDetected() {
        val preview = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame().copy(sourceSampleIds = listOf("different-source"))))
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        assertTrue(RenderSemanticParity.compare(preview, final).mismatches.any { it.field == "sourceSampleIds" })
    }
}
