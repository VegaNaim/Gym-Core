package com.gymcore.app.ui.pro

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymcore.app.BuildConfig
import com.gymcore.app.R
import com.gymcore.app.nutrition.DeviceAiCapabilityDetector
import com.gymcore.app.nutrition.ModelDownloadState
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.LocalGymCoreAccents

@Immutable
data class AiModelSectionUiState(
    val modelName: String = "Gemma 3 1B (INT4)",
    val estimatedSizeLabel: String = "~555 MB",
    val totalRamLabel: String = "",
    val availableRamLabel: String = "",
    val freeStorageLabel: String = "",
    val backendBadgeLabel: String = "",
    val isSupported: Boolean = false,
    val downloadState: ModelDownloadState = ModelDownloadState.NotDownloaded
)

@Composable
fun AiModelSettingsSection(
    state: AiModelSectionUiState,
    onDownloadClick: () -> Unit,
    onCancelClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onOpenBenchmarksClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header + Backend badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.ai_model_section_title),
                    style = GymCoreTextStyles.CardTitle,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (state.backendBadgeLabel.isNotBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    val badgeColor = if (state.isSupported) accents.nutrition else accents.textMuted
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = badgeColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = state.backendBadgeLabel,
                            style = GymCoreTextStyles.CaptionMuted.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            ),
                            color = badgeColor,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Hardware metrics row (tabular numbers)
            if (state.totalRamLabel.isNotBlank() || state.freeStorageLabel.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HardwareMetricChip(
                        label = stringResource(R.string.ai_model_hw_ram_label),
                        value = "${state.totalRamLabel} (${state.availableRamLabel})",
                        modifier = Modifier.weight(1f)
                    )
                    HardwareMetricChip(
                        label = stringResource(R.string.ai_model_hw_storage_label),
                        value = state.freeStorageLabel,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // State-driven controls
            when (val dl = state.downloadState) {
                is ModelDownloadState.Unsupported -> {
                    Text(
                        text = dl.message,
                        style = GymCoreTextStyles.BodyCompact,
                        color = accents.textMuted
                    )
                }

                is ModelDownloadState.NotDownloaded -> {
                    Text(
                        text = stringResource(
                            R.string.ai_model_wifi_notice,
                            state.modelName,
                            state.estimatedSizeLabel
                        ),
                        style = GymCoreTextStyles.BodyCompact,
                        color = accents.textMuted
                    )
                    Button(
                        onClick = onDownloadClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accents.nutrition,
                            contentColor = accents.onNutrition
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.ai_model_download_wifi_btn),
                            style = GymCoreTextStyles.TabularMetric.copy(fontSize = 13.5.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                is ModelDownloadState.Downloading -> {
                    val progress = (dl.percent / 100f).coerceIn(0f, 1f)
                    val readMb = DeviceAiCapabilityDetector.formatMegabytes(dl.bytesRead)
                    val totalMb = DeviceAiCapabilityDetector.formatMegabytes(dl.totalBytes)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.ai_model_downloading_label),
                            style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface
                        )
                        Text(
                            text = "${dl.percent}% · $readMb / $totalMb",
                            style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.5.sp),
                            color = accents.nutrition
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = accents.nutrition,
                        trackColor = colors.surfaceVariant,
                        strokeCap = StrokeCap.Round
                    )
                    OutlinedButton(
                        onClick = onCancelClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Text(
                            text = stringResource(R.string.common_cancel),
                            style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface
                        )
                    }
                }

                is ModelDownloadState.Verifying -> {
                    Text(
                        text = stringResource(R.string.ai_model_verifying_label),
                        style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                        color = accents.nutrition
                    )
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = accents.nutrition,
                        trackColor = colors.surfaceVariant,
                        strokeCap = StrokeCap.Round
                    )
                }

                is ModelDownloadState.Ready -> {
                    val sizeMb = DeviceAiCapabilityDetector.formatMegabytes(dl.sizeBytes)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.ai_model_installed_status),
                            style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                            color = accents.nutrition
                        )
                        Text(
                            text = sizeMb,
                            style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.5.sp),
                            color = accents.textMuted
                        )
                    }
                    OutlinedButton(
                        onClick = onDeleteClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = stringResource(R.string.ai_model_delete_btn),
                            style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.error
                        )
                    }
                }

                is ModelDownloadState.Error -> {
                    Text(
                        text = dl.message,
                        style = GymCoreTextStyles.BodyCompact,
                        color = colors.error
                    )
                    OutlinedButton(
                        onClick = onDownloadClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, accents.nutrition)
                    ) {
                        Text(
                            text = stringResource(R.string.ai_model_download_wifi_btn),
                            style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                            color = accents.nutrition
                        )
                    }
                }
            }

            if (BuildConfig.DEBUG && onOpenBenchmarksClick != null) {
                OutlinedButton(
                    onClick = onOpenBenchmarksClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.outlineVariant)
                ) {
                    Text(
                        text = stringResource(R.string.ai_benchmark_open_btn),
                        style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HardwareMetricChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    Column(modifier = modifier) {
        Text(
            text = label,
            style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 11.sp),
            color = accents.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.5.sp),
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
