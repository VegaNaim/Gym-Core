package com.gymcore.app.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.utils.DialogInsetsHelper;
import com.gymcore.app.utils.HapticFeedbackHelper;
import com.gymcore.app.utils.UiHelper;

/**
 * 4-step ShotLab-style swipeable quick guide shown once on first app launch
 * and reopenable anytime from the discreet help button in Entrenar.
 */
public class QuickGuideBottomSheet extends BottomSheetDialogFragment {

    private static final String PREFS_NAME = "gymcore_quick_guide_prefs";
    private static final String KEY_HAS_SEEN = "has_seen_quick_guide_v1";

    private static final int[] STEP_TITLE_RES = {
            R.string.quick_guide_step1_title,
            R.string.quick_guide_step2_title,
            R.string.quick_guide_step3_title,
            R.string.quick_guide_step4_title
    };

    private static final int[] STEP_DESC_RES = {
            R.string.quick_guide_step1_desc,
            R.string.quick_guide_step2_desc,
            R.string.quick_guide_step3_desc,
            R.string.quick_guide_step4_desc
    };

    private static final int[] STEP_BADGE_RES = {
            R.string.quick_guide_badge_1,
            R.string.quick_guide_badge_2,
            R.string.quick_guide_badge_3,
            R.string.quick_guide_badge_4
    };

    public static QuickGuideBottomSheet newInstance() {
        return new QuickGuideBottomSheet();
    }

    public static boolean shouldShowFirstTime(@NonNull Context context) {
        return !context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_HAS_SEEN, false);
    }

    public static void markSeen(@NonNull Context context) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_HAS_SEEN, true)
                .apply();
    }

    @Override
    public int getTheme() {
        return R.style.ThemeOverlay_GymCore_BottomSheetDialog;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        dialog.setOnShowListener(d -> DialogInsetsHelper.configureBottomSheet(dialog, getView()));
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        Context context = requireContext();
        markSeen(context);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_bottom_sheet_rounded));
        root.setPadding(dp(20), dp(12), dp(20), dp(22));

        // Drag handle
        View handle = new View(context);
        handle.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_drag_handle));
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(40), dp(4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.setMargins(0, 0, 0, dp(16));
        handle.setLayoutParams(handleLp);
        root.addView(handle);

        TextView tvHeader = new TextView(context);
        tvHeader.setText(R.string.quick_guide_title);
        tvHeader.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        tvHeader.setTextSize(19f);
        tvHeader.setTypeface(tvHeader.getTypeface(), Typeface.BOLD);
        tvHeader.setGravity(Gravity.CENTER);
        root.addView(tvHeader);

        ViewPager2 pager = new ViewPager2(context);
        LinearLayout.LayoutParams pagerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(210));
        pagerLp.setMargins(0, dp(12), 0, dp(12));
        pager.setLayoutParams(pagerLp);
        pager.setAdapter(new GuidePagerAdapter());
        root.addView(pager);

        // Dots indicator
        LinearLayout dotsRow = new LinearLayout(context);
        dotsRow.setOrientation(LinearLayout.HORIZONTAL);
        dotsRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dotsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dotsLp.setMargins(0, 0, 0, dp(16));
        dotsRow.setLayoutParams(dotsLp);

        final View[] dots = new View[STEP_TITLE_RES.length];
        for (int i = 0; i < dots.length; i++) {
            View dot = new View(context);
            dot.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_drag_handle));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(20), dp(5));
            dlp.setMargins(dp(3), 0, dp(3), 0);
            dot.setLayoutParams(dlp);
            dots[i] = dot;
            dotsRow.addView(dot);
        }
        root.addView(dotsRow);

        // Actions row
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);

        MaterialButton btnSkip = new MaterialButton(context, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        btnSkip.setAllCaps(false);
        btnSkip.setText(R.string.quick_guide_skip);
        btnSkip.setTextSize(13.5f);
        btnSkip.setCornerRadius(dp(14));
        btnSkip.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text));
        btnSkip.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnSkip.setStrokeWidth(dp(1));
        LinearLayout.LayoutParams skipLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        skipLp.setMargins(0, 0, dp(6), 0);
        btnSkip.setLayoutParams(skipLp);

        MaterialButton btnNext = new MaterialButton(context);
        btnNext.setAllCaps(false);
        btnNext.setText(R.string.quick_guide_next);
        btnNext.setTextSize(14f);
        btnNext.setTypeface(btnNext.getTypeface(), Typeface.BOLD);
        btnNext.setCornerRadius(dp(14));
        btnNext.setBackgroundTintList(ContextCompat.getColorStateList(context, R.color.pastel_blue));
        btnNext.setTextColor(ContextCompat.getColor(context, R.color.bg_dark));
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(0, dp(48), 1.35f);
        nextLp.setMargins(dp(6), 0, 0, 0);
        btnNext.setLayoutParams(nextLp);

        Runnable syncIndicator = () -> {
            int pos = pager.getCurrentItem();
            for (int i = 0; i < dots.length; i++) {
                boolean active = i == pos;
                dots[i].setAlpha(active ? 1f : 0.3f);
                dots[i].setBackgroundTintList(ContextCompat.getColorStateList(context,
                        active ? R.color.accent_workout : R.color.text_muted));
            }
            btnNext.setText(pos == dots.length - 1
                    ? R.string.quick_guide_done : R.string.quick_guide_next);
        };

        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                HapticFeedbackHelper.chipSelected(context);
                syncIndicator.run();
            }
        });
        syncIndicator.run();

        btnSkip.setOnClickListener(v -> {
            UiHelper.vibrateClick(context);
            dismiss();
        });
        btnNext.setOnClickListener(v -> {
            int current = pager.getCurrentItem();
            if (current < dots.length - 1) {
                HapticFeedbackHelper.chipSelected(context);
                pager.setCurrentItem(current + 1, true);
            } else {
                HapticFeedbackHelper.primaryAction(context);
                dismiss();
            }
        });

        actions.addView(btnSkip);
        actions.addView(btnNext);
        root.addView(actions);
        return root;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class GuidePagerAdapter extends RecyclerView.Adapter<GuidePagerAdapter.SlideVH> {

        @NonNull
        @Override
        public SlideVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setPadding(dp(18), dp(18), dp(18), dp(18));
            card.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            TextView badge = new TextView(ctx);
            badge.setTextSize(12.5f);
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setFontFeatureSettings("tnum");
            badge.setTextColor(ContextCompat.getColor(ctx, R.color.accent_workout));
            badge.setGravity(Gravity.CENTER);
            badge.setPadding(0, 0, 0, dp(10));

            TextView title = new TextView(ctx);
            title.setTextSize(17.5f);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
            title.setGravity(Gravity.CENTER);
            title.setPadding(0, 0, 0, dp(10));

            TextView desc = new TextView(ctx);
            desc.setTextSize(13.5f);
            desc.setLineSpacing(0f, 1.18f);
            desc.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
            desc.setGravity(Gravity.CENTER);

            card.addView(badge);
            card.addView(title);
            card.addView(desc);
            return new SlideVH(card, badge, title, desc);
        }

        @Override
        public void onBindViewHolder(@NonNull SlideVH holder, int position) {
            holder.badge.setText(STEP_BADGE_RES[position]);
            holder.title.setText(STEP_TITLE_RES[position]);
            holder.desc.setText(STEP_DESC_RES[position]);
        }

        @Override
        public int getItemCount() {
            return STEP_TITLE_RES.length;
        }

        final class SlideVH extends RecyclerView.ViewHolder {
            final TextView badge;
            final TextView title;
            final TextView desc;

            SlideVH(@NonNull View itemView, @NonNull TextView badge,
                    @NonNull TextView title, @NonNull TextView desc) {
                super(itemView);
                this.badge = badge;
                this.title = title;
                this.desc = desc;
            }
        }
    }
}
