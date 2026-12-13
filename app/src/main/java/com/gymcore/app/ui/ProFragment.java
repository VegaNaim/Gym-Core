package com.gymcore.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ProductDetails;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.gymcore.app.BuildConfig;
import com.gymcore.app.MainActivity;
import com.gymcore.app.R;
import com.gymcore.app.billing.BillingManager;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.export.ReportExportManager;
import com.gymcore.app.util.BackupManager;
import com.gymcore.app.utils.LocaleHelper;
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
    private Button btnMonthly;
    private Button btnYearly;
    private TextView tvBillingStatus;
    private final Map<String, ProductDetails> products = new HashMap<>();
    private BackupManager backupManager;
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
        return inflater.inflate(R.layout.fragment_pro, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        backupManager = new BackupManager(requireActivity().getApplication());
        billingManager = BillingManager.getInstance(requireContext().getApplicationContext());
        btnMonthly = view.findViewById(R.id.btnSubscribeMonthly);
        btnYearly = view.findViewById(R.id.btnSubscribeYearly);
        tvBillingStatus = view.findViewById(R.id.tvBillingStatus);
        Button btnRestore = view.findViewById(R.id.btnRestorePurchases);
        Button btnSaveBackup = view.findViewById(R.id.btnSaveBackup);
        Button btnRestoreBackup = view.findViewById(R.id.btnRestoreBackup);
        Button btnDownloadReport = view.findViewById(R.id.btnDownloadReport);
        Button btnImportSharedLink = view.findViewById(R.id.btnImportSharedLink);
        Button btnChangeLanguage = view.findViewById(R.id.btnChangeLanguage);

        if (btnChangeLanguage != null) {
            btnChangeLanguage.setText(getString(R.string.language_button_label,
                    LocaleHelper.getDisplayLanguage(requireContext())));
            btnChangeLanguage.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                LocaleHelper.showLanguageSelectorDialog(requireContext());
            });
        }

        UiHelper.attachPressAnimation(btnChangeLanguage, btnSaveBackup, btnRestoreBackup,
                btnDownloadReport, btnImportSharedLink, btnMonthly, btnYearly, btnRestore);

        btnMonthly.setEnabled(false);
        btnYearly.setEnabled(false);

        if (btnSaveBackup != null) {
            btnSaveBackup.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                String fileName = LocaleHelper.isEnglish(requireContext())
                        ? "GymCore-Backup.json"
                        : "GymCore-Copia-de-Seguridad.json";
                createBackupDocument.launch(fileName);
            });
        }
        if (btnRestoreBackup != null) {
            btnRestoreBackup.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                openBackupDocument.launch(new String[]{"application/json", "*/*"});
            });
        }
        if (btnDownloadReport != null) {
            btnDownloadReport.setOnClickListener(v -> {
                UiHelper.vibrateClick(requireContext());
                showReportFormatDialog();
            });
        }
        if (btnImportSharedLink != null) {
            btnImportSharedLink.setOnClickListener(v -> {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).showImportLinkDialog();
                }
            });
        }
        btnRestore.setOnClickListener(v -> billingManager.restorePurchases());
        btnMonthly.setOnClickListener(v -> billingManager.launchSubscriptionPurchase(
                requireActivity(), "gymcore_pro_monthly"));
        btnYearly.setOnClickListener(v -> billingManager.launchSubscriptionPurchase(
                requireActivity(), "gymcore_pro_yearly"));

        billingManager.getBillingMessage().observe(getViewLifecycleOwner(), message -> {
            if (message != null) {
                tvBillingStatus.setText(message);
            }
        });
        billingManager.getIsProUser().observe(getViewLifecycleOwner(), isPro -> {
            tvBillingStatus.setText(Boolean.TRUE.equals(isPro)
                    ? getString(R.string.pro_status_active)
                    : getString(R.string.pro_status_free));
        });

        View debugControls = view.findViewById(R.id.layoutDebugProPreview);
        if (BuildConfig.DEBUG) {
            debugControls.setVisibility(View.VISIBLE);
            SwitchMaterial debugSwitch = view.findViewById(R.id.switchDebugPro);
            debugSwitch.setChecked(billingManager.isDebugProOverrideEnabled());
            debugSwitch.setOnCheckedChangeListener((buttonView, checked) ->
                    billingManager.setDebugProOverride(checked));

            Button btnDebugNano = view.findViewById(R.id.btnDebugGeminiNanoDiag);
            if (btnDebugNano != null) {
                btnDebugNano.setOnClickListener(v -> {
                    UiHelper.vibrateClick(requireContext());
                    GeminiNanoDiagnosticDialog.show(requireContext());
                });
            }
        }

        billingManager.querySubscriptionProducts(this::renderSubscriptionProducts);
    }

    private void showReportFormatDialog() {
        Context context = requireContext();
        new AlertDialog.Builder(context)
                .setTitle(R.string.pro_report_dialog_title)
                .setItems(new String[]{
                                getString(R.string.pro_report_option_excel),
                                getString(R.string.pro_report_option_pdf)},
                        (dialog, which) -> exportCompleteReport(which == 1))
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void exportCompleteReport(boolean isPdf) {
        Context appContext = requireContext().getApplicationContext();
        boolean english = LocaleHelper.isEnglish(appContext);
        UiHelper.showToast(requireContext(), getString(R.string.share_generating_file));

        REPORT_EXECUTOR.execute(() -> {
            try {
                GymRepository repository = new GymRepository(requireActivity().getApplication());
                GymRepository.BackupSnapshot snapshot = repository.getBackupSnapshot();
                File reportFile = isPdf
                        ? ReportExportManager.exportAccountReportToPdf(appContext, snapshot, english)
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
            tvBillingStatus.setText(R.string.pro_billing_load_error);
            return;
        }
        products.clear();
        for (ProductDetails product : details) {
            products.put(product.getProductId(), product);
        }
        updatePlanButton(btnMonthly, "gymcore_pro_monthly", getString(R.string.pro_subscribe_monthly));
        updatePlanButton(btnYearly, "gymcore_pro_yearly", getString(R.string.pro_subscribe_yearly));
        if (details.isEmpty()) {
            tvBillingStatus.setText(R.string.pro_billing_not_configured);
        }
    }

    private void updatePlanButton(Button button, String productId, String label) {
        ProductDetails product = products.get(productId);
        if (product == null || product.getSubscriptionOfferDetails() == null
                || product.getSubscriptionOfferDetails().isEmpty()) {
            button.setEnabled(false);
            return;
        }
        ProductDetails.PricingPhases pricingPhases = product.getSubscriptionOfferDetails()
                .get(0).getPricingPhases();
        List<ProductDetails.PricingPhase> phases = pricingPhases.getPricingPhaseList();
        String price = phases.isEmpty()
                ? "" : phases.get(phases.size() - 1).getFormattedPrice();
        button.setText(price.isEmpty() ? label : label + " · " + price);
        button.setEnabled(true);
    }
}
