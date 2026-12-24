package com.gymcore.app.ui.pro

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LiveData
import com.gymcore.app.R
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents

@Immutable
data class ProUiState(
    val isProUser: Boolean = false,
    val billingStatusText: String = "",
    val monthlyButtonText: String = "",
    val monthlyEnabled: Boolean = false,
    val yearlyButtonText: String = "",
    val yearlyEnabled: Boolean = false,
    val accountDisplayName: String = "",
    val accountEmail: String = "",
    val isSignedIn: Boolean = false,
    val isSyncing: Boolean = false,
    val selectedThemeMode: String = "SYSTEM",
    val languageButtonText: String = "",
    val showDebugSection: Boolean = false,
    val debugProEnabled: Boolean = false
)

interface ProActions {
    fun onSubscribeMonthly()
    fun onSubscribeYearly()
    fun onRestorePurchases()
    fun onSyncNow()
    fun onSignOut()
    fun onSaveBackup()
    fun onRestoreBackup()
    fun onDownloadReport()
    fun onImportSharedLink()
    fun onSelectThemeMode(modeKey: String)
    fun onChangeLanguage()
    fun onOpenPrivacyPolicy()
    fun onRequestDeleteAccount()
    fun onToggleDebugPro(enabled: Boolean)
    fun onOpenDebugNanoDiag()
}

object ProComposeHost {
    @JvmStatic
    fun createComposeView(
        context: Context,
        stateLiveData: LiveData<ProUiState>,
        actions: ProActions
    ): ComposeView {
        return ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme {
                    val state by stateLiveData.observeAsState(
                        initial = stateLiveData.value ?: ProUiState()
                    )
                    ProScreen(state = state, actions = actions)
                }
            }
        }
    }
}

@Composable
fun ProScreen(
    state: ProUiState,
    actions: ProActions,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(scrollState)
            .padding(start = 18.dp, top = 14.dp, end = 18.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Cabecera de Cuenta
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_account),
                contentDescription = null,
                tint = accents.pro,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.account_screen_title),
                style = GymCoreTextStyles.DisplayMetric.copy(fontSize = 24.sp),
                color = colors.onBackground
            )
        }

        // 1. Perfil y sesión (Tarjeta protagonista 20dp)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, accents.borderSubtle),
            shadowElevation = 2.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(accents.pro.copy(alpha = 0.16f))
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_account),
                            contentDescription = null,
                            tint = accents.pro,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        val primaryLabel = when {
                            state.accountDisplayName.isNotBlank() -> state.accountDisplayName
                            state.accountEmail.isNotBlank() -> state.accountEmail
                            else -> stringResource(R.string.pro_account_guest)
                        }
                        Text(
                            text = primaryLabel,
                            style = GymCoreTextStyles.CardTitle,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.accountDisplayName.isNotBlank() && state.accountEmail.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = state.accountEmail,
                                style = GymCoreTextStyles.CaptionMuted,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = (if (state.isProUser) accents.pro else accents.textMuted).copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = if (state.isProUser) {
                                stringResource(R.string.pro_badge_active)
                            } else {
                                stringResource(R.string.pro_badge_free)
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.Bold),
                            color = if (state.isProUser) accents.pro else colors.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = actions::onSyncNow,
                        enabled = !state.isSyncing,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = colors.surfaceVariant,
                            contentColor = colors.onSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = if (state.isSyncing) {
                                stringResource(R.string.pro_syncing_now)
                            } else {
                                stringResource(R.string.pro_sync_now_btn)
                            },
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = actions::onSignOut,
                        modifier = Modifier
                            .weight(0.8f)
                            .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = colors.surfaceVariant,
                            contentColor = colors.onSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (state.isSignedIn) R.string.workout_sign_out
                                else R.string.account_sign_in_btn
                            ),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 2. Plan y suscripción (16dp radius)
        ProSectionCard(title = stringResource(R.string.account_plan_section_title)) {
            Text(
                text = stringResource(R.string.pro_subheadline),
                style = GymCoreTextStyles.BodyCompact,
                color = colors.onSurfaceVariant
            )

            Text(
                text = stringResource(R.string.pro_plan_free_title),
                style = GymCoreTextStyles.SectionTitle,
                color = colors.onSurface
            )
            Text(
                text = stringResource(R.string.pro_plan_free_bullets),
                style = GymCoreTextStyles.BodyCompact,
                color = colors.onSurfaceVariant
            )

            HorizontalDivider(color = accents.borderSubtle, thickness = 1.dp)

            Text(
                text = stringResource(R.string.pro_title),
                style = GymCoreTextStyles.CardTitle,
                color = accents.pro
            )
            Text(
                text = stringResource(R.string.pro_plan_pro_bullets),
                style = GymCoreTextStyles.BodyCompact,
                color = colors.onSurface
            )

            Spacer(modifier = Modifier.height(2.dp))

            Button(
                onClick = actions::onSubscribeMonthly,
                enabled = state.monthlyEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accents.pro,
                    contentColor = Color(0xFF000000)
                )
            ) {
                Text(
                    text = state.monthlyButtonText.ifBlank {
                        stringResource(R.string.pro_subscribe_monthly)
                    },
                    style = GymCoreTextStyles.TabularMetric.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            ProSecondaryButton(
                text = state.yearlyButtonText.ifBlank {
                    stringResource(R.string.pro_subscribe_yearly)
                },
                enabled = state.yearlyEnabled,
                onClick = actions::onSubscribeYearly
            )

            ProSecondaryButton(
                text = stringResource(R.string.pro_restore_purchases),
                onClick = actions::onRestorePurchases
            )

            if (state.billingStatusText.isNotBlank()) {
                Text(
                    text = state.billingStatusText,
                    modifier = Modifier.fillMaxWidth(),
                    style = GymCoreTextStyles.CaptionMuted,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }

        // 3. Respaldo y datos (16dp radius)
        ProSectionCard(title = stringResource(R.string.pro_backups_section_title)) {
            Text(
                text = stringResource(R.string.pro_backups_section_desc),
                style = GymCoreTextStyles.BodyCompact,
                color = colors.onSurfaceVariant
            )
            ProSecondaryButton(
                text = stringResource(R.string.pro_backup_save_copy),
                onClick = actions::onSaveBackup
            )
            ProSecondaryButton(
                text = stringResource(R.string.pro_backup_restore_copy),
                onClick = actions::onRestoreBackup
            )
            ProSecondaryButton(
                text = stringResource(R.string.pro_backup_download_report),
                onClick = actions::onDownloadReport
            )
            ProSecondaryButton(
                text = stringResource(R.string.pro_import_shared_link_btn),
                onClick = actions::onImportSharedLink
            )
        }

        // 4. Preferencias y privacidad (16dp radius)
        ProSectionCard(title = stringResource(R.string.pro_preferences_section_title)) {
            Text(
                text = stringResource(R.string.theme_selector_label),
                style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.Medium),
                color = colors.onSurfaceVariant
            )
            ProThemeModeSelector(
                selectedMode = state.selectedThemeMode,
                onSelect = actions::onSelectThemeMode
            )
            ProSecondaryButton(
                text = state.languageButtonText.ifBlank {
                    stringResource(R.string.language_title)
                },
                onClick = actions::onChangeLanguage
            )
            ProSecondaryButton(
                text = stringResource(R.string.pro_privacy_policy_btn),
                onClick = actions::onOpenPrivacyPolicy
            )
            ProSecondaryButton(
                text = stringResource(R.string.pro_delete_account_btn),
                textColor = accents.negativeDrop,
                onClick = actions::onRequestDeleteAccount
            )
        }

        // Controles de depuración (solo DEBUG)
        if (state.showDebugSection) {
            ProSectionCard(title = stringResource(R.string.pro_debug_section_title)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.pro_debug_preview),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        style = GymCoreTextStyles.BodyCompact,
                        color = colors.onSurface
                    )
                    Switch(
                        checked = state.debugProEnabled,
                        onCheckedChange = actions::onToggleDebugPro
                    )
                }
                ProSecondaryButton(
                    text = stringResource(R.string.debug_nano_open_button),
                    onClick = actions::onOpenDebugNanoDiag
                )
            }
        }

        // Atribución RepDB
        Text(
            text = stringResource(R.string.credits_repdb_attribution),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            style = GymCoreTextStyles.CaptionMuted,
            color = accents.textMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ProSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = GymCoreTextStyles.CardTitle,
                color = colors.onSurface
            )
            content()
        }
    }
}

@Composable
private fun ProSecondaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    textColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val colors = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colors.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = colors.surfaceVariant,
            contentColor = textColor
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
    ) {
        Text(
            text = text,
            style = GymCoreTextStyles.TabularMetric.copy(fontSize = 13.5.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ProThemeModeSelector(
    selectedMode: String,
    onSelect: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val options = listOf(
        "SYSTEM" to stringResource(R.string.theme_option_system),
        "DARK" to stringResource(R.string.theme_option_dark),
        "LIGHT" to stringResource(R.string.theme_option_light)
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (key, label) ->
            val selected = selectedMode == key
            Surface(
                onClick = { onSelect(key) },
                shape = RoundedCornerShape(12.dp),
                color = if (selected) accents.pro else colors.surfaceVariant,
                border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Color(0xFF000000) else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private val PreviewAccountState = ProUiState(
    isProUser = false,
    billingStatusText = "Plan actual: Gratis",
    monthlyButtonText = "Suscripción mensual · $4.99",
    monthlyEnabled = true,
    yearlyButtonText = "Suscripción anual · $39.99",
    yearlyEnabled = true,
    accountDisplayName = "Naim Vega",
    accountEmail = "naim@gymcore.app",
    isSignedIn = true,
    isSyncing = false,
    selectedThemeMode = "DARK",
    languageButtonText = "Idioma: Español",
    showDebugSection = false
)

private val NoOpProActions = object : ProActions {
    override fun onSubscribeMonthly() {}
    override fun onSubscribeYearly() {}
    override fun onRestorePurchases() {}
    override fun onSyncNow() {}
    override fun onSignOut() {}
    override fun onSaveBackup() {}
    override fun onRestoreBackup() {}
    override fun onDownloadReport() {}
    override fun onImportSharedLink() {}
    override fun onSelectThemeMode(modeKey: String) {}
    override fun onChangeLanguage() {}
    override fun onOpenPrivacyPolicy() {}
    override fun onRequestDeleteAccount() {}
    override fun onToggleDebugPro(enabled: Boolean) {}
    override fun onOpenDebugNanoDiag() {}
}

@Preview(name = "Account Screen Light", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
private fun AccountScreenLightPreview() {
    GymCoreTheme(darkTheme = false) {
        ProScreen(state = PreviewAccountState, actions = NoOpProActions)
    }
}

@Preview(name = "Account Screen Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AccountScreenDarkPreview() {
    GymCoreTheme(darkTheme = true) {
        ProScreen(state = PreviewAccountState, actions = NoOpProActions)
    }
}
