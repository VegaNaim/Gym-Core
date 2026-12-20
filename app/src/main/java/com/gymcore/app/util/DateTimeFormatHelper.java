package com.gymcore.app.util;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.view.ContextThemeWrapper;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.gymcore.app.R;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.function.LongConsumer;

public final class DateTimeFormatHelper {
    private DateTimeFormatHelper() {
    }

    @NonNull
    public static String formatDateTime(long epochMillis) {
        return formatDateTime(epochMillis, Locale.getDefault());
    }

    @NonNull
    public static String formatDateTime(long epochMillis, @NonNull Locale locale) {
        long safe = epochMillis > 0 ? epochMillis : System.currentTimeMillis();
        SimpleDateFormat fmt = new SimpleDateFormat("dd MMM yyyy · HH:mm", locale);
        return fmt.format(new Date(safe));
    }

    @NonNull
    public static String formatDateOnly(long epochMillis) {
        return formatDateOnly(epochMillis, Locale.getDefault());
    }

    @NonNull
    public static String formatDateOnly(long epochMillis, @NonNull Locale locale) {
        long safe = epochMillis > 0 ? epochMillis : System.currentTimeMillis();
        SimpleDateFormat fmt = new SimpleDateFormat("dd MMM yyyy", locale);
        return fmt.format(new Date(safe));
    }

    @NonNull
    public static String formatTimeOnly(long epochMillis) {
        return formatTimeOnly(epochMillis, Locale.getDefault());
    }

    @NonNull
    public static String formatTimeOnly(long epochMillis, @NonNull Locale locale) {
        long safe = epochMillis > 0 ? epochMillis : System.currentTimeMillis();
        SimpleDateFormat fmt = new SimpleDateFormat("HH:mm", locale);
        return fmt.format(new Date(safe));
    }

    public static long mergeDayWithCurrentTime(long dayEpochMillis) {
        Calendar now = Calendar.getInstance();
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(dayEpochMillis);
        cal.set(Calendar.HOUR_OF_DAY, now.get(Calendar.HOUR_OF_DAY));
        cal.set(Calendar.MINUTE, now.get(Calendar.MINUTE));
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    public static long combineDayWithHourMinute(long dayEpochMillis, int hourOfDay, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(dayEpochMillis);
        cal.set(Calendar.HOUR_OF_DAY, hourOfDay);
        cal.set(Calendar.MINUTE, minute);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    public static void showDatePicker(@NonNull Context context, long currentEpochMillis,
                                      @NonNull LongConsumer onDatePicked) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(currentEpochMillis > 0 ? currentEpochMillis : System.currentTimeMillis());
        new DatePickerDialog(
                context,
                (picker, year, month, dayOfMonth) -> {
                    Calendar updated = Calendar.getInstance();
                    updated.setTimeInMillis(cal.getTimeInMillis());
                    updated.set(Calendar.YEAR, year);
                    updated.set(Calendar.MONTH, month);
                    updated.set(Calendar.DAY_OF_MONTH, dayOfMonth);
                    updated.set(Calendar.SECOND, 0);
                    updated.set(Calendar.MILLISECOND, 0);
                    onDatePicked.accept(updated.getTimeInMillis());
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
        ).show();
    }

    public static void showTimePicker(@NonNull Context context, long currentEpochMillis,
                                      @NonNull LongConsumer onTimePicked) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(currentEpochMillis > 0 ? currentEpochMillis : System.currentTimeMillis());
        Context themedContext = new ContextThemeWrapper(
                context, R.style.ThemeOverlay_GymCore_DarkDialog);
        TimePickerDialog dialog = new TimePickerDialog(
                themedContext,
                (picker, hourOfDay, minute) -> {
                    Calendar updated = Calendar.getInstance();
                    updated.setTimeInMillis(cal.getTimeInMillis());
                    updated.set(Calendar.HOUR_OF_DAY, hourOfDay);
                    updated.set(Calendar.MINUTE, minute);
                    updated.set(Calendar.SECOND, 0);
                    updated.set(Calendar.MILLISECOND, 0);
                    onTimePicked.accept(updated.getTimeInMillis());
                },
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE),
                true
        );
        dialog.show();
        dialog.getButton(TimePickerDialog.BUTTON_POSITIVE).setTextColor(
                ContextCompat.getColor(context, R.color.text_primary));
        dialog.getButton(TimePickerDialog.BUTTON_NEGATIVE).setTextColor(
                ContextCompat.getColor(context, R.color.text_primary));
    }
}
