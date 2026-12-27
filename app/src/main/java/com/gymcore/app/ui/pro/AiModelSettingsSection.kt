package com.gymcore.app.ui.pro

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymcore.app.BuildConfig
import com.gymcore.app.R
import com.gymcore.app.nutrition.DeviceAiCapabilityDetector
import com.gymcore.app.nutrition.ModelDownloadState
import com.gymcore.app.nutrition.OnDeviceModelManager
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents

@Immutable
data class AiModelSectionUiState(
    val modelName: String = "Gemma 3 1B (INT8)",
    val estimatedSizeLabel: String = "~1.07 GB",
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
    onImportLocalClick: (() -> Unit)? = null,
    onOpenBenchmarksClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val isDark = colors.surface.luminance() < 0.5f

    // Harmonized colors matching Cuenta / ProScreen (refined emerald status + gold CTA)
    val metricBg = if (isDark) Color(0xFF1C1C21) else Color(0xFFF4F4F5)
    val metricBorder = if (isDark) Color(0xFF27272A) else Color(0xFFE4E4E7)
    val statusEmerald = if (isDark) Color(0xFF10B981) else Color(0xFF059669)
    val ctaContainer = accents.pro
    val ctaContent = Color(0xFF09090B)
    val formattedBadge = formatBadgeLabel(state.backendBadgeLabel)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header without truncating the title + compact pill badge with status dot
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.ai_model_section_title),
                        style = GymCoreTextStyles.CardTitle,
                        color = colors.onSurface,
                        maxLines = 2
                    )
                    Text(
                        text = stringResource(R.string.ai_model_section_subtitle),
                        style = GymCoreTextStyles.CaptionMuted,
                        color = accents.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (formattedBadge.isNotBlank()) {
                    Spacer(modifier = Modifier.width(10.dp))
                    val badgeColor = if (state.isSupported) statusEmerald else accents.textMuted
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = badgeColor.copy(alpha = if (isDark) 0.14f else 0.10f),
                        border = BorderStroke(1.dp, badgeColor.copy(alpha = if (isDark) 0.35f else 0.28f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(badgeColor)
                            )
                            Text(
                                text = formattedBadge,
                                style = GymCoreTextStyles.CaptionMuted.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                ),
                                color = badgeColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 2. Two symmetrical hardware metric mini-cards
            if (state.totalRamLabel.isNotBlank() || state.freeStorageLabel.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HardwareMetricCard(
                        label = stringResource(R.string.ai_model_hw_ram_label),
                        value = state.availableRamLabel.ifBlank { state.totalRamLabel },
                        subLabel = if (state.totalRamLabel.isNotBlank()) {
                            stringResource(R.string.ai_model_hw_ram_of, state.totalRamLabel)
                        } else {
                            ""
                        },
                        containerColor = metricBg,
                        borderColor = metricBorder,
                        modifier = Modifier.weight(1f)
                    )
                    HardwareMetricCard(
                        label = stringResource(R.string.ai_model_hw_storage_label),
                        value = state.freeStorageLabel,
                        subLabel = stringResource(R.string.ai_model_hw_storage_req, state.estimatedSizeLabel),
                        containerColor = metricBg,
                        borderColor = metricBorder,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 3. State-driven informative note + actions (zero haptics on all buttons)
            when (val dl = state.downloadState) {
                is ModelDownloadState.Unsupported -> {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_info),
                            contentDescription = null,
                            tint = accents.textMuted,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(15.dp)
                        )
                        Text(
                            text = dl.message,
                            style = GymCoreTextStyles.CaptionMuted.copy(lineHeight = 16.sp),
                            color = accents.textMuted
                        )
                    }
                }

                is ModelDownloadState.NotDownloaded -> {
                    ModelInfoNoteBlock(
                        modelName = state.modelName,
                        sizeLabel = state.estimatedSizeLabel
                    )
                    Button(
                        onClick = onDownloadClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ctaContainer,
                            contentColor = ctaContent
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_download),
                            contentDescription = null,
                            tint = ctaContent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.ai_model_download_wifi_btn),
                            style = GymCoreTextStyles.TabularMetric.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (onImportLocalClick != null) {
                        OutlinedButton(
                            onClick = onImportLocalClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, colors.outlineVariant)
                        ) {
                            Text(
                                text = stringResource(R.string.ai_model_import_local_btn),
                                style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                is ModelDownloadState.Downloading -> {
                    val progress = (dl.percent / 100f).coerceIn(0f, 1f)
                    val readLabel = OnDeviceModelManager.formatReadableSize(dl.bytesRead)
                    val totalLabel = OnDeviceModelManager.formatReadableSize(dl.totalBytes)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = metricBg,
                        border = BorderStroke(1.dp, metricBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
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
                                    text = "${dl.percent}% · $readLabel / $totalLabel",
                                    style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.sp),
                                    color = accents.pro
                                )
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp),
                                color = accents.pro,
                                trackColor = metricBorder,
                                strokeCap = StrokeCap.Round
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onCancelClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(14.dp),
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
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = metricBg,
                        border = BorderStroke(1.dp, metricBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.ai_model_verifying_label),
                                style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                                color = statusEmerald
                            )
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp),
                                color = statusEmerald,
                                trackColor = metricBorder,
                                strokeCap = StrokeCap.Round
                            )
                        }
                    }
                }

                is ModelDownloadState.Ready -> {
                    val sizeLabel = OnDeviceModelManager.formatReadableSize(dl.sizeBytes)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = statusEmerald.copy(alpha = if (isDark) 0.12f else 0.09f),
                        border = BorderStroke(1.dp, statusEmerald.copy(alpha = if (isDark) 0.30f else 0.25f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(statusEmerald)
                                )
                                Text(
                                    text = stringResource(R.string.ai_model_installed_status),
                                    style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                                    color = statusEmerald
                                )
                            }
                            Text(
                                text = sizeLabel,
                                style = GymCoreTextStyles.TabularMetric.copy(fontSize = 12.5.sp),
                                color = colors.onSurface
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onDeleteClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.50f))
                    ) {
                        Text(
                            text = stringResource(R.string.ai_model_delete_btn),
                            style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.error
                        )
                    }
                }

                is ModelDownloadState.Error -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = colors.error.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = dl.message,
                            style = GymCoreTextStyles.CaptionMuted.copy(lineHeight = 16.sp),
                            color = colors.error,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    Button(
                        onClick = onDownloadClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ctaContainer,
                            contentColor = ctaContent
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_download),
                            contentDescription = null,
                            tint = ctaContent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.ai_model_download_wifi_btn),
                            style = GymCoreTextStyles.TabularMetric.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (onImportLocalClick != null) {
                        OutlinedButton(
                            onClick = onImportLocalClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, colors.outlineVariant)
                        ) {
                            Text(
                                text = stringResource(R.string.ai_model_import_local_btn),
                                style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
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
private fun HardwareMetricCard(
    label: String,
    value: String,
    subLabel: String,
    containerColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = GymCoreTextStyles.CaptionMuted.copy(fontSize = 11.sp),
                color = accents.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = GymCoreTextStyles.TabularMetric.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 20.sp
                ),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subLabel.isNotBlank()) {
                Text(
                    text = subLabel,
                    style = GymCoreTextStyles.CaptionMuted.copy(
                        fontSize = 11.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = accents.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ModelInfoNoteBlock(
    modelName: String,
    sizeLabel: String
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_info),
                contentDescription = null,
                tint = accents.textMuted,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "$modelName · $sizeLabel · ${stringResource(R.string.ai_model_meta_wifi_only)}",
                style = GymCoreTextStyles.CaptionMuted.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                ),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = stringResource(R.string.ai_model_optional_note),
            style = GymCoreTextStyles.CaptionMuted.copy(lineHeight = 16.sp),
            color = accents.textMuted
        )
    }
}

private fun formatBadgeLabel(raw: String): String =
    raw.trim()
        .replace(" (", " · ")
        .removeSuffix(")")

private val previewAiState = AiModelSectionUiState(
    modelName = "Gemma 3 1B (INT8)",
    estimatedSizeLabel = "~1.07 GB",
    totalRamLabel = "11.0 GB",
    availableRamLabel = "5.6 GB",
    freeStorageLabel = "148.6 GB",
    backendBadgeLabel = "GPU · recomendado",
    isSupported = true,
    downloadState = ModelDownloadState.NotDownloaded
)

@Preview(name = "AI Model Card Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun AiModelSettingsLightPreview() {
    GymCoreTheme(darkTheme = false) {
        Box(modifier = Modifier.padding(16.dp)) {
            AiModelSettingsSection(
                state = previewAiState,
                onDownloadClick = {},
                onCancelClick = {},
                onDeleteClick = {}
            )
        }
    }
}

@Preview(name = "AI Model Card Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AiModelSettingsDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        Box(modifier = Modifier.padding(16.dp)) {
            AiModelSettingsSection(
                state = previewAiState,
                onDownloadClick = {},
                onCancelClick = {},
                onDeleteClick = {}
            )
        }
    }
}
