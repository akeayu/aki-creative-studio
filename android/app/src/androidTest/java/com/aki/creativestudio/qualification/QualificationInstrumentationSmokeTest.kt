package com.aki.creativestudio.qualification

import android.content.Context
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.Closeable
import java.io.File

@RunWith(AndroidJUnit4::class)
class QualificationInstrumentationSmokeTest {
    @Test
    fun writesOrderedEventsToAppPrivateStorage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = File(context.filesDir, "dq2-smoke/events.jsonl")
        output.parentFile?.mkdirs()
        output.delete()

        val identity = QualificationRunIdentity(
            runId = "dq2-smoke",
            testCaseId = "DQ2-INSTRUMENTATION-SMOKE",
            repetition = 1,
            deviceProfileId = "instrumentation-target",
            sourceSha = "provided-by-run-metadata",
            apkSha256 = "provided-by-run-metadata",
            fixtureManifestSha256 = "synthetic-fixture",
            settingsSha256 = "smoke-settings",
            traceId = "smoke-trace"
        )

        JsonlQualificationEventRecorder(output).use { recorder ->
            recorder.record(
                QualificationEvent(
                    identity = identity,
                    eventName = QualificationEventNames.RUN_STARTED,
                    sequenceNumber = 1,
                    monotonicTimeNs = SystemClock.elapsedRealtimeNanos(),
                    wallTimeUtcMs = System.currentTimeMillis(),
                    foregroundState = "instrumentation"
                )
            )
            recorder.record(
                QualificationEvent(
                    identity = identity,
                    eventName = QualificationEventNames.RUN_COMPLETED,
                    sequenceNumber = 2,
                    monotonicTimeNs = SystemClock.elapsedRealtimeNanos(),
                    wallTimeUtcMs = System.currentTimeMillis(),
                    attributes = mapOf("outcome" to "smoke-pass")
                )
            )
        }

        val lines = output.readLines()
        assertEquals(2, lines.size)
        val first = JSONObject(lines[0])
        val second = JSONObject(lines[1])
        assertEquals(QualificationEvent.SCHEMA_VERSION, first.getInt("schemaVersion"))
        assertEquals(1L, first.getLong("sequenceNumber"))
        assertEquals(2L, second.getLong("sequenceNumber"))
        assertTrue(second.getLong("monotonicTimeNs") >= first.getLong("monotonicTimeNs"))
        assertTrue(context.packageName.startsWith("com.aki.creativestudio"))
    }
}

/** Test-only JSONL sink. It has no network, shared-storage or production upload path. */
private class JsonlQualificationEventRecorder(
    private val file: File
) : QualificationEventSink, Closeable {
    private val writer = file.bufferedWriter(Charsets.UTF_8)

    @Synchronized
    override fun record(event: QualificationEvent) {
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
            .put("processState", event.processState)
            .put("foregroundState", event.foregroundState)
            .put("thermalStatus", event.thermalStatus)
            .put("attributes", JSONObject(event.attributes))

        writer.append(json.toString()).append('\n')
        writer.flush()
    }

    override fun close() {
        writer.close()
    }
}
