package com.gymcore.app.nutrition

import com.gymcore.app.nutrition.DeviceAiCapabilityDetector.GIB
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceAiCapabilityDetectorTest {

    @Test
    fun tensorG5WithCompiledNpuArtifactSelectsNpu() {
        val spec = HardwareSpec(
            isArm64 = true,
            totalRamBytes = 12L * GIB,
            availableRamBytes = 4L * GIB,
            freeStorageBytes = 5L * GIB,
            socModel = "Google Tensor G5",
            hardware = "laguna",
            board = "laguna",
            hasNpuCompiledArtifact = true
        )
        val result = DeviceAiCapabilityDetector.evaluateCapability(spec)
        assertTrue(result.supported)
        assertTrue(result.isTensorG5OrG6)
        assertEquals(RecommendedBackend.NPU, result.recommendedBackend)
        assertNull(result.unsupportedReason)
    }

    @Test
    fun tensorG6WithoutCompiledNpuArtifactCleanlyDegradesToGpu() {
        val spec = HardwareSpec(
            isArm64 = true,
            totalRamBytes = 12L * GIB,
            availableRamBytes = 4L * GIB,
            freeStorageBytes = 5L * GIB,
            socModel = "Google Tensor G6",
            hardware = "malibu",
            board = "malibu",
            hasNpuCompiledArtifact = false
        )
        val result = DeviceAiCapabilityDetector.evaluateCapability(spec)
        assertTrue(result.supported)
        assertTrue(result.isTensorG5OrG6)
        assertEquals(
            "Tensor G5/G6 without NPU-compiled artifact must degrade cleanly to GPU",
            RecommendedBackend.GPU,
            result.recommendedBackend
        )
    }

    @Test
    fun snapdragonOrDimensityWith6GbRamAndGoodFreeRamSelectsGpu() {
        val spec = HardwareSpec(
            isArm64 = true,
            totalRamBytes = 6L * GIB,
            availableRamBytes = (2.5 * GIB).toLong(),
            freeStorageBytes = 3L * GIB,
            socModel = "Snapdragon 8 Gen 3",
            hasNpuCompiledArtifact = true
        )
        val result = DeviceAiCapabilityDetector.evaluateCapability(spec)
        assertTrue(result.supported)
        assertFalse(result.isTensorG5OrG6)
        assertEquals(RecommendedBackend.GPU, result.recommendedBackend)
    }

    @Test
    fun arm64With6GbTotalAndBetween18And22GbAvailableSelectsCpuFallback() {
        val spec = HardwareSpec(
            isArm64 = true,
            totalRamBytes = 6L * GIB,
            availableRamBytes = (2.0 * GIB).toLong(),
            freeStorageBytes = (2.1 * GIB).toLong(),
            socModel = "MediaTek Dimensity 8200"
        )
        val result = DeviceAiCapabilityDetector.evaluateCapability(spec)
        assertTrue(result.supported)
        assertEquals(RecommendedBackend.CPU, result.recommendedBackend)
    }

    @Test
    fun below6GbTotalRamIsUnsupported() {
        val spec = HardwareSpec(
            isArm64 = true,
            totalRamBytes = 4L * GIB,
            availableRamBytes = (2.5 * GIB).toLong(),
            freeStorageBytes = 10L * GIB,
            socModel = "Snapdragon 680"
        )
        val result = DeviceAiCapabilityDetector.evaluateCapability(spec)
        assertFalse(result.supported)
        assertEquals(RecommendedBackend.UNSUPPORTED, result.recommendedBackend)
        assertEquals(UnsupportedReason.LOW_TOTAL_RAM, result.unsupportedReason)
        assertTrue(result.formatUnsupportedMessage(false).contains("6 GB"))
        assertTrue(result.formatUnsupportedMessage(true).contains("6 GB"))
    }

    @Test
    fun lowFreeStorageIsUnsupported() {
        val spec = HardwareSpec(
            isArm64 = true,
            totalRamBytes = 8L * GIB,
            availableRamBytes = 3L * GIB,
            freeStorageBytes = (1.5 * GIB).toLong(),
            socModel = "Snapdragon 8 Gen 2"
        )
        val result = DeviceAiCapabilityDetector.evaluateCapability(spec)
        assertFalse(result.supported)
        assertEquals(RecommendedBackend.UNSUPPORTED, result.recommendedBackend)
        assertEquals(UnsupportedReason.LOW_FREE_STORAGE, result.unsupportedReason)
    }

    @Test
    fun lowAvailableRamIsUnsupported() {
        val spec = HardwareSpec(
            isArm64 = true,
            totalRamBytes = 8L * GIB,
            availableRamBytes = (1.2 * GIB).toLong(),
            freeStorageBytes = 5L * GIB,
            socModel = "Snapdragon 8 Gen 2"
        )
        val result = DeviceAiCapabilityDetector.evaluateCapability(spec)
        assertFalse(result.supported)
        assertEquals(RecommendedBackend.UNSUPPORTED, result.recommendedBackend)
        assertEquals(UnsupportedReason.LOW_AVAILABLE_RAM, result.unsupportedReason)
    }

    @Test
    fun nonArm64ArchitectureIsUnsupported() {
        val spec = HardwareSpec(
            isArm64 = false,
            totalRamBytes = 8L * GIB,
            availableRamBytes = 4L * GIB,
            freeStorageBytes = 10L * GIB,
            socModel = "armeabi-v7a"
        )
        val result = DeviceAiCapabilityDetector.evaluateCapability(spec)
        assertFalse(result.supported)
        assertEquals(RecommendedBackend.UNSUPPORTED, result.recommendedBackend)
        assertEquals(UnsupportedReason.NOT_ARM64, result.unsupportedReason)
    }
}
