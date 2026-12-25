package com.aki.creative.ucd

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class MediaFeasibilityTest {
    private val fps30 = RationalTime.of(30, 1)
    private val fps60 = RationalTime.of(60, 1)

    private fun capability(
        codec: String = "h264", direction: MediaDirection = MediaDirection.DECODE,
        path: ProcessingPath = ProcessingPath.HARDWARE, maxWidth: Int = 3840, maxHeight: Int = 2160,
        maxRate: RationalTime = fps60, profiles: Set<String> = setOf("high"),
        depths: Set<Int> = setOf(8), chroma: Set<ChromaFormat> = setOf(ChromaFormat.YUV420)
    ) = CodecCapability(codec, direction, profiles, maxWidth, maxHeight, maxRate, depths, chroma, path)

    private fun format(
        codec: String = "h264", direction: MediaDirection = MediaDirection.DECODE,
        width: Int = 1920, height: Int = 1080, rate: RationalTime = fps30,
        profile: String = "high", depth: Int = 8, chroma: ChromaFormat = ChromaFormat.YUV420
    ) = MediaFormat(codec, profile, direction, width, height, rate, depth, chroma)

    private fun device(vararg entries: CodecCapability) = DeviceCapabilities(35, entries.toList(), "test-fixture")

    @Test fun prefersHardwareWhenBothPathsAreAvailable() {
        val result = MediaCapabilityResolver.resolve(
            format(), device(capability(path = ProcessingPath.SOFTWARE), capability(path = ProcessingPath.HARDWARE))
        )
        assertTrue(result.supported)
        assertEquals(ProcessingPath.HARDWARE, result.match?.selectedPath)
    }

    @Test fun reportsSoftwareFallbackExplicitly() {
        val result = MediaCapabilityResolver.resolve(format(), device(capability(path = ProcessingPath.SOFTWARE)))
        assertEquals(ProcessingPath.SOFTWARE, result.match?.selectedPath)
        assertTrue(!MediaCapabilityResolver.resolve(
            format(), device(capability(path = ProcessingPath.SOFTWARE)), allowSoftwareFallback = false
        ).supported)
    }

    @Test fun rejectsUnsupportedProfileAndDoesNotGuess() {
        val result = MediaCapabilityResolver.resolve(format(profile = "main10"), device(capability()))
        assertTrue(!result.supported)
        assertTrue(result.rejectedReasons.single().contains("Profile"))
    }

    @Test fun rejectsResolutionFrameRateBitDepthAndChromaLimits() {
        assertTrue(!MediaCapabilityResolver.resolve(format(width = 4096), device(capability())).supported)
        assertTrue(!MediaCapabilityResolver.resolve(
            format(rate = fps60), device(capability(maxRate = fps30))
        ).supported)
        assertTrue(!MediaCapabilityResolver.resolve(
            format(depth = 10), device(capability(depths = setOf(8)))
        ).supported)
        assertTrue(!MediaCapabilityResolver.resolve(
            format(chroma = ChromaFormat.YUV444), device(capability())
        ).supported)
    }

    @Test fun rationalFrameRateComparisonAvoidsFloatingPoint() {
        val fractional = RationalTime.of(60000, 1001)
        assertTrue(MediaCapabilityResolver.resolve(
            format(rate = fractional), device(capability(maxRate = fractional))
        ).supported)
        assertTrue(!MediaCapabilityResolver.resolve(
            format(rate = fps60), device(capability(maxRate = fractional))
        ).supported)
    }

    @Test fun plannerRequiresEveryDecoderAndEncoderCapability() {
        val source = format()
        val output = format(direction = MediaDirection.ENCODE)
        val plan = RenderFeasibilityPlanner.plan(
            listOf(source), output,
            device(capability(), capability(direction = MediaDirection.ENCODE))
        )
        assertEquals(ProcessingPath.HARDWARE, plan.decoderMatches.single().selectedPath)
        assertEquals(ProcessingPath.HARDWARE, plan.encoderMatch.selectedPath)
        assertFailsWith<UnsupportedMediaPlanException> {
            RenderFeasibilityPlanner.plan(listOf(source), output, device(capability()))
        }
    }
}
