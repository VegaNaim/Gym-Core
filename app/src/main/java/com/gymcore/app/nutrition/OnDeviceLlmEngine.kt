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
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Isolated on-device Gemma 3 1B text-only inference engine backed by LiteRT-LM (`litertlm-android`).
 *
 * Safety & lifecycle guarantees:
 * - Never invents macros: only extracts raw JSON dish terms + quantities for [GemmaTextMealParser].
 * - Selects backend from [DeviceAiCapabilityDetector] (`NPU` only if Tensor G5/G6 + NPU artifact;
 *   otherwise `GPU` with automatic fallback to `CPU`).
 * - Enforces single-request concurrency (`AtomicBoolean`), strict 12s timeout, clean cancellation,
 *   and immediate [close] to release native memory when the sheet closes.
 * - Catches explicit [Exception] and [LinkageError] (never `catch (Throwable)`) so API 24+ devices
 *   without LiteRT-LM support degrade cleanly.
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
    private var engine: Engine? = null

    @Volatile
    private var activeFuture: Future<String>? = null

    @Volatile
    private var activeBackendLabel: String = capability.recommendedBackend.name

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
        if (!modelFile.exists() || !modelFile.isFile || modelFile.length() <= 0L) {
            return LlmOutcome.Failure(
                if (english) "Local AI model is not downloaded." else "El modelo de IA local no está descargado."
            )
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
            Log.w(TAG, "LiteRT-LM inference failed: ${cause?.message}", cause)
            LlmOutcome.Failure(
                cause?.message?.takeIf { it.isNotBlank() }
                    ?: if (english) "Local AI execution error." else "Error al ejecutar la IA local."
            )
        } catch (e: Exception) {
            Log.w(TAG, "LiteRT-LM unexpected error: ${e.message}", e)
            LlmOutcome.Failure(
                e.message?.takeIf { it.isNotBlank() }
                    ?: if (english) "Local AI error." else "Error de IA local."
            )
        } catch (e: LinkageError) {
            Log.e(TAG, "LiteRT-LM linkage error: ${e.message}", e)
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
                    engine?.close()
                } catch (e: Exception) {
                    Log.w(TAG, "Error closing LiteRT-LM Engine: ${e.message}")
                } catch (e: LinkageError) {
                    Log.w(TAG, "LinkageError closing LiteRT-LM Engine: ${e.message}")
                } finally {
                    engine = null
                }
            }.get(2, TimeUnit.SECONDS)
        } catch (_: Exception) {
        } finally {
            executor.shutdownNow()
        }
    }

    private fun runInferenceOnWorkerThread(userText: String, english: Boolean): String {
        val activeEngine = getOrCreateEngineOnWorkerThread()
        val systemPrompt = GemmaTextMealParser.buildSystemPrompt(english)
        val userPrompt = GemmaTextMealParser.buildUserPrompt(userText, english)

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

    private fun getOrCreateEngineOnWorkerThread(): Engine {
        engine?.let { return it }

        val cacheDir = File(appContext.cacheDir, "litertlm_cache").apply { mkdirs() }
        val nativeLibDir = appContext.applicationInfo?.nativeLibraryDir
        val preferredBackends = buildBackendPriorityList(capability, nativeLibDir)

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
                engine = candidate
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

    private fun buildBackendPriorityList(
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
    }
}
