package com.gymcore.app.ui.workout;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.gymcore.app.R;
import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.util.CustomExerciseMuscleStore;
import com.gymcore.app.util.ExerciseMuscleResolver;
import com.gymcore.app.utils.UiHelper;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Reusable modal picker allowing the user to assign a normalized primary {@link MuscleGroup}
 * and optional secondary {@link MuscleGroup}s to any custom exercise.
 */
public final class CustomExerciseMusclePickerDialog {

    public interface Callback {
        void onAssigned(@NonNull MuscleGroup primary, @NonNull List<MuscleGroup> secondary);
    }

    private CustomExerciseMusclePickerDialog() {
    }

    public static void show(@NonNull Context context,
                            @NonNull String exerciseName,
                            @Nullable Callback callback) {
        ExerciseMuscleResolver.ResolvedMuscles existing =
                ExerciseMuscleResolver.resolve(context, exerciseName);

        final MuscleGroup[] selectedPrimary = {
                existing != null ? existing.primary : MuscleGroup.CHEST
        };
        final Set<MuscleGroup> selectedSecondary = EnumSet.noneOf(MuscleGroup.class);
        if (existing != null) {
            selectedSecondary.addAll(existing.secondary);
            selectedSecondary.remove(selectedPrimary[0]);
        }

        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 8));
        scroll.addView(root);

        TextView tvSubtitle = new TextView(context);
        tvSubtitle.setText(context.getString(R.string.custom_muscle_picker_subtitle, exerciseName));
        tvSubtitle.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        tvSubtitle.setTextSize(13f);
        tvSubtitle.setLineSpacing(0f, 1.15f);
        tvSubtitle.setPadding(0, 0, 0, dp(context, 12));
        root.addView(tvSubtitle);

        // Primary muscle section
        TextView lblPrimary = createSectionHeader(context,
                context.getString(R.string.custom_muscle_picker_primary_header));
        root.addView(lblPrimary);

        List<RadioButton> radioButtons = new ArrayList<>();
        List<CheckBox> checkBoxes = new ArrayList<>();
        MuscleGroup[] allGroups = MuscleGroup.values();

        LinearLayout primaryList = new LinearLayout(context);
        primaryList.setOrientation(LinearLayout.VERTICAL);
        primaryList.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        primaryList.setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6));
        root.addView(primaryList);

        // Secondary muscles section
        TextView lblSecondary = createSectionHeader(context,
                context.getString(R.string.custom_muscle_picker_secondary_header));
        lblSecondary.setPadding(0, dp(context, 14), 0, dp(context, 6));
        root.addView(lblSecondary);

        LinearLayout secondaryList = new LinearLayout(context);
        secondaryList.setOrientation(LinearLayout.VERTICAL);
        secondaryList.setBackground(ContextCompat.getDrawable(context, R.drawable.bg_input_rounded));
        secondaryList.setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6));
        root.addView(secondaryList);

        Runnable syncUi = () -> {
            for (int i = 0; i < allGroups.length; i++) {
                MuscleGroup g = allGroups[i];
                boolean isPrimary = (g == selectedPrimary[0]);
                radioButtons.get(i).setChecked(isPrimary);
                CheckBox cb = checkBoxes.get(i);
                cb.setEnabled(!isPrimary);
                cb.setAlpha(isPrimary ? 0.38f : 1f);
                if (isPrimary) {
                    selectedSecondary.remove(g);
                }
                cb.setChecked(!isPrimary && selectedSecondary.contains(g));
            }
        };

        for (MuscleGroup group : allGroups) {
            RadioButton rb = new RadioButton(context);
            rb.setText(group.labelRes);
            rb.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            rb.setTextSize(13.5f);
            rb.setMinHeight(dp(context, 38));
            rb.setGravity(Gravity.CENTER_VERTICAL);
            rb.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                selectedPrimary[0] = group;
                syncUi.run();
            });
            radioButtons.add(rb);
            primaryList.addView(rb);

            CheckBox cb = new CheckBox(context);
            cb.setText(group.labelRes);
            cb.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
            cb.setTextSize(13.5f);
            cb.setMinHeight(dp(context, 38));
            cb.setGravity(Gravity.CENTER_VERTICAL);
            cb.setOnClickListener(v -> {
                UiHelper.vibrateClick(context);
                if (cb.isChecked()) {
                    selectedSecondary.add(group);
                } else {
                    selectedSecondary.remove(group);
                }
            });
            checkBoxes.add(cb);
            secondaryList.addView(cb);
        }
        syncUi.run();

        new AlertDialog.Builder(context)
                .setTitle(R.string.custom_muscle_picker_title)
                .setView(scroll)
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(context))
                .setPositiveButton(R.string.common_save, (d, w) -> {
                    UiHelper.vibrateSuccess(context);
                    List<MuscleGroup> secList = new ArrayList<>(selectedSecondary);
                    CustomExerciseMuscleStore.save(
                            context, exerciseName, selectedPrimary[0], secList);
                    if (callback != null) {
                        callback.onAssigned(selectedPrimary[0], secList);
                    }
                })
                .show();
    }

    private static TextView createSectionHeader(@NonNull Context context, @NonNull String title) {
        TextView tv = new TextView(context);
        tv.setText(title);
        tv.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics));
        tv.setTextSize(12.5f);
        tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        tv.setPadding(0, 0, 0, dp(context, 6));
        return tv;
    }

    private static int dp(@NonNull Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
