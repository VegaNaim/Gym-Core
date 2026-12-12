package com.gymcore.app;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ProductDetails;
import com.gymcore.app.billing.BillingManager;
import com.gymcore.app.util.BackupManager;
import com.gymcore.app.utils.BottomNavigationHelper;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ProUpgradeActivity extends AppCompatActivity {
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
    protected void onCreate(Bundle savedInstanceState) {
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
        setContentView(R.layout.activity_pro_upgrade);
        backupManager = new BackupManager(getApplication());
        BottomNavigationHelper.setup(this, R.id.nav_pro);

        billingManager = BillingManager.getInstance(getApplicationContext());
        btnMonthly = findViewById(R.id.btnSubscribeMonthly);
        btnYearly = findViewById(R.id.btnSubscribeYearly);
        tvBillingStatus = findViewById(R.id.tvBillingStatus);
        Button btnRestore = findViewById(R.id.btnRestorePurchases);

        btnMonthly.setEnabled(false);
        btnYearly.setEnabled(false);
        findViewById(R.id.btnOpenBackups).setOnClickListener(v -> showBackupOptions());
        btnRestore.setOnClickListener(v -> billingManager.restorePurchases());
        btnMonthly.setOnClickListener(v -> billingManager.launchSubscriptionPurchase(
                this, "gymcore_pro_monthly"));
        btnYearly.setOnClickListener(v -> billingManager.launchSubscriptionPurchase(
                this, "gymcore_pro_yearly"));

        billingManager.getBillingMessage().observe(this, message -> {
            if (message != null) {
                tvBillingStatus.setText(message);
            }
        });
        billingManager.getIsProUser().observe(this, isPro -> {
            tvBillingStatus.setText(Boolean.TRUE.equals(isPro)
                    ? "Gym Core Pro está activo en esta cuenta."
                    : "Plan Gratis");
        });

        View debugControls = findViewById(R.id.layoutDebugProPreview);
        if (BuildConfig.DEBUG) {
            debugControls.setVisibility(View.VISIBLE);
            SwitchMaterial debugSwitch = findViewById(R.id.switchDebugPro);
            debugSwitch.setChecked(billingManager.isDebugProOverrideEnabled());
            debugSwitch.setOnCheckedChangeListener((buttonView, checked) ->
                    billingManager.setDebugProOverride(checked));
        }

        billingManager.querySubscriptionProducts(this::renderSubscriptionProducts);
    }

    private void showBackupOptions() {
        new AlertDialog.Builder(this)
                .setTitle("Respaldos")
                .setItems(new String[]{"Exportar JSON", "Exportar CSV", "Importar JSON"},
                        (dialog, selected) -> {
                            if (selected == 0) {
                                createJsonDocument.launch("gym-core-backup.json");
                            } else if (selected == 1) {
                                createCsvDocument.launch("gym-core-entrenamientos.csv");
                            } else {
                                openJsonDocument.launch(new String[]{"application/json"});
                            }
                        })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void showBackupResult(BackupManager.Summary summary, Exception error) {
        if (isFinishing()) return;
        if (error != null) {
            new AlertDialog.Builder(this)
                    .setTitle("No se pudo completar el respaldo")
                    .setMessage(error.getMessage() == null
                            ? "Ocurrió un error al procesar el archivo." : error.getMessage())
                    .setPositiveButton("Aceptar", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Respaldo completado")
                .setMessage("Rutinas: " + summary.routines + "\nSesiones: " + summary.sessions)
                .setPositiveButton("Aceptar", null)
                .show();
    }

    private void renderSubscriptionProducts(BillingResult billingResult,
                                            List<ProductDetails> details) {
        if (isFinishing()) {
            return;
        }
        if (billingResult.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            tvBillingStatus.setText("No se pudieron cargar los planes de Google Play.");
            return;
        }
        products.clear();
        for (ProductDetails product : details) {
            products.put(product.getProductId(), product);
        }
        updatePlanButton(btnMonthly, "gymcore_pro_monthly", "Suscripción mensual");
        updatePlanButton(btnYearly, "gymcore_pro_yearly", "Suscripción anual");
        if (details.isEmpty()) {
            tvBillingStatus.setText("Los planes no están configurados en Google Play todavía.");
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
