package com.gymcore.app.ui

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ProductDetails
import com.google.firebase.auth.FirebaseAuth
import com.gymcore.app.BuildConfig
import com.gymcore.app.MainActivity
import com.gymcore.app.R
import com.gymcore.app.billing.BillingManager
import com.gymcore.app.billing.EntitlementsManager
import com.gymcore.app.data.repository.FirebaseSyncManager
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.export.ReportExportManager
import com.gymcore.app.nutrition.DeviceAiCapabilityDetector
import com.gymcore.app.nutrition.ModelDownloadState
import com.gymcore.app.nutrition.OnDeviceModelManager
import com.gymcore.app.ui.pro.AiBenchmarkBottomSheet
import com.gymcore.app.ui.pro.AiModelSectionUiState
import com.gymcore.app.ui.pro.PrivacyPolicyBottomSheet
import com.gymcore.app.ui.pro.ProActions
import com.gymcore.app.ui.pro.ProComposeHost
import com.gymcore.app.ui.pro.ProUiState
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore
import com.gymcore.app.util.BackupManager
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.ThemePreferences
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

class ProFragment : Fragment() {
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var billingManager: BillingManager
    private lateinit var backupManager: BackupManager
    private lateinit var aiModelManager: OnDeviceModelManager
    private val products = HashMap<String, ProductDetails>()
    private val uiStateLiveData = MutableLiveData<ProUiState>()

    private lateinit var createBackupDocument: ActivityResultLauncher<String>
    private lateinit var openBackupDocument: ActivityResultLauncher<Array<String>>
    private lateinit var openLocalModelDocument: ActivityResultLauncher<Array<String>>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createBackupDocument = registerForActivityResult(
            ActivityResultContracts.CreateDocument("application/json")
        ) { uri ->
            if (uri != null) backupManager.exportJson(uri, this::showBackupResult)
        }
        openBackupDocument = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) backupManager.importJson(uri, this::showBackupResult)
        }
        openLocalModelDocument = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null && isAdded) {
                aiModelManager.importFromUri(requireContext(), uri)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val context = requireContext()
        backupManager = BackupManager(requireActivity().application)
        billingManager = BillingManager.getInstance(context.applicationContext)
        aiModelManager = OnDeviceModelManager.getInstance(
            context.applicationContext,
            LocaleHelper.isEnglish(context)
        )
        aiModelManager.refreshState()

        val user = FirebaseAuth.getInstance().currentUser
        val displayName = user?.displayName ?: ""
        val email = user?.email ?: ""
        val signedIn = user != null
        var initialSyncStatus = ""
        if (signedIn) {
            val lastSyncMs = FirebaseSyncManager
                .getInstance(context.applicationContext, user.uid)
                .lastSuccessfulSyncMillis
            if (lastSyncMs > 0L) {
                initialSyncStatus = getString(
                    R.string.sync_status_last_synced,
                    DateTimeFormatHelper.formatDateTime(lastSyncMs)
                )
            }
        }

        val initialEffectivePro = EntitlementsManager.isEffectivePro(
            context.applicationContext,
            billingManager.isProUser.value == true
        )
        val initialPlanLabel = EntitlementsManager.getActiveRemotePlanLabel(context.applicationContext)
        uiStateLiveData.value = ProUiState(
            isProUser = initialEffectivePro,
            billingStatusText = resolveProStatusText(initialEffectivePro, initialPlanLabel),
            monthlyButtonText = getString(R.string.pro_subscribe_monthly),
            monthlyEnabled = false,
            yearlyButtonText = getString(R.string.pro_subscribe_yearly),
            yearlyEnabled = false,
            accountDisplayName = displayName,
            accountEmail = email,
            isSignedIn = signedIn,
            isSyncing = false,
            syncStatusText = initialSyncStatus,
            selectedThemeMode = ThemePreferences.getThemeMode(context).storageKey,
            languageButtonText = getString(
                R.string.language_button_label,
                LocaleHelper.getDisplayLanguage(context)
            ),
            showDebugSection = BuildConfig.DEBUG,
            debugProEnabled = BuildConfig.DEBUG && billingManager.isDebugProOverrideEnabled,
            aiModelSection = buildAiModelSectionState(aiModelManager.state.value)
        )

        return ProComposeHost.createComposeView(context, uiStateLiveData, buildActions())
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        billingManager.billingMessage.observe(viewLifecycleOwner) { message ->
            if (message != null) {
                updateState { it.copy(billingStatusText = message) }
            }
        }

        billingManager.isProUser.observe(viewLifecycleOwner) { _ ->
            publishEffectiveProState()
        }

        EntitlementsManager.remoteProState.observe(viewLifecycleOwner) { _ ->
            publishEffectiveProState()
        }

        FirebaseAuth.getInstance().currentUser?.let { currentUser ->
            FirebaseSyncManager.getInstance(requireContext().applicationContext, currentUser.uid)
                .refreshRemoteEntitlement { _ ->
                    if (isAdded) publishEffectiveProState()
                }
        }

        billingManager.querySubscriptionProducts(this::renderSubscriptionProducts)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                aiModelManager.state.collect { dlState ->
                    if (isAdded) {
                        updateState { it.copy(aiModelSection = buildAiModelSectionState(dlState)) }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isAdded) return
        FirebaseAuth.getInstance().currentUser?.let { currentUser ->
            FirebaseSyncManager.getInstance(requireContext().applicationContext, currentUser.uid)
                .refreshRemoteEntitlement { _ ->
                    if (isAdded) publishEffectiveProState()
                }
        }
    }

    private fun resolveProStatusText(effectivePro: Boolean, remotePlanLabel: String?): String {
        if (!effectivePro) return getString(R.string.pro_status_free)
        return if (!remotePlanLabel.isNullOrBlank()) {
            "${getString(R.string.pro_badge_active)} · $remotePlanLabel"
        } else {
            getString(R.string.pro_status_active)
        }
    }

    private fun publishEffectiveProState() {
        if (!isAdded) return
        val appCtx = requireContext().applicationContext
        val effectivePro = EntitlementsManager.isEffectivePro(
            appCtx,
            billingManager.isProUser.value == true
        )
        val planLabel = EntitlementsManager.getActiveRemotePlanLabel(appCtx)
        val statusText = resolveProStatusText(effectivePro, planLabel)
        updateState { it.copy(isProUser = effectivePro, billingStatusText = statusText) }
    }

    private fun buildActions(): ProActions = object : ProActions {
        override fun onSubscribeMonthly() {
            UiHelper.vibrateClick(requireContext())
            billingManager.launchSubscriptionPurchase(requireActivity(), "gymcore_pro_monthly")
        }

        override fun onSubscribeYearly() {
            UiHelper.vibrateClick(requireContext())
            billingManager.launchSubscriptionPurchase(requireActivity(), "gymcore_pro_yearly")
        }

        override fun onRestorePurchases() {
            UiHelper.vibrateClick(requireContext())
            billingManager.restorePurchases()
        }

        override fun onSyncNow() {
            UiHelper.vibrateClick(requireContext())
            triggerManualSync()
        }

        override fun onSignOut() {
            UiHelper.vibrateClick(requireContext())
            (activity as? MainActivity)?.signOut()
        }

        override fun onSaveBackup() {
            UiHelper.vibrateClick(requireContext())
            val fileName = if (LocaleHelper.isEnglish(requireContext())) {
                "GymCore-Backup.json"
            } else {
                "GymCore-Copia-de-Seguridad.json"
            }
            createBackupDocument.launch(fileName)
        }

        override fun onRestoreBackup() {
            UiHelper.vibrateClick(requireContext())
            openBackupDocument.launch(arrayOf("application/json", "*/*"))
        }

        override fun onDownloadReport() {
            UiHelper.vibrateClick(requireContext())
            showReportFormatDialog()
        }

        override fun onImportSharedLink() {
            UiHelper.vibrateClick(requireContext())
            (activity as? MainActivity)?.showImportLinkDialog()
        }

        override fun onSelectThemeMode(modeKey: String) {
            if (!isAdded) return
            val context = requireContext()
            UiHelper.vibrateClick(context)
            val mode = ThemePreferences.ThemeMode.fromStorageKey(modeKey)
            ThemePreferences.setThemeMode(context, mode)
            ThemePreferences.applySystemBars(activity, ThemePreferences.isDarkActive(context))
            updateState { it.copy(selectedThemeMode = mode.storageKey) }
        }

        override fun onChangeLanguage() {
            UiHelper.vibrateClick(requireContext())
            LocaleHelper.showLanguageSelectorDialog(requireContext())
        }

        override fun onOpenPrivacyPolicy() {
            UiHelper.vibrateClick(requireContext())
            showPrivacyPolicyDialog()
        }

        override fun onContactSupport() {
            if (!isAdded) return
            val context = requireContext()
            val email = getString(R.string.support_email_address)
            val subject = getString(R.string.support_email_subject)
            val mailUri = Uri.parse("mailto:$email?subject=${Uri.encode(subject)}")
            val intent = Intent(Intent.ACTION_SENDTO, mailUri)
            try {
                startActivity(intent)
            } catch (_: Exception) {
                UiHelper.showToast(context, email)
            }
        }

        override fun onRequestDeleteAccount() {
            UiHelper.vibrateClick(requireContext())
            showDeleteAccountConfirmationDialog()
        }

        override fun onToggleDebugPro(enabled: Boolean) {
            billingManager.setDebugProOverride(enabled)
            updateState { it.copy(debugProEnabled = enabled) }
        }

        override fun onOpenDebugNanoDiag() {
            UiHelper.vibrateClick(requireContext())
            GeminiNanoDiagnosticDialog.show(requireContext())
        }

        override fun onDownloadAiModel() {
            if (!isAdded) return
            aiModelManager.startDownload()
        }

        override fun onImportLocalAiModel() {
            if (!isAdded) return
            openLocalModelDocument.launch(arrayOf("*/*"))
        }

        override fun onCancelAiModelDownload() {
            if (!isAdded) return
            aiModelManager.cancelDownload()
        }

        override fun onDeleteAiModel() {
            if (!isAdded) return
            val context = requireContext()
            AlertDialog.Builder(context)
                .setTitle(R.string.ai_model_delete_confirm_title)
                .setMessage(R.string.ai_model_delete_confirm_msg)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.ai_model_delete_btn) { _, _ ->
                    aiModelManager.deleteModel()
                    UiHelper.showToast(context, getString(R.string.ai_model_deleted_toast))
                }
                .show()
        }

        override fun onOpenAiBenchmarks() {
            if (!BuildConfig.DEBUG || !isAdded) return
            AiBenchmarkBottomSheet.newInstance()
                .show(childFragmentManager, "ai_benchmark_sheet")
        }
    }

    private fun buildAiModelSectionState(downloadState: ModelDownloadState): AiModelSectionUiState {
        val english = isAdded && LocaleHelper.isEnglish(requireContext())
        val capability = aiModelManager.getCapability()
        val spec = aiModelManager.modelSpec
        val hw = capability.hardwareSpec
        return AiModelSectionUiState(
            modelName = spec.displayName,
            estimatedSizeLabel = "~${OnDeviceModelManager.formatReadableSize(spec.estimatedSizeBytes)}",
            totalRamLabel = DeviceAiCapabilityDetector.formatGigabytes(hw.totalRamBytes),
            availableRamLabel = DeviceAiCapabilityDetector.formatGigabytes(hw.availableRamBytes),
            freeStorageLabel = DeviceAiCapabilityDetector.formatGigabytes(hw.freeStorageBytes),
            backendBadgeLabel = capability.formatBackendBadge(english),
            isSupported = capability.supported,
            downloadState = downloadState
        )
    }

    private fun triggerManualSync() {
        val context = requireContext()
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            val msg = getString(R.string.sync_error_unauthenticated)
            setSyncingState(false, msg)
            UiHelper.showTopToast(context, msg)
            return
        }
        setSyncingState(true, getString(R.string.pro_syncing_now))
        val syncManager = FirebaseSyncManager.getInstance(context.applicationContext, user.uid)
        syncManager.refreshRemoteEntitlement { _ ->
            if (!isAdded) return@refreshRemoteEntitlement
            publishEffectiveProState()
            syncManager.syncAll { error ->
                mainHandler.post {
                    if (!isAdded) return@post
                    val safeContext = requireContext()
                    if (error != null) {
                        Log.e("GymCoreSync", "Manual sync failed", error)
                        val errorMsg = mapSyncErrorMessage(error)
                        setSyncingState(false, errorMsg)
                        UiHelper.showTopToast(safeContext, errorMsg)
                    } else {
                        val lastSyncMs = syncManager.lastSuccessfulSyncMillis
                        val syncedStatus = getString(
                            R.string.sync_status_last_synced,
                            DateTimeFormatHelper.formatDateTime(
                                if (lastSyncMs > 0L) lastSyncMs else System.currentTimeMillis()
                            )
                        )
                        setSyncingState(false, syncedStatus)
                        UiHelper.vibrateSuccess(safeContext)
                        UiHelper.showTopToast(safeContext, getString(R.string.pro_sync_done_toast))
                    }
                }
            }
        }
    }

    private fun mapSyncErrorMessage(error: Throwable): String =
        when (FirebaseSyncManager.classifyError(error)) {
            FirebaseSyncManager.SyncErrorReason.OFFLINE -> getString(R.string.sync_error_offline)
            FirebaseSyncManager.SyncErrorReason.TIMEOUT -> getString(R.string.sync_error_timeout)
            FirebaseSyncManager.SyncErrorReason.PERMISSION_DENIED ->
                getString(R.string.sync_error_permission_denied)
            FirebaseSyncManager.SyncErrorReason.UNAUTHENTICATED ->
                getString(R.string.sync_error_unauthenticated)
            FirebaseSyncManager.SyncErrorReason.PRO_REQUIRED ->
                getString(R.string.sync_error_pro_required)
            FirebaseSyncManager.SyncErrorReason.PAUSED,
            FirebaseSyncManager.SyncErrorReason.UNKNOWN -> getString(R.string.sync_error_toast)
        }

    private fun setSyncingState(syncing: Boolean, syncStatusText: String?) {
        updateState { current ->
            current.copy(
                isSyncing = syncing,
                syncStatusText = syncStatusText ?: current.syncStatusText
            )
        }
    }

    private fun showPrivacyPolicyDialog() {
        if (!isAdded) return
        PrivacyPolicyBottomSheet.newInstance()
            .show(childFragmentManager, "privacy_policy_sheet")
    }

    private fun showDeleteAccountConfirmationDialog() {
        val context = requireContext()
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            AlertDialog.Builder(context)
                .setTitle(R.string.pro_delete_account_btn)
                .setMessage(R.string.pro_delete_account_guest_msg)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_delete) { _, _ -> clearLocalAccountDataAndExit() }
                .show()
            return
        }

        val hasPasswordProvider = user.providerData.any {
            it.providerId == com.google.firebase.auth.EmailAuthProvider.PROVIDER_ID
        }
        AlertDialog.Builder(context)
            .setTitle(R.string.pro_delete_account_btn)
            .setMessage(R.string.pro_delete_account_confirm_msg)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_delete) { _, _ ->
                if (hasPasswordProvider && !user.email.isNullOrBlank()) {
                    promptPasswordReauthThenDelete(user)
                } else {
                    executeCloudAndAuthAccountDeletion(user)
                }
            }
            .show()
    }

    private fun promptPasswordReauthThenDelete(user: com.google.firebase.auth.FirebaseUser) {
        if (!isAdded) return
        val context = requireContext()
        val email = user.email ?: return executeCloudAndAuthAccountDeletion(user)
        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            context, R.style.ThemeOverlay_GymCore_ProInputs
        )
        val input = android.widget.EditText(themedCtx).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = getString(R.string.auth_password_hint)
            setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.text_muted))
            background = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            val inPad = (12 * resources.displayMetrics.density).toInt()
            setPadding(inPad, inPad, inPad, inPad)
            UiHelper.applyModuleEditTextTint(this, R.color.accent_pro, R.drawable.cursor_pro)
        }
        val container = android.widget.FrameLayout(context).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.pro_delete_reauth_title)
            .setMessage(R.string.pro_delete_reauth_msg)
            .setView(container)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_delete) { _, _ ->
                val password = input.text?.toString().orEmpty()
                if (password.isBlank()) {
                    UiHelper.showToast(context, getString(R.string.pro_delete_reauth_password_required))
                    return@setPositiveButton
                }
                val credential = com.google.firebase.auth.EmailAuthProvider.getCredential(email, password)
                user.reauthenticate(credential).addOnCompleteListener { reauthTask ->
                    if (!isAdded) return@addOnCompleteListener
                    if (reauthTask.isSuccessful) {
                        executeCloudAndAuthAccountDeletion(user)
                    } else {
                        UiHelper.showToast(
                            requireContext(),
                            getString(R.string.pro_delete_reauth_failed_toast)
                        )
                    }
                }
            }
            .create()
        dialog.show()
        com.gymcore.app.utils.DialogInsetsHelper.configureCenteredAlertDialog(dialog)
    }

    private fun executeCloudAndAuthAccountDeletion(user: com.google.firebase.auth.FirebaseUser) {
        if (!isAdded) return
        val appContext = requireContext().applicationContext
        val syncManager = FirebaseSyncManager.getInstance(appContext, user.uid)
        val coordinator = FirebaseSyncManager.AccountDeletionCoordinator()
        coordinator.execute(
            deleteCloudData = { onCloudDone ->
                syncManager.deleteAllUserCloudData { err -> onCloudDone(err) }
            },
            deleteAuthAccount = { onAuthDone ->
                user.delete().addOnCompleteListener { task ->
                    onAuthDone(
                        if (task.isSuccessful) null
                        else task.exception ?: IllegalStateException("Auth account deletion failed")
                    )
                }
            },
            isRecentLoginError = { err ->
                err is com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException ||
                    err.javaClass.simpleName.contains("RecentLoginRequired", ignoreCase = true)
            }
        ) { result ->
            if (!isAdded) return@execute
            when (result) {
                is FirebaseSyncManager.AccountDeletionResult.Success -> {
                    UiHelper.vibrateSuccess(requireContext())
                    UiHelper.showToast(
                        requireContext(),
                        getString(R.string.pro_delete_account_done_toast)
                    )
                    promptOptionalLocalCleanupAndSignOut()
                }
                is FirebaseSyncManager.AccountDeletionResult.CloudDeleteFailed -> {
                    UiHelper.showToast(
                        requireContext(),
                        getString(R.string.pro_delete_account_cloud_failed_toast)
                    )
                }
                is FirebaseSyncManager.AccountDeletionResult.RecentLoginRequired -> {
                    UiHelper.showToast(
                        requireContext(),
                        getString(R.string.pro_delete_account_reauth_toast)
                    )
                }
                is FirebaseSyncManager.AccountDeletionResult.AuthDeleteFailed -> {
                    UiHelper.showToast(
                        requireContext(),
                        getString(R.string.pro_delete_account_reauth_toast)
                    )
                }
            }
        }
    }

    private fun promptOptionalLocalCleanupAndSignOut() {
        if (!isAdded) return
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.pro_delete_local_title)
            .setMessage(R.string.pro_delete_local_msg)
            .setPositiveButton(R.string.pro_delete_local_yes) { _, _ -> clearLocalAccountDataAndExit() }
            .setNegativeButton(R.string.pro_delete_local_no) { _, _ ->
                (activity as? MainActivity)?.signOut()
            }
            .setCancelable(false)
            .show()
    }

    private fun clearLocalAccountDataAndExit() {
        ActiveWorkoutDraftStore.clear(requireContext().applicationContext)
        (activity as? MainActivity)?.signOut()
    }

    private fun showReportFormatDialog() {
        val context = requireContext()
        var selectedUnit = UnitConverter.getPreferredUnit(context)
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }

        // Compact kg | lb segmented selector
        val unitRow = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val lblUnit = android.widget.TextView(context).apply {
            text = getString(R.string.report_weight_unit_label)
            setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = android.widget.LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        val btnKg = com.google.android.material.button.MaterialButton(context).apply {
            text = "kg"
            isAllCaps = false
            textSize = 12.5f
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            cornerRadius = dp(10)
            layoutParams = android.widget.LinearLayout.LayoutParams(dp(52), dp(34)).apply {
                marginEnd = dp(6)
            }
        }
        val btnLb = com.google.android.material.button.MaterialButton(context).apply {
            text = "lb"
            isAllCaps = false
            textSize = 12.5f
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            cornerRadius = dp(10)
            layoutParams = android.widget.LinearLayout.LayoutParams(dp(52), dp(34))
        }
        fun styleUnits() {
            val activeBg = androidx.core.content.ContextCompat.getColorStateList(context, R.color.accent_workout)
            val activeText = androidx.core.content.ContextCompat.getColor(context, R.color.bg_dark)
            val idleBg = androidx.core.content.ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
            val idleText = androidx.core.content.ContextCompat.getColor(context, R.color.btn_secondary_text)
            val idleStroke = androidx.core.content.ContextCompat.getColorStateList(context, R.color.btn_secondary_stroke)
            val strokePx = density.toInt().coerceAtLeast(1)
            val isKg = UnitConverter.UNIT_KG == selectedUnit
            btnKg.backgroundTintList = if (isKg) activeBg else idleBg
            btnKg.setTextColor(if (isKg) activeText else idleText)
            btnKg.strokeWidth = if (isKg) 0 else strokePx
            btnKg.strokeColor = idleStroke
            btnLb.backgroundTintList = if (!isKg) activeBg else idleBg
            btnLb.setTextColor(if (!isKg) activeText else idleText)
            btnLb.strokeWidth = if (!isKg) 0 else strokePx
            btnLb.strokeColor = idleStroke
        }
        btnKg.setOnClickListener { selectedUnit = UnitConverter.UNIT_KG; styleUnits() }
        btnLb.setOnClickListener { selectedUnit = UnitConverter.UNIT_LB; styleUnits() }
        styleUnits()

        unitRow.addView(lblUnit)
        unitRow.addView(btnKg)
        unitRow.addView(btnLb)
        root.addView(unitRow)

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.pro_report_dialog_title)
            .setView(root)
            .setNegativeButton(R.string.common_cancel, null)
            .create()

        val btnExcel = com.google.android.material.button.MaterialButton(context).apply {
            text = getString(R.string.pro_report_option_excel)
            isAllCaps = false
            textSize = 14f
            cornerRadius = dp(12)
            backgroundTintList = androidx.core.content.ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
            setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.btn_secondary_text))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = density.toInt().coerceAtLeast(1)
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
            ).apply { bottomMargin = dp(8) }
            setOnClickListener {
                dialog.dismiss()
                exportCompleteReport(isPdf = false, isDarkPdf = false, weightUnit = selectedUnit)
            }
        }
        val btnPdf = com.google.android.material.button.MaterialButton(context).apply {
            text = getString(R.string.pro_report_option_pdf)
            isAllCaps = false
            textSize = 14f
            cornerRadius = dp(12)
            backgroundTintList = androidx.core.content.ContextCompat.getColorStateList(context, R.color.accent_workout)
            setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.bg_dark))
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
            )
            setOnClickListener {
                dialog.dismiss()
                showPdfThemeChooserAndExport(selectedUnit)
            }
        }
        root.addView(btnExcel)
        root.addView(btnPdf)
        dialog.show()
    }

    private fun showPdfThemeChooserAndExport(weightUnit: String) {
        val context = requireContext()
        AlertDialog.Builder(context)
            .setTitle(R.string.report_theme_dialog_title)
            .setItems(
                arrayOf(
                    getString(R.string.report_theme_option_light),
                    getString(R.string.report_theme_option_dark)
                )
            ) { _, which ->
                exportCompleteReport(isPdf = true, isDarkPdf = which == 1, weightUnit = weightUnit)
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun exportCompleteReport(
        isPdf: Boolean,
        isDarkPdf: Boolean,
        weightUnit: String = UnitConverter.getPreferredUnit(requireContext())
    ) {
        val appContext = requireContext().applicationContext
        val english = LocaleHelper.isEnglish(appContext)
        UiHelper.showToast(requireContext(), getString(R.string.share_generating_file))

        REPORT_EXECUTOR.execute {
            try {
                val repository = GymRepository(requireActivity().application)
                val snapshot = repository.backupSnapshot
                val reportFile = if (isPdf) {
                    ReportExportManager.exportAccountReportToPdf(appContext, snapshot, english, isDarkPdf, weightUnit)
                } else {
                    ReportExportManager.exportAccountReportToXlsx(appContext, snapshot, english, weightUnit)
                }
                val mime = if (isPdf) ReportExportManager.MIME_PDF else ReportExportManager.MIME_XLSX
                val savedName = ReportExportManager.saveFileToDownloads(appContext, reportFile, mime)

                mainHandler.post {
                    if (!isAdded) return@post
                    UiHelper.vibrateSuccess(requireContext())
                    AlertDialog.Builder(requireContext())
                        .setTitle(R.string.pro_report_ready_title)
                        .setMessage(getString(R.string.share_saved_downloads_toast, savedName))
                        .setPositiveButton(R.string.cd_share) { _, _ ->
                            ReportExportManager.shareExportedFile(
                                requireContext(),
                                reportFile,
                                mime,
                                getString(
                                    if (isPdf) R.string.share_chooser_pdf else R.string.share_chooser_excel
                                )
                            )
                        }
                        .setNegativeButton(R.string.common_ok, null)
                        .show()
                }
            } catch (_: Exception) {
                mainHandler.post {
                    if (!isAdded) return@post
                    UiHelper.showToast(requireContext(), getString(R.string.share_error_export))
                }
            }
        }
    }

    private fun showBackupResult(summary: BackupManager.Summary?, error: Exception?) {
        if (!isAdded) return
        val context = requireContext()
        if (error != null) {
            AlertDialog.Builder(context)
                .setTitle(R.string.pro_backup_error_title)
                .setMessage(error.message ?: getString(R.string.pro_backup_error_generic))
                .setPositiveButton(R.string.common_ok, null)
                .show()
            return
        }
        val s = summary ?: return
        AlertDialog.Builder(context)
            .setTitle(R.string.pro_backup_done_title)
            .setMessage(getString(R.string.pro_backup_done_message, s.routines, s.sessions, s.meals))
            .setPositiveButton(R.string.common_ok, null)
            .show()
    }

    private fun renderSubscriptionProducts(
        billingResult: BillingResult,
        details: List<ProductDetails>
    ) {
        if (!isAdded) return
        if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
            updateState {
                it.copy(
                    billingStatusText = getString(R.string.pro_billing_load_error),
                    monthlyEnabled = false,
                    yearlyEnabled = false
                )
            }
            return
        }
        products.clear()
        for (product in details) {
            products[product.productId] = product
        }
        val monthlyBase = getString(R.string.pro_subscribe_monthly)
        val yearlyBase = getString(R.string.pro_subscribe_yearly)
        val monthlyPrice = extractFormattedPrice(products["gymcore_pro_monthly"])
        val yearlyPrice = extractFormattedPrice(products["gymcore_pro_yearly"])
        val monthlyReady = monthlyPrice != null
        val yearlyReady = yearlyPrice != null
        val monthlyLabel = if (!monthlyPrice.isNullOrEmpty()) "$monthlyBase · $monthlyPrice" else monthlyBase
        val yearlyLabel = if (!yearlyPrice.isNullOrEmpty()) "$yearlyBase · $yearlyPrice" else yearlyBase

        updateState { current ->
            current.copy(
                billingStatusText = if (details.isEmpty()) {
                    getString(R.string.pro_billing_not_configured)
                } else {
                    current.billingStatusText
                },
                monthlyButtonText = monthlyLabel,
                monthlyEnabled = monthlyReady,
                yearlyButtonText = yearlyLabel,
                yearlyEnabled = yearlyReady
            )
        }
    }

    private fun extractFormattedPrice(product: ProductDetails?): String? {
        val offers = product?.subscriptionOfferDetails
        if (offers.isNullOrEmpty()) return null
        val phases = offers[0].pricingPhases.pricingPhaseList
        return if (phases.isEmpty()) "" else phases[phases.size - 1].formattedPrice
    }

    private inline fun updateState(reducer: (ProUiState) -> ProUiState) {
        val current = uiStateLiveData.value ?: ProUiState()
        uiStateLiveData.value = reducer(current)
    }

    companion object {
        private val REPORT_EXECUTOR = Executors.newSingleThreadExecutor()
    }
}
