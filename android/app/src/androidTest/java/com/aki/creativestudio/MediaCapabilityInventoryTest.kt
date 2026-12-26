package com.aki.creativestudio

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.time.Instant

/**
 * DQ3.1 test-only capability inventory.
 *
 * This class enumerates platform-advertised capabilities only. It does not instantiate
 * MediaExtractor/MediaCodec, open media, create a playback Surface, or change scheduler policy.
 */
@RunWith(AndroidJUnit4::class)
class MediaCapabilityInventoryTest {

    @Test
    fun collectDeviceAndCodecInventory() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val args = InstrumentationRegistry.getArguments()
        val report = collect(context).apply {
            put("schemaVersion", 1)
            put("collector", "dq3.1-media-capability-inventory")
            put("collectedAtUtc", Instant.now().toString())
            put("sourceCommitSha", args.getString("sourceSha") ?: "UNBOUND")
            put("appApkSha256", sha256(File(context.applicationInfo.sourceDir)))
            put("testApkSha256", sha256(File(instrumentation.context.applicationInfo.sourceDir)))
            put("collectionMode", "android-api-registry-only-no-decode")
        }

        val outputDir = File(context.filesDir, "dq3-inventory").apply { mkdirs() }
        val output = File(outputDir, "media-capability-inventory.json")
        output.writeText(report.toString(2), Charsets.UTF_8)
        val digest = sha256(output)
        instrumentation.uiAutomation.executeShellCommand(
            "log -t DQ3_INVENTORY \"path=${output.absolutePath} sha256=$digest codecs=${report.getJSONArray("codecs").length()}\""
        ).close()

        assertTrue("Inventory report must be written", output.isFile && output.length() > 0L)
        assertTrue("At least the platform identity must be present", report.has("device"))
        assertTrue("Codec inventory array must be present", report.has("codecs"))
    }

    private fun collect(context: Context): JSONObject {
        val result = JSONObject()
        result.put("device", collectDevice(context))
        result.put("memoryStorageThermal", collectResources(context))
        result.put("graphics", collectGles())
        result.put("vulkan", JSONObject().put("status", "not_queried_no_native_dependency"))
        result.put("codecs", collectCodecs())
        result.put("limitations", JSONArray()
            .put("Registry advertisement is not proof of successful configure/decode.")
            .put("No codec instance, extractor, decoder, or playback surface was created.")
            .put("GPU/codec memory allocation and concurrent-session limits are not measured.")
            .put("Performance points are preserved as reported; null/empty is not a throughput guarantee."))
        return result
    }

    private fun collectDevice(context: Context): JSONObject {
        val display = JSONObject()
        try {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                .defaultDisplay.getRealMetrics(metrics)
            display.put("widthPixels", metrics.widthPixels)
            display.put("heightPixels", metrics.heightPixels)
            display.put("densityDpi", metrics.densityDpi)
            display.put("density", metrics.density.toDouble())
            display.put("status", "observed")
        } catch (t: Throwable) {
            display.put("status", "unavailable")
            display.put("error", t.javaClass.simpleName + ": " + (t.message ?: ""))
        }

        val abis = JSONArray()
        Build.SUPPORTED_ABIS.forEach { abis.put(it) }
        val device = JSONObject()
            .put("manufacturer", Build.MANUFACTURER)
            .put("brand", Build.BRAND)
            .put("model", Build.MODEL)
            .put("device", Build.DEVICE)
            .put("product", Build.PRODUCT)
            .put("board", Build.BOARD)
            .put("hardware", Build.HARDWARE)
            .put("fingerprint", Build.FINGERPRINT)
            .put("release", Build.VERSION.RELEASE)
            .put("apiLevel", Build.VERSION.SDK_INT)
            .put("securityPatch", Build.VERSION.SECURITY_PATCH)
            .put("supportedAbis", abis)
            .put("display", display)
        if (Build.VERSION.SDK_INT >= 31) device.put("socModel", Build.SOC_MODEL)
        else device.put("socModel", JSONObject.NULL)
        return device
    }

    private fun collectResources(context: Context): JSONObject {
        val resources = JSONObject()
        try {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memory = ActivityManager.MemoryInfo()
            manager.getMemoryInfo(memory)
            resources.put("totalMemBytes", memory.totalMem)
            resources.put("availableMemBytes", memory.availMem)
            resources.put("lowMemory", memory.lowMemory)
            resources.put("thresholdBytes", memory.threshold)
        } catch (t: Throwable) {
            resources.put("memoryStatus", "unavailable")
            resources.put("memoryError", t.javaClass.simpleName)
        }
        try {
            val stat = StatFs(context.filesDir.absolutePath)
            resources.put("appDataFilesystemAvailableBytes", stat.availableBytes)
            resources.put("appDataFilesystemTotalBytes", stat.totalBytes)
        } catch (t: Throwable) {
            resources.put("storageStatus", "unavailable")
            resources.put("storageError", t.javaClass.simpleName)
        }
        try {
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (battery != null) {
                resources.put("batteryLevelPercent", battery.getIntExtra("level", -1))
                resources.put("batteryTemperatureTenthsC", battery.getIntExtra("temperature", -1))
                resources.put("batteryPlugged", battery.getIntExtra("plugged", 0) != 0)
                resources.put("batteryStatus", battery.getIntExtra("status", -1))
            } else resources.put("batteryStatus", "unavailable")
        } catch (t: Throwable) {
            resources.put("batteryStatus", "unavailable")
        }
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                resources.put("thermalStatus", power.currentThermalStatus)
            } catch (t: Throwable) {
                resources.put("thermalStatus", JSONObject.NULL)
                resources.put("thermalStatusError", t.javaClass.simpleName)
            }
        } else resources.put("thermalStatus", JSONObject.NULL)
        return resources
    }

    private fun collectGles(): JSONObject {
        val graphics = JSONObject()
        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        var glContext: EGLContext = EGL14.EGL_NO_CONTEXT
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(display != EGL14.EGL_NO_DISPLAY) { "eglGetDisplay failed" }
            val versions = IntArray(2)
            check(EGL14.eglInitialize(display, versions, 0, versions, 1)) { "eglInitialize failed" }
            val configAttrs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            check(EGL14.eglChooseConfig(display, configAttrs, 0, configs, 0, 1, count, 0) && count[0] > 0) {
                "eglChooseConfig failed"
            }
            val contextAttrs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            glContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, contextAttrs, 0)
            check(glContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }
            val pbufferAttrs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], pbufferAttrs, 0)
            check(surface != EGL14.EGL_NO_SURFACE) { "eglCreatePbufferSurface failed" }
            check(EGL14.eglMakeCurrent(display, surface, surface, glContext)) { "eglMakeCurrent failed" }
            graphics.put("status", "observed")
            graphics.put("eglMajor", versions[0])
            graphics.put("eglMinor", versions[1])
            graphics.put("glVendor", GLES20.glGetString(GLES20.GL_VENDOR) ?: JSONObject.NULL)
            graphics.put("glRenderer", GLES20.glGetString(GLES20.GL_RENDERER) ?: JSONObject.NULL)
            graphics.put("glVersion", GLES20.glGetString(GLES20.GL_VERSION) ?: JSONObject.NULL)
            val extensions = GLES20.glGetString(GLES20.GL_EXTENSIONS)
            graphics.put("glExtensions", extensions ?: JSONObject.NULL)
        } catch (t: Throwable) {
            graphics.put("status", "unavailable")
            graphics.put("error", t.javaClass.simpleName + ": " + (t.message ?: ""))
        } finally {
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                if (glContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, glContext)
                EGL14.eglTerminate(display)
            }
        }
        return graphics
    }

    private fun collectCodecs(): JSONArray {
        val codecs = JSONArray()
        val codecList = MediaCodecList(MediaCodecList.ALL_CODECS)
        codecList.codecInfos.forEach { info ->
            val item = JSONObject()
                .put("name", info.name)
                .put("isEncoder", info.isEncoder)
                .put("supportedTypes", JSONArray(info.supportedTypes.toList()))
                .put("classification", codecClassification(info))
            if (Build.VERSION.SDK_INT >= 29) {
                item.put("canonicalName", info.canonicalName)
                item.put("isAlias", info.isAlias)
                item.put("hardwareAccelerated", info.isHardwareAccelerated)
                item.put("softwareOnly", info.isSoftwareOnly)
                item.put("vendor", info.isVendor)
            } else {
                item.put("canonicalName", JSONObject.NULL)
                item.put("isAlias", JSONObject.NULL)
                item.put("hardwareAccelerated", JSONObject.NULL)
                item.put("softwareOnly", JSONObject.NULL)
                item.put("vendor", JSONObject.NULL)
            }

            val types = JSONArray()
            info.supportedTypes.forEach { mime ->
                val type = JSONObject().put("mime", mime)
                try {
                    val caps = info.getCapabilitiesForType(mime)
                    type.put("status", "queried")
                    type.put("maxSupportedInstances", safeValue { caps.maxSupportedInstances })
                    type.put("profileLevels", JSONArray().apply {
                        caps.profileLevels.forEach { put(JSONObject().put("profile", it.profile).put("level", it.level)) }
                    })
                    type.put("colorFormats", JSONArray().apply { caps.colorFormats.forEach { put(it) } })
                    type.put("features", collectFeatures(caps))
                    val video = caps.videoCapabilities
                    if (video != null) {
                        val v = JSONObject()
                            .put("widthRange", video.supportedWidths.toString())
                            .put("heightRange", video.supportedHeights.toString())
                            .put("widthAlignment", video.widthAlignment)
                            .put("heightAlignment", video.heightAlignment)
                            .put("bitrateRange", video.bitrateRange.toString())
                            .put("achievableFrameRates720p", safeValue { video.getAchievableFrameRatesFor(1280, 720).toString() })
                            .put("supportedFrameRates720p", safeValue { video.getSupportedFrameRatesFor(1280, 720).toString() })
                            .put("supports720p30", safeValue { video.areSizeAndRateSupported(1280, 720, 30.0) })
                            .put("supports1080p30", safeValue { video.areSizeAndRateSupported(1920, 1080, 30.0) })
                            .put("supports2160p30", safeValue { video.areSizeAndRateSupported(3840, 2160, 30.0) })
                        if (Build.VERSION.SDK_INT >= 29) {
                            val points = video.supportedPerformancePoints
                            v.put("performancePointsStatus", when {
                                points == null -> "null_not_reported"
                                points.isEmpty() -> "empty_no_published_points"
                                else -> "populated"
                            })
                            v.put("performancePoints", if (points == null) JSONObject.NULL else JSONArray().apply {
                                points.forEach { put(it.toString()) }
                            })
                        } else {
                            v.put("performancePointsStatus", "not_available_on_api")
                            v.put("performancePoints", JSONObject.NULL)
                        }
                        type.put("videoCapabilities", v)
                    } else type.put("videoCapabilities", JSONObject.NULL)
                } catch (t: Throwable) {
                    type.put("status", "query_failed")
                    type.put("error", t.javaClass.simpleName + ": " + (t.message ?: ""))
                }
                types.put(type)
            }
            item.put("typeCapabilities", types)
            codecs.put(item)
        }
        return codecs
    }

    private fun codecClassification(info: MediaCodecInfo): String =
        if (Build.VERSION.SDK_INT >= 29) {
            when {
                info.isHardwareAccelerated -> "hardware_accelerated"
                info.isSoftwareOnly -> "software_only"
                else -> "other_or_unknown"
            }
        } else "not_available_on_api"

    private fun collectFeatures(caps: MediaCodecInfo.CodecCapabilities): JSONArray {
        val features = JSONArray()
        listOf(
            "adaptive-playback", "secure-playback", "tunneled-playback",
            "partial-frame", "low-latency", "multiple-frames"
        ).forEach { feature ->
            try {
                if (caps.isFeatureSupported(feature)) features.put(feature)
            } catch (_: Throwable) {
                // Unsupported/unknown feature query is not treated as a positive capability.
            }
        }
        return features
    }

    private fun <T> safeValue(block: () -> T): Any = try {
        block() as Any
    } catch (t: Throwable) {
        JSONObject().put("status", "query_failed").put("error", t.javaClass.simpleName)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
