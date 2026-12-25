package com.aki.creative.ucd

import java.io.File
import java.net.URLClassLoader
import java.nio.charset.StandardCharsets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun goldenEffect(): EffectSemanticIdentity = EffectSemanticIdentity.fromParameters(
    "grade",
    "v1",
    linkedMapOf(
        "contrast" to EffectParameterValue.Decimal(java.math.BigDecimal("1.2500")),
        "enabled" to EffectParameterValue.BooleanValue(true),
        "mode" to EffectParameterValue.EnumValue("cinematic"),
        "title" to EffectParameterValue.Text("Cafe\u0301")
    )
)

private fun goldenPass(): RenderSemanticPass = RenderSemanticPass(
    quality = RenderQuality.PREVIEW,
    frames = listOf(
        RenderSemanticFrame(
            frameIndex = 0,
            presentationTimeTicks = 0,
            timebase = RationalTimebase.of(30_000, 1_001),
            sourceSampleIds = listOf("asset-a:frame-0"),
            orderedEffects = listOf(goldenEffect()),
            transform = VersionedTransform(
                coordinateSpace = TransformCoordinateSpace.CANVAS_NORMALIZED,
                dimensions = TransformDimensions.TWO_D,
                translateXMicrounits = 0,
                translateYMicrounits = 0,
                scaleXMicrounits = 1_000_000,
                scaleYMicrounits = 1_000_000
            ),
            blendModeId = "normal",
            outputColorSpaceId = "bt709",
            audioSampleStart = 0,
            audioSampleEndExclusive = 1_600
        )
    ),
    approximations = setOf(RenderApproximation.PROXY_SOURCE)
)

/** Invoked by tests in fresh JVM processes to verify the canonical signature golden. */
object RenderSemanticGoldenProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        print(RenderSemanticCodec.encode(goldenPass()))
    }
}

class RenderSemanticParityTest {
    private val timebase = RationalTimebase.of(30_000, 1_001)

    private fun effect(
        id: String = "grade",
        version: String = "v1",
        parameters: Map<String, EffectParameterValue> = mapOf(
            "exposure" to EffectParameterValue.Decimal(java.math.BigDecimal("1.0")),
            "contrast" to EffectParameterValue.Decimal(java.math.BigDecimal("1.2"))
        )
    ) = EffectSemanticIdentity.fromParameters(id, version, parameters)

    private fun frame(
        index: Long = 0,
        effects: List<EffectSemanticIdentity> = listOf(
            effect(),
            effect("blur", "v2", mapOf("radius" to EffectParameterValue.Integer(4)))
        )
    ) = RenderSemanticFrame(
        frameIndex = index,
        presentationTimeTicks = index * 1_001,
        timebase = timebase,
        sourceSampleIds = listOf("asset-a:sample-$index"),
        orderedEffects = effects,
        transform = VersionedTransform(
            coordinateSpace = TransformCoordinateSpace.CANVAS_NORMALIZED,
            dimensions = TransformDimensions.TWO_D,
            translateXMicrounits = 0,
            translateYMicrounits = 0,
            scaleXMicrounits = 1_000_000,
            scaleYMicrounits = 1_000_000
        ),
        blendModeId = "normal",
        outputColorSpaceId = "bt709",
        audioSampleStart = index * 1_600,
        audioSampleEndExclusive = (index + 1) * 1_600
    )

    @Test fun goldenSignatureMatchesFixtureAndTwoFreshJvmProcesses() {
        val expected = javaClass.getResourceAsStream("/golden/render-semantic-v2.json")!!
            .bufferedReader(StandardCharsets.UTF_8).use { it.readText().trimEnd() }
        val local = RenderSemanticCodec.encode(goldenPass())
        assertEquals(expected, local)
        assertEquals(
            "3be2ee8aee150bfd69e442a9d65dc53b4440f6fa2f1380ed066135b2007173b1",
            goldenEffect().parameterDigestSha256
        )
        assertEquals(local, runGoldenProbeInFreshJvm())
        assertEquals(local, runGoldenProbeInFreshJvm())
    }

    private fun runGoldenProbeInFreshJvm(): String {
        val urls = linkedSetOf<String>()
        System.getProperty("java.class.path").split(File.pathSeparator).filter { it.isNotBlank() }.forEach(urls::add)
        var loader: ClassLoader? = javaClass.classLoader
        while (loader != null) {
            if (loader is URLClassLoader) loader.getURLs().forEach { urls.add(File(it.toURI()).path) }
            loader = loader.parent
        }
        listOf(
            javaClass.protectionDomain.codeSource.location,
            RenderSemanticCodec::class.java.protectionDomain.codeSource.location
        ).forEach { urls.add(File(it.toURI()).path) }
        val classPath = urls.joinToString(File.pathSeparator)
        val java = File(System.getProperty("java.home"), "bin/java").absolutePath
        val process = ProcessBuilder(
            java, "-cp", classPath, "com.aki.creative.ucd.RenderSemanticGoldenProbe"
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        assertEquals(0, process.waitFor(), output)
        return output
    }

    @Test fun typedCanonicalizationNormalizesUnicodeAndDecimalValues() {
        val first = effect(parameters = mapOf(
            "label" to EffectParameterValue.Text("Cafe\u0301"),
            "amount" to EffectParameterValue.Decimal(java.math.BigDecimal("1.2500"))
        ))
        val second = effect(parameters = mapOf(
            "amount" to EffectParameterValue.Decimal(java.math.BigDecimal("1.25")),
            "label" to EffectParameterValue.Text("Café")
        ))
        assertEquals(first, second)
    }

    @Test fun typedValuesCannotCollideAcrossTypes() {
        val integer = effect(parameters = mapOf("value" to EffectParameterValue.Integer(1)))
        val decimal = effect(parameters = mapOf("value" to EffectParameterValue.Decimal(java.math.BigDecimal("1"))))
        val text = effect(parameters = mapOf("value" to EffectParameterValue.Text("1")))
        assertEquals(3, setOf(integer.parameterDigestSha256, decimal.parameterDigestSha256, text.parameterDigestSha256).size)
    }

    @Test fun nestedObjectsAreOrderIndependentAndArraysRemainOrdered() {
        val first = effect(parameters = mapOf("nested" to EffectParameterValue.ObjectValue(linkedMapOf(
            "a" to EffectParameterValue.Integer(1), "b" to EffectParameterValue.BooleanValue(true)
        ))))
        val second = effect(parameters = mapOf("nested" to EffectParameterValue.ObjectValue(linkedMapOf(
            "b" to EffectParameterValue.BooleanValue(true), "a" to EffectParameterValue.Integer(1)
        ))))
        assertEquals(first, second)
        val ordered = effect(parameters = mapOf("items" to EffectParameterValue.ArrayValue(listOf(
            EffectParameterValue.Integer(1), EffectParameterValue.Integer(2)
        ))))
        val reversed = effect(parameters = mapOf("items" to EffectParameterValue.ArrayValue(listOf(
            EffectParameterValue.Integer(2), EffectParameterValue.Integer(1)
        ))))
        assertFalse(ordered.parameterDigestSha256 == reversed.parameterDigestSha256)
    }

    @Test fun unicodeNormalizationKeyCollisionsAreRejectedAtEveryObjectDepth() {
        assertFailsWith<IllegalArgumentException> {
            effect(parameters = mapOf(
                "é" to EffectParameterValue.Integer(1),
                "e\u0301" to EffectParameterValue.Integer(2)
            ))
        }
        assertFailsWith<IllegalArgumentException> {
            effect(parameters = mapOf("nested" to EffectParameterValue.ObjectValue(mapOf(
                "é" to EffectParameterValue.Integer(1),
                "e\u0301" to EffectParameterValue.Integer(2)
            ))))
        }
    }

    @Test fun typedLengthBoundariesPreventConcatenationAmbiguity() {
        val first = effect(parameters = mapOf(
            "a" to EffectParameterValue.Text("bc"),
            "ab" to EffectParameterValue.Text("c")
        ))
        val second = effect(parameters = mapOf(
            "a" to EffectParameterValue.Text("b"),
            "abc" to EffectParameterValue.Text("")
        ))
        assertFalse(first.parameterDigestSha256 == second.parameterDigestSha256)
    }

    @Test fun declaredPreviewApproximationDoesNotChangeSemanticParity() {
        val preview = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame()), setOf(RenderApproximation.REDUCED_RESOLUTION))
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        val result = RenderSemanticParity.compare(preview, final)
        assertTrue(result.semanticallyEquivalent)
        assertEquals(1, result.comparedFrames)
        assertEquals(setOf(RenderApproximation.REDUCED_RESOLUTION), result.previewApproximations)
    }

    @Test fun effectOrderingAndTypedParameterMismatchAreDetected() {
        val reordered = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame(effects = listOf(
            effect("blur", "v2", mapOf("radius" to EffectParameterValue.Integer(4))), effect()
        ))))
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        assertTrue(RenderSemanticParity.compare(reordered, final).mismatches.any { it.field == "orderedEffects" })

        val changed = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame(effects = listOf(
            effect(parameters = mapOf("exposure" to EffectParameterValue.Decimal(java.math.BigDecimal("1.0")),
                "contrast" to EffectParameterValue.Decimal(java.math.BigDecimal("1.3"))))
        ))))
        assertTrue(RenderSemanticParity.compare(changed, final).mismatches.any { it.field == "orderedEffects" })
    }

    @Test fun timestampAndRationalTimebaseMismatchAreDetected() {
        val preview = RenderSemanticPass(RenderQuality.PREVIEW, listOf(frame().copy(presentationTimeTicks = 999)))
        val final = RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        assertTrue(RenderSemanticParity.compare(preview, final).mismatches.any { it.field == "presentationTimeTicks" })
        val otherTimebase = frame().copy(timebase = RationalTimebase.of(24, 1))
        val report = RenderSemanticParity.compare(
            RenderSemanticPass(RenderQuality.PREVIEW, listOf(otherTimebase)), final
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

    @Test fun transformCoordinateSpaceAndDimensionsAreExplicitAndValidated() {
        val twoD = VersionedTransform(
            coordinateSpace = TransformCoordinateSpace.CANVAS_PIXELS,
            dimensions = TransformDimensions.TWO_D,
            translateXMicrounits = 10, translateYMicrounits = 20,
            scaleXMicrounits = 1_000_000, scaleYMicrounits = 1_000_000
        )
        assertEquals(2, twoD.schemaVersion)
        assertFailsWith<IllegalArgumentException> {
            VersionedTransform(
                coordinateSpace = TransformCoordinateSpace.CANVAS_NORMALIZED,
                dimensions = TransformDimensions.THREE_D,
                translateXMicrounits = 0, translateYMicrounits = 0,
                scaleXMicrounits = 1_000_000, scaleYMicrounits = 1_000_000
            )
        }
        val threeD = VersionedTransform(
            coordinateSpace = TransformCoordinateSpace.WORLD_UNITS,
            dimensions = TransformDimensions.THREE_D,
            translateXMicrounits = 0, translateYMicrounits = 0, translateZMicrounits = 10,
            scaleXMicrounits = 1_000_000, scaleYMicrounits = 1_000_000, scaleZMicrounits = 2_000_000,
            rotationXMilliDegrees = 30_000
        )
        assertEquals(TransformDimensions.THREE_D, threeD.dimensions)
        assertFailsWith<IllegalArgumentException> {
            VersionedTransform(
                schemaVersion = 1,
                coordinateSpace = TransformCoordinateSpace.WORLD_UNITS,
                dimensions = TransformDimensions.THREE_D,
                translateXMicrounits = 0, translateYMicrounits = 0,
                scaleXMicrounits = 1_000_000, scaleYMicrounits = 1_000_000
            )
        }
    }

    @Test fun canonicalCodecRoundTripsAndRejectsUnknownSchema() {
        val pass = RenderSemanticPass(
            RenderQuality.PREVIEW, listOf(frame(0), frame(1)),
            setOf(RenderApproximation.REDUCED_RESOLUTION, RenderApproximation.PROXY_SOURCE)
        )
        val encoded = RenderSemanticCodec.encode(pass)
        val decoded = RenderSemanticCodec.decode(encoded)
        assertEquals(pass, decoded)
        assertEquals(encoded, RenderSemanticCodec.encode(decoded))
        assertFailsWith<IllegalArgumentException> {
            RenderSemanticCodec.decode(encoded.replace("\"schemaVersion\":2", "\"schemaVersion\":99"))
        }
    }

    @Test fun rationalTimebaseFactoryReducesAndConstructorRejectsNonCanonicalValues() {
        assertEquals(RationalTimebase(30_000, 1_001), RationalTimebase.of(60_000, 2_002))
        assertFailsWith<IllegalArgumentException> { RationalTimebase(60_000, 2_002) }
    }

    @Test fun sourceIdentityColorAndTransformMismatchesAreDetected() {
        val changed = frame().copy(
            sourceSampleIds = listOf("different-source"),
            outputColorSpaceId = "display-p3",
            transform = VersionedTransform(
                coordinateSpace = TransformCoordinateSpace.CANVAS_NORMALIZED,
                dimensions = TransformDimensions.TWO_D,
                translateXMicrounits = 10, translateYMicrounits = 0,
                scaleXMicrounits = 2_000_000, scaleYMicrounits = 1_000_000,
                rotationZMilliDegrees = 90_000
            )
        )
        val report = RenderSemanticParity.compare(
            RenderSemanticPass(RenderQuality.PREVIEW, listOf(changed)),
            RenderSemanticPass(RenderQuality.FINAL, listOf(frame()))
        )
        assertTrue(report.mismatches.any { it.field == "sourceSampleIds" })
        assertTrue(report.mismatches.any { it.field == "outputColorSpaceId" })
        assertTrue(report.mismatches.any { it.field == "transform" })
    }
}
