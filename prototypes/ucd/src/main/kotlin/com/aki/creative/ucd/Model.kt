package com.aki.creative.ucd

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import java.math.BigInteger
import java.util.UUID

@Serializable
data class RationalTime(val numerator: Long, val denominator: Long) {
    init {
        require(numerator > 0 && denominator > 0) { "rational components must be positive" }
        require(BigInteger.valueOf(numerator).gcd(BigInteger.valueOf(denominator)) == BigInteger.ONE) {
            "rational must be reduced"
        }
    }
    companion object {
        fun of(numerator: Long, denominator: Long): RationalTime {
            require(numerator > 0 && denominator > 0)
            val gcd = BigInteger.valueOf(numerator).gcd(BigInteger.valueOf(denominator))
            return RationalTime(
                BigInteger.valueOf(numerator).divide(gcd).longValueExact(),
                BigInteger.valueOf(denominator).divide(gcd).longValueExact()
            )
        }
    }
}

@Serializable
data class EntityId(val value: String) {
    init { require(runCatching { UUID.fromString(value) }.isSuccess) { "EntityId must be a UUID" } }
    companion object { fun new(): EntityId = EntityId(UUID.randomUUID().toString()) }
}

@Serializable
enum class MediaKind { IMAGE, VIDEO, AUDIO, MODEL_3D, FONT, OTHER }
@Serializable
enum class TrackKind { VIDEO, AUDIO, OVERLAY, EFFECT, SCENE }

@Serializable
data class Asset(
    val id: EntityId,
    val uri: String,
    val mediaKind: MediaKind,
    val sha256: String? = null,
    val unresolved: Boolean = false
)

@Serializable
data class Clip(
    val id: EntityId,
    val assetId: EntityId,
    val timelineStartTicks: Long,
    val sourceInTicks: Long,
    val sourceOutTicks: Long,
    val playbackRate: RationalTime = RationalTime(1, 1),
    val enabled: Boolean = true
)

@Serializable
data class Track(
    val id: EntityId,
    val kind: TrackKind,
    val order: Int,
    val enabled: Boolean = true,
    val clips: List<Clip> = emptyList()
)

@Serializable
data class SequenceDocument(
    val id: EntityId,
    val name: String,
    val frameRate: RationalTime,
    val timebase: RationalTime,
    val width: Int,
    val height: Int,
    val tracks: List<Track> = emptyList()
)

@Serializable
data class ProjectDocument(
    val id: EntityId,
    val schemaVersion: Int = 1,
    val title: String,
    val defaultSequenceId: EntityId,
    val assets: List<Asset> = emptyList(),
    val sequences: List<SequenceDocument> = emptyList(),
    val extensions: JsonObject = JsonObject(emptyMap())
)
