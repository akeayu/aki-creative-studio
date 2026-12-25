package com.aki.creative.ucd

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeviceQualificationTest {
    private val device = PlatformIdentity(
        "Example", "Model X", "device-x", "vendor/device-x:15/build:123",
        35, listOf("arm64-v8a")
    )
    private val thresholds = QualificationThresholds(28.0, 3.0, 120, 1_500_000_000)
    private val sourceSha = "a".repeat(40)
    private val apkSha = "b".repeat(64)
    private val assetsSha = "c".repeat(64)
    private val projectSha = "d".repeat(64)
    private val settingsSha = "e".repeat(64)
    private val logSha = "f".repeat(64)

    private fun run(
        id: String,
        outputVerified: Boolean = true,
        source: String = sourceSha,
        runDevice: PlatformIdentity = device,
        metrics: QualificationMetrics = QualificationMetrics(30.0, 1.0, 90, 1_200_000_000, false)
    ) = QualificationRunEvidence(
        id, source, apkSha, runDevice, assetsSha, projectSha, settingsSha, logSha,
        100_000 + id.last().code.toLong(), outputVerified, metrics
    )

    private fun batch(vararg runs: QualificationRunEvidence) =
        QualificationBatch("1080p-multitrack", device, thresholds, runs.toList())

    @Test fun qualifiesOnlyAfterThreeReproduciblePassingRuns() {
        val report = DeviceQualificationEvaluator.evaluate(batch(run("1"), run("2"), run("3")))
        assertEquals(QualificationDecision.QUALIFIED, report.decision)
        assertEquals(3, report.passingRuns)
    }

    @Test fun classifiesPerformanceThresholdFailureAsDegraded() {
        val slow = QualificationMetrics(24.0, 1.0, 90, 1_200_000_000, false)
        val report = DeviceQualificationEvaluator.evaluate(batch(run("1"), run("2"), run("3", metrics = slow)))
        assertEquals(QualificationDecision.DEGRADED, report.decision)
        assertEquals(2, report.passingRuns)
        assertTrue(report.issues.any { it.contains("preview FPS") })
    }

    @Test fun classifiesIncorrectOutputAsUnsupported() {
        val report = DeviceQualificationEvaluator.evaluate(batch(run("1"), run("2"), run("3", outputVerified = false)))
        assertEquals(QualificationDecision.UNSUPPORTED, report.decision)
    }

    @Test fun insufficientRepeatRunsAreInconclusive() {
        val report = DeviceQualificationEvaluator.evaluate(batch(run("1"), run("2")))
        assertEquals(QualificationDecision.INCONCLUSIVE, report.decision)
    }

    @Test fun mixedSourceRevisionsAreInconclusive() {
        val report = DeviceQualificationEvaluator.evaluate(batch(run("1"), run("2"), run("3", source = "9".repeat(40))))
        assertEquals(QualificationDecision.INCONCLUSIVE, report.decision)
        assertTrue(report.issues.any { it.contains("identical source") })
    }

    @Test fun deviceIdentityMismatchIsInconclusive() {
        val other = device.copy(buildFingerprint = "vendor/device-x:15/build:999")
        val report = DeviceQualificationEvaluator.evaluate(batch(run("1"), run("2"), run("3", runDevice = other)))
        assertEquals(QualificationDecision.INCONCLUSIVE, report.decision)
    }

    @Test fun malformedEvidenceHashesAreInconclusive() {
        val malformed = run("3").copy(apkSha256 = "not-a-sha")
        val report = DeviceQualificationEvaluator.evaluate(batch(run("1"), run("2"), malformed))
        assertEquals(QualificationDecision.INCONCLUSIVE, report.decision)
        assertTrue(report.issues.any { it.contains("APK SHA-256") })
    }

    @Test fun duplicateRunIdentifiersAreInconclusive() {
        val report = DeviceQualificationEvaluator.evaluate(batch(run("same"), run("same"), run("3")))
        assertEquals(QualificationDecision.INCONCLUSIVE, report.decision)
    }

    @Test fun thermalThrottlingIsDegradedUnlessPolicyAllowsIt() {
        val hot = QualificationMetrics(30.0, 1.0, 90, 1_200_000_000, true)
        val report = DeviceQualificationEvaluator.evaluate(batch(run("1"), run("2"), run("3", metrics = hot)))
        assertEquals(QualificationDecision.DEGRADED, report.decision)
    }
}
