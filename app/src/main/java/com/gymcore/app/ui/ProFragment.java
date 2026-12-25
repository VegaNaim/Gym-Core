package com.gymcore.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.MutableLiveData;

import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ProductDetails;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException;
import com.google.firebase.auth.FirebaseUser;
import com.gymcore.app.BuildConfig;
import com.gymcore.app.MainActivity;
import com.gymcore.app.R;
import com.gymcore.app.billing.BillingManager;
import com.gymcore.app.data.repository.FirebaseSyncManager;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.export.ReportExportManager;
import com.gymcore.app.ui.pro.PrivacyPolicyBottomSheet;
import com.gymcore.app.ui.pro.ProActions;
import com.gymcore.app.ui.pro.ProComposeHost;
import com.gymcore.app.ui.pro.ProUiState;
import com.gymcore.app.ui.workout.ActiveWorkoutDraftStore;
import com.gymcore.app.util.BackupManager;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.ThemePreferences;
import com.gymcore.app.utils.UiHelper;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ProFragment extends Fragment {
    private static final ExecutorService REPORT_EXECUTOR = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private BillingManager billingManager;
    private BackupManager backupManager;
    private final Map<String, ProductDetails> products = new HashMap<>();
    private final MutableLiveData<ProUiState> uiStateLiveData = new MutableLiveData<>();

    private ActivityResultLauncher<String> createBackupDocument;
    private ActivityResultLauncher<String[]> openBackupDocument;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        createBackupDocument = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/json"),
                uri -> {
                    if (uri != null) backupManager.exportJson(uri, this::showBackupResult);
                });
        openBackupDocument = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri != null) backupManager.importJson(uri, this::showBackupResult);
                });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        Context context = requireContext();
        backupManager = new BackupManager(requireActivity().getApplication());
        billingManager = BillingManager.getInstance(context.getApplicationContext());

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        String displayName = user != null && user.getDisplayName() != null ? user.getDisplayName() : "";
        String email = user != null && user.getEmail() != null ? user.getEmail() : "";
        boolean signedIn = user != null;
        String initialSyncStatus = "";
        if (signedIn) {
            long lastSyncMs = FirebaseSyncManager
                    .getInstance(context.getApplicationContext(), user.getUid())
                    .getLastSuccessfulSyncMillis();
            if (lastSyncMs > 0L) {
                initialSyncStatus = getString(
                        R.string.sync_status_last_synced,
                        DateTimeFormatHelper.formatDateTime(lastSyncMs));
            }
        }

        uiStateLiveData.setValue(new ProUiState(
                Boolean.TRUE.equals(billingManager.getIsProUser().getValue()),
                getString(R.string.pro_status_free),
                getString(R.string.pro_subscribe_monthly),
                false,
                getString(R.string.pro_subscribe_yearly),
                false,
                displayName,
                email,
                signedIn,
                false,
                initialSyncStatus,
                ThemePreferences.getThemeMode(context).storageKey,
                getString(R.string.language_button_label, LocaleHelper.getDisplayLanguage(context)),
                BuildConfig.DEBUG,
                BuildConfig.DEBUG && billingManager.isDebugProOverrideEnabled()
        ));

        return ProComposeHost.createComposeView(context, uiStateLiveData, buildActions());
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        billingManager.getBillingMessage().observe(getViewLifecycleOwner(), message -> {
            if (message != null) {
                updateState(current -> new ProUiState(
                        current.isProUser(),
                        message,
                        current.getMonthlyButtonText(),
                        current.getMonthlyEnabled(),
                        current.getYearlyButtonText(),
                        current.getYearlyEnabled(),
                        current.getAccountDisplayName(),
                        current.getAccountEmail(),
                        current.isSignedIn(),
                        current.isSyncing(),
                        current.getSyncStatusText(),
                        current.getSelectedThemeMode(),
                        current.getLanguageButtonText(),
                        current.getShowDebugSection(),
                        current.getDebugProEnabled()
                ));
            }
        });

        billingManager.getIsProUser().observe(getViewLifecycleOwner(), isPro -> {
            boolean proActive = Boolean.TRUE.equals(isPro);
            String statusText = getString(proActive
                    ? R.string.pro_status_active : R.string.pro_status_free);
            updateState(current -> new ProUiState(
                    proActive,
                    statusText,
                    current.getMonthlyButtonText(),
                    current.getMonthlyEnabled(),
                    current.getYearlyButtonText(),
                    current.getYearlyEnabled(),
                    current.getAccountDisplayName(),
                    current.getAccountEmail(),
                    current.isSignedIn(),
                    current.isSyncing(),
                    current.getSyncStatusText(),
                    current.getSelectedThemeMode(),
                    current.getLanguageButtonText(),
                    current.getShowDebugSection(),
                    current.getDebugProEnabled()
            ));
        });

        billingManager.querySubscriptionProducts(this::renderSubscriptionProducts);
    }

    private ProActions buildActions() {
        return new ProActions() {
            @Override
            public void onSubscribeMonthly() {
                UiHelper.vibrateClick(requireContext());
                billingManager.launchSubscriptionPurchase(requireActivity(), "gymcore_pro_monthly");
            }

            @Override
            public void onSubscribeYearly() {
                UiHelper.vibrateClick(requireContext());
                billingManager.launchSubscriptionPurchase(requireActivity(), "gymcore_pro_yearly");
            }

            @Override
            public void onRestorePurchases() {
                UiHelper.vibrateClick(requireContext());
                billingManager.restorePurchases();
            }

            @Override
            public void onSyncNow() {
                UiHelper.vibrateClick(requireContext());
                triggerManualSync();
            }

            @Override
            public void onSignOut() {
                UiHelper.vibrateClick(requireContext());
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).signOut();
                }
            }

            @Override
            public void onSaveBackup() {
                UiHelper.vibrateClick(requireContext());
                String fileName = LocaleHelper.isEnglish(requireContext())
                        ? "GymCore-Backup.json"
                        : "GymCore-Copia-de-Seguridad.json";
                createBackupDocument.launch(fileName);
            }

            @Override
            public void onRestoreBackup() {
                UiHelper.vibrateClick(requireContext());
                openBackupDocument.launch(new String[]{"application/json", "*/*"});
            }

            @Override
            public void onDownloadReport() {
                UiHelper.vibrateClick(requireContext());
                showReportFormatDialog();
            }

            @Override
            public void onImportSharedLink() {
                UiHelper.vibrateClick(requireContext());
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).showImportLinkDialog();
                }
            }

            @Override
            public void onSelectThemeMode(@NonNull String modeKey) {
                if (!isAdded()) return;
                Context context = requireContext();
                UiHelper.vibrateClick(context);
                ThemePreferences.ThemeMode mode = ThemePreferences.ThemeMode.fromStorageKey(modeKey);
                ThemePreferences.setThemeMode(context, mode);
                ThemePreferences.applySystemBars(getActivity(), ThemePreferences.isDarkActive(context));
                updateState(current -> new ProUiState(
                        current.isProUser(),
                        current.getBillingStatusText(),
                        current.getMonthlyButtonText(),
                        current.getMonthlyEnabled(),
                        current.getYearlyButtonText(),
                        current.getYearlyEnabled(),
                        current.getAccountDisplayName(),
                        current.getAccountEmail(),
                        current.isSignedIn(),
                        current.isSyncing(),
                        current.getSyncStatusText(),
                        mode.storageKey,
                        current.getLanguageButtonText(),
                        current.getShowDebugSection(),
                        current.getDebugProEnabled()
                ));
            }

            @Override
            public void onChangeLanguage() {
                UiHelper.vibrateClick(requireContext());
                LocaleHelper.showLanguageSelectorDialog(requireContext());
            }

            @Override
            public void onOpenPrivacyPolicy() {
                UiHelper.vibrateClick(requireContext());
                showPrivacyPolicyDialog();
            }

            @Override
            public void onRequestDeleteAccount() {
                UiHelper.vibrateClick(requireContext());
                showDeleteAccountConfirmationDialog();
            }

            @Override
            public void onToggleDebugPro(boolean enabled) {
                billingManager.setDebugProOverride(enabled);
                updateState(current -> new ProUiState(
                        current.isProUser(),
                        current.getBillingStatusText(),
                        current.getMonthlyButtonText(),
                        current.getMonthlyEnabled(),
                        current.getYearlyButtonText(),
                        current.getYearlyEnabled(),
                        current.getAccountDisplayName(),
                        current.getAccountEmail(),
                        current.isSignedIn(),
                        current.isSyncing(),
                        current.getSyncStatusText(),
                        current.getSelectedThemeMode(),
                        current.getLanguageButtonText(),
                        current.getShowDebugSection(),
                        enabled
                ));
            }

            @Override
            public void onOpenDebugNanoDiag() {
                UiHelper.vibrateClick(requireContext());
                GeminiNanoDiagnosticDialog.show(requireContext());
            }
        };
    }

    private void triggerManualSync() {
        Context context = requireContext();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            String msg = getString(R.string.sync_error_unauthenticated);
            setSyncingState(false, msg);
            UiHelper.showTopToast(context, msg);
            return;
        }
        setSyncingState(true, getString(R.string.pro_syncing_now));
        FirebaseSyncManager syncManager = FirebaseSyncManager.getInstance(
                context.getApplicationContext(), user.getUid());
        syncManager.syncAll(error -> mainHandler.post(() -> {
            if (!isAdded()) return;
            Context safeContext = requireContext();
            if (error != null) {
                Log.e("GymCoreSync", "Manual sync failed", error);
                String errorMsg = mapSyncErrorMessage(error);
                setSyncingState(false, errorMsg);
                UiHelper.showTopToast(safeContext, errorMsg);
            } else {
                long lastSyncMs = syncManager.getLastSuccessfulSyncMillis();
                String syncedStatus = getString(
                        R.string.sync_status_last_synced,
                        DateTimeFormatHelper.formatDateTime(
                                lastSyncMs > 0L ? lastSyncMs : System.currentTimeMillis()));
                setSyncingState(false, syncedStatus);
                UiHelper.vibrateSuccess(safeContext);
                UiHelper.showTopToast(safeContext, getString(R.string.pro_sync_done_toast));
            }
        }));
    }

    @NonNull
    private String mapSyncErrorMessage(@NonNull Throwable error) {
        FirebaseSyncManager.SyncErrorReason reason = FirebaseSyncManager.classifyError(error);
        switch (reason) {
            case OFFLINE:
                return getString(R.string.sync_error_offline);
            case TIMEOUT:
                return getString(R.string.sync_error_timeout);
            case PERMISSION_DENIED:
                return getString(R.string.sync_error_permission_denied);
            case UNAUTHENTICATED:
                return getString(R.string.sync_error_unauthenticated);
            case PRO_REQUIRED:
                return getString(R.string.sync_error_pro_required);
            case PAUSED:
            case UNKNOWN:
            default:
                return getString(R.string.sync_error_toast);
        }
    }

    private void setSyncingState(boolean syncing, @Nullable String syncStatusText) {
        updateState(current -> new ProUiState(
                current.isProUser(),
                current.getBillingStatusText(),
                current.getMonthlyButtonText(),
                current.getMonthlyEnabled(),
                current.getYearlyButtonText(),
                current.getYearlyEnabled(),
                current.getAccountDisplayName(),
                current.getAccountEmail(),
                current.isSignedIn(),
                syncing,
                syncStatusText != null ? syncStatusText : current.getSyncStatusText(),
                current.getSelectedThemeMode(),
                current.getLanguageButtonText(),
                current.getShowDebugSection(),
                current.getDebugProEnabled()
        ));
    }

    private void showPrivacyPolicyDialog() {
        if (!isAdded()) return;
        PrivacyPolicyBottomSheet.newInstance()
                .show(getChildFragmentManager(), "privacy_policy_sheet");
    }

    private void showDeleteAccountConfirmationDialog() {
        Context context = requireContext();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            new AlertDialog.Builder(context)
                    .setTitle(R.string.pro_delete_account_btn)
                    .setMessage(R.string.pro_delete_account_guest_msg)
                    .setNegativeButton(R.string.common_cancel, null)
                    .setPositiveButton(R.string.common_delete, (d, w) -> clearLocalAccountDataAndExit())
                    .show();
            return;
        }
        new AlertDialog.Builder(context)
                .setTitle(R.string.pro_delete_account_btn)
                .setMessage(R.string.pro_delete_account_confirm_msg)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_delete, (d, w) -> {
                    FirebaseSyncManager syncManager = FirebaseSyncManager.getInstance(
                            context.getApplicationContext(), user.getUid());
                    syncManager.deleteAllUserCloudData(cloudError -> {
                        if (!isAdded()) return;
                        user.delete().addOnCompleteListener(task -> {
                            if (!isAdded()) return;
                            if (task.isSuccessful()) {
                                UiHelper.vibrateSuccess(requireContext());
                                UiHelper.showToast(requireContext(),
                                        getString(R.string.pro_delete_account_done_toast));
                                promptOptionalLocalCleanupAndSignOut();
                            } else {
                                Exception ex = task.getException();
                                if (ex instanceof FirebaseAuthRecentLoginRequiredException) {
                                    UiHelper.showToast(requireContext(),
                                            getString(R.string.pro_delete_account_reauth_toast));
                                } else {
                                    UiHelper.showToast(requireContext(),
                                            getString(R.string.pro_delete_account_reauth_toast));
                                }
                            }
                        });
                    });
                })
                .show();
    }

    private void promptOptionalLocalCleanupAndSignOut() {
        if (!isAdded()) return;
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.pro_delete_local_title)
                .setMessage(R.string.pro_delete_local_msg)
                .setPositiveButton(R.string.pro_delete_local_yes, (d, w) -> clearLocalAccountDataAndExit())
                .setNegativeButton(R.string.pro_delete_local_no, (d, w) -> {
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).signOut();
                    }
                })
                .setCancelable(false)
                .show();
    }

    private void clearLocalAccountDataAndExit() {
        Context appCtx = requireContext().getApplicationContext();
        ActiveWorkoutDraftStore.clear(appCtx);
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).signOut();
        }
    }

    private void showReportFormatDialog() {
        Context context = requireContext();
        new AlertDialog.Builder(context)
                .setTitle(R.string.pro_report_dialog_title)
                .setItems(new String[]{
                                getString(R.string.pro_report_option_excel),
                                getString(R.string.pro_report_option_pdf)},
                        (dialog, which) -> {
                            if (which == 1) {
                                showPdfThemeChooserAndExport();
                            } else {
                                exportCompleteReport(false, false);
                            }
                        })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void showPdfThemeChooserAndExport() {
        Context context = requireContext();
        new AlertDialog.Builder(context)
                .setTitle(R.string.report_theme_dialog_title)
                .setItems(new String[]{
                                getString(R.string.report_theme_option_light),
                                getString(R.string.report_theme_option_dark)},
                        (dialog, which) -> exportCompleteReport(true, which == 1))
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void exportCompleteReport(boolean isPdf, boolean isDarkPdf) {
        Context appContext = requireContext().getApplicationContext();
        boolean english = LocaleHelper.isEnglish(appContext);
        UiHelper.showToast(requireContext(), getString(R.string.share_generating_file));

        REPORT_EXECUTOR.execute(() -> {
            try {
                GymRepository repository = new GymRepository(requireActivity().getApplication());
                GymRepository.BackupSnapshot snapshot = repository.getBackupSnapshot();
                File reportFile = isPdf
                        ? ReportExportManager.exportAccountReportToPdf(appContext, snapshot, english, isDarkPdf)
                        : ReportExportManager.exportAccountReportToXlsx(appContext, snapshot, english);
                String mime = isPdf ? ReportExportManager.MIME_PDF : ReportExportManager.MIME_XLSX;
                String savedName = ReportExportManager.saveFileToDownloads(appContext, reportFile, mime);

                mainHandler.post(() -> {
                    if (!isAdded()) return;
                    UiHelper.vibrateSuccess(requireContext());
                    new AlertDialog.Builder(requireContext())
                            .setTitle(R.string.pro_report_ready_title)
                            .setMessage(getString(R.string.share_saved_downloads_toast, savedName))
                            .setPositiveButton(R.string.cd_share, (d, w) ->
                                    ReportExportManager.shareExportedFile(
                                            requireContext(),
                                            reportFile,
                                            mime,
                                            getString(isPdf
                                                    ? R.string.share_chooser_pdf
                                                    : R.string.share_chooser_excel)))
                            .setNegativeButton(R.string.common_ok, null)
                            .show();
                });
            } catch (Exception exception) {
                mainHandler.post(() -> {
                    if (!isAdded()) return;
                    UiHelper.showToast(requireContext(), getString(R.string.share_error_export));
                });
            }
        });
    }

    private void showBackupResult(BackupManager.Summary summary, Exception error) {
        if (!isAdded()) return;
        Context context = requireContext();
        if (error != null) {
            new AlertDialog.Builder(context)
                    .setTitle(R.string.pro_backup_error_title)
                    .setMessage(error.getMessage() == null
                            ? getString(R.string.pro_backup_error_generic) : error.getMessage())
                    .setPositiveButton(R.string.common_ok, null)
                    .show();
            return;
        }
        new AlertDialog.Builder(context)
                .setTitle(R.string.pro_backup_done_title)
                .setMessage(getString(R.string.pro_backup_done_message,
                        summary.routines, summary.sessions, summary.meals))
                .setPositiveButton(R.string.common_ok, null)
                .show();
    }

    private void renderSubscriptionProducts(BillingResult billingResult,
                                            List<ProductDetails> details) {
        if (!isAdded()) {
            return;
        }
        if (billingResult.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            updateState(current -> new ProUiState(
                    current.isProUser(),
                    getString(R.string.pro_billing_load_error),
                    current.getMonthlyButtonText(),
                    false,
                    current.getYearlyButtonText(),
                    false,
                    current.getAccountDisplayName(),
                    current.getAccountEmail(),
                    current.isSignedIn(),
                    current.isSyncing(),
                    current.getSyncStatusText(),
                    current.getSelectedThemeMode(),
                    current.getLanguageButtonText(),
                    current.getShowDebugSection(),
                    current.getDebugProEnabled()
            ));
            return;
        }
        products.clear();
        for (ProductDetails product : details) {
            products.put(product.getProductId(), product);
        }
        String monthlyBase = getString(R.string.pro_subscribe_monthly);
        String yearlyBase = getString(R.string.pro_subscribe_yearly);
        String monthlyPrice = extractFormattedPrice(products.get("gymcore_pro_monthly"));
        String yearlyPrice = extractFormattedPrice(products.get("gymcore_pro_yearly"));
        boolean monthlyReady = monthlyPrice != null;
        boolean yearlyReady = yearlyPrice != null;
        String monthlyLabel = monthlyPrice != null && !monthlyPrice.isEmpty()
                ? monthlyBase + " · " + monthlyPrice : monthlyBase;
        String yearlyLabel = yearlyPrice != null && !yearlyPrice.isEmpty()
                ? yearlyBase + " · " + yearlyPrice : yearlyBase;

        updateState(current -> new ProUiState(
                current.isProUser(),
                details.isEmpty() ? getString(R.string.pro_billing_not_configured) : current.getBillingStatusText(),
                monthlyLabel,
                monthlyReady,
                yearlyLabel,
                yearlyReady,
                current.getAccountDisplayName(),
                current.getAccountEmail(),
                current.isSignedIn(),
                current.isSyncing(),
                current.getSyncStatusText(),
                current.getSelectedThemeMode(),
                current.getLanguageButtonText(),
                current.getShowDebugSection(),
                current.getDebugProEnabled()
        ));
    }

    @Nullable
    private String extractFormattedPrice(@Nullable ProductDetails product) {
        if (product == null || product.getSubscriptionOfferDetails() == null
                || product.getSubscriptionOfferDetails().isEmpty()) {
            return null;
        }
        ProductDetails.PricingPhases pricingPhases = product.getSubscriptionOfferDetails()
                .get(0).getPricingPhases();
        List<ProductDetails.PricingPhase> phases = pricingPhases.getPricingPhaseList();
        return phases.isEmpty() ? "" : phases.get(phases.size() - 1).getFormattedPrice();
    }

    private interface StateReducer {
        ProUiState reduce(ProUiState current);
    }

    private void updateState(@NonNull StateReducer reducer) {
        ProUiState current = uiStateLiveData.getValue();
        if (current == null) {
            current = new ProUiState();
        }
        uiStateLiveData.setValue(reducer.reduce(current));
    }
}
