package com.gymcore.app.ui.pro

import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.gymcore.app.R
import com.gymcore.app.nutrition.AiBenchmarkMetrics
import com.gymcore.app.nutrition.FullAiBenchmarkReport
import com.gymcore.app.nutrition.OnDeviceAiBenchmarkRunner
import com.gymcore.app.nutrition.SuiteBenchmarkResult
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents
import com.gymcore.app.utils.GymBottomSheetHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UiHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.Executors

@Immutable
private data class AiBenchmarkUiState(
    val isRunning: Boolean = false,
    val stepIndex: Int = 0,
    val totalSteps: Int = 3,
    val statusMessage: String = "",
    val report: FullAiBenchmarkReport? = null,
    val english: Boolean = false
)

/**
 * Debug-only BottomSheet for executing reproducible on-device AI benchmarks and exporting
 * CSV / JSON reports for thesis tables and charts.
 */
class AiBenchmarkBottomSheet : BottomSheetDialogFragment() {

    private val executor = Executors.newSingleThreadExecutor()
    private val uiState = MutableStateFlow(AiBenchmarkUiState())
    private var runner: OnDeviceAiBenchmarkRunner? = null

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        val english = LocaleHelper.isEnglish(context)
        uiState.value = AiBenchmarkUiState(
            statusMessage = if (english) "Ready to run 3 on-device suites." else "Listo para ejecutar 3 suites locales.",
            english = english
        )

        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme(accentSelector = { it.pro }) {
                    val state by uiState.collectAsState()
                    AiBenchmarkContent(
                        state = state,
                        onRun = ::startBenchmarks,
                        onCancel = ::cancelBenchmarks,
                        onExportCsv = { exportReport(asJson = false) },
                        onExportJson = { exportReport(asJson = true) }
                    )
                }
            }
        }
        return GymBottomSheetHelper.wrapComposeWithDragHandle(context, composeView)
    }

    override fun onStart() {
        super.onStart()
        GymBottomSheetHelper.configure(dialog, null)
    }

    override fun onCancel(dialog: DialogInterface) {
        cancelBenchmarks()
        super.onCancel(dialog)
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelBenchmarks()
        executor.shutdownNow()
    }

    private fun startBenchmarks() {
        if (uiState.value.isRunning || !isAdded) return
        val english = uiState.value.english
        val currentRunner = OnDeviceAiBenchmarkRunner(requireContext().applicationContext)
        runner = currentRunner
        uiState.update {
            it.copy(
                isRunning = true,
                stepIndex = 0,
                statusMessage = if (english) "Starting benchmark suites…" else "Iniciando suites de benchmark…",
                report = null
            )
        }
        executor.execute {
            val report = try {
                currentRunner.runAllSuites(english) { progress ->
                    uiState.update {
                        it.copy(
                            stepIndex = progress.stepIndex,
                            totalSteps = progress.totalSteps,
                            statusMessage = progress.message
                        )
                    }
                }
            } catch (e: Exception) {
                uiState.update {
                    it.copy(
                        isRunning = false,
                        statusMessage = e.message ?: "Benchmark error"
                    )
                }
                return@execute
            }

            uiState.update {
                it.copy(
                    isRunning = false,
                    stepIndex = it.totalSteps,
                    statusMessage = if (english) "Benchmarks completed." else "Benchmarks completados.",
                    report = report
                )
            }
        }
    }

    private fun cancelBenchmarks() {
        runner?.cancel()
        uiState.update { it.copy(isRunning = false) }
    }

    private fun exportReport(asJson: Boolean) {
        if (!isAdded) return
        val report = uiState.value.report ?: return
        val context = requireContext()
        try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val ext = if (asJson) "json" else "csv"
            val mime = if (asJson) "application/json" else "text/csv"
            val file = File(exportDir, "gymcore_ai_benchmark_${System.currentTimeMillis()}.$ext")
            val content = if (asJson) AiBenchmarkMetrics.toJson(report) else AiBenchmarkMetrics.toCsv(report)
            file.writeText(content, StandardCharsets.UTF_8)

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Gym Core On-Device AI Benchmark ($ext)")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, file.name))
        } catch (e: Exception) {
            UiHelper.showToast(context, e.message ?: "Export error")
        }
    }

    companion object {
        @JvmStatic
        fun newInstance(): AiBenchmarkBottomSheet = AiBenchmarkBottomSheet()
    }
}

@Composable
private fun AiBenchmarkContent(
    state: AiBenchmarkUiState,
    onRun: () -> Unit,
    onCancel: () -> Unit,
    onExportCsv: () -> Unit,
    onExportJson: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val english = state.english

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cs.surface)
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 4.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (english) "On-Device AI Benchmarks (Debug)" else "Benchmarks IA Local (Debug)",
            style = GymCoreTextStyles.CardTitle.copy(fontSize = 18.sp),
            color = cs.onSurface
        )

        Text(
            text = state.statusMessage,
            style = GymCoreTextStyles.BodyCompact,
            color = accents.textMuted
        )

        if (state.isRunning) {
            val progress = if (state.totalSteps > 0) {
                (state.stepIndex.toFloat() / state.totalSteps.toFloat()).coerceIn(0.05f, 1f)
            } else 0.1f
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = accents.nutrition,
                trackColor = cs.surfaceVariant,
                strokeCap = StrokeCap.Round
            )
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, cs.outlineVariant)
            ) {
                Text(
                    text = if (english) "Cancel" else "Cancelar",
                    style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface
                )
            }
        } else {
            Button(
                onClick = onRun,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accents.nutrition,
                    contentColor = accents.onNutrition
                )
            ) {
                Text(
                    text = if (english) "Run 3 benchmark suites" else "Ejecutar 3 suites de benchmark",
                    style = GymCoreTextStyles.SectionTitle
                )
            }
        }

        val report = state.report
        if (report != null) {
            val d = report.device
            Text(
                text = "${d.manufacturer} ${d.model} · API ${d.androidApi} · ${String.format(Locale.US, "%.1f", d.totalRamGb)} GB · ${d.recommendedBackend}",
                style = GymCoreTextStyles.CaptionMuted.copy(fontFeatureSettings = "tnum"),
                color = accents.textMuted
            )

            for (suite in report.suites) {
                SuiteResultCard(suite = suite, english = english)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onExportCsv,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, accents.nutrition),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text(
                        text = if (english) "Export CSV" else "Exportar CSV",
                        style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                        color = accents.nutrition,
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = onExportJson,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, accents.nutrition),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text(
                        text = if (english) "Export JSON" else "Exportar JSON",
                        style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                        color = accents.nutrition,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SuiteResultCard(suite: SuiteBenchmarkResult, english: Boolean) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, accents.borderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = suite.suiteName,
                    style = GymCoreTextStyles.SectionTitle,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = suite.backendUsed,
                    style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.SemiBold),
                    color = accents.nutrition
                )
            }

            HorizontalDivider(color = accents.borderSubtle.copy(alpha = 0.5f), thickness = 0.5.dp)

            MetricLine(
                label = if (english) "Latency p50 / p95" else "Latencia p50 / p95",
                value = "${fmt1(suite.latency.p50Ms)} ms / ${fmt1(suite.latency.p95Ms)} ms"
            )
            MetricLine(
                label = if (english) "RAM PSS peak / after close" else "RAM PSS pico / tras cerrar",
                value = "${fmt1(suite.memory.pssPeakMb)} MB / ${fmt1(suite.memory.pssAfterCloseMb)} MB"
            )
            val tempDelta = suite.batteryThermal.tempAfterC - suite.batteryThermal.tempBeforeC
            MetricLine(
                label = if (english) "Battery / Temp" else "Batería / Temp.",
                value = "${suite.batteryThermal.batteryLevelBeforePct}%→${suite.batteryThermal.batteryLevelAfterPct}% · ${fmt1(suite.batteryThermal.tempAfterC)}°C (${if (tempDelta >= 0) "+" else ""}${fmt1(tempDelta)}°)"
            )
            suite.accuracy?.let { acc ->
                MetricLine(
                    label = if (english) "Room match / Halluc. reject" else "Resolución Room / Cero aluc.",
                    value = "${fmt1(acc.roomResolutionRate * 100.0)}% / ${fmt1(acc.hallucinationRejectionRate * 100.0)}%"
                )
            }
        }
    }
}

@Composable
private fun MetricLine(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = GymCoreTextStyles.CaptionMuted,
            color = accents.textMuted
        )
        Text(
            text = value,
            style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.sp),
            color = cs.onSurface
        )
    }
}

private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
