package com.gymcore.app.util

import android.content.Context
import com.gymcore.app.ui.components.DatePickerAccent
import com.gymcore.app.ui.components.GymDatePickerDialog
import com.gymcore.app.ui.components.GymTimePickerDialog
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.function.LongConsumer

object DateTimeFormatHelper {

    private val EN_MONTHS = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )
    private val EN_WEEKDAYS = arrayOf(
        "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"
    )
    private val ES_MONTHS = arrayOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre"
    )
    private val ES_WEEKDAYS = arrayOf(
        "Domingo", "Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado"
    )

    @JvmStatic
    fun englishOrdinal(day: Int): String {
        val mod100 = day % 100
        if (mod100 in 11..13) return "${day}th"
        return when (day % 10) {
            1 -> "${day}st"
            2 -> "${day}nd"
            3 -> "${day}rd"
            else -> "${day}th"
        }
    }

    private fun isEnglishLocale(locale: Locale): Boolean =
        locale.language.equals("en", ignoreCase = true)

    @JvmStatic
    @JvmOverloads
    fun formatDateOnly(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
        val safe = if (epochMillis > 0) epochMillis else System.currentTimeMillis()
        val cal = Calendar.getInstance().apply { timeInMillis = safe }
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
        val year = cal.get(Calendar.YEAR)
        return if (isEnglishLocale(locale)) {
            "${EN_MONTHS[monthIdx]} ${englishOrdinal(day)} $year"
        } else {
            "$day de ${ES_MONTHS[monthIdx]} de $year"
        }
    }

    @JvmStatic
    @JvmOverloads
    fun formatFullDateWithWeekday(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
        val safe = if (epochMillis > 0) epochMillis else System.currentTimeMillis()
        val cal = Calendar.getInstance().apply { timeInMillis = safe }
        val dayOfWeekIdx = (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY).coerceIn(0, 6)
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
        val year = cal.get(Calendar.YEAR)
        return if (isEnglishLocale(locale)) {
            "${EN_WEEKDAYS[dayOfWeekIdx]} ${EN_MONTHS[monthIdx]} ${englishOrdinal(day)} $year"
        } else {
            "${ES_WEEKDAYS[dayOfWeekIdx]}, $day de ${ES_MONTHS[monthIdx]} de $year"
        }
    }

    @JvmStatic
    @JvmOverloads
    fun formatTimeOnly(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
        val safe = if (epochMillis > 0) epochMillis else System.currentTimeMillis()
        return SimpleDateFormat("HH:mm", locale).format(Date(safe))
    }

    @JvmStatic
    @JvmOverloads
    fun formatDateTime(epochMillis: Long, locale: Locale = Locale.getDefault()): String {
        val safe = if (epochMillis > 0) epochMillis else System.currentTimeMillis()
        return "${formatDateOnly(safe, locale)} · ${formatTimeOnly(safe, locale)}"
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
    @JvmOverloads
    fun showDatePicker(
        context: Context,
        currentEpochMillis: Long,
        accent: DatePickerAccent = DatePickerAccent.WORKOUT,
        onDatePicked: LongConsumer
    ) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = if (currentEpochMillis > 0) currentEpochMillis else System.currentTimeMillis()
        }
        GymDatePickerDialog.show(
            context = context,
            initialEpochMillis = cal.timeInMillis,
            accent = accent
        ) { year, month, dayOfMonth ->
            val updated = Calendar.getInstance().apply {
                timeInMillis = cal.timeInMillis
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, dayOfMonth)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            onDatePicked.accept(updated.timeInMillis)
        }
    }

    @JvmStatic
    fun showTimePicker(
        context: Context,
        currentEpochMillis: Long,
        onTimePicked: LongConsumer
    ) {
        showTimePicker(context, currentEpochMillis, DatePickerAccent.WORKOUT, onTimePicked)
    }

    @JvmStatic
    fun showTimePicker(
        context: Context,
        currentEpochMillis: Long,
        useAnalyticsAccent: Boolean,
        onTimePicked: LongConsumer
    ) {
        showTimePicker(
            context,
            currentEpochMillis,
            if (useAnalyticsAccent) DatePickerAccent.ANALYTICS else DatePickerAccent.WORKOUT,
            onTimePicked
        )
    }

    @JvmStatic
    fun showTimePicker(
        context: Context,
        currentEpochMillis: Long,
        accent: DatePickerAccent,
        onTimePicked: LongConsumer
    ) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = if (currentEpochMillis > 0) currentEpochMillis else System.currentTimeMillis()
        }
        GymTimePickerDialog.show(
            context = context,
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            accent = accent
        ) { hourOfDay, minute ->
            val updated = Calendar.getInstance().apply {
                timeInMillis = cal.timeInMillis
                set(Calendar.HOUR_OF_DAY, hourOfDay)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            onTimePicked.accept(updated.timeInMillis)
        }
    }
}
