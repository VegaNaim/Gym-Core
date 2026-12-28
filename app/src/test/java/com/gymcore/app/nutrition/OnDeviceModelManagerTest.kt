package com.gymcore.app.nutrition

import com.gymcore.app.nutrition.DeviceAiCapabilityDetector.GIB
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executor

class OnDeviceModelManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val directExecutor = Executor { runnable -> runnable.run() }

    private val supportedCapability = DeviceAiCapabilityDetector.evaluateCapability(
        HardwareSpec(
            isArm64 = true,
            totalRamBytes = 8L * GIB,
            availableRamBytes = 3L * GIB,
            freeStorageBytes = 5L * GIB,
            socModel = "Snapdragon 8 Gen 3"
        )
    )

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    @Test
    fun blocksDownloadWhenNotOnWifi() {
        val dir = tempFolder.newFolder("ai_models_no_wifi")
        var openerCalled = false
        val manager = OnDeviceModelManager(
            modelsDir = dir,
            spec = OnDeviceModelSpec(downloadUrl = "https://example.invalid/model.litertlm"),
            wifiChecker = WifiConnectivityChecker { false },
            capabilityProvider = { supportedCapability },
            streamOpener = ModelStreamOpener {
                openerCalled = true
                OpenedModelStream(ByteArrayInputStream(ByteArray(0)), 0L)
            },
            ioExecutor = directExecutor,
            english = false
        )

        manager.startDownload()

        assertFalse("Stream opener must never be called off Wi-Fi", openerCalled)
        val state = manager.state.value
        assertTrue("Expected Error state when off Wi-Fi, got $state", state is ModelDownloadState.Error)
        val err = state as ModelDownloadState.Error
        assertTrue(err.isWifiRequired)
        assertTrue(err.message.contains("Wi-Fi", ignoreCase = true))
        assertFalse(manager.modelFile.exists())
    }

    @Test
    fun downloadsAtomicallyVerifiesValidSha256AndDeletesCleanly() {
        val dir = tempFolder.newFolder("ai_models_valid")
        val payload = "simulated-gemma-3-1b-weights-payload-1234567890".repeat(256).toByteArray()
        val validSha = sha256Hex(payload)

        val manager = OnDeviceModelManager(
            modelsDir = dir,
            spec = OnDeviceModelSpec(
                fileName = "gemma3_1b.litertlm",
                estimatedSizeBytes = payload.size.toLong(),
                downloadUrl = "https://example.invalid/gemma3.litertlm",
                expectedSha256 = validSha
            ),
            wifiChecker = WifiConnectivityChecker { true },
            capabilityProvider = { supportedCapability },
            streamOpener = ModelStreamOpener {
                OpenedModelStream(ByteArrayInputStream(payload), payload.size.toLong())
            },
            ioExecutor = directExecutor,
            english = false
        )

        manager.startDownload()

        val readyState = manager.state.value
        assertTrue("Expected Ready state, got $readyState", readyState is ModelDownloadState.Ready)
        val ready = readyState as ModelDownloadState.Ready
        assertEquals(payload.size.toLong(), ready.sizeBytes)
        assertTrue(manager.modelFile.exists())
        assertEquals(payload.size.toLong(), manager.modelFile.length())
        assertFalse("Temp file must not remain after atomic move", File(dir, "gemma3_1b.litertlm.tmp").exists())

        // Create an orphan temp file and verify deleteModel removes both model and temp files
        val orphan = File(dir, "orphan.tmp")
        orphan.writeText("junk")
        manager.deleteModel()

        assertFalse(manager.modelFile.exists())
        assertFalse(orphan.exists())
        assertEquals(ModelDownloadState.NotDownloaded, manager.state.value)
    }

    @Test
    fun rejectsCorruptPayloadWhenSha256MismatchesAndCleansTempFile() {
        val dir = tempFolder.newFolder("ai_models_corrupt")
        val payload = "corrupted-bytes-payload".toByteArray()
        val wrongSha = "0".repeat(64)

        val manager = OnDeviceModelManager(
            modelsDir = dir,
            spec = OnDeviceModelSpec(
                fileName = "gemma3_1b.litertlm",
                estimatedSizeBytes = payload.size.toLong(),
                downloadUrl = "https://example.invalid/gemma3.litertlm",
                expectedSha256 = wrongSha
            ),
            wifiChecker = WifiConnectivityChecker { true },
            capabilityProvider = { supportedCapability },
            streamOpener = ModelStreamOpener {
                OpenedModelStream(ByteArrayInputStream(payload), payload.size.toLong())
            },
            ioExecutor = directExecutor,
            english = false
        )

        manager.startDownload()

        val state = manager.state.value
        assertTrue("Expected Error state on SHA-256 mismatch, got $state", state is ModelDownloadState.Error)
        assertTrue((state as ModelDownloadState.Error).message.contains("SHA-256"))
        assertFalse("Corrupt model must never be promoted to final file", manager.modelFile.exists())
        assertFalse("Temp file must be deleted on SHA-256 mismatch", File(dir, "gemma3_1b.litertlm.tmp").exists())
    }

    @Test
    fun reportsClearMessageOnHttp404And401() {
        val dir = tempFolder.newFolder("ai_models_404")
        val manager404 = OnDeviceModelManager(
            modelsDir = dir,
            spec = OnDeviceModelSpec(downloadUrl = "https://example.invalid/missing.litertlm"),
            wifiChecker = WifiConnectivityChecker { true },
            capabilityProvider = { supportedCapability },
            streamOpener = ModelStreamOpener { throw java.io.IOException("HTTP 404") },
            ioExecutor = directExecutor,
            english = false
        )
        manager404.startDownload()
        val state404 = manager404.state.value
        assertTrue(state404 is ModelDownloadState.Error)
        val msg404 = (state404 as ModelDownloadState.Error).message
        assertTrue("Expected 404 explanation, got: $msg404", msg404.contains("404") && msg404.contains(".litertlm"))
        assertFalse(manager404.modelFile.exists())

        val manager401 = OnDeviceModelManager(
            modelsDir = dir,
            spec = OnDeviceModelSpec(downloadUrl = "https://example.invalid/gated.task"),
            wifiChecker = WifiConnectivityChecker { true },
            capabilityProvider = { supportedCapability },
            streamOpener = ModelStreamOpener { throw java.io.IOException("HTTP 401") },
            ioExecutor = directExecutor,
            english = true
        )
        manager401.startDownload()
        val state401 = manager401.state.value
        assertTrue(state401 is ModelDownloadState.Error)
        val msg401 = (state401 as ModelDownloadState.Error).message
        assertTrue("Expected 401 explanation, got: $msg401", msg401.contains("401") && msg401.contains(".litertlm"))
    }

    @Test
    fun importsLocalModelAtomicallyAndRejectsEmptyFile() {
        val dir = tempFolder.newFolder("ai_models_local_import")
        val payload = "local-gemma3-1b-litertlm-bytes".repeat(128).toByteArray()
        val validSha = sha256Hex(payload)

        val manager = OnDeviceModelManager(
            modelsDir = dir,
            spec = OnDeviceModelSpec(
                fileName = "gemma3_1b.litertlm",
                estimatedSizeBytes = payload.size.toLong(),
                expectedSha256 = validSha
            ),
            wifiChecker = WifiConnectivityChecker { false }, // Local import must work offline
            capabilityProvider = { supportedCapability },
            ioExecutor = directExecutor,
            english = false
        )

        // Empty file rejected
        manager.importFromStream(ByteArrayInputStream(ByteArray(0)), 0L)
        assertTrue(manager.state.value is ModelDownloadState.Error)
        assertFalse(manager.modelFile.exists())

        // Valid local file imported atomically
        manager.importFromStream(ByteArrayInputStream(payload), payload.size.toLong())
        val ready = manager.state.value
        assertTrue("Expected Ready state after local import, got $ready", ready is ModelDownloadState.Ready)
        assertEquals(payload.size.toLong(), (ready as ModelDownloadState.Ready).sizeBytes)
        assertTrue(manager.modelFile.exists())
        assertFalse(File(dir, "gemma3_1b.litertlm.tmp").exists())
    }

    @Test
    fun retriesTransientNetworkFailureAndSucceedsOnSecondAttempt() {
        val dir = tempFolder.newFolder("ai_models_retry")
        val payload = "retry-recovered-gemma-payload".repeat(64).toByteArray()
        val validSha = sha256Hex(payload)
        var attempts = 0

        val manager = OnDeviceModelManager(
            modelsDir = dir,
            spec = OnDeviceModelSpec(
                fileName = "gemma3_1b.litertlm",
                estimatedSizeBytes = payload.size.toLong(),
                downloadUrl = "https://example.invalid/flaky.task",
                expectedSha256 = validSha
            ),
            wifiChecker = WifiConnectivityChecker { true },
            capabilityProvider = { supportedCapability },
            streamOpener = ModelStreamOpener {
                attempts++
                if (attempts == 1) {
                    throw java.io.IOException("Connection reset by peer")
                }
                OpenedModelStream(ByteArrayInputStream(payload), payload.size.toLong())
            },
            ioExecutor = directExecutor,
            english = false
        )

        manager.startDownload()

        assertEquals(2, attempts)
        assertTrue("Expected Ready after retry, got ${manager.state.value}", manager.state.value is ModelDownloadState.Ready)
        assertEquals("1.07 GB", OnDeviceModelManager.formatReadableSize(1_073_765_694L))
    }

    @Test
    fun detectsMediaPipeTaskAndLiteRtLmFormatsByMagicBytes() {
        val dir = tempFolder.newFolder("ai_models_magic")
        val taskFile = File(dir, "gemma3_1b.litertlm")
        // ZIP header "PK\x03\x04" as used by MediaPipe .task bundles even when saved as .litertlm
        taskFile.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00, 0x08))
        assertEquals(
            OnDeviceLlmEngine.ModelBinaryFormat.MEDIAPIPE_TASK,
            OnDeviceLlmEngine.detectModelFormat(taskFile)
        )

        val paddedTaskFile = File(dir, "gemma3_1b_padded.task")
        // Exact header from Gemma3-1B-IT_multi-prefill-seq_q8_ekv2048.task: 00 00 00 00 PK\x03\x04
        paddedTaskFile.writeBytes(
            byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        )
        assertEquals(
            OnDeviceLlmEngine.ModelBinaryFormat.MEDIAPIPE_TASK,
            OnDeviceLlmEngine.detectModelFormat(paddedTaskFile)
        )

        val liteRtFile = File(dir, "native.litertlm")
        liteRtFile.writeBytes("LITERTLM\u0001\u0000".toByteArray(Charsets.US_ASCII))
        assertEquals(
            OnDeviceLlmEngine.ModelBinaryFormat.LITERT_LM,
            OnDeviceLlmEngine.detectModelFormat(liteRtFile)
        )
    }

    @Test
    fun migratesLegacyLitertlmWithPkMagicBytesToTaskExtensionAutomatically() {
        val dir = tempFolder.newFolder("ai_models_migrate_pk")
        val legacy = File(dir, OnDeviceModelSpec.LEGACY_LITERTLM_FILE_NAME)
        legacy.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00, 0x08))

        val manager = OnDeviceModelManager(
            modelsDir = dir,
            spec = OnDeviceModelSpec(),
            wifiChecker = WifiConnectivityChecker { true },
            capabilityProvider = { supportedCapability },
            ioExecutor = directExecutor,
            english = false
        )

        val expectedTask = File(dir, OnDeviceModelSpec.DEFAULT_TASK_FILE_NAME)
        assertTrue("Expected legacy PK file to be renamed to gemma3_1b.task", expectedTask.exists())
        assertFalse("Legacy gemma3_1b.litertlm should no longer exist after migration", legacy.exists())
        assertEquals(expectedTask.absolutePath, manager.modelFile.absolutePath)
        assertTrue(manager.state.value is ModelDownloadState.Ready)
        assertEquals(expectedTask.absolutePath, (manager.state.value as ModelDownloadState.Ready).filePath)
    }

    @Test
    fun selectsTargetExtensionMatchingMagicBytesAndSanitizesCppFormatErrors() {
        val dir = tempFolder.newFolder("ai_models_ext_select")
        val manager = OnDeviceModelManager(
            modelsDir = dir,
            spec = OnDeviceModelSpec(),
            wifiChecker = WifiConnectivityChecker { true },
            capabilityProvider = { supportedCapability },
            ioExecutor = directExecutor,
            english = false
        )

        val pkSample = File(dir, "sample_pk.bin").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x00, 0x00, 0x00))
        }
        val litertSample = File(dir, "sample_litert.bin").apply {
            writeBytes("LITERTLM\u0001\u0000\u0000\u0000".toByteArray(Charsets.US_ASCII))
        }

        assertTrue(manager.resolveTargetFileForBinary(pkSample).name.endsWith(".task"))
        assertTrue(manager.resolveTargetFileForBinary(litertSample).name.endsWith(".litertlm"))

        val smallError = OnDeviceLlmEngine.validateModelFile(pkSample, english = false)
        assertTrue("Small file (<10MB) must be rejected", smallError != null)

        val sanitized = OnDeviceLlmEngine.sanitizeErrorMessage(
            "Failed to initialize engine: %sINVALID_ARGUMENT: Invalid magic number",
            english = false
        )
        assertFalse("Sanitized message must not contain literal %s", sanitized.contains("%s"))
        assertFalse("Sanitized message must not contain raw INVALID_ARGUMENT:", sanitized.contains("INVALID_ARGUMENT:"))
    }
}
