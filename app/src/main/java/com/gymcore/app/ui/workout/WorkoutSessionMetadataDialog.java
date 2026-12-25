package com.gymcore.app.ui.workout;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.gymcore.app.R;
import com.gymcore.app.data.local.RoutineCategory;
import com.gymcore.app.util.DateTimeFormatHelper;

/** Dialog to edit an active session's name, category and date/time (extracted from WorkoutActivity). */
public final class WorkoutSessionMetadataDialog {

    public interface Callback {
        void onSaved(@NonNull String name, @NonNull String categoryStorageValue, long startTimestamp);
    }

    private WorkoutSessionMetadataDialog() {
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    public static void show(@NonNull Activity activity, @NonNull String currentName,
                            @Nullable String currentCategory, long currentTimestamp,
                            @NonNull Callback callback) {
        ScrollView scroll = new ScrollView(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(activity, 20), dp(activity, 12), dp(activity, 20), dp(activity, 8));
        scroll.addView(root);

        final RoutineCategory[] selectedCat = {RoutineCategory.fromRaw(currentCategory)};
        final long[] pickedTs = {currentTimestamp > 0 ? currentTimestamp : System.currentTimeMillis()};

        TextView lblName = new TextView(activity);
        lblName.setText(R.string.common_name);
        lblName.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        lblName.setTextSize(12f);
        lblName.setPadding(0, 0, 0, dp(activity, 4));
        root.addView(lblName);

        EditText etName = new EditText(activity);
        etName.setSingleLine(true);
        etName.setText(currentName);
        etName.setSelection(etName.length());
        etName.setTextColor(ContextCompat.getColor(activity, R.color.text_primary));
        etName.setBackground(ContextCompat.getDrawable(activity, R.drawable.bg_input_rounded));
        etName.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        root.addView(etName, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView lblCat = new TextView(activity);
        lblCat.setText(R.string.routine_category_label);
        lblCat.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        lblCat.setTextSize(12f);
        lblCat.setPadding(0, dp(activity, 12), 0, dp(activity, 6));
        root.addView(lblCat);

        HorizontalScrollView catScroll = new HorizontalScrollView(activity);
        catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout catPills = new LinearLayout(activity);
        catPills.setOrientation(LinearLayout.HORIZONTAL);
        catScroll.addView(catPills);
        root.addView(catScroll);

        Runnable renderCats = new Runnable() {
            @Override
            public void run() {
                catPills.removeAllViews();
                for (RoutineCategory cat : RoutineCategory.selectableCategories()) {
                    MaterialButton pill = new MaterialButton(activity);
                    pill.setAllCaps(false);
                    pill.setText(cat.getLabelRes());
                    pill.setTextSize(12f);
                    pill.setSingleLine(true);
                    pill.setInsetTop(0);
                    pill.setInsetBottom(0);
                    pill.setMinWidth(0);
                    pill.setPadding(dp(activity, 10), 0, dp(activity, 10), 0);
                    pill.setCornerRadius(dp(activity, 10));
                    boolean active = selectedCat[0] == cat;
                    if (active) {
                        pill.setTypeface(pill.getTypeface(), Typeface.BOLD);
                        pill.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.pastel_blue));
                        pill.setTextColor(ContextCompat.getColor(activity, R.color.bg_dark));
                        pill.setStrokeWidth(0);
                    } else {
                        pill.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
                        pill.setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text));
                        pill.setStrokeColorResource(R.color.btn_secondary_stroke);
                        pill.setStrokeWidth(dp(activity, 1));
                    }
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 32));
                    lp.setMargins(0, 0, dp(activity, 6), 0);
                    pill.setLayoutParams(lp);
                    pill.setOnClickListener(v -> {
                        selectedCat[0] = (selectedCat[0] == cat) ? RoutineCategory.NONE : cat;
                        this.run();
                    });
                    catPills.addView(pill);
                }
            }
        };
        renderCats.run();

        TextView lblDate = new TextView(activity);
        lblDate.setText(R.string.datetime_label);
        lblDate.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary));
        lblDate.setTextSize(12f);
        lblDate.setPadding(0, dp(activity, 12), 0, dp(activity, 6));
        root.addView(lblDate);

        LinearLayout dtRow = new LinearLayout(activity);
        dtRow.setOrientation(LinearLayout.HORIZONTAL);
        MaterialButton btnDate = new MaterialButton(activity);
        btnDate.setAllCaps(false);
        btnDate.setText(DateTimeFormatHelper.formatDateOnly(pickedTs[0]));
        btnDate.setTextSize(12.5f);
        btnDate.setInsetTop(0);
        btnDate.setInsetBottom(0);
        btnDate.setCornerRadius(dp(activity, 10));
        btnDate.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnDate.setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text));
        btnDate.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnDate.setStrokeWidth(dp(activity, 1));
        LinearLayout.LayoutParams dpL = new LinearLayout.LayoutParams(0, dp(activity, 36), 1.3f);
        dpL.setMargins(0, 0, dp(activity, 6), 0);
        btnDate.setLayoutParams(dpL);

        MaterialButton btnTime = new MaterialButton(activity);
        btnTime.setAllCaps(false);
        btnTime.setText(DateTimeFormatHelper.formatTimeOnly(pickedTs[0]));
        btnTime.setTextSize(12.5f);
        btnTime.setInsetTop(0);
        btnTime.setInsetBottom(0);
        btnTime.setCornerRadius(dp(activity, 10));
        btnTime.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.btn_secondary_bg));
        btnTime.setTextColor(ContextCompat.getColor(activity, R.color.btn_secondary_text));
        btnTime.setStrokeColorResource(R.color.btn_secondary_stroke);
        btnTime.setStrokeWidth(dp(activity, 1));
        btnTime.setLayoutParams(new LinearLayout.LayoutParams(0, dp(activity, 36), 0.8f));

        btnDate.setOnClickListener(v -> DateTimeFormatHelper.showDatePicker(
                activity, pickedTs[0], updated -> {
                    pickedTs[0] = updated;
                    btnDate.setText(DateTimeFormatHelper.formatDateOnly(updated));
                }));
        btnTime.setOnClickListener(v -> DateTimeFormatHelper.showTimePicker(
                activity, pickedTs[0], updated -> {
                    pickedTs[0] = updated;
                    btnTime.setText(DateTimeFormatHelper.formatTimeOnly(updated));
                }));

        dtRow.addView(btnDate);
        dtRow.addView(btnTime);
        root.addView(dtRow);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.dialog_edit_session_title)
                .setView(scroll)
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_save, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String updatedName = etName.getText().toString().trim();
                    if (updatedName.isEmpty()) {
                        etName.setError(activity.getString(R.string.error_enter_name));
                        return;
                    }
                    callback.onSaved(updatedName, selectedCat[0].getStorageValue(), pickedTs[0]);
                    dialog.dismiss();
                }));
        dialog.show();
    }}
