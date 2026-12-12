package com.gymcore.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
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
import com.gymcore.app.util.BackupManager;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UiHelper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ProFragment extends Fragment {
    private BillingManager billingManager;
    private Button btnMonthly;
    private Button btnYearly;
    private TextView tvBillingStatus;
    private final Map<String, ProductDetails> products = new HashMap<>();
    private BackupManager backupManager;
    private ActivityResultLauncher<String> createJsonDocument;
    private ActivityResultLauncher<String> createCsvDocument;
    private ActivityResultLauncher<String[]> openJsonDocument;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        createJsonDocument = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/json"),
                uri -> {
                    if (uri != null) backupManager.exportJson(uri, this::showBackupResult);
                });
        createCsvDocument = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("text/csv"),
                uri -> {
                    if (uri != null) backupManager.exportCsv(uri, this::showBackupResult);
                });
        openJsonDocument = registerForActivityResult(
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
        Button btnBackups = view.findViewById(R.id.btnOpenBackups);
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

        UiHelper.attachPressAnimation(btnChangeLanguage, btnBackups, btnImportSharedLink,
                btnMonthly, btnYearly, btnRestore);

        btnMonthly.setEnabled(false);
        btnYearly.setEnabled(false);
        btnBackups.setOnClickListener(v -> showBackupOptions());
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
        }

        billingManager.querySubscriptionProducts(this::renderSubscriptionProducts);
    }

    private void showBackupOptions() {
        Context context = requireContext();
        new AlertDialog.Builder(context)
                .setTitle(R.string.pro_backups_dialog_title)
                .setItems(new String[]{
                                getString(R.string.pro_backup_export_json),
                                getString(R.string.pro_backup_export_csv),
                                getString(R.string.pro_backup_import_json)},
                        (dialog, selected) -> {
                            if (selected == 0) {
                                createJsonDocument.launch("gym-core-backup.json");
                            } else if (selected == 1) {
                                createCsvDocument.launch("gym-core-entrenamientos.csv");
                            } else {
                                openJsonDocument.launch(new String[]{"application/json"});
                            }
                        })
                .setNegativeButton(R.string.common_close, null)
                .show();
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
