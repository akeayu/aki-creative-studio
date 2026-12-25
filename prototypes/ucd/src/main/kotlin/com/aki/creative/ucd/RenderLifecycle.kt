package com.aki.creative.ucd

enum class RenderQuality { PREVIEW, FINAL }
enum class PreviewApproximation { PROXY_MEDIA, REDUCED_RESOLUTION, SIMPLIFIED_EFFECTS, REDUCED_SAMPLES }
enum class RenderPhase {
    CREATED, VALIDATING, QUEUED, PREPARING, RENDERING, FINALIZING, VERIFYING,
    SUCCEEDED, CANCELLED, FAILED, BLOCKED
}

data class RenderSpec(
    val jobId: String, val projectRevision: Long, val quality: RenderQuality,
    val approximations: Set<PreviewApproximation> = emptySet()
) {
    init {
        require(jobId.isNotBlank() && projectRevision >= 0)
        require(quality == RenderQuality.PREVIEW || approximations.isEmpty()) {
            "Final renders cannot contain preview approximations"
        }
    }
}

data class RenderSnapshot(val spec: RenderSpec, val phase: RenderPhase, val detail: String? = null)

class InvalidRenderTransitionException(message: String) : IllegalStateException(message)

/** Lifecycle contract only; platform adapters perform and report actual media processing. */
class RenderJobStateMachine(spec: RenderSpec) {
    private var current = RenderSnapshot(spec, RenderPhase.CREATED)

    @Synchronized fun snapshot(): RenderSnapshot = current

    @Synchronized
    fun transition(next: RenderPhase, detail: String? = null): RenderSnapshot {
        if (next !in allowed[current.phase].orEmpty()) {
            throw InvalidRenderTransitionException("Cannot transition render job from ${current.phase} to $next")
        }
        current = current.copy(phase = next, detail = detail)
        return current
    }

    @Synchronized
    fun cancel(reason: String = "Cancelled by user"): RenderSnapshot {
        if (current.phase in terminal) return current
        current = current.copy(phase = RenderPhase.CANCELLED, detail = reason)
        return current
    }

    companion object {
        private val terminal = setOf(RenderPhase.SUCCEEDED, RenderPhase.CANCELLED, RenderPhase.FAILED, RenderPhase.BLOCKED)
        private val allowed = mapOf(
            RenderPhase.CREATED to setOf(RenderPhase.VALIDATING),
            RenderPhase.VALIDATING to setOf(RenderPhase.QUEUED, RenderPhase.BLOCKED, RenderPhase.FAILED),
            RenderPhase.QUEUED to setOf(RenderPhase.PREPARING, RenderPhase.FAILED),
            RenderPhase.PREPARING to setOf(RenderPhase.RENDERING, RenderPhase.FAILED),
            RenderPhase.RENDERING to setOf(RenderPhase.FINALIZING, RenderPhase.FAILED),
            RenderPhase.FINALIZING to setOf(RenderPhase.VERIFYING, RenderPhase.FAILED),
            RenderPhase.VERIFYING to setOf(RenderPhase.SUCCEEDED, RenderPhase.FAILED)
        )
    }
}

data class OutputExpectation(
    val videoCodec: String, val width: Int, val height: Int, val frameRate: RationalTime,
    val minimumDurationTicks: Long, val audioCodec: String? = null, val audioSampleRate: Int? = null
) {
    init {
        require(videoCodec.isNotBlank() && width > 0 && height > 0 && minimumDurationTicks > 0)
        require(audioSampleRate == null || audioSampleRate > 0)
    }
}

data class OutputProbe(
    val readable: Boolean, val videoCodec: String?, val width: Int?, val height: Int?,
    val frameRate: RationalTime?, val durationTicks: Long?,
    val audioCodec: String? = null, val audioSampleRate: Int? = null
)

data class OutputValidationResult(val valid: Boolean, val errors: List<String>)

object RenderOutputValidator {
    fun validate(expected: OutputExpectation, actual: OutputProbe): OutputValidationResult {
        val errors = mutableListOf<String>()
        if (!actual.readable) errors += "Output is not readable"
        if (actual.videoCodec != expected.videoCodec) errors += "Video codec does not match the selected profile"
        if (actual.width != expected.width || actual.height != expected.height) errors += "Output dimensions do not match"
        if (actual.frameRate != expected.frameRate) errors += "Output frame rate does not match"
        if (actual.durationTicks == null || actual.durationTicks < expected.minimumDurationTicks) {
            errors += "Output duration is missing or shorter than expected"
        }
        if (expected.audioCodec != null && actual.audioCodec != expected.audioCodec) {
            errors += "Audio codec does not match the selected profile"
        }
        if (expected.audioSampleRate != null && actual.audioSampleRate != expected.audioSampleRate) {
            errors += "Audio sample rate does not match the selected profile"
        }
        return OutputValidationResult(errors.isEmpty(), errors)
    }
}
