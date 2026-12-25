package com.gymcore.app.ui.analytics;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.UiHelper;

import java.util.ArrayList;

/**
 * Interactive bottom sheet displaying the complete ordered breakdown of the last-7-days
 * deterministic weekly summary (compared variables + exact missing data variables).
 */
public class WeeklySummaryDetailBottomSheet extends BottomSheetDialogFragment {

    private static final String ARG_TITLE = "arg_title";
    private static final String ARG_SUBTITLE = "arg_subtitle";
    private static final String ARG_EMPTY_INSIGHTS = "arg_empty_insights";
    private static final String ARG_SESSIONS = "arg_sessions";
    private static final String ARG_WEIGHT = "arg_weight";
    private static final String ARG_INSIGHT_TEXTS = "arg_insight_texts";
    private static final String ARG_INSIGHT_COLORS = "arg_insight_colors";
    private static final String ARG_MISSING_ITEMS = "arg_missing_items";

    public static WeeklySummaryDetailBottomSheet newInstance(
            @NonNull String sessionsSummary,
            @NonNull String weightSummary,
            @NonNull ArrayList<String> insightTexts,
            @NonNull int[] insightColorRes,
            @NonNull ArrayList<String> missingItems) {
        return newInstance("", "", "", sessionsSummary, weightSummary, insightTexts, insightColorRes, missingItems);
    }

    public static WeeklySummaryDetailBottomSheet newInstance(
            @NonNull String title,
            @NonNull String subtitle,
            @NonNull String emptyInsightsText,
            @NonNull String sessionsSummary,
            @NonNull String weightSummary,
            @NonNull ArrayList<String> insightTexts,
            @NonNull int[] insightColorRes,
            @NonNull ArrayList<String> missingItems) {
        WeeklySummaryDetailBottomSheet sheet = new WeeklySummaryDetailBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_TITLE, title);
        args.putString(ARG_SUBTITLE, subtitle);
        args.putString(ARG_EMPTY_INSIGHTS, emptyInsightsText);
        args.putString(ARG_SESSIONS, sessionsSummary);
        args.putString(ARG_WEIGHT, weightSummary);
        args.putStringArrayList(ARG_INSIGHT_TEXTS, insightTexts);
        args.putIntArray(ARG_INSIGHT_COLORS, insightColorRes);
        args.putStringArrayList(ARG_MISSING_ITEMS, missingItems);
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
        return inflater.inflate(R.layout.bottom_sheet_weekly_summary_detail, container, false);
    }

    @Override
    public void onStart() {
        super.onStart();
        View root = getView();
        View inner = root != null ? root.findViewById(R.id.layoutWeeklyDetailInner) : null;
        DialogInsetsHelper.configureBottomSheet(getDialog(), inner);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Context context = requireContext();
        Bundle args = getArguments();

        String title = args != null ? args.getString(ARG_TITLE, "") : "";
        String subtitle = args != null ? args.getString(ARG_SUBTITLE, "") : "";
        String emptyInsightsText = args != null ? args.getString(ARG_EMPTY_INSIGHTS, "") : "";
        String sessions = args != null ? args.getString(ARG_SESSIONS, "") : "";
        String weight = args != null ? args.getString(ARG_WEIGHT, "") : "";
        ArrayList<String> insightTexts = args != null
                ? args.getStringArrayList(ARG_INSIGHT_TEXTS) : null;
        int[] insightColors = args != null ? args.getIntArray(ARG_INSIGHT_COLORS) : null;
        ArrayList<String> missingItems = args != null
                ? args.getStringArrayList(ARG_MISSING_ITEMS) : null;

        TextView tvTitle = view.findViewById(R.id.tvWeeklyDetailTitle);
        TextView tvSubtitle = view.findViewById(R.id.tvWeeklyDetailSubtitle);
        TextView tvSessions = view.findViewById(R.id.tvWeeklyDetailSessions);
        TextView tvWeight = view.findViewById(R.id.tvWeeklyDetailWeight);
        LinearLayout layoutInsights = view.findViewById(R.id.layoutWeeklyDetailInsights);
        LinearLayout layoutMissing = view.findViewById(R.id.layoutWeeklyDetailMissing);
        MaterialButton btnClose = view.findViewById(R.id.btnCloseWeeklyDetail);

        if (tvTitle != null && !title.isEmpty()) {
            tvTitle.setText(title);
        }
        if (tvSubtitle != null && !subtitle.isEmpty()) {
            tvSubtitle.setText(subtitle);
        }
        tvSessions.setText(sessions);
        tvWeight.setText(weight);

        layoutInsights.removeAllViews();
        if (insightTexts == null || insightTexts.isEmpty()) {
            String fallbackText = emptyInsightsText.isEmpty()
                    ? getString(R.string.weekly_summary_detail_no_comparisons)
                    : emptyInsightsText;
            layoutInsights.addView(createDetailRow(
                    context,
                    fallbackText,
                    R.color.text_muted,
                    false));
        } else {
            for (int i = 0; i < insightTexts.size(); i++) {
                int colorRes = (insightColors != null && i < insightColors.length)
                        ? insightColors[i] : R.color.text_primary;
                layoutInsights.addView(createDetailRow(
                        context, insightTexts.get(i), colorRes, true));
            }
        }

        layoutMissing.removeAllViews();
        if (missingItems == null || missingItems.isEmpty()) {
            layoutMissing.addView(createDetailRow(
                    context,
                    getString(R.string.weekly_summary_detail_all_complete),
                    R.color.positive_gain,
                    false));
        } else {
            for (String missing : missingItems) {
                layoutMissing.addView(createDetailRow(
                        context, missing, R.color.text_secondary, true));
            }
        }

        UiHelper.attachPressAnimation(btnClose);
        btnClose.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            dismiss();
        });
        HapticFeedbackHelper.enableGlobalTouchHaptics(view);
    }

    private TextView createDetailRow(@NonNull Context context, @NonNull String text,
                                     int colorRes, boolean withBullet) {
        TextView tv = new TextView(context);
        tv.setText(withBullet ? ("•  " + text) : text);
        tv.setTextColor(ContextCompat.getColor(context, colorRes));
        tv.setTextSize(13f);
        tv.setLineSpacing(0f, 1.15f);
        tv.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        int padH = dp(12);
        int padV = dp(10);
        tv.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(8));
        tv.setLayoutParams(lp);
        return tv;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
