package com.gymcore.app.nutrition

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class OnDeviceModelSpec(
    val id: String = "gemma3_1b_it",
    val displayName: String = "Gemma 3 1B (INT8)",
    val fileName: String = DEFAULT_TASK_FILE_NAME,
    val estimatedSizeBytes: Long = 1_073_765_694L,
    val downloadUrl: String = DEFAULT_GEMMA3_1B_URL,
    val expectedSha256: String? = DEFAULT_GEMMA3_1B_SHA256,
    val isNpuCompiledArtifact: Boolean = false
) {
    companion object {
        const val DEFAULT_TASK_FILE_NAME = "gemma3_1b.task"
        const val LEGACY_LITERTLM_FILE_NAME = "gemma3_1b.litertlm"
        const val DEFAULT_GEMMA3_1B_URL =
            "https://github.com/VegaNaim/Gym-Core/releases/download/ai-models-v1/Gemma3-1B-IT_multi-prefill-seq_q8_ekv2048.task"
        const val DEFAULT_GEMMA3_1B_SHA256 =
            "e79a6c3fc0fd109f3b2697e7ae0905fcfded68640656d0433ca6276dc8d1b734"
    }
}

sealed interface ModelDownloadState {
    data object NotDownloaded : ModelDownloadState
    data class Downloading(
        val bytesRead: Long,
        val totalBytes: Long,
        val percent: Int
    ) : ModelDownloadState
    data object Verifying : ModelDownloadState
    data class Ready(
        val sizeBytes: Long,
        val filePath: String
    ) : ModelDownloadState
    data class Error(
        val message: String,
        val isWifiRequired: Boolean = false
    ) : ModelDownloadState
    data class Unsupported(
        val reason: UnsupportedReason,
        val message: String
    ) : ModelDownloadState
}

fun interface WifiConnectivityChecker {
    fun isWifiConnected(): Boolean
}

data class OpenedModelStream(
    val inputStream: InputStream,
    val contentLength: Long,
    val closeConnection: () -> Unit = {}
)

fun interface ModelStreamOpener {
    @Throws(IOException::class)
    fun open(url: String): OpenedModelStream
}

/**
 * Manages optional on-device LLM artifact downloads (`filesDir/ai_models/gemma3_1b.litertlm`):
 * - Enforces Wi-Fi before starting AND periodically during transfer (never uses cellular data).
 * - Downloads atomically via `.tmp`, optionally verifies SHA-256, and renames atomically.
 * - Supports safe cancellation, full deletion, and orphaned `.tmp` cleanup.
 */
class OnDeviceModelManager(
    private val modelsDir: File,
    private val spec: OnDeviceModelSpec = OnDeviceModelSpec(),
    private val wifiChecker: WifiConnectivityChecker,
    private val capabilityProvider: () -> DeviceAiCapability,
    private val streamOpener: ModelStreamOpener = DEFAULT_HTTP_OPENER,
    private val ioExecutor: Executor = Executors.newSingleThreadExecutor(),
    private val english: Boolean = false
) {

    private val _state = MutableStateFlow<ModelDownloadState>(ModelDownloadState.NotDownloaded)
    val state: StateFlow<ModelDownloadState> = _state.asStateFlow()

    private val downloadActive = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)

    val modelSpec: OnDeviceModelSpec
        get() = spec

    val modelFile: File
        get() {
            migrateLegacyModelFileIfNeeded()
            val primary = File(modelsDir, spec.fileName)
            if (primary.exists() && primary.isFile && primary.length() > 0L) {
                return primary
            }
            val legacy = File(modelsDir, OnDeviceModelSpec.LEGACY_LITERTLM_FILE_NAME)
            if (legacy.exists() && legacy.isFile && legacy.length() > 0L) {
                return legacy
            }
            return primary
        }

    private val tempFile: File
        get() = File(modelsDir, "${spec.fileName}.tmp")

    init {
        migrateLegacyModelFileIfNeeded()
        refreshState()
    }

    /**
     * Automatically migrates an already-downloaded `gemma3_1b.litertlm` whose header is
     * MediaPipe ZIP (`PK`) to `gemma3_1b.task`, so MediaPipe `LlmInference` selects the
     * `.task` parser without requiring the user to re-download 1.07 GB.
     */
    fun migrateLegacyModelFileIfNeeded(): File? {
        if (!modelsDir.exists() || !modelsDir.isDirectory) return null
        val legacyFile = File(modelsDir, OnDeviceModelSpec.LEGACY_LITERTLM_FILE_NAME)
        val taskFile = File(modelsDir, OnDeviceModelSpec.DEFAULT_TASK_FILE_NAME)
        if (!legacyFile.exists() || !legacyFile.isFile || legacyFile.length() <= 0L) {
            return if (taskFile.exists() && taskFile.isFile) taskFile else null
        }
        val format = OnDeviceLlmEngine.detectModelFormat(legacyFile)
        if (format == OnDeviceLlmEngine.ModelBinaryFormat.MEDIAPIPE_TASK) {
            if (!taskFile.exists() || taskFile.length() <= 0L) {
                try {
                    moveAtomically(legacyFile, taskFile)
                    return taskFile
                } catch (_: Exception) {
                    return legacyFile
                }
            } else {
                deleteFileQuietly(legacyFile)
                return taskFile
            }
        }
        return legacyFile
    }

    fun resolveTargetFileForBinary(sourceFile: File): File {
        val detected = OnDeviceLlmEngine.detectModelFormat(sourceFile)
        val targetName = when (detected) {
            OnDeviceLlmEngine.ModelBinaryFormat.MEDIAPIPE_TASK ->
                replaceExtension(spec.fileName, ".task")
            OnDeviceLlmEngine.ModelBinaryFormat.LITERT_LM ->
                replaceExtension(spec.fileName, ".litertlm")
            OnDeviceLlmEngine.ModelBinaryFormat.UNKNOWN -> spec.fileName
        }
        return File(modelsDir, targetName)
    }

    private fun replaceExtension(fileName: String, newExt: String): String {
        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        return base + newExt
    }

    fun getCapability(): DeviceAiCapability = capabilityProvider()

    fun refreshState() {
        if (downloadActive.get()) return
        migrateLegacyModelFileIfNeeded()
        cleanupOrphanedTempFiles()
        val capability = capabilityProvider()
        if (!capability.supported && !isModelReadyOnDisk()) {
            val reason = capability.unsupportedReason ?: UnsupportedReason.LOW_TOTAL_RAM
            _state.value = ModelDownloadState.Unsupported(
                reason = reason,
                message = capability.formatUnsupportedMessage(english)
            )
            return
        }
        val file = modelFile
        if (file.exists() && file.isFile && file.length() > 0L) {
            _state.value = ModelDownloadState.Ready(
                sizeBytes = file.length(),
                filePath = file.absolutePath
            )
        } else {
            _state.value = ModelDownloadState.NotDownloaded
        }
    }

    fun isModelReadyOnDisk(): Boolean {
        migrateLegacyModelFileIfNeeded()
        val f = modelFile
        return f.exists() && f.isFile && f.length() > 0L
    }

    fun startDownload() {
        val capability = capabilityProvider()
        if (!capability.supported) {
            val reason = capability.unsupportedReason ?: UnsupportedReason.LOW_TOTAL_RAM
            _state.value = ModelDownloadState.Unsupported(
                reason = reason,
                message = capability.formatUnsupportedMessage(english)
            )
            return
        }
        if (isModelReadyOnDisk()) {
            _state.value = ModelDownloadState.Ready(
                sizeBytes = modelFile.length(),
                filePath = modelFile.absolutePath
            )
            return
        }
        if (!wifiChecker.isWifiConnected()) {
            _state.value = ModelDownloadState.Error(
                message = wifiRequiredMessage(english),
                isWifiRequired = true
            )
            return
        }
        if (!downloadActive.compareAndSet(false, true)) {
            return
        }
        cancelRequested.set(false)
        _state.value = ModelDownloadState.Downloading(
            bytesRead = 0L,
            totalBytes = spec.estimatedSizeBytes,
            percent = 0
        )

        ioExecutor.execute {
            runDownloadBlocking()
        }
    }

    fun cancelDownload() {
        cancelRequested.set(true)
        if (!downloadActive.get()) {
            cleanupOrphanedTempFiles()
            refreshState()
        }
    }

    fun deleteModel() {
        cancelRequested.set(true)
        ioExecutor.execute {
            deleteFileQuietly(tempFile)
            deleteFileQuietly(File(modelsDir, spec.fileName))
            deleteFileQuietly(File(modelsDir, OnDeviceModelSpec.DEFAULT_TASK_FILE_NAME))
            deleteFileQuietly(File(modelsDir, OnDeviceModelSpec.LEGACY_LITERTLM_FILE_NAME))
            cleanupOrphanedTempFiles()
            downloadActive.set(false)
            refreshState()
        }
    }

    /**
     * Atomically imports a user-selected local `.litertlm` file (via SAF `OpenDocument`)
     * into `filesDir/ai_models/gemma3_1b.litertlm`, validating size > 0 and SHA-256 if configured.
     */
    fun importFromUri(context: Context, uri: Uri) {
        val appCtx = context.applicationContext
        if (!downloadActive.compareAndSet(false, true)) {
            return
        }
        cancelRequested.set(false)
        _state.value = ModelDownloadState.Downloading(
            bytesRead = 0L,
            totalBytes = spec.estimatedSizeBytes,
            percent = 0
        )
        ioExecutor.execute {
            val stream = try {
                appCtx.contentResolver.openInputStream(uri)
            } catch (e: Exception) {
                downloadActive.set(false)
                _state.value = ModelDownloadState.Error(
                    message = e.message?.takeIf { it.isNotBlank() }
                        ?: if (english) "Could not open the selected file."
                        else "No se pudo abrir el archivo seleccionado."
                )
                return@execute
            }
            if (stream == null) {
                downloadActive.set(false)
                _state.value = ModelDownloadState.Error(
                    message = if (english) "Could not read the selected file."
                    else "No se pudo leer el archivo seleccionado."
                )
                return@execute
            }
            val estimatedSize = try {
                appCtx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            } catch (_: Exception) {
                -1L
            }
            importFromStreamBlocking(stream, estimatedSize)
        }
    }

    /**
     * Pure JVM-testable atomic import from an [InputStream] into [modelFile].
     */
    fun importFromStream(inputStream: InputStream, expectedSizeBytes: Long = -1L) {
        if (!downloadActive.compareAndSet(false, true)) {
            try {
                inputStream.close()
            } catch (_: Exception) {
            }
            return
        }
        cancelRequested.set(false)
        _state.value = ModelDownloadState.Downloading(
            bytesRead = 0L,
            totalBytes = if (expectedSizeBytes > 0L) expectedSizeBytes else spec.estimatedSizeBytes,
            percent = 0
        )
        ioExecutor.execute {
            importFromStreamBlocking(inputStream, expectedSizeBytes)
        }
    }

    private fun importFromStreamBlocking(inputStream: InputStream, expectedSizeBytes: Long) {
        try {
            if (!modelsDir.exists() && !modelsDir.mkdirs()) {
                throw IOException("Could not create models directory: ${modelsDir.absolutePath}")
            }
            deleteFileQuietly(tempFile)

            val totalBytes = if (expectedSizeBytes > 0L) expectedSizeBytes else spec.estimatedSizeBytes
            val expectedSha = spec.expectedSha256?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
            val digest = if (expectedSha != null) MessageDigest.getInstance("SHA-256") else null

            var bytesReadTotal = 0L
            var lastEmittedPercent = -1
            val buffer = ByteArray(BUFFER_SIZE)

            BufferedInputStream(inputStream, BUFFER_SIZE).use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        if (cancelRequested.get()) {
                            deleteFileQuietly(tempFile)
                            _state.value = ModelDownloadState.NotDownloaded
                            return
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        digest?.update(buffer, 0, read)
                        bytesReadTotal += read

                        val pct = if (totalBytes > 0L) {
                            ((bytesReadTotal * 100L) / totalBytes).toInt().coerceIn(0, 99)
                        } else {
                            0
                        }
                        if (pct != lastEmittedPercent || bytesReadTotal == read.toLong()) {
                            lastEmittedPercent = pct
                            _state.value = ModelDownloadState.Downloading(
                                bytesRead = bytesReadTotal,
                                totalBytes = totalBytes,
                                percent = pct
                            )
                        }
                    }
                    output.fd.sync()
                }
            }

            if (bytesReadTotal <= 0L) {
                deleteFileQuietly(tempFile)
                _state.value = ModelDownloadState.Error(
                    message = if (english) "The selected file is empty."
                    else "El archivo seleccionado está vacío."
                )
                return
            }

            _state.value = ModelDownloadState.Verifying
            if (expectedSha != null && digest != null) {
                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                    deleteFileQuietly(tempFile)
                    _state.value = ModelDownloadState.Error(
                        message = if (english) {
                            "Model integrity check (SHA-256) failed."
                        } else {
                            "Falló la verificación de integridad (SHA-256)."
                        }
                    )
                    return
                }
            }

            val targetFile = resolveTargetFileForBinary(tempFile)
            moveAtomically(tempFile, targetFile)
            cleanupOrphanedTempFiles()
            _state.value = ModelDownloadState.Ready(
                sizeBytes = targetFile.length(),
                filePath = targetFile.absolutePath
            )
        } catch (e: Exception) {
            deleteFileQuietly(tempFile)
            _state.value = ModelDownloadState.Error(
                message = e.message?.takeIf { it.isNotBlank() }
                    ?: if (english) "Could not import local model."
                    else "No se pudo importar el modelo local."
            )
        } finally {
            try {
                inputStream.close()
            } catch (_: Exception) {
            }
            downloadActive.set(false)
        }
    }

    private fun runDownloadBlocking() {
        var attempt = 0
        try {
            if (!modelsDir.exists() && !modelsDir.mkdirs()) {
                throw IOException("Could not create models directory: ${modelsDir.absolutePath}")
            }

            while (attempt <= MAX_DOWNLOAD_RETRIES) {
                var opened: OpenedModelStream? = null
                try {
                    deleteFileQuietly(tempFile)

                    if (!wifiChecker.isWifiConnected()) {
                        _state.value = ModelDownloadState.Error(
                            message = wifiRequiredMessage(english),
                            isWifiRequired = true
                        )
                        return
                    }

                    opened = streamOpener.open(spec.downloadUrl)
                    val totalBytes = if (opened.contentLength > 0L) opened.contentLength else spec.estimatedSizeBytes
                    val expectedSha = spec.expectedSha256?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
                    val digest = if (expectedSha != null) MessageDigest.getInstance("SHA-256") else null

                    var bytesReadTotal = 0L
                    var bytesSinceWifiCheck = 0L
                    var lastEmittedPercent = -1
                    val buffer = ByteArray(BUFFER_SIZE)

                    BufferedInputStream(opened.inputStream, BUFFER_SIZE).use { input ->
                        FileOutputStream(tempFile).use { output ->
                            while (true) {
                                if (cancelRequested.get()) {
                                    deleteFileQuietly(tempFile)
                                    _state.value = ModelDownloadState.NotDownloaded
                                    return
                                }
                                val read = input.read(buffer)
                                if (read == -1) break

                                output.write(buffer, 0, read)
                                digest?.update(buffer, 0, read)
                                bytesReadTotal += read
                                bytesSinceWifiCheck += read

                                if (bytesSinceWifiCheck >= WIFI_RECHECK_INTERVAL_BYTES) {
                                    bytesSinceWifiCheck = 0L
                                    if (!wifiChecker.isWifiConnected()) {
                                        deleteFileQuietly(tempFile)
                                        _state.value = ModelDownloadState.Error(
                                            message = wifiLostMessage(english),
                                            isWifiRequired = true
                                        )
                                        return
                                    }
                                }

                                val pct = if (totalBytes > 0L) {
                                    ((bytesReadTotal * 100L) / totalBytes).toInt().coerceIn(0, 99)
                                } else {
                                    0
                                }
                                if (pct != lastEmittedPercent || bytesReadTotal == read.toLong()) {
                                    lastEmittedPercent = pct
                                    _state.value = ModelDownloadState.Downloading(
                                        bytesRead = bytesReadTotal,
                                        totalBytes = totalBytes,
                                        percent = pct
                                    )
                                }
                            }
                            output.fd.sync()
                        }
                    }

                    if (cancelRequested.get()) {
                        deleteFileQuietly(tempFile)
                        _state.value = ModelDownloadState.NotDownloaded
                        return
                    }

                    if (bytesReadTotal <= 0L) {
                        deleteFileQuietly(tempFile)
                        _state.value = ModelDownloadState.Error(
                            message = if (english) "Downloaded file is empty." else "El archivo descargado está vacío."
                        )
                        return
                    }

                    _state.value = ModelDownloadState.Verifying
                    if (expectedSha != null && digest != null) {
                        val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                        if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                            deleteFileQuietly(tempFile)
                            _state.value = ModelDownloadState.Error(
                                message = if (english) {
                                    "Model integrity check (SHA-256) failed. Please retry."
                                } else {
                                    "Falló la verificación de integridad (SHA-256). Intenta de nuevo."
                                }
                            )
                            return
                        }
                    }

                    val targetFile = resolveTargetFileForBinary(tempFile)
                    moveAtomically(tempFile, targetFile)
                    cleanupOrphanedTempFiles()
                    _state.value = ModelDownloadState.Ready(
                        sizeBytes = targetFile.length(),
                        filePath = targetFile.absolutePath
                    )
                    return
                } catch (e: Exception) {
                    deleteFileQuietly(tempFile)
                    if (cancelRequested.get()) {
                        _state.value = ModelDownloadState.NotDownloaded
                        return
                    }
                    if (attempt < MAX_DOWNLOAD_RETRIES && isTransientNetworkError(e) && wifiChecker.isWifiConnected()) {
                        attempt++
                        try {
                            Thread.sleep(RETRY_BACKOFF_MS)
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                            _state.value = ModelDownloadState.NotDownloaded
                            return
                        }
                        continue
                    }
                    _state.value = ModelDownloadState.Error(
                        message = formatDownloadErrorMessage(e, english)
                    )
                    return
                } finally {
                    try {
                        opened?.inputStream?.close()
                    } catch (_: Exception) {
                    }
                    try {
                        opened?.closeConnection?.invoke()
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (e: Exception) {
            deleteFileQuietly(tempFile)
            _state.value = ModelDownloadState.Error(
                message = formatDownloadErrorMessage(e, english)
            )
        } finally {
            downloadActive.set(false)
        }
    }

    private fun moveAtomically(source: File, target: File) {
        if (target.exists()) {
            deleteFileQuietly(target)
        }
        if (source.renameTo(target)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        } else {
            source.copyTo(target, overwrite = true)
            deleteFileQuietly(source)
        }
    }

    private fun cleanupOrphanedTempFiles() {
        if (!modelsDir.exists() || !modelsDir.isDirectory) return
        val files = modelsDir.listFiles() ?: return
        for (f in files) {
            if (f.isFile && f.name.endsWith(".tmp")) {
                deleteFileQuietly(f)
            }
        }
    }

    private fun deleteFileQuietly(file: File) {
        try {
            if (file.exists()) {
                file.delete()
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        const val MODELS_SUBDIR = "ai_models"
        private const val BUFFER_SIZE = 32 * 1024
        private const val WIFI_RECHECK_INTERVAL_BYTES = 256L * 1024L
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000

        @Volatile
        private var sharedInstance: OnDeviceModelManager? = null

        @JvmStatic
        fun getInstance(context: Context, english: Boolean): OnDeviceModelManager {
            val appCtx = context.applicationContext
            val existing = sharedInstance
            if (existing != null) return existing
            return synchronized(this) {
                sharedInstance ?: OnDeviceModelManager(
                    modelsDir = File(appCtx.filesDir, MODELS_SUBDIR),
                    spec = OnDeviceModelSpec(),
                    wifiChecker = createAndroidWifiChecker(appCtx),
                    capabilityProvider = { DeviceAiCapabilityDetector.detect(appCtx, hasNpuCompiledArtifact = false) },
                    english = english
                ).also { sharedInstance = it }
            }
        }

        @JvmStatic
        fun createAndroidWifiChecker(context: Context): WifiConnectivityChecker =
            WifiConnectivityChecker {
                val cm = context.applicationContext
                    .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return@WifiConnectivityChecker false
                val activeNetwork = cm.activeNetwork ?: return@WifiConnectivityChecker false
                val caps = cm.getNetworkCapabilities(activeNetwork) ?: return@WifiConnectivityChecker false
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }

        @JvmStatic
        fun wifiRequiredMessage(english: Boolean): String = if (english) {
            "Connect to Wi-Fi to download the model."
        } else {
            "Conéctate a Wi-Fi para descargar el modelo."
        }

        @JvmStatic
        fun wifiLostMessage(english: Boolean): String = if (english) {
            "Wi-Fi connection lost. Download paused so mobile data is not used."
        } else {
            "Se perdió la conexión Wi-Fi. La descarga se detuvo para no usar datos móviles."
        }

        @JvmStatic
        fun formatDownloadErrorMessage(error: Exception, english: Boolean): String {
            val raw = error.message?.trim().orEmpty()
            return when {
                raw.contains("404") -> if (english) {
                    "HTTP 404: The model file was not found at the server URL. You can import a local .litertlm file instead."
                } else {
                    "HTTP 404: El archivo del modelo no existe en la URL configurada. Puedes importar un archivo .litertlm local."
                }
                raw.contains("401") || raw.contains("403") -> if (english) {
                    "HTTP ${if (raw.contains("403")) "403" else "401"}: The server requires authentication or license acceptance. You can import a local .litertlm file instead."
                } else {
                    "HTTP ${if (raw.contains("403")) "403" else "401"}: El servidor requiere autenticación o aceptar la licencia. Puedes importar un archivo .litertlm local."
                }
                raw.isNotEmpty() -> raw
                else -> if (english) "Download error." else "Error al descargar el modelo."
            }
        }

        private const val MAX_REDIRECTS = 6
        private const val MAX_DOWNLOAD_RETRIES = 2
        private const val RETRY_BACKOFF_MS = 1_200L

        @JvmStatic
        fun formatReadableSize(bytes: Long): String {
            if (bytes >= 1_000_000_000L) {
                val gb = bytes.toDouble() / 1_000_000_000.0
                return String.format(Locale.US, "%.2f GB", gb)
            }
            val mb = bytes.toDouble() / (1024.0 * 1024.0)
            return String.format(Locale.US, "%.0f MB", mb)
        }

        private fun isTransientNetworkError(error: Exception): Boolean {
            if (error !is IOException) return false
            val msg = error.message?.trim().orEmpty()
            // Do not retry non-transient HTTP client errors (401/403/404)
            if (msg.contains("HTTP 401") || msg.contains("HTTP 403") || msg.contains("HTTP 404")) {
                return false
            }
            return true
        }

        private val DEFAULT_HTTP_OPENER = ModelStreamOpener { rawUrl ->
            var currentUrl = URL(rawUrl)
            var redirects = 0
            while (redirects <= MAX_REDIRECTS) {
                val connection = (currentUrl.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                }
                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                    code == HttpURLConnection.HTTP_MOVED_TEMP ||
                    code == HttpURLConnection.HTTP_SEE_OTHER ||
                    code == 307 ||
                    code == 308
                ) {
                    val location = connection.getHeaderField("Location")
                    connection.disconnect()
                    if (location.isNullOrBlank()) {
                        throw IOException("HTTP $code redirect without Location header")
                    }
                    redirects++
                    if (redirects > MAX_REDIRECTS) {
                        throw IOException("Too many redirects (>$MAX_REDIRECTS)")
                    }
                    currentUrl = URL(currentUrl, location)
                    continue
                }
                if (code !in 200..299) {
                    connection.disconnect()
                    throw IOException("HTTP $code")
                }
                return@ModelStreamOpener OpenedModelStream(
                    inputStream = connection.inputStream,
                    contentLength = connection.contentLengthLong,
                    closeConnection = { connection.disconnect() }
                )
            }
            throw IOException("Too many redirects (>$MAX_REDIRECTS)")
        }
    }
}
