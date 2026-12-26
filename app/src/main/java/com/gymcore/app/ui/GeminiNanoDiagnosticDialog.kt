package com.gymcore.app.ui

import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.gymcore.app.BuildConfig
import com.gymcore.app.R
import com.gymcore.app.nutrition.GeminiNanoDiagnosticProbe
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Debug-only diagnostic dialog for ML Kit GenAI Prompt API (Gemini Nano / AICore).
 */
object GeminiNanoDiagnosticDialog {

    private const val TAG = "GeminiNanoDiagDialog"
    private const val AICORE_PACKAGE = "com.google.android.aicore"
    private const val FEATURE_STATUS_UNAVAILABLE = 0
    private const val FEATURE_STATUS_DOWNLOADABLE = 1
    private const val FEATURE_STATUS_DOWNLOADING = 2
    private const val FEATURE_STATUS_AVAILABLE = 3

    @JvmStatic
    fun show(context: Context) {
        if (!BuildConfig.DEBUG) return

        val mainHandler = Handler(Looper.getMainLooper())
        val density = context.resources.displayMetrics.density
        val pad = (16 * density).roundToInt()
        val gap = (8 * density).roundToInt()

        val scroll = ScrollView(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        scroll.addView(root)

        val tvSummary = TextView(context).apply {
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        root.addView(tvSummary)

        val progressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = View.VISIBLE
        }
        root.addView(
            progressBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = gap
            }
        )

        val tvActionOutput = TextView(context).apply {
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 12.5f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            visibility = View.GONE
        }
        root.addView(
            tvActionOutput,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = gap
            }
        )

        val btnRefresh = createActionButton(context, context.getString(R.string.debug_nano_recheck), gap)
        val btnDownload = createActionButton(context, context.getString(R.string.debug_nano_download), gap).apply {
            visibility = View.GONE
        }
        val btnTestInference = createActionButton(context, context.getString(R.string.debug_nano_test_inference), gap).apply {
            visibility = View.GONE
        }
        root.addView(btnRefresh)
        root.addView(btnDownload)
        root.addView(btnTestInference)

        var dismissed = false
        var probe: Any? = null
        var totalExpectedBytes = 0L

        val baseDeviceInfo = buildDeviceHeader(context)
        tvSummary.text = "$baseDeviceInfo\ncheckStatus(): ejecutando..."

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.debug_nano_dialog_title)
            .setView(scroll)
            .setPositiveButton(R.string.common_ok, null)
            .create()

        dialog.setOnDismissListener {
            dismissed = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && probe != null) {
                try {
                    (probe as GeminiNanoDiagnosticProbe).cancelAndClose()
                } catch (e: Exception) {
                    Log.w(TAG, "Error closing diagnostic probe on dismiss", e)
                } catch (e: LinkageError) {
                    Log.w(TAG, "LinkageError closing diagnostic probe on dismiss", e)
                }
                probe = null
            }
        }

        val runStatusCheck: () -> Unit = statusCheck@{
            if (dismissed) return@statusCheck
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                progressBar.visibility = View.GONE
                btnDownload.visibility = View.GONE
                btnTestInference.visibility = View.GONE
                tvSummary.text = baseDeviceInfo +
                    "\n\ncheckStatus(): UNAVAILABLE (API < 26)\n" +
                    "Motivo: ML Kit GenAI Prompt API requiere Android 8.0 (API 26+).\n" +
                    "Respaldo activo: LabelingEngine (ML Kit + HSV)."
                return@statusCheck
            }

            progressBar.isIndeterminate = true
            progressBar.visibility = View.VISIBLE
            btnRefresh.isEnabled = false
            btnDownload.visibility = View.GONE
            btnTestInference.visibility = View.GONE
            tvSummary.text = "$baseDeviceInfo\n\ncheckStatus(): consultando AICore..."

            try {
                if (probe == null) probe = GeminiNanoDiagnosticProbe()
                (probe as GeminiNanoDiagnosticProbe).checkStatus { snapshot ->
                    mainHandler.post {
                        if (dismissed) return@post
                        progressBar.visibility = View.GONE
                        btnRefresh.isEnabled = true

                        val sb = StringBuilder(baseDeviceInfo)
                        sb.append("\n\ncheckStatus(): ")
                            .append(snapshot.statusName)
                            .append(" (code=").append(snapshot.rawStatusCode).append(")")
                        snapshot.baseModelName?.let { sb.append("\nbaseModelName: ").append(it) }
                        snapshot.tokenLimit?.let { sb.append("\ntokenLimit: ").append(it) }
                        snapshot.errorSummary?.let { sb.append("\nerror: ").append(it) }
                        if (snapshot.rawStatusCode == FEATURE_STATUS_UNAVAILABLE) {
                            sb.append(
                                "\n\nNota: UNAVAILABLE ocurre si el dispositivo no soporta Gemini Nano, " +
                                    "AICore no está listo o el bootloader está desbloqueado."
                            )
                        } else if (snapshot.rawStatusCode == FEATURE_STATUS_DOWNLOADING) {
                            sb.append("\n\nNota: AICore ya está descargando el modelo en segundo plano.")
                        }
                        tvSummary.text = sb.toString()

                        btnDownload.visibility =
                            if (snapshot.rawStatusCode == FEATURE_STATUS_DOWNLOADABLE) View.VISIBLE else View.GONE
                        btnTestInference.visibility =
                            if (snapshot.rawStatusCode == FEATURE_STATUS_AVAILABLE) View.VISIBLE else View.GONE
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed invoking GeminiNanoDiagnosticProbe.checkStatus()", e)
                progressBar.visibility = View.GONE
                btnRefresh.isEnabled = true
                tvSummary.text = "$baseDeviceInfo\n\nException: ${e.message}"
            } catch (e: LinkageError) {
                Log.e(TAG, "LinkageError loading GeminiNanoDiagnosticProbe", e)
                progressBar.visibility = View.GONE
                btnRefresh.isEnabled = true
                tvSummary.text = "$baseDeviceInfo\n\nLinkageError: ${e.javaClass.simpleName}: ${e.message}"
            }
        }

        btnRefresh.setOnClickListener { runStatusCheck() }

        btnDownload.setOnClickListener {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || probe == null) return@setOnClickListener
            AlertDialog.Builder(context)
                .setTitle(R.string.debug_nano_download_confirm_title)
                .setMessage(R.string.debug_nano_download_confirm_msg)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.debug_nano_download) { _, _ ->
                    if (dismissed || probe == null) return@setPositiveButton
                    btnRefresh.isEnabled = false
                    btnDownload.isEnabled = false
                    progressBar.visibility = View.VISIBLE
                    progressBar.isIndeterminate = true
                    tvActionOutput.visibility = View.VISIBLE
                    tvActionOutput.text = "Iniciando descarga de Gemini Nano..."

                    try {
                        (probe as GeminiNanoDiagnosticProbe).downloadModel(
                            object : GeminiNanoDiagnosticProbe.DownloadProgressListener {
                                override fun onStarted(bytesToDownload: Long) {
                                    totalExpectedBytes = bytesToDownload
                                    mainHandler.post {
                                        if (dismissed) return@post
                                        if (bytesToDownload > 0) {
                                            progressBar.isIndeterminate = false
                                            progressBar.max = 100
                                            progressBar.progress = 0
                                        }
                                        tvActionOutput.text = String.format(
                                            Locale.US,
                                            "Descargando... total: %.1f MB",
                                            bytesToDownload / (1024.0 * 1024.0)
                                        )
                                    }
                                }

                                override fun onProgress(totalBytesDownloaded: Long) {
                                    mainHandler.post {
                                        if (dismissed) return@post
                                        val total = totalExpectedBytes
                                        if (total > 0) {
                                            val pct = min(100L, (totalBytesDownloaded * 100L) / total).toInt()
                                            progressBar.isIndeterminate = false
                                            progressBar.max = 100
                                            progressBar.progress = pct
                                            tvActionOutput.text = String.format(
                                                Locale.US,
                                                "Descargando: %d%% (%.1f / %.1f MB)",
                                                pct,
                                                totalBytesDownloaded / (1024.0 * 1024.0),
                                                total / (1024.0 * 1024.0)
                                            )
                                        } else {
                                            tvActionOutput.text = String.format(
                                                Locale.US,
                                                "Descargados: %.1f MB",
                                                totalBytesDownloaded / (1024.0 * 1024.0)
                                            )
                                        }
                                    }
                                }

                                override fun onCompleted() {
                                    mainHandler.post {
                                        if (dismissed) return@post
                                        progressBar.visibility = View.GONE
                                        btnRefresh.isEnabled = true
                                        btnDownload.isEnabled = true
                                        tvActionOutput.text = "Descarga completada. Volviendo a verificar estado..."
                                        runStatusCheck()
                                    }
                                }

                                override fun onFailed(errorMessage: String) {
                                    mainHandler.post {
                                        if (dismissed) return@post
                                        progressBar.visibility = View.GONE
                                        btnRefresh.isEnabled = true
                                        btnDownload.isEnabled = true
                                        tvActionOutput.text = "Error en descarga:\n$errorMessage"
                                    }
                                }
                            }
                        )
                    } catch (e: Exception) {
                        Log.e(TAG, "Exception starting download", e)
                        progressBar.visibility = View.GONE
                        btnRefresh.isEnabled = true
                        btnDownload.isEnabled = true
                        tvActionOutput.text = "Exception: ${e.message}"
                    } catch (e: LinkageError) {
                        Log.e(TAG, "LinkageError starting download", e)
                        progressBar.visibility = View.GONE
                        btnRefresh.isEnabled = true
                        btnDownload.isEnabled = true
                        tvActionOutput.text = "LinkageError: ${e.message}"
                    }
                }
                .show()
        }

        btnTestInference.setOnClickListener {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || probe == null) return@setOnClickListener
            btnRefresh.isEnabled = false
            btnTestInference.isEnabled = false
            progressBar.isIndeterminate = true
            progressBar.visibility = View.VISIBLE
            tvActionOutput.visibility = View.VISIBLE
            tvActionOutput.text = "Ejecutando inferencia local de prueba..."

            try {
                (probe as GeminiNanoDiagnosticProbe).runTestInference(
                    object : GeminiNanoDiagnosticProbe.InferenceListener {
                        override fun onSuccess(outputText: String, latencyMs: Long) {
                            mainHandler.post {
                                if (dismissed) return@post
                                progressBar.visibility = View.GONE
                                btnRefresh.isEnabled = true
                                btnTestInference.isEnabled = true
                                tvActionOutput.text = "Inferencia OK ($latencyMs ms):\n$outputText"
                            }
                        }

                        override fun onFailure(errorMessage: String) {
                            mainHandler.post {
                                if (dismissed) return@post
                                progressBar.visibility = View.GONE
                                btnRefresh.isEnabled = true
                                btnTestInference.isEnabled = true
                                tvActionOutput.text = "Error de inferencia:\n$errorMessage"
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                Log.e(TAG, "Exception running test inference", e)
                progressBar.visibility = View.GONE
                btnRefresh.isEnabled = true
                btnTestInference.isEnabled = true
                tvActionOutput.text = "Exception: ${e.message}"
            } catch (e: LinkageError) {
                Log.e(TAG, "LinkageError running test inference", e)
                progressBar.visibility = View.GONE
                btnRefresh.isEnabled = true
                btnTestInference.isEnabled = true
                tvActionOutput.text = "LinkageError: ${e.message}"
            }
        }

        dialog.show()
        runStatusCheck()
    }

    private fun createActionButton(context: Context, label: String, topMarginPx: Int): MaterialButton =
        MaterialButton(context).apply {
            isAllCaps = false
            text = label
            textSize = 13f
            backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = context.resources.displayMetrics.density.roundToInt()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = topMarginPx }
        }

    private fun buildDeviceHeader(context: Context): String {
        val aicoreInfo = inspectAiCorePackage(context)
        return "Dispositivo: ${Build.MANUFACTURER} ${Build.MODEL}" +
            "\nAndroid: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})" +
            "\nAICore: $aicoreInfo" +
            "\nPrompt API: com.google.mlkit:genai-prompt:1.0.0"
    }

    private fun inspectAiCorePackage(context: Context): String = try {
        val info = context.packageManager.getPackageInfo(AICORE_PACKAGE, 0)
        @Suppress("DEPRECATION")
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        "Instalado (v${info.versionName}, code=$versionCode)"
    } catch (_: PackageManager.NameNotFoundException) {
        "No instalado ($AICORE_PACKAGE)"
    } catch (e: Exception) {
        Log.w(TAG, "Unable to query AICore package info", e)
        "No verificable (${e.javaClass.simpleName})"
    }
}
