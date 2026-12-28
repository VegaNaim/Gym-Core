package com.gymcore.app.nutrition

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Isolated on-device Gemma 3 1B text-only inference engine supporting BOTH:
 * - **MediaPipe Tasks GenAI (`.task` ZIP bundle, magic `PK`)** — used by `Gemma3-1B-IT_multi-prefill-seq_q8_ekv2048.task`.
 * - **LiteRT-LM (`.litertlm`, magic `LITERTLM`)** — used if the user imports a `.litertlm` bundle.
 *
 * Automatically detects the binary format via magic bytes so existing downloaded files
 * work immediately without re-downloading, with defensive file validation, single-request
 * concurrency guard, 12 s timeout, GPU → CPU fallback, and guaranteed `close()`.
 */
class OnDeviceLlmEngine(
    context: Context,
    private val modelFile: File,
    private val capability: DeviceAiCapability
) : AutoCloseable {

    private val appContext: Context = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)

    @Volatile
    private var mediaPipeLlm: LlmInference? = null

    @Volatile
    private var liteRtLmEngine: Engine? = null

    @Volatile
    private var activeFuture: Future<String>? = null

    @Volatile
    private var activeBackendLabel: String = capability.recommendedBackend.name

    enum class ModelBinaryFormat {
        MEDIAPIPE_TASK,
        LITERT_LM,
        UNKNOWN
    }

    sealed interface LlmOutcome {
        data class Success(val rawJsonText: String, val backendUsed: String, val latencyMs: Long) : LlmOutcome
        data class Failure(val message: String, val isTimeout: Boolean = false) : LlmOutcome
    }

    fun extractMealDishesJson(userText: String, english: Boolean): LlmOutcome {
        if (closed.get()) {
            return LlmOutcome.Failure(
                if (english) "Local AI engine is closed." else "El motor de IA local está cerrado."
            )
        }
        if (!capability.supported) {
            return LlmOutcome.Failure(capability.formatUnsupportedMessage(english))
        }
        val validationError = validateModelFile(modelFile, english)
        if (validationError != null) {
            return LlmOutcome.Failure(validationError)
        }
        if (!busy.compareAndSet(false, true)) {
            return LlmOutcome.Failure(
                if (english) "An analysis is already in progress." else "Ya hay un análisis en curso."
            )
        }

        val startMs = System.currentTimeMillis()
        val future = executor.submit<String> {
            runInferenceOnWorkerThread(userText, english)
        }
        activeFuture = future

        return try {
            val raw = future.get(INFERENCE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            LlmOutcome.Success(
                rawJsonText = raw,
                backendUsed = activeBackendLabel,
                latencyMs = System.currentTimeMillis() - startMs
            )
        } catch (_: TimeoutException) {
            future.cancel(true)
            LlmOutcome.Failure(
                message = if (english) {
                    "Local AI timed out (${INFERENCE_TIMEOUT_SECONDS}s). Try a shorter description."
                } else {
                    "La IA local tardó demasiado (${INFERENCE_TIMEOUT_SECONDS} s). Intenta con una descripción más corta."
                },
                isTimeout = true
            )
        } catch (_: CancellationException) {
            LlmOutcome.Failure(
                if (english) "Analysis cancelled." else "Análisis cancelado."
            )
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            LlmOutcome.Failure(
                if (english) "Analysis interrupted." else "Análisis interrumpido."
            )
        } catch (e: ExecutionException) {
            val cause = e.cause
            Log.w(TAG, "On-device LLM inference failed: ${cause?.message}", cause)
            LlmOutcome.Failure(
                cause?.message?.takeIf { it.isNotBlank() }
                    ?: if (english) "Local AI execution error." else "Error al ejecutar la IA local."
            )
        } catch (e: Exception) {
            Log.w(TAG, "On-device LLM unexpected error: ${e.message}", e)
            LlmOutcome.Failure(
                e.message?.takeIf { it.isNotBlank() }
                    ?: if (english) "Local AI error." else "Error de IA local."
            )
        } catch (e: LinkageError) {
            Log.e(TAG, "On-device LLM linkage error: ${e.message}", e)
            LlmOutcome.Failure(
                if (english) "Local AI runtime is not compatible with this device."
                else "El motor de IA local no es compatible con este dispositivo."
            )
        } finally {
            activeFuture = null
            busy.set(false)
        }
    }

    fun cancelActiveRequest() {
        activeFuture?.cancel(true)
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        cancelActiveRequest()
        try {
            executor.submit {
                try {
                    mediaPipeLlm?.close()
                } catch (e: Exception) {
                    Log.w(TAG, "Error closing MediaPipe LlmInference: ${e.message}")
                } catch (e: LinkageError) {
                    Log.w(TAG, "LinkageError closing MediaPipe LlmInference: ${e.message}")
                } finally {
                    mediaPipeLlm = null
                }
                try {
                    liteRtLmEngine?.close()
                } catch (e: Exception) {
                    Log.w(TAG, "Error closing LiteRT-LM Engine: ${e.message}")
                } catch (e: LinkageError) {
                    Log.w(TAG, "LinkageError closing LiteRT-LM Engine: ${e.message}")
                } finally {
                    liteRtLmEngine = null
                }
            }.get(2, TimeUnit.SECONDS)
        } catch (_: Exception) {
        } finally {
            executor.shutdownNow()
        }
    }

    private fun runInferenceOnWorkerThread(userText: String, english: Boolean): String {
        val format = detectModelFormat(modelFile)
        val systemPrompt = GemmaTextMealParser.buildSystemPrompt(english)
        val userPrompt = GemmaTextMealParser.buildUserPrompt(userText, english)

        return when (format) {
            ModelBinaryFormat.LITERT_LM -> runWithLiteRtLm(systemPrompt, userPrompt)
            ModelBinaryFormat.MEDIAPIPE_TASK, ModelBinaryFormat.UNKNOWN ->
                runWithMediaPipe(systemPrompt, userPrompt)
        }
    }

    private fun runWithMediaPipe(systemPrompt: String, userPrompt: String): String {
        val llm = getOrCreateMediaPipeLlm()
        val combinedPrompt = "<start_of_turn>user\n$systemPrompt\n\n$userPrompt<end_of_turn>\n<start_of_turn>model\n"
        return llm.generateResponse(combinedPrompt) ?: ""
    }

    private fun getOrCreateMediaPipeLlm(): LlmInference {
        mediaPipeLlm?.let { return it }

        val preferredOrder = when (capability.recommendedBackend) {
            RecommendedBackend.NPU, RecommendedBackend.GPU -> listOf(
                "GPU" to LlmInference.Backend.GPU,
                "CPU" to LlmInference.Backend.CPU
            )
            else -> listOf(
                "CPU" to LlmInference.Backend.CPU
            )
        }

        var lastError: Exception? = null
        for ((label, backend) in preferredOrder) {
            var candidate: LlmInference? = null
            try {
                val options = LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(modelFile.absolutePath)
                    .setMaxTokens(MAX_TOKENS)
                    .setMaxTopK(40)
                    .setPreferredBackend(backend)
                    .build()
                candidate = LlmInference.createFromOptions(appContext, options)
                activeBackendLabel = label
                mediaPipeLlm = candidate
                return candidate
            } catch (e: Exception) {
                Log.w(TAG, "MediaPipe LlmInference backend $label init failed: ${e.message}")
                lastError = e
                try {
                    candidate?.close()
                } catch (_: Exception) {
                }
            }
        }
        throw lastError ?: IllegalStateException("Could not initialize MediaPipe LlmInference.")
    }

    private fun runWithLiteRtLm(systemPrompt: String, userPrompt: String): String {
        val activeEngine = getOrCreateLiteRtLmEngine()
        val conversationConfig = ConversationConfig(
            systemInstruction = Contents.of(systemPrompt),
            samplerConfig = SamplerConfig(
                topK = 20,
                topP = 0.85,
                temperature = 0.1
            )
        )
        var conversation: Conversation? = null
        return try {
            conversation = activeEngine.createConversation(conversationConfig)
            val reply = conversation.sendMessage(userPrompt)
            val textParts = reply.contents.contents
                .filterIsInstance<Content.Text>()
                .joinToString(separator = "") { it.text }
            textParts.ifBlank { reply.toString() }
        } finally {
            try {
                conversation?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun getOrCreateLiteRtLmEngine(): Engine {
        liteRtLmEngine?.let { return it }

        val cacheDir = File(appContext.cacheDir, "litertlm_cache").apply { mkdirs() }
        val nativeLibDir = appContext.applicationInfo?.nativeLibraryDir
        val preferredBackends = buildLiteRtLmBackendPriorityList(capability, nativeLibDir)

        var lastError: Exception? = null
        for ((label, backend) in preferredBackends) {
            var candidate: Engine? = null
            try {
                val config = EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = backend,
                    maxNumTokens = MAX_TOKENS,
                    cacheDir = cacheDir.absolutePath
                )
                candidate = Engine(config)
                candidate.initialize()
                activeBackendLabel = label
                liteRtLmEngine = candidate
                return candidate
            } catch (e: Exception) {
                Log.w(TAG, "LiteRT-LM backend $label init failed: ${e.message}")
                lastError = e
                try {
                    candidate?.close()
                } catch (_: Exception) {
                }
            }
        }
        throw lastError ?: IllegalStateException("Could not initialize LiteRT-LM on any backend.")
    }

    private fun buildLiteRtLmBackendPriorityList(
        cap: DeviceAiCapability,
        nativeLibDir: String?
    ): List<Pair<String, Backend>> {
        val list = ArrayList<Pair<String, Backend>>(3)
        when (cap.recommendedBackend) {
            RecommendedBackend.NPU -> {
                if (cap.isTensorG5OrG6 && cap.hardwareSpec.hasNpuCompiledArtifact) {
                    list.add("NPU" to if (!nativeLibDir.isNullOrBlank()) Backend.NPU(nativeLibDir) else Backend.NPU())
                }
                list.add("GPU" to Backend.GPU())
                list.add("CPU" to Backend.CPU())
            }
            RecommendedBackend.GPU -> {
                list.add("GPU" to Backend.GPU())
                list.add("CPU" to Backend.CPU())
            }
            else -> {
                list.add("CPU" to Backend.CPU())
            }
        }
        return list
    }

    companion object {
        private const val TAG = "OnDeviceLlmEngine"
        private const val INFERENCE_TIMEOUT_SECONDS = 12L
        private const val MAX_TOKENS = 512

        @JvmStatic
        fun validateModelFile(file: File, english: Boolean): String? {
            if (!file.exists() || !file.isFile) {
                return if (english) "Local AI model is not downloaded."
                else "El modelo de IA local no está descargado."
            }
            if (!file.canRead()) {
                return if (english) "Cannot read local AI model file. Try deleting and downloading it again."
                else "No se puede leer el archivo del modelo local. Intenta eliminarlo y volver a descargarlo."
            }
            if (file.length() <= 0L) {
                return if (english) "Local AI model file is empty or corrupted."
                else "El archivo del modelo local está vacío o dañado."
            }
            return null
        }

        @JvmStatic
        fun detectModelFormat(file: File): ModelBinaryFormat {
            if (!file.exists() || !file.isFile || !file.canRead() || file.length() < 8L) {
                return ModelBinaryFormat.UNKNOWN
            }
            val header = ByteArray(8)
            val read = try {
                FileInputStream(file).use { it.read(header) }
            } catch (_: Exception) {
                return ModelBinaryFormat.UNKNOWN
            }
            if (read < 2) return ModelBinaryFormat.UNKNOWN

            // ZIP magic bytes 'P' 'K' -> MediaPipe .task bundle
            if (header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()) {
                return ModelBinaryFormat.MEDIAPIPE_TASK
            }
            // ASCII "LITERTLM" -> LiteRT-LM .litertlm bundle
            if (read >= 8) {
                val ascii = String(header, 0, 8, Charsets.US_ASCII)
                if (ascii == "LITERTLM") {
                    return ModelBinaryFormat.LITERT_LM
                }
            }
            return if (file.name.endsWith(".task", ignoreCase = true)) {
                ModelBinaryFormat.MEDIAPIPE_TASK
            } else {
                ModelBinaryFormat.UNKNOWN
            }
        }
    }
}
