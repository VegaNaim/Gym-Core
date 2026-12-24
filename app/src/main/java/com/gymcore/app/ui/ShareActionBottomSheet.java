package com.gymcore.app.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.data.local.AppDatabase;
import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.export.ReportExportManager;
import com.gymcore.app.models.AnalyticsData;
import com.gymcore.app.models.NutritionGoals;
import com.gymcore.app.share.ShareLinkCodec;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.LocaleHelper;
import com.gymcore.app.utils.UiHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ShareActionBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_TOKEN = "arg_token";
    private static final String ARG_ROUTINE_ID = "arg_routine_id";
    private static final String ARG_SUBTITLE = "arg_subtitle";
    private static final String ARG_HAS_GOALS = "arg_has_goals";
    private static final String ARG_GOAL_CAL = "arg_goal_cal";
    private static final String ARG_GOAL_PRO = "arg_goal_pro";
    private static final String ARG_GOAL_CARB = "arg_goal_carb";
    private static final String ARG_GOAL_FAT = "arg_goal_fat";
    private static final String ARG_VOLUMES_JSON = "arg_volumes_json";

    private static final ExecutorService EXPORT_EXECUTOR = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private ShareLinkCodec.SharePayload payload;
    private long routineId = -1L;
    @Nullable
    private NutritionGoals nutritionGoals;
    @Nullable
    private List<AnalyticsData.SessionVolume> sessionVolumes;

    private TextView tvBusyStatus;
    private MaterialButton btnShareLink;
    private MaterialButton btnCopyLink;
    private MaterialButton btnExportPdf;
    private MaterialButton btnDownloadPdf;
    private MaterialButton btnExportExcel;
    private MaterialButton btnDownloadExcel;

    public static ShareActionBottomSheet newInstance(
            @NonNull ShareLinkCodec.SharePayload payload,
            @NonNull String subtitle,
            @Nullable NutritionGoals goals,
            @Nullable List<AnalyticsData.SessionVolume> volumes
    ) {
        return newInstanceForRoutine(-1L, payload, subtitle, goals, volumes);
    }

    public static ShareActionBottomSheet newInstanceForRoutine(
            long routineId,
            @NonNull ShareLinkCodec.SharePayload payload,
            @NonNull String subtitle
    ) {
        return newInstanceForRoutine(routineId, payload, subtitle, null, null);
    }

    private static ShareActionBottomSheet newInstanceForRoutine(
            long routineId,
            @NonNull ShareLinkCodec.SharePayload payload,
            @NonNull String subtitle,
            @Nullable NutritionGoals goals,
            @Nullable List<AnalyticsData.SessionVolume> volumes
    ) {
        ShareActionBottomSheet sheet = new ShareActionBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_TOKEN, ShareLinkCodec.encodeToToken(payload));
        args.putLong(ARG_ROUTINE_ID, routineId);
        args.putString(ARG_SUBTITLE, subtitle);
        if (goals != null) {
            args.putBoolean(ARG_HAS_GOALS, true);
            args.putDouble(ARG_GOAL_CAL, goals.calories);
            args.putDouble(ARG_GOAL_PRO, goals.proteinGrams);
            args.putDouble(ARG_GOAL_CARB, goals.carbsGrams);
            args.putDouble(ARG_GOAL_FAT, goals.fatGrams);
        }
        if (volumes != null && !volumes.isEmpty()) {
            args.putString(ARG_VOLUMES_JSON, serializeVolumes(volumes));
        }
        sheet.setArguments(args);
        return sheet;
    }

    @Override
    public int getTheme() {
        return R.style.ThemeOverlay_GymCore_BottomSheetDialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottom_sheet_share_action, container, false);
    }

    @Override
    public void onStart() {
        super.onStart();
        View root = getView();
        View inner = root != null ? root.findViewById(R.id.layoutShareActionInner) : null;
        DialogInsetsHelper.configureBottomSheet(getDialog(), inner);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Context context = requireContext();
        HapticFeedbackHelper.enableGlobalTouchHaptics(view);

        Bundle args = getArguments();
        String token = args == null ? null : args.getString(ARG_TOKEN);
        routineId = args == null ? -1L : args.getLong(ARG_ROUTINE_ID, -1L);
        if (token == null || token.isEmpty()) {
            dismiss();
            return;
        }
        try {
            payload = ShareLinkCodec.decodeFromToken(token);
        } catch (IllegalArgumentException exception) {
            UiHelper.showToast(context, getString(R.string.share_error_export));
            dismiss();
            return;
        }

        if (args.getBoolean(ARG_HAS_GOALS, false)) {
            nutritionGoals = new NutritionGoals(
                    args.getDouble(ARG_GOAL_CAL, 2000),
                    args.getDouble(ARG_GOAL_PRO, 150),
                    args.getDouble(ARG_GOAL_CARB, 250),
                    args.getDouble(ARG_GOAL_FAT, 70)
            );
        }
        String volumesJson = args.getString(ARG_VOLUMES_JSON);
        if (volumesJson != null) {
            sessionVolumes = deserializeVolumes(volumesJson);
        }

        TextView tvSubtitle = view.findViewById(R.id.tvShareActionSubtitle);
        tvBusyStatus = view.findViewById(R.id.tvShareBusyStatus);
        btnShareLink = view.findViewById(R.id.btnShareInteractiveLink);
        btnCopyLink = view.findViewById(R.id.btnCopyInteractiveLink);
        btnExportPdf = view.findViewById(R.id.btnExportPdf);
        btnDownloadPdf = view.findViewById(R.id.btnDownloadPdf);
        btnExportExcel = view.findViewById(R.id.btnExportExcel);
        btnDownloadExcel = view.findViewById(R.id.btnDownloadExcel);

        tvSubtitle.setText(args.getString(ARG_SUBTITLE, ""));

        UiHelper.attachPressAnimation(btnShareLink, btnCopyLink,
                btnExportPdf, btnDownloadPdf, btnExportExcel, btnDownloadExcel);

        btnShareLink.setOnClickListener(v -> sendInteractiveLink());
        btnCopyLink.setOnClickListener(v -> copyInteractiveLink());
        btnExportPdf.setOnClickListener(v -> runExport(true, false));
        btnDownloadPdf.setOnClickListener(v -> runExport(true, true));
        btnExportExcel.setOnClickListener(v -> runExport(false, false));
        btnDownloadExcel.setOnClickListener(v -> runExport(false, true));
    }

    @NonNull
    private ShareLinkCodec.SharePayload resolveFreshPayload(@NonNull Context appContext) {
        if (routineId > 0L) {
            try {
                RoutineEntity fresh = AppDatabase.getInstance(appContext).routineDao().getById(routineId);
                if (fresh != null && !fresh.isDeleted) {
                    return ShareLinkCodec.SharePayload.fromRoutineEntity(fresh);
                }
            } catch (Exception ignored) {
            }
        }
        return payload;
    }

    private void sendInteractiveLink() {
        Context appContext = requireContext().getApplicationContext();
        boolean english = LocaleHelper.isEnglish(appContext);
        setBusy(true);
        EXPORT_EXECUTOR.execute(() -> {
            ShareLinkCodec.SharePayload freshPayload = resolveFreshPayload(appContext);
            String message = ShareLinkCodec.buildReadableShareMessage(freshPayload, english);
            mainHandler.post(() -> {
                if (!isAdded()) return;
                setBusy(false);
                Intent sendIntent = new Intent(Intent.ACTION_SEND);
                sendIntent.setType("text/plain");
                sendIntent.putExtra(Intent.EXTRA_SUBJECT, getString(R.string.share_sheet_title));
                sendIntent.putExtra(Intent.EXTRA_TEXT, message);
                startActivity(Intent.createChooser(sendIntent, getString(R.string.share_chooser_link)));
                dismiss();
            });
        });
    }

    private void copyInteractiveLink() {
        Context appContext = requireContext().getApplicationContext();
        setBusy(true);
        EXPORT_EXECUTOR.execute(() -> {
            ShareLinkCodec.SharePayload freshPayload = resolveFreshPayload(appContext);
            String webUrl = ShareLinkCodec.buildWebUrl(freshPayload);
            mainHandler.post(() -> {
                if (!isAdded()) return;
                setBusy(false);
                Context context = requireContext();
                ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Gym Core Share Link", webUrl));
                }
                UiHelper.vibrateSuccess(context);
                UiHelper.showToast(context, getString(R.string.share_link_copied_toast));
                dismiss();
            });
        });
    }

    private void runExport(boolean isPdf, boolean saveToDownloadsOnly) {
        Context appContext = requireContext().getApplicationContext();
        boolean english = LocaleHelper.isEnglish(appContext);
        setBusy(true);

        EXPORT_EXECUTOR.execute(() -> {
            try {
                ShareLinkCodec.SharePayload freshPayload = resolveFreshPayload(appContext);
                File file = isPdf
                        ? ReportExportManager.exportPayloadToPdf(
                                appContext, freshPayload, nutritionGoals, sessionVolumes, english,
                                com.gymcore.app.utils.ThemePreferences.isDarkActive(appContext))
                        : ReportExportManager.exportPayloadToXlsx(
                                appContext, freshPayload, nutritionGoals, sessionVolumes, english);
                String mime = isPdf ? ReportExportManager.MIME_PDF : ReportExportManager.MIME_XLSX;

                if (saveToDownloadsOnly) {
                    String savedName = ReportExportManager.saveFileToDownloads(appContext, file, mime);
                    mainHandler.post(() -> {
                        if (!isAdded()) return;
                        setBusy(false);
                        UiHelper.vibrateSuccess(requireContext());
                        UiHelper.showToast(requireContext(),
                                getString(R.string.share_saved_downloads_toast, savedName));
                        dismiss();
                    });
                } else {
                    mainHandler.post(() -> {
                        if (!isAdded()) return;
                        setBusy(false);
                        ReportExportManager.shareExportedFile(
                                requireContext(), file, mime,
                                getString(isPdf ? R.string.share_chooser_pdf : R.string.share_chooser_excel));
                        dismiss();
                    });
                }
            } catch (Exception exception) {
                mainHandler.post(() -> {
                    if (!isAdded()) return;
                    setBusy(false);
                    UiHelper.showToast(requireContext(), getString(R.string.share_error_export));
                });
            }
        });
    }

    private void setBusy(boolean busy) {
        tvBusyStatus.setVisibility(busy ? View.VISIBLE : View.GONE);
        btnShareLink.setEnabled(!busy);
        btnCopyLink.setEnabled(!busy);
        btnExportPdf.setEnabled(!busy);
        btnDownloadPdf.setEnabled(!busy);
        btnExportExcel.setEnabled(!busy);
        btnDownloadExcel.setEnabled(!busy);
    }

    private static String serializeVolumes(List<AnalyticsData.SessionVolume> volumes) {
        JSONArray array = new JSONArray();
        try {
            for (AnalyticsData.SessionVolume v : volumes) {
                JSONObject obj = new JSONObject();
                obj.put("d", v.date == null ? "" : v.date);
                obj.put("v", v.volumeKg);
                array.put(obj);
            }
        } catch (Exception ignored) {
        }
        return array.toString();
    }

    private static List<AnalyticsData.SessionVolume> deserializeVolumes(String raw) {
        List<AnalyticsData.SessionVolume> list = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) continue;
                AnalyticsData.SessionVolume item = new AnalyticsData.SessionVolume();
                item.date = obj.optString("d", "");
                item.volumeKg = obj.optDouble("v", 0.0);
                list.add(item);
            }
        } catch (Exception ignored) {
        }
        return list;
    }
}
