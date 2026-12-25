package com.aki.creative.ucd

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.Normalizer
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class RenderApproximation {
    PROXY_SOURCE, REDUCED_RESOLUTION, SIMPLIFIED_EFFECT, LOWER_SAMPLE_QUALITY
}

/** Positive, reduced rational ticks-per-second timebase. */
@Serializable
data class RationalTimebase(val numerator: Long, val denominator: Long) {
    init {
        require(numerator > 0 && denominator > 0)
        require(gcd(numerator, denominator) == 1L) { "Timebase must be reduced to canonical form" }
    }

    companion object {
        fun of(numerator: Long, denominator: Long): RationalTimebase {
            require(numerator > 0 && denominator > 0)
            val divisor = gcd(numerator, denominator)
            return RationalTimebase(numerator / divisor, denominator / divisor)
        }
    }
}

private fun gcd(a: Long, b: Long): Long {
    var x = a
    var y = b
    while (y != 0L) {
        val remainder = x % y
        x = y
        y = remainder
    }
    return x
}

/**
 * Fixed-point transform identity. Translation/scale use 1e-6 units;
 * rotation uses millidegrees. No platform floating-point formatting enters the signature.
 */
@Serializable
data class CanonicalTransform(
    val translateXMicrounits: Long,
    val translateYMicrounits: Long,
    val scaleXMicrounits: Long,
    val scaleYMicrounits: Long,
    val rotationMilliDegrees: Long
) {
    init {
        require(scaleXMicrounits > 0 && scaleYMicrounits > 0)
    }
}

@Serializable
data class EffectSemanticIdentity(
    val effectId: String,
    val implementationVersion: String,
    val parameterDigestSha256: String
) {
    init {
        require(isCanonicalIdentifier(effectId))
        require(isCanonicalIdentifier(implementationVersion))
        require(parameterDigestSha256.matches(Regex("[0-9a-f]{64}")))
    }

    companion object {
        /**
         * Hashes NFC-normalized parameter names/values in sorted-key, length-prefixed form.
         * Map insertion order and locale therefore cannot alter the digest.
         */
        fun fromParameters(
            effectId: String,
            implementationVersion: String,
            parameters: Map<String, String>
        ): EffectSemanticIdentity {
            require(isCanonicalIdentifier(effectId))
            require(isCanonicalIdentifier(implementationVersion))
            val normalized = parameters.entries.map { (key, value) ->
                Normalizer.normalize(key, Normalizer.Form.NFC) to
                    Normalizer.normalize(value, Normalizer.Form.NFC)
            }.sortedBy { it.first }
            require(normalized.none { it.first.isBlank() })
            require(normalized.map { it.first }.distinct().size == normalized.size) {
                "Parameter names collide after Unicode normalization"
            }
            val canonical = buildString {
                append("aki-effect-params-v1;")
                normalized.forEach { (key, value) ->
                    append(key.toByteArray(StandardCharsets.UTF_8).size).append(':').append(key)
                    append(value.toByteArray(StandardCharsets.UTF_8).size).append(':').append(value)
                }
            }
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(canonical.toByteArray(StandardCharsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            return EffectSemanticIdentity(effectId, implementationVersion, digest)
        }
    }
}

private fun isCanonicalIdentifier(value: String): Boolean =
    value.matches(Regex("[a-z0-9][a-z0-9._-]*"))

/**
 * Canonical identity of one frame's intended work. Timebase, effect parameter digests,
 * fixed-point transform, blend mode and color-space identifiers are explicit and versionable.
 */
@Serializable
data class RenderSemanticFrame(
    val frameIndex: Long,
    val presentationTimeTicks: Long,
    val timebase: RationalTimebase,
    val sourceSampleIds: List<String>,
    val orderedEffects: List<EffectSemanticIdentity>,
    val transform: CanonicalTransform,
    val blendModeId: String,
    val outputColorSpaceId: String,
    val audioSampleStart: Long? = null,
    val audioSampleEndExclusive: Long? = null
) {
    init {
        require(frameIndex >= 0 && presentationTimeTicks >= 0)
        require(sourceSampleIds.none { it.isBlank() || Normalizer.normalize(it, Normalizer.Form.NFC) != it })
        require(blendModeId.matches(Regex("[a-z0-9][a-z0-9._-]*")))
        require(outputColorSpaceId.matches(Regex("[a-z0-9][a-z0-9._-]*")))
        require((audioSampleStart == null) == (audioSampleEndExclusive == null))
        require(audioSampleStart == null || (audioSampleStart >= 0 && audioSampleEndExclusive!! >= audioSampleStart))
    }
}

data class RenderSemanticPass(
    val quality: RenderQuality,
    val frames: List<RenderSemanticFrame>,
    val approximations: Set<RenderApproximation> = emptySet(),
    val signatureSchemaVersion: Int = RenderSemanticCodec.CURRENT_SCHEMA_VERSION
) {
    init {
        require(signatureSchemaVersion == RenderSemanticCodec.CURRENT_SCHEMA_VERSION) {
            "Unsupported semantic signature schema version: $signatureSchemaVersion"
        }
        require(frames.zipWithNext().all { (a, b) -> a.frameIndex < b.frameIndex })
        require(quality == RenderQuality.PREVIEW || approximations.isEmpty()) {
            "Final render cannot declare preview approximations"
        }
    }
}

@Serializable
private data class CanonicalRenderSemanticDocument(
    val schemaVersion: Int,
    val quality: String,
    val approximations: List<String>,
    val frames: List<RenderSemanticFrame>
)

/** Stable JSON codec for the versioned semantic identity; field order follows declarations. */
object RenderSemanticCodec {
    const val CURRENT_SCHEMA_VERSION = 1
    private val json = Json { encodeDefaults = true; prettyPrint = false }

    fun encode(pass: RenderSemanticPass): String = json.encodeToString(
        CanonicalRenderSemanticDocument(
            schemaVersion = pass.signatureSchemaVersion,
            quality = pass.quality.name,
            approximations = pass.approximations.map { it.name }.sorted(),
            frames = pass.frames
        )
    )

    fun decode(encoded: String): RenderSemanticPass {
        val document = json.decodeFromString<CanonicalRenderSemanticDocument>(encoded)
        require(document.schemaVersion == CURRENT_SCHEMA_VERSION) {
            "Unsupported semantic signature schema version: ${document.schemaVersion}"
        }
        val quality = runCatching { RenderQuality.valueOf(document.quality) }
            .getOrElse { throw IllegalArgumentException("Unknown render quality: ${document.quality}") }
        val approximations = document.approximations.map { name ->
            runCatching { RenderApproximation.valueOf(name) }
                .getOrElse { throw IllegalArgumentException("Unknown preview approximation: $name") }
        }.toSet()
        require(approximations.size == document.approximations.size) {
            "Duplicate preview approximation in semantic document"
        }
        return RenderSemanticPass(quality, document.frames, approximations, document.schemaVersion)
    }
}

data class SemanticMismatch(val frameIndex: Long?, val field: String, val expected: String, val actual: String)

data class RenderParityReport(
    val semanticallyEquivalent: Boolean,
    val comparedFrames: Int,
    val mismatches: List<SemanticMismatch>,
    val previewApproximations: Set<RenderApproximation>
)

/** Compares canonical timeline/effect semantics; deliberately does not claim pixel-level parity. */
object RenderSemanticParity {
    fun compare(preview: RenderSemanticPass, final: RenderSemanticPass): RenderParityReport {
        require(preview.quality == RenderQuality.PREVIEW)
        require(final.quality == RenderQuality.FINAL)
        require(preview.signatureSchemaVersion == final.signatureSchemaVersion)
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
            if (p.frameIndex != f.frameIndex) mismatches += mismatch(p, f, "frameIndex")
            if (p.presentationTimeTicks != f.presentationTimeTicks) mismatches += mismatch(p, f, "presentationTimeTicks")
            if (p.timebase != f.timebase) mismatches += mismatch(p, f, "timebase")
            if (p.sourceSampleIds != f.sourceSampleIds) mismatches += mismatch(p, f, "sourceSampleIds")
            if (p.orderedEffects != f.orderedEffects) mismatches += mismatch(p, f, "orderedEffects")
            if (p.transform != f.transform) mismatches += mismatch(p, f, "transform")
            if (p.blendModeId != f.blendModeId) mismatches += mismatch(p, f, "blendModeId")
            if (p.outputColorSpaceId != f.outputColorSpaceId) mismatches += mismatch(p, f, "outputColorSpaceId")
            if (p.audioSampleStart != f.audioSampleStart) mismatches += mismatch(p, f, "audioSampleStart")
            if (p.audioSampleEndExclusive != f.audioSampleEndExclusive) mismatches += mismatch(p, f, "audioSampleEndExclusive")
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
        "timebase" -> "${frame.timebase.numerator}/${frame.timebase.denominator}"
        "sourceSampleIds" -> frame.sourceSampleIds.toString()
        "orderedEffects" -> frame.orderedEffects.toString()
        "transform" -> frame.transform.toString()
        "blendModeId" -> frame.blendModeId
        "outputColorSpaceId" -> frame.outputColorSpaceId
        "audioSampleStart" -> frame.audioSampleStart.toString()
        "audioSampleEndExclusive" -> frame.audioSampleEndExclusive.toString()
        else -> "unknown"
    }
}
