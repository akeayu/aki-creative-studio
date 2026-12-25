package com.aki.creative.ucd

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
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

@Serializable
enum class TransformCoordinateSpace { CANVAS_NORMALIZED, CANVAS_PIXELS, WORLD_UNITS }

@Serializable
enum class TransformDimensions { TWO_D, THREE_D }

/**
 * Version 2 transform contract. Translation/pivot/skew are fixed-point micro-units,
 * scale is fixed-point micro-scale, and rotations are integer millidegrees.
 * Canvas coordinate spaces are 2D; WORLD_UNITS supports 2D and 3D.
 */
@Serializable
data class VersionedTransform(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val coordinateSpace: TransformCoordinateSpace,
    val dimensions: TransformDimensions,
    val translateXMicrounits: Long,
    val translateYMicrounits: Long,
    val translateZMicrounits: Long = 0,
    val scaleXMicrounits: Long,
    val scaleYMicrounits: Long,
    val scaleZMicrounits: Long = SCALE_ONE,
    val rotationXMilliDegrees: Long = 0,
    val rotationYMilliDegrees: Long = 0,
    val rotationZMilliDegrees: Long = 0,
    val pivotXMicrounits: Long = 0,
    val pivotYMicrounits: Long = 0,
    val pivotZMicrounits: Long = 0,
    val skewXMicrounits: Long = 0,
    val skewYMicrounits: Long = 0
) {
    init {
        require(schemaVersion == CURRENT_SCHEMA_VERSION) { "Unsupported transform schema version: $schemaVersion" }
        require(scaleXMicrounits > 0 && scaleYMicrounits > 0 && scaleZMicrounits > 0)
        if (coordinateSpace != TransformCoordinateSpace.WORLD_UNITS) {
            require(dimensions == TransformDimensions.TWO_D) { "Canvas coordinate spaces support 2D transforms only" }
        }
        if (dimensions == TransformDimensions.TWO_D) {
            require(translateZMicrounits == 0L && scaleZMicrounits == SCALE_ONE)
            require(rotationXMilliDegrees == 0L && rotationYMilliDegrees == 0L)
            require(pivotZMicrounits == 0L)
        }
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 2
        const val SCALE_ONE = 1_000_000L
    }
}

/** Explicitly typed effect parameter values; no implicit stringification is permitted. */
sealed interface EffectParameterValue {
    data class Text(val value: String) : EffectParameterValue
    data class Integer(val value: Long) : EffectParameterValue
    data class Decimal(val value: BigDecimal) : EffectParameterValue
    data class BooleanValue(val value: Boolean) : EffectParameterValue
    data class EnumValue(val canonicalId: String) : EffectParameterValue
    data class ArrayValue(val values: List<EffectParameterValue>) : EffectParameterValue
    data class ObjectValue(val values: Map<String, EffectParameterValue>) : EffectParameterValue
}

private object EffectParameterCanonicalizer {
    const val VERSION = 2

    fun encode(parameters: Map<String, EffectParameterValue>): ByteArray {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { data ->
            data.writeSizedBytes("aki-effect-parameters-v$VERSION".toByteArray(StandardCharsets.UTF_8))
            writeObject(data, parameters)
        }
        return output.toByteArray()
    }

    private fun writeObject(data: DataOutputStream, values: Map<String, EffectParameterValue>) {
        val normalized = values.entries.map { (key, value) ->
            val canonicalKey = Normalizer.normalize(key, Normalizer.Form.NFC)
            require(canonicalKey.isNotBlank()) { "Parameter names must not be blank" }
            canonicalKey to value
        }
        require(normalized.map { it.first }.distinct().size == normalized.size) {
            "Parameter names collide after Unicode NFC normalization"
        }
        val ordered = normalized.sortedWith { a, b -> compareUnsigned(utf8(a.first), utf8(b.first)) }
        data.writeByte(7)
        data.writeInt(ordered.size)
        ordered.forEach { (key, value) ->
            data.writeSizedBytes(utf8(key))
            writeValue(data, value)
        }
    }

    private fun writeValue(data: DataOutputStream, value: EffectParameterValue) {
        when (value) {
            is EffectParameterValue.Text -> {
                data.writeByte(1)
                data.writeSizedBytes(utf8(Normalizer.normalize(value.value, Normalizer.Form.NFC)))
            }
            is EffectParameterValue.Integer -> {
                data.writeByte(2)
                data.writeLong(value.value)
            }
            is EffectParameterValue.Decimal -> {
                data.writeByte(3)
                val decimal = value.value.stripTrailingZeros()
                val canonical = if (decimal.compareTo(BigDecimal.ZERO) == 0) "0" else decimal.toPlainString()
                data.writeSizedBytes(utf8(canonical))
            }
            is EffectParameterValue.BooleanValue -> {
                data.writeByte(4)
                data.writeBoolean(value.value)
            }
            is EffectParameterValue.EnumValue -> {
                require(isCanonicalIdentifier(value.canonicalId)) { "Enum identifiers must be canonical lowercase IDs" }
                data.writeByte(5)
                data.writeSizedBytes(utf8(value.canonicalId))
            }
            is EffectParameterValue.ArrayValue -> {
                data.writeByte(6)
                data.writeInt(value.values.size)
                value.values.forEach { writeValue(data, it) }
            }
            is EffectParameterValue.ObjectValue -> writeObject(data, value.values)
        }
    }

    private fun utf8(value: String): ByteArray {
        val buffer = StandardCharsets.UTF_8.newEncoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .encode(CharBuffer.wrap(value))
        return ByteArray(buffer.remaining()).also { buffer.get(it) }
    }

    private fun compareUnsigned(left: ByteArray, right: ByteArray): Int {
        for (index in 0 until minOf(left.size, right.size)) {
            val a = left[index].toInt() and 0xff
            val b = right[index].toInt() and 0xff
            if (a != b) return a.compareTo(b)
        }
        return left.size.compareTo(right.size)
    }

    private fun DataOutputStream.writeSizedBytes(bytes: ByteArray) {
        writeInt(bytes.size)
        write(bytes)
    }
}

@Serializable
data class EffectSemanticIdentity(
    val effectId: String,
    val implementationVersion: String,
    val parameterCanonicalizationVersion: Int,
    val parameterDigestSha256: String
) {
    init {
        require(isCanonicalIdentifier(effectId))
        require(isCanonicalIdentifier(implementationVersion))
        require(parameterCanonicalizationVersion == EffectParameterCanonicalizer.VERSION)
        require(parameterDigestSha256.matches(Regex("[0-9a-f]{64}")))
    }

    companion object {
        fun fromParameters(
            effectId: String,
            implementationVersion: String,
            parameters: Map<String, EffectParameterValue>
        ): EffectSemanticIdentity {
            require(isCanonicalIdentifier(effectId))
            require(isCanonicalIdentifier(implementationVersion))
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(EffectParameterCanonicalizer.encode(parameters))
                .joinToString("") { "%02x".format(it) }
            return EffectSemanticIdentity(
                effectId, implementationVersion, EffectParameterCanonicalizer.VERSION, digest
            )
        }
    }
}

private fun isCanonicalIdentifier(value: String): Boolean =
    value.matches(Regex("[a-z0-9][a-z0-9._-]*"))

@Serializable
data class RenderSemanticFrame(
    val frameIndex: Long,
    val presentationTimeTicks: Long,
    val timebase: RationalTimebase,
    val sourceSampleIds: List<String>,
    val orderedEffects: List<EffectSemanticIdentity>,
    val transform: VersionedTransform,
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

object RenderSemanticCodec {
    const val CURRENT_SCHEMA_VERSION = 2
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

object RenderSemanticParity {
    fun compare(preview: RenderSemanticPass, final: RenderSemanticPass): RenderParityReport {
        require(preview.quality == RenderQuality.PREVIEW)
        require(final.quality == RenderQuality.FINAL)
        require(preview.signatureSchemaVersion == final.signatureSchemaVersion)
        val mismatches = mutableListOf<SemanticMismatch>()
        if (preview.frames.size != final.frames.size) {
            mismatches += SemanticMismatch(null, "frameCount", final.frames.size.toString(), preview.frames.size.toString())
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
        return RenderParityReport(mismatches.isEmpty(), count, mismatches, preview.approximations)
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
