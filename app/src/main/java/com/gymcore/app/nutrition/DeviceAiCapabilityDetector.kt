package com.gymcore.app.nutrition

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import java.io.File
import java.util.Locale

enum class RecommendedBackend {
    NPU,
    GPU,
    CPU,
    UNSUPPORTED
}

enum class UnsupportedReason {
    NOT_ARM64,
    LOW_TOTAL_RAM,
    LOW_AVAILABLE_RAM,
    LOW_FREE_STORAGE
}

data class HardwareSpec(
    val isArm64: Boolean,
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val freeStorageBytes: Long,
    val socModel: String = "",
    val hardware: String = "",
    val board: String = "",
    val hasNpuCompiledArtifact: Boolean = false
)

data class DeviceAiCapability(
    val supported: Boolean,
    val recommendedBackend: RecommendedBackend,
    val unsupportedReason: UnsupportedReason?,
    val hardwareSpec: HardwareSpec,
    val isTensorG5OrG6: Boolean
) {
    fun formatUnsupportedMessage(english: Boolean): String {
        val reason = unsupportedReason ?: return ""
        return DeviceAiCapabilityDetector.formatUnsupportedMessage(reason, english)
    }

    fun formatBackendBadge(english: Boolean): String = when (recommendedBackend) {
        RecommendedBackend.NPU -> if (english) "NPU · recommended" else "NPU · recomendado"
        RecommendedBackend.GPU -> if (english) "GPU · recommended" else "GPU · recomendado"
        RecommendedBackend.CPU -> if (english) "CPU · available" else "CPU · disponible"
        RecommendedBackend.UNSUPPORTED -> if (english) "Not compatible" else "No compatible"
    }
}

/**
 * Pure, deterministic hardware capability evaluator for optional on-device LLM inference
 * (Gemma 3 1B via LiteRT-LM).
 *
 * Separating [HardwareSpec] + [evaluateCapability] from Android system service reads
 * guarantees full JVM unit test coverage of the hardware matrix.
 */
object DeviceAiCapabilityDetector {

    const val GIB: Long = 1024L * 1024L * 1024L
    const val MIN_TOTAL_RAM_NPU: Long = 8L * GIB
    const val MIN_AVAIL_RAM_NPU: Long = 3_221_225_472L // 3.0 GiB
    const val MIN_FREE_STORAGE_NPU: Long = 2_684_354_560L // 2.5 GiB

    const val MIN_TOTAL_RAM_BASE: Long = 6L * GIB
    const val MIN_AVAIL_RAM_GPU: Long = 2_362_232_012L // 2.2 GiB
    const val MIN_AVAIL_RAM_CPU: Long = 1_932_735_283L // 1.8 GiB
    const val MIN_FREE_STORAGE_BASE: Long = 2L * GIB

    private val TENSOR_G5_G6_MARKERS = listOf(
        "tensor g5",
        "tensor g6",
        "gs501",
        "gs601",
        "laguna",
        "malibu"
    )

    @JvmStatic
    fun isTensorG5OrG6(socModel: String, hardware: String, board: String): Boolean {
        val combined = "$socModel $hardware $board".lowercase(Locale.US)
        return TENSOR_G5_G6_MARKERS.any { combined.contains(it) }
    }

    @JvmStatic
    fun evaluateCapability(spec: HardwareSpec): DeviceAiCapability {
        val tensorG5OrG6 = isTensorG5OrG6(spec.socModel, spec.hardware, spec.board)

        if (!spec.isArm64) {
            return DeviceAiCapability(
                supported = false,
                recommendedBackend = RecommendedBackend.UNSUPPORTED,
                unsupportedReason = UnsupportedReason.NOT_ARM64,
                hardwareSpec = spec,
                isTensorG5OrG6 = tensorG5OrG6
            )
        }
        if (spec.totalRamBytes < MIN_TOTAL_RAM_BASE) {
            return DeviceAiCapability(
                supported = false,
                recommendedBackend = RecommendedBackend.UNSUPPORTED,
                unsupportedReason = UnsupportedReason.LOW_TOTAL_RAM,
                hardwareSpec = spec,
                isTensorG5OrG6 = tensorG5OrG6
            )
        }
        if (spec.availableRamBytes < MIN_AVAIL_RAM_CPU) {
            return DeviceAiCapability(
                supported = false,
                recommendedBackend = RecommendedBackend.UNSUPPORTED,
                unsupportedReason = UnsupportedReason.LOW_AVAILABLE_RAM,
                hardwareSpec = spec,
                isTensorG5OrG6 = tensorG5OrG6
            )
        }
        if (spec.freeStorageBytes < MIN_FREE_STORAGE_BASE) {
            return DeviceAiCapability(
                supported = false,
                recommendedBackend = RecommendedBackend.UNSUPPORTED,
                unsupportedReason = UnsupportedReason.LOW_FREE_STORAGE,
                hardwareSpec = spec,
                isTensorG5OrG6 = tensorG5OrG6
            )
        }

        // NPU optimal ONLY when Tensor G5/G6 is present AND an NPU-compiled artifact exists
        if (tensorG5OrG6 &&
            spec.hasNpuCompiledArtifact &&
            spec.totalRamBytes >= MIN_TOTAL_RAM_NPU &&
            spec.availableRamBytes >= MIN_AVAIL_RAM_NPU &&
            spec.freeStorageBytes >= MIN_FREE_STORAGE_NPU
        ) {
            return DeviceAiCapability(
                supported = true,
                recommendedBackend = RecommendedBackend.NPU,
                unsupportedReason = null,
                hardwareSpec = spec,
                isTensorG5OrG6 = true
            )
        }

        // GPU recommended (also clean fallback for Tensor G5/G6 without NPU artifact)
        if (spec.availableRamBytes >= MIN_AVAIL_RAM_GPU) {
            return DeviceAiCapability(
                supported = true,
                recommendedBackend = RecommendedBackend.GPU,
                unsupportedReason = null,
                hardwareSpec = spec,
                isTensorG5OrG6 = tensorG5OrG6
            )
        }

        // Basic CPU fallback (>= 6 GB total RAM, >= 1.8 GB available RAM, >= 2.0 GB free storage)
        return DeviceAiCapability(
            supported = true,
            recommendedBackend = RecommendedBackend.CPU,
            unsupportedReason = null,
            hardwareSpec = spec,
            isTensorG5OrG6 = tensorG5OrG6
        )
    }

    @JvmStatic
    fun detect(context: Context, hasNpuCompiledArtifact: Boolean = false): DeviceAiCapability {
        val spec = readHardwareSpec(context.applicationContext, hasNpuCompiledArtifact)
        return evaluateCapability(spec)
    }

    @JvmStatic
    fun readHardwareSpec(context: Context, hasNpuCompiledArtifact: Boolean = false): HardwareSpec {
        val isArm64 = Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", ignoreCase = true) }

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        if (am != null) {
            am.getMemoryInfo(memInfo)
        }

        val freeStorage = readFreeStorageBytes(context.filesDir)
        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL ?: ""
        } else {
            ""
        }

        return HardwareSpec(
            isArm64 = isArm64,
            totalRamBytes = memInfo.totalMem,
            availableRamBytes = memInfo.availMem,
            freeStorageBytes = freeStorage,
            socModel = socModel,
            hardware = Build.HARDWARE ?: "",
            board = Build.BOARD ?: "",
            hasNpuCompiledArtifact = hasNpuCompiledArtifact
        )
    }

    @JvmStatic
    fun formatUnsupportedMessage(reason: UnsupportedReason, english: Boolean): String {
        val tail = if (english) {
            " Gym Core and the local LiteRT food scanner still work completely without this assistant."
        } else {
            " Gym Core y el escáner LiteRT funcionan completos sin este asistente."
        }
        val head = when (reason) {
            UnsupportedReason.NOT_ARM64 -> if (english) {
                "Requires a 64-bit ARM (arm64-v8a) device."
            } else {
                "Requiere un dispositivo ARM de 64 bits (arm64-v8a)."
            }

            UnsupportedReason.LOW_TOTAL_RAM -> if (english) {
                "Requires at least 6 GB of total RAM."
            } else {
                "Requiere al menos 6 GB de RAM total."
            }

            UnsupportedReason.LOW_AVAILABLE_RAM -> if (english) {
                "Not enough free RAM right now (minimum 1.8 GB available)."
            } else {
                "RAM disponible insuficiente en este momento (mínimo 1.8 GB libres)."
            }

            UnsupportedReason.LOW_FREE_STORAGE -> if (english) {
                "Requires at least 2.0 GB of free storage."
            } else {
                "Requiere al menos 2.0 GB de espacio libre."
            }
        }
        return head + tail
    }

    @JvmStatic
    fun formatGigabytes(bytes: Long): String {
        val gb = bytes.toDouble() / GIB.toDouble()
        return String.format(Locale.US, "%.1f GB", gb)
    }

    @JvmStatic
    fun formatMegabytes(bytes: Long): String {
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.0f MB", mb)
    }

    private fun readFreeStorageBytes(dir: File?): Long {
        if (dir == null) return 0L
        return try {
            val target = if (dir.exists()) dir else dir.parentFile ?: dir
            StatFs(target.absolutePath).availableBytes
        } catch (_: Exception) {
            0L
        }
    }
}
