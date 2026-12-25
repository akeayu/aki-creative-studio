package com.aki.creative.ucd

enum class RenderApproximation {
    PROXY_SOURCE, REDUCED_RESOLUTION, SIMPLIFIED_EFFECT, LOWER_SAMPLE_QUALITY
}

/**
 * Engine-neutral identity of the work that must remain semantically consistent
 * between preview and final rendering. Values are canonical, versioned identifiers,
 * not pixel buffers or platform objects.
 */
data class RenderSemanticFrame(
    val frameIndex: Long,
    val presentationTimeTicks: Long,
    val sourceSampleIds: List<String>,
    val orderedEffectVersions: List<String>,
    val transformSignature: String,
    val blendMode: String,
    val outputColorSpace: String,
    val audioSampleStart: Long? = null,
    val audioSampleEndExclusive: Long? = null
) {
    init {
        require(frameIndex >= 0 && presentationTimeTicks >= 0)
        require(sourceSampleIds.none { it.isBlank() })
        require(orderedEffectVersions.none { it.isBlank() })
        require(transformSignature.isNotBlank() && blendMode.isNotBlank() && outputColorSpace.isNotBlank())
        require((audioSampleStart == null) == (audioSampleEndExclusive == null))
        require(audioSampleStart == null || (audioSampleStart >= 0 && audioSampleEndExclusive!! >= audioSampleStart))
    }
}

data class RenderSemanticPass(
    val quality: RenderQuality,
    val frames: List<RenderSemanticFrame>,
    val approximations: Set<RenderApproximation> = emptySet()
) {
    init {
        require(frames.zipWithNext().all { (a, b) -> a.frameIndex < b.frameIndex })
        require(quality == RenderQuality.PREVIEW || approximations.isEmpty()) {
            "Final render cannot declare preview approximations"
        }
    }
}

data class SemanticMismatch(val frameIndex: Long?, val field: String, val expected: String, val actual: String)

data class RenderParityReport(
    val semanticallyEquivalent: Boolean,
    val comparedFrames: Int,
    val mismatches: List<SemanticMismatch>,
    val previewApproximations: Set<RenderApproximation>
)

/** Compares timeline/effect semantics; deliberately does not claim pixel-level parity. */
object RenderSemanticParity {
    fun compare(preview: RenderSemanticPass, final: RenderSemanticPass): RenderParityReport {
        require(preview.quality == RenderQuality.PREVIEW)
        require(final.quality == RenderQuality.FINAL)
        val mismatches = mutableListOf<SemanticMismatch>()
        if (preview.frames.size != final.frames.size) {
            mismatches += SemanticMismatch(
                null, "frameCount", final.frames.size.toString(), preview.frames.size.toString()
            )
        }
        val count = minOf(preview.frames.size, final.frames.size)
        for (i in 0 until count) {
            val p = preview.frames[i]
            val f = final.frames[i]
            if (p != f) {
                if (p.frameIndex != f.frameIndex) mismatches += mismatch(p, f, "frameIndex")
                if (p.presentationTimeTicks != f.presentationTimeTicks) mismatches += mismatch(p, f, "presentationTimeTicks")
                if (p.sourceSampleIds != f.sourceSampleIds) mismatches += mismatch(p, f, "sourceSampleIds")
                if (p.orderedEffectVersions != f.orderedEffectVersions) mismatches += mismatch(p, f, "orderedEffectVersions")
                if (p.transformSignature != f.transformSignature) mismatches += mismatch(p, f, "transformSignature")
                if (p.blendMode != f.blendMode) mismatches += mismatch(p, f, "blendMode")
                if (p.outputColorSpace != f.outputColorSpace) mismatches += mismatch(p, f, "outputColorSpace")
                if (p.audioSampleStart != f.audioSampleStart) mismatches += mismatch(p, f, "audioSampleStart")
                if (p.audioSampleEndExclusive != f.audioSampleEndExclusive) mismatches += mismatch(p, f, "audioSampleEndExclusive")
            }
        }
        return RenderParityReport(
            semanticallyEquivalent = mismatches.isEmpty(),
            comparedFrames = count,
            mismatches = mismatches,
            previewApproximations = preview.approximations
        )
    }

    private fun mismatch(preview: RenderSemanticFrame, final: RenderSemanticFrame, field: String) =
        SemanticMismatch(preview.frameIndex, field, value(final, field), value(preview, field))

    private fun value(frame: RenderSemanticFrame, field: String): String = when (field) {
        "frameIndex" -> frame.frameIndex.toString()
        "presentationTimeTicks" -> frame.presentationTimeTicks.toString()
        "sourceSampleIds" -> frame.sourceSampleIds.toString()
        "orderedEffectVersions" -> frame.orderedEffectVersions.toString()
        "transformSignature" -> frame.transformSignature
        "blendMode" -> frame.blendMode
        "outputColorSpace" -> frame.outputColorSpace
        "audioSampleStart" -> frame.audioSampleStart.toString()
        "audioSampleEndExclusive" -> frame.audioSampleEndExclusive.toString()
        else -> "unknown"
    }
}
