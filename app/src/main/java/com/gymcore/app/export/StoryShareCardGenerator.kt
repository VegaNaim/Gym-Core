package com.gymcore.app.export

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import com.gymcore.app.R
import com.gymcore.app.utils.ThemePreferences
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Generates a crisp 1080x1920 vertical PNG summary card using Gym Core's exact
 * active light/dark theme colors, ready to share via FileProvider.
 */
object StoryShareCardGenerator {

    const val CARD_WIDTH = 1080
    const val CARD_HEIGHT = 1920

    private val EXECUTOR = Executors.newSingleThreadExecutor()
    private val MAIN = Handler(Looper.getMainLooper())

    fun interface Callback {
        fun onComplete(error: Throwable?)
    }

    fun interface PreviewCallback {
        fun onReady(bitmap: Bitmap?, file: File?, error: Throwable?)
    }

    @JvmStatic
    @JvmOverloads
    fun generatePreviewAsync(
        context: Context,
        title: String,
        dateLabel: String,
        sessionsCount: Int,
        totalVolumeDisplay: Double,
        unitLabel: String,
        topPrExercise: String?,
        topPrValue: String?,
        isDarkTheme: Boolean = ThemePreferences.isDarkActive(context),
        callback: PreviewCallback
    ) {
        val appCtx = context.applicationContext
        val bgColor = if (isDarkTheme) 0xFF09090B.toInt() else 0xFFFFFFFF.toInt()
        val cardColor = if (isDarkTheme) 0xFF121216.toInt() else 0xFFF2F2F7.toInt()
        val borderColor = if (isDarkTheme) 0xFF262632.toInt() else 0xFFE2E2EC.toInt()
        val textPrimary = if (isDarkTheme) 0xFFFFFFFF.toInt() else 0xFF09090B.toInt()
        val textSecondary = if (isDarkTheme) 0xFFD4D4DD.toInt() else 0xFF3F3F46.toInt()
        val accentWorkout = if (isDarkTheme) 0xFF00B4FF.toInt() else 0xFF0070F3.toInt()
        val accentAnalytics = if (isDarkTheme) 0xFFB55CFF.toInt() else 0xFF7C2AE8.toInt()
        val accentPro = if (isDarkTheme) 0xFFFFD600.toInt() else 0xFFE6A800.toInt()
        val appName = context.getString(R.string.app_name)
        val sessionsLabel = context.getString(R.string.story_card_sessions_label)
        val volumeLabel = context.getString(R.string.story_card_volume_label)
        val prBadgeLabel = context.getString(R.string.story_card_pr_badge)

        EXECUTOR.execute {
            try {
                val outDir = File(appCtx.cacheDir, "exports")
                if (!outDir.exists() && !outDir.mkdirs()) {
                    throw IOException("Cannot create exports cache directory")
                }
                val outFile = File(outDir, "GymCore_Story_${System.currentTimeMillis()}.png")
                val bitmap = renderBitmap(
                    appName, title, dateLabel,
                    sessionsLabel, sessionsCount.toString(),
                    volumeLabel, String.format(Locale.US, "%.0f %s", totalVolumeDisplay, unitLabel),
                    prBadgeLabel, topPrExercise, topPrValue,
                    bgColor, cardColor, borderColor, textPrimary, textSecondary,
                    accentWorkout, accentAnalytics, accentPro
                )
                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                    fos.flush()
                }
                MAIN.post { callback.onReady(bitmap, outFile, null) }
            } catch (e: Exception) {
                MAIN.post { callback.onReady(null, null, e) }
            }
        }
    }

    @JvmStatic
    fun shareGeneratedFile(context: Context, file: File) {
        val appCtx = context.applicationContext
        val uri = FileProvider.getUriForFile(appCtx, "${appCtx.packageName}.fileprovider", file)
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(share, context.getString(R.string.story_card_share_chooser)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    @JvmStatic
    @JvmOverloads
    fun generateAndShareAsync(
        context: Context,
        title: String,
        dateLabel: String,
        sessionsCount: Int,
        totalVolumeDisplay: Double,
        unitLabel: String,
        topPrExercise: String?,
        topPrValue: String?,
        isDarkTheme: Boolean = ThemePreferences.isDarkActive(context),
        callback: Callback? = null
    ) {
        val appCtx = context.applicationContext
        val bgColor = if (isDarkTheme) 0xFF09090B.toInt() else 0xFFFFFFFF.toInt()
        val cardColor = if (isDarkTheme) 0xFF121216.toInt() else 0xFFF2F2F7.toInt()
        val borderColor = if (isDarkTheme) 0xFF262632.toInt() else 0xFFE2E2EC.toInt()
        val textPrimary = if (isDarkTheme) 0xFFFFFFFF.toInt() else 0xFF09090B.toInt()
        val textSecondary = if (isDarkTheme) 0xFFD4D4DD.toInt() else 0xFF3F3F46.toInt()
        val accentWorkout = if (isDarkTheme) 0xFF00B4FF.toInt() else 0xFF0070F3.toInt()
        val accentAnalytics = if (isDarkTheme) 0xFFB55CFF.toInt() else 0xFF7C2AE8.toInt()
        val accentPro = if (isDarkTheme) 0xFFFFD600.toInt() else 0xFFE6A800.toInt()
        val appName = context.getString(R.string.app_name)
        val sessionsLabel = context.getString(R.string.story_card_sessions_label)
        val volumeLabel = context.getString(R.string.story_card_volume_label)
        val prBadgeLabel = context.getString(R.string.story_card_pr_badge)
        val shareChooserTitle = context.getString(R.string.story_card_share_chooser)

        EXECUTOR.execute {
            try {
                val outDir = File(appCtx.cacheDir, "exports")
                if (!outDir.exists() && !outDir.mkdirs()) {
                    throw IOException("Cannot create exports cache directory")
                }
                val outFile = File(outDir, "GymCore_Story_${System.currentTimeMillis()}.png")

                val bitmap = renderBitmap(
                    appName, title, dateLabel,
                    sessionsLabel, sessionsCount.toString(),
                    volumeLabel, String.format(Locale.US, "%.0f %s", totalVolumeDisplay, unitLabel),
                    prBadgeLabel, topPrExercise, topPrValue,
                    bgColor, cardColor, borderColor, textPrimary, textSecondary,
                    accentWorkout, accentAnalytics, accentPro
                )
                try {
                    FileOutputStream(outFile).use { fos ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                        fos.flush()
                    }
                } finally {
                    bitmap.recycle()
                }

                val uri = FileProvider.getUriForFile(appCtx, "${appCtx.packageName}.fileprovider", outFile)
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }

                MAIN.post {
                    val chooser = Intent.createChooser(share, shareChooserTitle).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                    callback?.onComplete(null)
                }
            } catch (e: Exception) {
                MAIN.post { callback?.onComplete(e) }
            }
        }
    }

    @JvmStatic
    fun renderBitmap(
        appName: String,
        title: String,
        dateLabel: String,
        sessionsLabel: String,
        sessionsValue: String,
        volumeLabel: String,
        volumeValue: String,
        prBadgeLabel: String,
        topPrExercise: String?,
        topPrValue: String?,
        bgColor: Int,
        cardColor: Int,
        borderColor: Int,
        textPrimary: Int,
        textSecondary: Int,
        accentWorkout: Int,
        accentAnalytics: Int,
        accentPro: Int
    ): Bitmap {
        val bmp = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(bgColor)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = borderColor
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            fontFeatureSettings = "tnum"
        }

        drawVectorDumbbell(c, 96f, 150f, 64f, accentWorkout)
        text.color = textPrimary
        text.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        text.textSize = 46f
        c.drawText(appName, 184f, 198f, text)

        text.color = textSecondary
        text.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        text.textSize = 32f
        c.drawText(dateLabel, 96f, 266f, text)

        text.color = textPrimary
        text.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        text.textSize = 68f
        c.drawText(title, 96f, 430f, text)

        val mainCard = RectF(84f, 520f, CARD_WIDTH - 84f, 1080f)
        fill.color = cardColor
        c.drawRoundRect(mainCard, 48f, 48f, fill)
        c.drawRoundRect(mainCard, 48f, 48f, stroke)

        text.color = textSecondary
        text.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        text.textSize = 34f
        c.drawText(sessionsLabel, 148f, 636f, text)

        text.color = accentWorkout
        text.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        text.textSize = 108f
        c.drawText(sessionsValue, 148f, 760f, text)

        fill.color = borderColor
        c.drawRect(148f, 820f, CARD_WIDTH - 148f, 823f, fill)

        text.color = textSecondary
        text.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        text.textSize = 34f
        c.drawText(volumeLabel, 148f, 900f, text)

        text.color = accentAnalytics
        text.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        text.textSize = 92f
        c.drawText(volumeValue, 148f, 1012f, text)

        val cleanEx = topPrExercise?.trim() ?: ""
        val cleanVal = topPrValue?.trim() ?: ""
        if (cleanEx.isNotEmpty() && cleanVal.isNotEmpty()) {
            val prCard = RectF(84f, 1140f, CARD_WIDTH - 84f, 1440f)
            fill.color = cardColor
            c.drawRoundRect(prCard, 48f, 48f, fill)
            c.drawRoundRect(prCard, 48f, 48f, stroke)

            fill.color = accentPro
            c.drawRoundRect(RectF(84f, 1140f, 104f, 1440f), 12f, 12f, fill)

            text.color = accentPro
            text.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            text.textSize = 30f
            c.drawText(prBadgeLabel, 148f, 1230f, text)

            text.color = textPrimary
            text.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            text.textSize = 42f
            val displayEx = if (cleanEx.length > 30) cleanEx.substring(0, 29) + "…" else cleanEx
            c.drawText(displayEx, 148f, 1304f, text)

            text.color = accentPro
            text.textSize = 56f
            c.drawText(cleanVal, 148f, 1384f, text)
        }

        text.color = textSecondary
        text.textAlign = Paint.Align.CENTER
        text.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        text.textSize = 28f
        c.drawText("$appName  ·  Offline-First", CARD_WIDTH / 2f, CARD_HEIGHT - 120f, text)
        return bmp
    }

    private fun drawVectorDumbbell(c: Canvas, x: Float, y: Float, size: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val cy = y + size * 0.5f
        c.drawRoundRect(RectF(x + size * 0.24f, cy - size * 0.08f, x + size * 0.76f, cy + size * 0.08f), 6f, 6f, p)
        c.drawRoundRect(RectF(x + size * 0.05f, cy - size * 0.34f, x + size * 0.19f, cy + size * 0.34f), 8f, 8f, p)
        c.drawRoundRect(RectF(x + size * 0.81f, cy - size * 0.34f, x + size * 0.95f, cy + size * 0.34f), 8f, 8f, p)
        c.drawRoundRect(RectF(x + size * 0.21f, cy - size * 0.24f, x + size * 0.31f, cy + size * 0.24f), 6f, 6f, p)
        c.drawRoundRect(RectF(x + size * 0.69f, cy - size * 0.24f, x + size * 0.79f, cy + size * 0.24f), 6f, 6f, p)
    }
}
