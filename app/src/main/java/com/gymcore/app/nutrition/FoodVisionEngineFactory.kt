package com.gymcore.app.nutrition

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Safely constructs on-device food vision engines while preserving `minSdk 24` compatibility.
 */
object FoodVisionEngineFactory {
    private const val TAG = "FoodVisionFactory"

    @JvmStatic
    fun createFoodVectorClassifierEngineOrNull(appContext: Context): FoodVisionEngine? {
        return try {
            FoodVectorClassifierEngine(appContext)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to create FoodVectorClassifierEngine: ${e.message}", e)
            null
        } catch (e: LinkageError) {
            Log.e(TAG, "Linkage error creating FoodVectorClassifierEngine: ${e.message}", e)
            null
        }
    }

    @JvmStatic
    fun createLiteRtMexicanFoodEngineOrNull(appContext: Context): FoodVisionEngine? {
        return try {
            LiteRtMexicanFoodEngine(appContext)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to create LiteRtMexicanFoodEngine: ${e.message}", e)
            null
        } catch (e: LinkageError) {
            Log.e(TAG, "Linkage error creating LiteRtMexicanFoodEngine: ${e.message}", e)
            null
        }
    }

    @JvmStatic
    fun createGeminiNanoEngineOrNull(
        appContext: Context,
        foregroundFlag: AtomicBoolean
    ): FoodVisionEngine? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        return try {
            GeminiNanoEngine { foregroundFlag.get() && isProcessInForeground(appContext) }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to create GeminiNanoEngine: ${e.message}", e)
            null
        } catch (e: LinkageError) {
            Log.e(TAG, "Linkage error creating GeminiNanoEngine: ${e.message}", e)
            null
        }
    }

    @JvmStatic
    fun createLabelingEngine(): FoodVisionEngine = LabelingEngine()

    @JvmStatic
    fun isProcessInForeground(context: Context): Boolean {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return true
            val processes = am.runningAppProcesses ?: return true
            val pkg = context.packageName
            val info = processes.firstOrNull { pkg == it.processName } ?: return false
            info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        } catch (e: Exception) {
            Log.w(TAG, "Failed checking process foreground state: ${e.message}")
            true
        }
    }
}
