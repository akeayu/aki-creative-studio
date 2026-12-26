package com.aki.creativestudio.qualification

import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aki.creative.ucd.RenderAdmission
import com.aki.creative.ucd.RenderResourceBudget
import com.aki.creative.ucd.RenderSchedulingPolicy
import com.aki.creative.ucd.RenderWorkloadClass
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.Closeable
import java.io.File
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class R2AndroidSchedulerQualificationTest {
    @Test
    fun r2Dq01MeasuresRepeatedInteractiveAdmissionOnDevice() {
        val budget = testBudget()
        val policy = RenderSchedulingPolicy()
        val run = R2RunHarness("R2-DQ-01", budget, policy)
        val latencySamples = mutableListOf<Long>()
        try {
            run.start()
            repeat(30) { index ->
                val requestId = "interactive-$index"
                val requestEventIndex = run.sink.events.size
                val admission = run.adapter.submit(requestId, RenderWorkloadClass.INTERACTIVE_PREVIEW)
                assertAdmission<RenderAdmission.Started>(admission)
                val requestEvent = run.sink.events.drop(requestEventIndex)
                    .first { it.eventName == QualificationEventNames.SCHEDULER_REQUESTED }
                val decisionEvent = run.sink.events.drop(requestEventIndex)
                    .first { it.eventName == QualificationEventNames.ADMISSION_DECIDED }
                latencySamples += QualificationMetrics.durationNanos(
                    requestEvent.monotonicTimeNs,
                    decisionEvent.monotonicTimeNs
                )
                run.adapter.complete(requestId)
            }
            val summary = QualificationMetrics.summarizeNanos(latencySamples)
            run.finish(
                "scheduler-policy-pass",
                mapOf(
                    "metric" to "request_to_admission_decision",
                    "sampleCount" to summary.sampleCount.toString(),
                    "p50Ns" to summary.p50Nanos.toString(),
                    "p95Ns" to summary.p95Nanos.toString(),
                    "p99Ns" to summary.p99Nanos.toString(),
                    "maxNs" to summary.maxNanos.toString(),
                    "previewFrameTiming" to "not-measured"
                )
            )
            assertEquals(30, summary.sampleCount)
            assertTrue(run.sink.events.zipWithNext().all { (a, b) -> b.sequenceNumber > a.sequenceNumber })
        } finally {
            run.closeIfOpen()
        }
    }

    @Test
    fun r2Dq02InteractivePreviewUsesReservedSlotDuringExportSaturation() {
        val budget = RenderResourceBudget(2, 4, 2, 4, 256L * 1024L * 1024L, 3)
        val run = R2RunHarness("R2-DQ-02", budget, RenderSchedulingPolicy(reservedInteractiveJobSlots = 1))
        try {
            run.start()
            assertAdmission<RenderAdmission.Started>(
                run.adapter.submit("export-1", RenderWorkloadClass.FINAL_EXPORT, decoderSessions = 0, encoderSessions = 1)
            )
            assertAdmission<RenderAdmission.Queued>(
                run.adapter.submit("export-2", RenderWorkloadClass.FINAL_EXPORT, decoderSessions = 0, encoderSessions = 1)
            )
            assertAdmission<RenderAdmission.Started>(
                run.adapter.submit("interactive-preview", RenderWorkloadClass.INTERACTIVE_PREVIEW)
            )
            assertEquals(2, run.adapter.snapshot().activeJobs)
            assertEquals(1, run.adapter.snapshot().queuedJobs)
            run.adapter.complete("interactive-preview")
            run.adapter.complete("export-1")
            run.adapter.complete("export-2")
            val promotedExport = run.sink.events.first {
                it.eventName == QualificationEventNames.JOB_STARTED && it.jobId == "export-2"
            }
            assertTrue(promotedExport.attributes.getValue("queueWaitNs").toLong() >= 0L)
            run.finish("policy-invariant-pass", mapOf(
                "reservedInteractiveSlot" to "observed",
                "queuedExportPromotion" to "observed"
            ))
        } finally {
            run.closeIfOpen()
        }
    }

    @Test
    fun r2Dq04BackgroundAndExportAlternateAfterInteractiveBurst() {
        val budget = RenderResourceBudget(1, 2, 1, 2, 128L * 1024L * 1024L, 3)
        val policy = RenderSchedulingPolicy(
            reservedInteractiveJobSlots = 0,
            maxConsecutiveInteractiveAdmissions = 1
        )
        val run = R2RunHarness("R2-DQ-04", budget, policy)
        try {
            run.start()
            assertAdmission<RenderAdmission.Started>(
                run.adapter.submit("interactive-owner", RenderWorkloadClass.INTERACTIVE_PREVIEW)
            )
            assertAdmission<RenderAdmission.Queued>(
                run.adapter.submit("background-preview", RenderWorkloadClass.BACKGROUND_PREVIEW)
            )
            assertAdmission<RenderAdmission.Queued>(
                run.adapter.submit("final-export", RenderWorkloadClass.FINAL_EXPORT, decoderSessions = 0, encoderSessions = 1)
            )
            assertEquals(listOf("background-preview"), run.adapter.complete("interactive-owner"))
            assertEquals(listOf("final-export"), run.adapter.complete("background-preview"))
            run.adapter.complete("final-export")
            val queuedStartEvents = run.sink.events.filter {
                it.eventName == QualificationEventNames.JOB_STARTED &&
                    it.jobId in setOf("background-preview", "final-export")
            }
            val queueWaitSamples = queuedStartEvents.map {
                it.attributes.getValue("queueWaitNs").toLong()
            }
            assertEquals(2, queueWaitSamples.size)
            assertTrue(queueWaitSamples.all { it >= 0L })
            val queueWait = QualificationMetrics.summarizeNanos(queueWaitSamples)
            run.finish("policy-invariant-pass", mapOf(
                "observedServiceOrder" to "BACKGROUND_PREVIEW,FINAL_EXPORT",
                "queueWaitSampleCount" to queueWait.sampleCount.toString(),
                "queueWaitP50Ns" to queueWait.p50Nanos.toString(),
                "queueWaitP95Ns" to queueWait.p95Nanos.toString(),
                "queueWaitP99Ns" to queueWait.p99Nanos.toString(),
                "queueWaitMaxNs" to queueWait.maxNanos.toString()
            ))
        } finally {
            run.closeIfOpen()
        }
    }

    @Test
    fun r2Dq06QueueSaturationIsExplicitAndBounded() {
        val budget = RenderResourceBudget(1, 2, 1, 2, 128L * 1024L * 1024L, 1)
        val run = R2RunHarness("R2-DQ-06", budget, RenderSchedulingPolicy(reservedInteractiveJobSlots = 0))
        try {
            run.start()
            assertAdmission<RenderAdmission.Started>(
                run.adapter.submit("active-preview", RenderWorkloadClass.INTERACTIVE_PREVIEW)
            )
            assertAdmission<RenderAdmission.Queued>(
                run.adapter.submit("queued-background", RenderWorkloadClass.BACKGROUND_PREVIEW)
            )
            val overflow = assertAdmission<RenderAdmission.Rejected>(
                run.adapter.submit("overflow-export", RenderWorkloadClass.FINAL_EXPORT, decoderSessions = 0, encoderSessions = 1)
            )
            assertTrue(overflow.reason.contains("queue is full"))
            assertEquals(1, run.adapter.snapshot().queuedJobs)
            run.adapter.cancelQueued("queued-background")
            run.adapter.complete("active-preview")
            run.finish("bounded-queue-pass", mapOf("rejectionReason" to overflow.reason))
        } finally {
            run.closeIfOpen()
        }
    }

    @Test
    fun r2Dq08QueuedCancellationAcknowledgesAndReleasesQueueCapacity() {
        val budget = RenderResourceBudget(1, 2, 1, 2, 128L * 1024L * 1024L, 1)
        val run = R2RunHarness("R2-DQ-08", budget, RenderSchedulingPolicy(reservedInteractiveJobSlots = 0))
        try {
            run.start()
            assertAdmission<RenderAdmission.Started>(
                run.adapter.submit("active-preview", RenderWorkloadClass.INTERACTIVE_PREVIEW)
            )
            assertAdmission<RenderAdmission.Queued>(
                run.adapter.submit("cancel-me", RenderWorkloadClass.BACKGROUND_PREVIEW)
            )
            assertTrue(run.adapter.cancelQueued("cancel-me"))
            assertFalse(run.adapter.cancelQueued("cancel-me"))
            assertEquals(0, run.adapter.snapshot().queuedJobs)
            assertEquals(1, run.sink.events.count {
                it.eventName == QualificationEventNames.CANCEL_ACKNOWLEDGED &&
                    it.jobId == "cancel-me"
            })
            run.adapter.complete("active-preview")
            run.finish("queued-cancellation-pass", mapOf("activeCancellation" to "not-tested"))
        } finally {
            run.closeIfOpen()
        }
    }

    private fun testBudget() = RenderResourceBudget(
        maxConcurrentJobs = 2,
        maxDecoderSessions = 4,
        maxEncoderSessions = 1,
        gpuUnits = 4,
        memoryBytes = 256L * 1024L * 1024L,
        maxQueuedJobs = 8
    )
}

private class R2RunHarness(
    testCaseId: String,
    budget: RenderResourceBudget,
    policy: RenderSchedulingPolicy
) {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val arguments = InstrumentationRegistry.getArguments()
    private val sourceSha = arguments.getString("sourceSha")?.lowercase()
        ?: error("Pass -e sourceSha <40-character tested commit SHA>")
    private val apkSha256 = sha256(File(context.applicationInfo.sourceDir).readBytes())
    private val fixtureSha256 = sha256("dq1-r2-synthetic-fixtures-v1".toByteArray())
    private val settingsSha256 = sha256("${budget}|${policy}".toByteArray())
    private val identity = QualificationRunIdentity(
        runId = "r2-${SystemClock.elapsedRealtimeNanos()}",
        testCaseId = testCaseId,
        repetition = arguments.getString("repetition")?.toIntOrNull() ?: 1,
        deviceProfileId = "${Build.MANUFACTURER}-${Build.MODEL}-api${Build.VERSION.SDK_INT}",
        sourceSha = sourceSha,
        apkSha256 = apkSha256,
        fixtureManifestSha256 = fixtureSha256,
        settingsSha256 = settingsSha256,
        traceId = "trace-${SystemClock.elapsedRealtimeNanos()}"
    )
    private val output = File(context.filesDir, "dq1-r2/${testCaseId.lowercase()}/events.jsonl")
    val sink = JsonlEventFileSink(output)
    val adapter = AndroidRenderSchedulerAdapter(budget, policy, identity, sink)
    private var finished = false

    fun start() {
        require(sourceSha.matches(Regex("[0-9a-f]{40}"))) { "sourceSha must be a full Git SHA" }
        require(apkSha256.matches(Regex("[0-9a-f]{64}"))) { "Installed APK SHA-256 is invalid" }
        adapter.startRun(
            mapOf(
                "deviceManufacturer" to Build.MANUFACTURER,
                "deviceModel" to Build.MODEL,
                "deviceFingerprint" to Build.FINGERPRINT,
                "apiLevel" to Build.VERSION.SDK_INT.toString(),
                "abi" to Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
                "fixtureType" to "synthetic-no-media",
                "schedulerResourceModel" to "synthetic-policy-units",
                "androidPreviewRenderer" to "not-integrated"
            )
        )
    }

    fun finish(outcome: String, metrics: Map<String, String>) {
        if (finished) return
        adapter.finishRun(outcome, metrics)
        sink.close()
        finished = true
    }

    fun closeIfOpen() {
        if (!finished) finish("aborted-or-test-failed", emptyMap())
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
}

private class JsonlEventFileSink(
    private val file: File
) : QualificationEventSink, Closeable {
    val events = mutableListOf<QualificationEvent>()
    private val writer: java.io.BufferedWriter

    init {
        file.parentFile?.mkdirs()
        file.delete()
        writer = file.bufferedWriter(Charsets.UTF_8)
    }

    @Synchronized
    override fun record(event: QualificationEvent) {
        events += event
        val identity = event.identity
        val json = JSONObject()
            .put("schemaVersion", QualificationEvent.SCHEMA_VERSION)
            .put("runId", identity.runId)
            .put("testCaseId", identity.testCaseId)
            .put("repetition", identity.repetition)
            .put("deviceProfileId", identity.deviceProfileId)
            .put("sourceSha", identity.sourceSha)
            .put("apkSha256", identity.apkSha256)
            .put("fixtureManifestSha256", identity.fixtureManifestSha256)
            .put("settingsSha256", identity.settingsSha256)
            .put("traceId", identity.traceId)
            .put("eventName", event.eventName)
            .put("sequenceNumber", event.sequenceNumber)
            .put("monotonicTimeNs", event.monotonicTimeNs)
            .put("wallTimeUtcMs", event.wallTimeUtcMs)
            .put("requestId", event.requestId)
            .put("jobId", event.jobId)
            .put("leaseId", event.leaseId)
            .put("interactionId", event.interactionId)
            .put("workloadClass", event.workloadClass)
            .put("foregroundState", event.foregroundState)
            .put("attributes", JSONObject(event.attributes))
        writer.append(json.toString()).append('\n')
        writer.flush()
    }

    override fun close() = writer.close()
}


private inline fun <reified T : RenderAdmission> assertAdmission(value: RenderAdmission): T {
    assertTrue("Expected ${T::class.simpleName}, got $value", value is T)
    return value as T
}
