package com.gymcore.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.gymcore.app.BuildConfig;
import com.gymcore.app.R;
import com.gymcore.app.nutrition.GeminiNanoDiagnosticProbe;

import java.util.Locale;

/**
 * Debug-only diagnostic dialog displaying exact ML Kit GenAI Prompt API {@code checkStatus()}
 * results, AICore installation details, guarded model download with consent/progress, and a
 * foreground test inference button. Never accessible in release builds.
 */
public final class GeminiNanoDiagnosticDialog {

    private static final String TAG = "GeminiNanoDiagDialog";
    private static final String AICORE_PACKAGE = "com.google.android.aicore";
    private static final int FEATURE_STATUS_UNAVAILABLE = 0;
    private static final int FEATURE_STATUS_DOWNLOADABLE = 1;
    private static final int FEATURE_STATUS_DOWNLOADING = 2;
    private static final int FEATURE_STATUS_AVAILABLE = 3;

    private GeminiNanoDiagnosticDialog() {
    }

    public static void show(@NonNull Context context) {
        if (!BuildConfig.DEBUG) {
            return;
        }

        Handler mainHandler = new Handler(Looper.getMainLooper());
        float density = context.getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * density);
        int gap = Math.round(8 * density);

        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView tvSummary = new TextView(context);
        tvSummary.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvSummary.setTextSize(13f);
        tvSummary.setTypeface(Typeface.MONOSPACE);
        tvSummary.setTextIsSelectable(true);
        root.addView(tvSummary);

        ProgressBar progressBar = new ProgressBar(context, null,
                android.R.attr.progressBarStyleHorizontal);
        progressBar.setIndeterminate(true);
        progressBar.setVisibility(View.VISIBLE);
        LinearLayout.LayoutParams progLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        progLp.topMargin = gap;
        root.addView(progressBar, progLp);

        TextView tvActionOutput = new TextView(context);
        tvActionOutput.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvActionOutput.setTextSize(12.5f);
        tvActionOutput.setTypeface(Typeface.MONOSPACE);
        tvActionOutput.setTextIsSelectable(true);
        tvActionOutput.setVisibility(View.GONE);
        LinearLayout.LayoutParams outLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        outLp.topMargin = gap;
        root.addView(tvActionOutput, outLp);

        MaterialButton btnRefresh = createActionButton(context,
                context.getString(R.string.debug_nano_recheck), gap);
        MaterialButton btnDownload = createActionButton(context,
                context.getString(R.string.debug_nano_download), gap);
        MaterialButton btnTestInference = createActionButton(context,
                context.getString(R.string.debug_nano_test_inference), gap);
        btnDownload.setVisibility(View.GONE);
        btnTestInference.setVisibility(View.GONE);
        root.addView(btnRefresh);
        root.addView(btnDownload);
        root.addView(btnTestInference);

        final boolean[] dismissed = {false};
        final Object[] probeHolder = {null};
        final long[] totalExpectedBytes = {0L};

        String baseDeviceInfo = buildDeviceHeader(context);
        tvSummary.setText(baseDeviceInfo + "\ncheckStatus(): ejecutando...");

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.debug_nano_dialog_title)
                .setView(scroll)
                .setPositiveButton(R.string.common_ok, null)
                .create();

        dialog.setOnDismissListener(d -> {
            dismissed[0] = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && probeHolder[0] != null) {
                try {
                    ((GeminiNanoDiagnosticProbe) probeHolder[0]).cancelAndClose();
                } catch (Exception e) {
                    Log.w(TAG, "Error closing diagnostic probe on dismiss", e);
                } catch (LinkageError e) {
                    Log.w(TAG, "LinkageError closing diagnostic probe on dismiss", e);
                }
                probeHolder[0] = null;
            }
        });

        Runnable runStatusCheck = () -> {
            if (dismissed[0]) {
                return;
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                progressBar.setVisibility(View.GONE);
                btnDownload.setVisibility(View.GONE);
                btnTestInference.setVisibility(View.GONE);
                tvSummary.setText(baseDeviceInfo
                        + "\n\ncheckStatus(): UNAVAILABLE (API < 26)\n"
                        + "Motivo: ML Kit GenAI Prompt API requiere Android 8.0 (API 26+).\n"
                        + "Respaldo activo: LabelingEngine (ML Kit + HSV).");
                return;
            }

            progressBar.setIndeterminate(true);
            progressBar.setVisibility(View.VISIBLE);
            btnRefresh.setEnabled(false);
            btnDownload.setVisibility(View.GONE);
            btnTestInference.setVisibility(View.GONE);
            tvSummary.setText(baseDeviceInfo + "\n\ncheckStatus(): consultando AICore...");

            try {
                if (probeHolder[0] == null) {
                    probeHolder[0] = new GeminiNanoDiagnosticProbe();
                }
                GeminiNanoDiagnosticProbe probe = (GeminiNanoDiagnosticProbe) probeHolder[0];
                probe.checkStatus(snapshot -> mainHandler.post(() -> {
                    if (dismissed[0]) {
                        return;
                    }
                    progressBar.setVisibility(View.GONE);
                    btnRefresh.setEnabled(true);

                    StringBuilder sb = new StringBuilder(baseDeviceInfo);
                    sb.append("\n\ncheckStatus(): ")
                            .append(snapshot.statusName)
                            .append(" (code=").append(snapshot.rawStatusCode).append(")");
                    if (snapshot.baseModelName != null) {
                        sb.append("\nbaseModelName: ").append(snapshot.baseModelName);
                    }
                    if (snapshot.tokenLimit != null) {
                        sb.append("\ntokenLimit: ").append(snapshot.tokenLimit);
                    }
                    if (snapshot.errorSummary != null) {
                        sb.append("\nerror: ").append(snapshot.errorSummary);
                    }
                    if (snapshot.rawStatusCode == FEATURE_STATUS_UNAVAILABLE) {
                        sb.append("\n\nNota: UNAVAILABLE ocurre si el dispositivo no soporta Gemini Nano, "
                                + "AICore no está listo o el bootloader está desbloqueado.");
                    } else if (snapshot.rawStatusCode == FEATURE_STATUS_DOWNLOADING) {
                        sb.append("\n\nNota: AICore ya está descargando el modelo en segundo plano.");
                    }
                    tvSummary.setText(sb.toString());

                    btnDownload.setVisibility(
                            snapshot.rawStatusCode == FEATURE_STATUS_DOWNLOADABLE
                                    ? View.VISIBLE : View.GONE);
                    btnTestInference.setVisibility(
                            snapshot.rawStatusCode == FEATURE_STATUS_AVAILABLE
                                    ? View.VISIBLE : View.GONE);
                }));
            } catch (Exception e) {
                Log.e(TAG, "Failed invoking GeminiNanoDiagnosticProbe.checkStatus()", e);
                progressBar.setVisibility(View.GONE);
                btnRefresh.setEnabled(true);
                tvSummary.setText(baseDeviceInfo + "\n\nException: " + e.getMessage());
            } catch (LinkageError e) {
                Log.e(TAG, "LinkageError loading GeminiNanoDiagnosticProbe", e);
                progressBar.setVisibility(View.GONE);
                btnRefresh.setEnabled(true);
                tvSummary.setText(baseDeviceInfo
                        + "\n\nLinkageError: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        };

        btnRefresh.setOnClickListener(v -> runStatusCheck.run());

        btnDownload.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || probeHolder[0] == null) {
                return;
            }
            new AlertDialog.Builder(context)
                    .setTitle(R.string.debug_nano_download_confirm_title)
                    .setMessage(R.string.debug_nano_download_confirm_msg)
                    .setNegativeButton(R.string.common_cancel, null)
                    .setPositiveButton(R.string.debug_nano_download, (d, which) -> {
                        if (dismissed[0] || probeHolder[0] == null) {
                            return;
                        }
                        btnRefresh.setEnabled(false);
                        btnDownload.setEnabled(false);
                        progressBar.setVisibility(View.VISIBLE);
                        progressBar.setIndeterminate(true);
                        tvActionOutput.setVisibility(View.VISIBLE);
                        tvActionOutput.setText("Iniciando descarga de Gemini Nano...");

                        try {
                            GeminiNanoDiagnosticProbe probe =
                                    (GeminiNanoDiagnosticProbe) probeHolder[0];
                            probe.downloadModel(new GeminiNanoDiagnosticProbe.DownloadProgressListener() {
                                @Override
                                public void onStarted(long bytesToDownload) {
                                    totalExpectedBytes[0] = bytesToDownload;
                                    mainHandler.post(() -> {
                                        if (dismissed[0]) return;
                                        if (bytesToDownload > 0) {
                                            progressBar.setIndeterminate(false);
                                            progressBar.setMax(100);
                                            progressBar.setProgress(0);
                                        }
                                        tvActionOutput.setText(String.format(Locale.US,
                                                "Descargando... total: %.1f MB",
                                                bytesToDownload / (1024.0 * 1024.0)));
                                    });
                                }

                                @Override
                                public void onProgress(long totalBytesDownloaded) {
                                    mainHandler.post(() -> {
                                        if (dismissed[0]) return;
                                        long total = totalExpectedBytes[0];
                                        if (total > 0) {
                                            int pct = (int) Math.min(100L,
                                                    (totalBytesDownloaded * 100L) / total);
                                            progressBar.setIndeterminate(false);
                                            progressBar.setMax(100);
                                            progressBar.setProgress(pct);
                                            tvActionOutput.setText(String.format(Locale.US,
                                                    "Descargando: %d%% (%.1f / %.1f MB)",
                                                    pct,
                                                    totalBytesDownloaded / (1024.0 * 1024.0),
                                                    total / (1024.0 * 1024.0)));
                                        } else {
                                            tvActionOutput.setText(String.format(Locale.US,
                                                    "Descargados: %.1f MB",
                                                    totalBytesDownloaded / (1024.0 * 1024.0)));
                                        }
                                    });
                                }

                                @Override
                                public void onCompleted() {
                                    mainHandler.post(() -> {
                                        if (dismissed[0]) return;
                                        progressBar.setVisibility(View.GONE);
                                        btnRefresh.setEnabled(true);
                                        btnDownload.setEnabled(true);
                                        tvActionOutput.setText("Descarga completada. Volviendo a verificar estado...");
                                        runStatusCheck.run();
                                    });
                                }

                                @Override
                                public void onFailed(@NonNull String errorMessage) {
                                    mainHandler.post(() -> {
                                        if (dismissed[0]) return;
                                        progressBar.setVisibility(View.GONE);
                                        btnRefresh.setEnabled(true);
                                        btnDownload.setEnabled(true);
                                        tvActionOutput.setText("Error en descarga:\n" + errorMessage);
                                    });
                                }
                            });
                        } catch (Exception e) {
                            Log.e(TAG, "Exception starting download", e);
                            progressBar.setVisibility(View.GONE);
                            btnRefresh.setEnabled(true);
                            btnDownload.setEnabled(true);
                            tvActionOutput.setText("Exception: " + e.getMessage());
                        } catch (LinkageError e) {
                            Log.e(TAG, "LinkageError starting download", e);
                            progressBar.setVisibility(View.GONE);
                            btnRefresh.setEnabled(true);
                            btnDownload.setEnabled(true);
                            tvActionOutput.setText("LinkageError: " + e.getMessage());
                        }
                    })
                    .show();
        });

        btnTestInference.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || probeHolder[0] == null) {
                return;
            }
            btnRefresh.setEnabled(false);
            btnTestInference.setEnabled(false);
            progressBar.setIndeterminate(true);
            progressBar.setVisibility(View.VISIBLE);
            tvActionOutput.setVisibility(View.VISIBLE);
            tvActionOutput.setText("Ejecutando inferencia local de prueba...");

            try {
                GeminiNanoDiagnosticProbe probe = (GeminiNanoDiagnosticProbe) probeHolder[0];
                probe.runTestInference(new GeminiNanoDiagnosticProbe.InferenceListener() {
                    @Override
                    public void onSuccess(@NonNull String outputText, long latencyMs) {
                        mainHandler.post(() -> {
                            if (dismissed[0]) return;
                            progressBar.setVisibility(View.GONE);
                            btnRefresh.setEnabled(true);
                            btnTestInference.setEnabled(true);
                            tvActionOutput.setText("Inferencia OK (" + latencyMs + " ms):\n" + outputText);
                        });
                    }

                    @Override
                    public void onFailure(@NonNull String errorMessage) {
                        mainHandler.post(() -> {
                            if (dismissed[0]) return;
                            progressBar.setVisibility(View.GONE);
                            btnRefresh.setEnabled(true);
                            btnTestInference.setEnabled(true);
                            tvActionOutput.setText("Error de inferencia:\n" + errorMessage);
                        });
                    }
                });
            } catch (Exception e) {
                Log.e(TAG, "Exception running test inference", e);
                progressBar.setVisibility(View.GONE);
                btnRefresh.setEnabled(true);
                btnTestInference.setEnabled(true);
                tvActionOutput.setText("Exception: " + e.getMessage());
            } catch (LinkageError e) {
                Log.e(TAG, "LinkageError running test inference", e);
                progressBar.setVisibility(View.GONE);
                btnRefresh.setEnabled(true);
                btnTestInference.setEnabled(true);
                tvActionOutput.setText("LinkageError: " + e.getMessage());
            }
        });

        dialog.show();
        runStatusCheck.run();
    }

    @NonNull
    private static MaterialButton createActionButton(@NonNull Context context,
                                                     @NonNull String label, int topMarginPx) {
        MaterialButton btn = new MaterialButton(context);
        btn.setAllCaps(false);
        btn.setText(label);
        btn.setTextSize(13f);
        btn.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.btn_secondary_bg));
        btn.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
        btn.setStrokeColorResource(R.color.btn_secondary_stroke);
        btn.setStrokeWidth(Math.round(context.getResources().getDisplayMetrics().density));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMarginPx;
        btn.setLayoutParams(lp);
        return btn;
    }

    @NonNull
    private static String buildDeviceHeader(@NonNull Context context) {
        String aicoreInfo = inspectAiCorePackage(context);
        return "Dispositivo: " + Build.MANUFACTURER + " " + Build.MODEL
                + "\nAndroid: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"
                + "\nAICore: " + aicoreInfo
                + "\nPrompt API: com.google.mlkit:genai-prompt:1.0.0";
    }

    @NonNull
    private static String inspectAiCorePackage(@NonNull Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(AICORE_PACKAGE, 0);
            long versionCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? info.getLongVersionCode()
                    : info.versionCode;
            return "Instalado (v" + info.versionName + ", code=" + versionCode + ")";
        } catch (PackageManager.NameNotFoundException e) {
            return "No instalado (" + AICORE_PACKAGE + ")";
        } catch (Exception e) {
            Log.w(TAG, "Unable to query AICore package info", e);
            return "No verificable (" + e.getClass().getSimpleName() + ")";
        }
    }
}
