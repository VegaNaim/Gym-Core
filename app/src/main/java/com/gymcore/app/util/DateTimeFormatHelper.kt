package com.gymcore.app.util

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import com.gymcore.app.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.function.LongConsumer

object DateTimeFormatHelper {

    @JvmStatic
    @JvmOverloads
    fun formatDateTime(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
        val safe = if (epochMillis > 0) epochMillis else System.currentTimeMillis()
        return SimpleDateFormat("d MMMM yyyy · HH:mm", locale).format(Date(safe))
    }

    @JvmStatic
    @JvmOverloads
    fun formatDateOnly(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
        val safe = if (epochMillis > 0) epochMillis else System.currentTimeMillis()
        return SimpleDateFormat("d MMMM yyyy", locale).format(Date(safe))
    }

    @JvmStatic
    @JvmOverloads
    fun formatTimeOnly(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
        val safe = if (epochMillis > 0) epochMillis else System.currentTimeMillis()
        return SimpleDateFormat("HH:mm", locale).format(Date(safe))
    }

    @JvmStatic
    fun mergeDayWithCurrentTime(dayEpochMillis: Long): Long {
        val now = Calendar.getInstance()
        val cal = Calendar.getInstance().apply {
            timeInMillis = dayEpochMillis
            set(Calendar.HOUR_OF_DAY, now.get(Calendar.HOUR_OF_DAY))
            set(Calendar.MINUTE, now.get(Calendar.MINUTE))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    @JvmStatic
    fun combineDayWithHourMinute(dayEpochMillis: Long, hourOfDay: Int, minute: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = dayEpochMillis
            set(Calendar.HOUR_OF_DAY, hourOfDay)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    @JvmStatic
    fun showDatePicker(context: Context, currentEpochMillis: Long, onDatePicked: LongConsumer) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = if (currentEpochMillis > 0) currentEpochMillis else System.currentTimeMillis()
        }
        DatePickerDialog(
            context,
            { _, year, month, dayOfMonth ->
                val updated = Calendar.getInstance().apply {
                    timeInMillis = cal.timeInMillis
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, dayOfMonth)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                onDatePicked.accept(updated.timeInMillis)
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    @JvmStatic
    fun showTimePicker(context: Context, currentEpochMillis: Long, onTimePicked: LongConsumer) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = if (currentEpochMillis > 0) currentEpochMillis else System.currentTimeMillis()
        }
        val themedContext = ContextThemeWrapper(context, R.style.ThemeOverlay_GymCore_DarkDialog)
        val dialog = TimePickerDialog(
            themedContext,
            { _, hourOfDay, minute ->
                val updated = Calendar.getInstance().apply {
                    timeInMillis = cal.timeInMillis
                    set(Calendar.HOUR_OF_DAY, hourOfDay)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                onTimePicked.accept(updated.timeInMillis)
            },
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            true
        )
        dialog.show()
        dialog.getButton(TimePickerDialog.BUTTON_POSITIVE)
            .setTextColor(ContextCompat.getColor(context, R.color.text_primary))
        dialog.getButton(TimePickerDialog.BUTTON_NEGATIVE)
            .setTextColor(ContextCompat.getColor(context, R.color.text_primary))
    }
}
