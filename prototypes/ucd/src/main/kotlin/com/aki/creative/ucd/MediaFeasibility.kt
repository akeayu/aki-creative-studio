package com.aki.creative.ucd

import java.math.BigInteger

enum class MediaDirection { DECODE, ENCODE }
enum class ProcessingPath { HARDWARE, SOFTWARE }
enum class ChromaFormat { YUV420, YUV422, YUV444, RGB }

data class MediaFormat(
    val codec: String, val profile: String, val direction: MediaDirection,
    val width: Int, val height: Int, val frameRate: RationalTime,
    val bitDepth: Int, val chroma: ChromaFormat
) {
    init {
        require(codec.isNotBlank() && profile.isNotBlank())
        require(width > 0 && height > 0)
        require(bitDepth in 8..16)
    }
}

data class CodecCapability(
    val codec: String, val direction: MediaDirection, val profiles: Set<String>,
    val maxWidth: Int, val maxHeight: Int, val maxFrameRate: RationalTime,
    val bitDepths: Set<Int>, val chromaFormats: Set<ChromaFormat>, val path: ProcessingPath
) {
    init {
        require(codec.isNotBlank() && profiles.isNotEmpty())
        require(maxWidth > 0 && maxHeight > 0)
        require(bitDepths.isNotEmpty() && chromaFormats.isNotEmpty())
    }
}

data class DeviceCapabilities(val apiLevel: Int, val entries: List<CodecCapability>, val source: String) {
    init { require(apiLevel >= 1 && source.isNotBlank()) }
}

data class CapabilityMatch(
    val requested: MediaFormat, val selectedPath: ProcessingPath, val matchedCapability: CodecCapability
)

data class CapabilityResolution(
    val supported: Boolean, val match: CapabilityMatch?, val rejectedReasons: List<String>
)

object MediaCapabilityResolver {
    fun resolve(
        requested: MediaFormat,
        device: DeviceCapabilities,
        allowSoftwareFallback: Boolean = true
    ): CapabilityResolution {
        val candidates = device.entries.filter { it.codec.equals(requested.codec, ignoreCase = true) }
        if (candidates.isEmpty()) return unsupported("No ${requested.codec} capability was reported")
        val direction = candidates.filter { it.direction == requested.direction }
        if (direction.isEmpty()) return unsupported("${requested.codec} ${requested.direction} is not available")
        val profile = direction.filter { requested.profile in it.profiles }
        if (profile.isEmpty()) return unsupported("Profile ${requested.profile} is not supported")
        val dimensions = profile.filter { requested.width <= it.maxWidth && requested.height <= it.maxHeight }
        if (dimensions.isEmpty()) return unsupported("Requested ${requested.width}x${requested.height} exceeds reported limits")
        val frameRate = dimensions.filter { compareRate(requested.frameRate, it.maxFrameRate) <= 0 }
        if (frameRate.isEmpty()) return unsupported("Requested frame rate exceeds reported limits")
        val depth = frameRate.filter { requested.bitDepth in it.bitDepths }
        if (depth.isEmpty()) return unsupported("${requested.bitDepth}-bit media is not supported")
        val chroma = depth.filter { requested.chroma in it.chromaFormats }
        if (chroma.isEmpty()) return unsupported("${requested.chroma} chroma is not supported")
        val eligible = chroma.filter { allowSoftwareFallback || it.path == ProcessingPath.HARDWARE }
            .sortedBy { if (it.path == ProcessingPath.HARDWARE) 0 else 1 }
        if (eligible.isEmpty()) return unsupported("Only software processing is available and fallback is disabled")
        val selected = eligible.first()
        return CapabilityResolution(true, CapabilityMatch(requested, selected.path, selected), emptyList())
    }

    private fun unsupported(reason: String) = CapabilityResolution(false, null, listOf(reason))

    private fun compareRate(left: RationalTime, right: RationalTime): Int =
        BigInteger.valueOf(left.numerator).multiply(BigInteger.valueOf(right.denominator))
            .compareTo(BigInteger.valueOf(right.numerator).multiply(BigInteger.valueOf(left.denominator)))
}

data class RenderFeasibilityPlan(
    val decoderMatches: List<CapabilityMatch>,
    val encoderMatch: CapabilityMatch,
    val softwareFallbackAllowed: Boolean
)

class UnsupportedMediaPlanException(val reasons: List<String>) :
    IllegalStateException(reasons.joinToString("; "))

object RenderFeasibilityPlanner {
    fun plan(
        sourceFormats: List<MediaFormat>,
        outputFormat: MediaFormat,
        device: DeviceCapabilities,
        allowSoftwareFallback: Boolean = true
    ): RenderFeasibilityPlan {
        require(sourceFormats.isNotEmpty())
        require(sourceFormats.all { it.direction == MediaDirection.DECODE })
        require(outputFormat.direction == MediaDirection.ENCODE)
        val decoders = sourceFormats.map { MediaCapabilityResolver.resolve(it, device, allowSoftwareFallback) }
        val encoder = MediaCapabilityResolver.resolve(outputFormat, device, allowSoftwareFallback)
        val failures = decoders.flatMapIndexed { index, result ->
            result.rejectedReasons.map { "Source[$index]: $it" }
        } + encoder.rejectedReasons.map { "Output: $it" }
        if (failures.isNotEmpty()) throw UnsupportedMediaPlanException(failures)
        return RenderFeasibilityPlan(decoders.map { requireNotNull(it.match) }, requireNotNull(encoder.match), allowSoftwareFallback)
    }
}
