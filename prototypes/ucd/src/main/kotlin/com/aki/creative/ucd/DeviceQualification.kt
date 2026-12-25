package com.aki.creative.ucd

data class QualificationThresholds(
    val minimumPreviewFramesPerSecond: Double,
    val maximumDroppedFramePercent: Double,
    val maximumInteractionP95Millis: Long,
    val maximumPeakMemoryBytes: Long,
    val allowThermalThrottling: Boolean = false
) {
    init {
        require(minimumPreviewFramesPerSecond.isFinite() && minimumPreviewFramesPerSecond >= 0)
        require(maximumDroppedFramePercent.isFinite() && maximumDroppedFramePercent in 0.0..100.0)
        require(maximumInteractionP95Millis > 0 && maximumPeakMemoryBytes > 0)
    }
}

data class QualificationMetrics(
    val previewFramesPerSecond: Double,
    val droppedFramePercent: Double,
    val interactionP95Millis: Long,
    val peakMemoryBytes: Long,
    val thermalThrottled: Boolean
) {
    init {
        require(previewFramesPerSecond.isFinite() && previewFramesPerSecond >= 0)
        require(droppedFramePercent.isFinite() && droppedFramePercent in 0.0..100.0)
        require(interactionP95Millis >= 0 && peakMemoryBytes > 0)
    }
}

/**
 * One reproducible workload execution. Hashes bind the result to the exact app, source,
 * fixture, project and settings. A log digest is required; a filename alone is not evidence.
 */
data class QualificationRunEvidence(
    val runId: String,
    val sourceSha: String,
    val apkSha256: String,
    val device: PlatformIdentity,
    val assetManifestSha256: String,
    val projectFixtureSha256: String,
    val settingsSha256: String,
    val logSha256: String,
    val completedAtEpochMillis: Long,
    val outputVerified: Boolean,
    val metrics: QualificationMetrics
)

data class QualificationBatch(
    val workloadId: String,
    val device: PlatformIdentity,
    val thresholds: QualificationThresholds,
    val runs: List<QualificationRunEvidence>
) {
    init { require(workloadId.isNotBlank()) }
}

enum class QualificationDecision { QUALIFIED, DEGRADED, UNSUPPORTED, INCONCLUSIVE }

data class QualificationReport(
    val decision: QualificationDecision,
    val passingRuns: Int,
    val totalRuns: Int,
    val issues: List<String>
)

object DeviceQualificationEvaluator {
    private val gitSha = Regex("^[0-9a-fA-F]{40}([0-9a-fA-F]{24})?$")
    private val sha256 = Regex("^[0-9a-fA-F]{64}$")

    /**
     * Qualification is workload- and device-specific. A marketing device class never
     * overrides missing evidence. Three repeat runs are required by default.
     */
    fun evaluate(batch: QualificationBatch, minimumRepeatRuns: Int = 3): QualificationReport {
        require(minimumRepeatRuns >= 1)
        val runs = batch.runs
        val evidenceIssues = mutableListOf<String>()
        if (runs.size < minimumRepeatRuns) {
            evidenceIssues += "At least $minimumRepeatRuns repeat runs are required"
        }
        if (runs.map { it.runId }.distinct().size != runs.size) {
            evidenceIssues += "Run identifiers must be unique"
        }
        runs.forEachIndexed { index, run ->
            val prefix = "Run[$index]"
            if (run.runId.isBlank()) evidenceIssues += "$prefix has no run identifier"
            if (!gitSha.matches(run.sourceSha)) evidenceIssues += "$prefix source SHA is invalid"
            if (!sha256.matches(run.apkSha256)) evidenceIssues += "$prefix APK SHA-256 is invalid"
            if (!sha256.matches(run.assetManifestSha256)) evidenceIssues += "$prefix asset manifest SHA-256 is invalid"
            if (!sha256.matches(run.projectFixtureSha256)) evidenceIssues += "$prefix project fixture SHA-256 is invalid"
            if (!sha256.matches(run.settingsSha256)) evidenceIssues += "$prefix settings SHA-256 is invalid"
            if (!sha256.matches(run.logSha256)) evidenceIssues += "$prefix log SHA-256 is invalid"
            if (run.device != batch.device) evidenceIssues += "$prefix device identity differs from the batch device"
            if (run.completedAtEpochMillis <= 0) evidenceIssues += "$prefix completion timestamp is invalid"
        }
        if (runs.isNotEmpty()) {
            val first = runs.first()
            if (runs.any {
                it.sourceSha != first.sourceSha ||
                    it.apkSha256 != first.apkSha256 ||
                    it.assetManifestSha256 != first.assetManifestSha256 ||
                    it.projectFixtureSha256 != first.projectFixtureSha256 ||
                    it.settingsSha256 != first.settingsSha256
            }) {
                evidenceIssues += "Repeat runs must use identical source, APK, assets, project fixture and settings"
            }
        }
        if (evidenceIssues.isNotEmpty()) {
            return QualificationReport(QualificationDecision.INCONCLUSIVE, 0, runs.size, evidenceIssues.distinct())
        }

        val outputFailures = runs.filterNot { it.outputVerified }
        if (outputFailures.isNotEmpty()) {
            return QualificationReport(
                QualificationDecision.UNSUPPORTED,
                0,
                runs.size,
                outputFailures.map { "Output verification failed for run ${it.runId}" }
            )
        }

        val thresholdFailures = mutableListOf<String>()
        val passing = runs.count { run ->
            val m = run.metrics
            val failures = buildList {
                if (m.previewFramesPerSecond < batch.thresholds.minimumPreviewFramesPerSecond) {
                    add("preview FPS below threshold")
                }
                if (m.droppedFramePercent > batch.thresholds.maximumDroppedFramePercent) {
                    add("dropped-frame percentage above threshold")
                }
                if (m.interactionP95Millis > batch.thresholds.maximumInteractionP95Millis) {
                    add("interaction P95 above threshold")
                }
                if (m.peakMemoryBytes > batch.thresholds.maximumPeakMemoryBytes) {
                    add("peak memory above threshold")
                }
                if (m.thermalThrottled && !batch.thresholds.allowThermalThrottling) {
                    add("thermal throttling observed")
                }
            }
            failures.forEach { thresholdFailures += "Run ${run.runId}: $it" }
            failures.isEmpty()
        }
        return if (thresholdFailures.isEmpty()) {
            QualificationReport(QualificationDecision.QUALIFIED, passing, runs.size, emptyList())
        } else {
            QualificationReport(QualificationDecision.DEGRADED, passing, runs.size, thresholdFailures)
        }
    }
}
