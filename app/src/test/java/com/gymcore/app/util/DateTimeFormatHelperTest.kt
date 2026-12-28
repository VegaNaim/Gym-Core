package com.gymcore.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class DateTimeFormatHelperTest {

    private fun epochOf(year: Int, monthZeroBased: Int, day: Int, hour: Int = 14, minute: Int = 30): Long =
        Calendar.getInstance().apply {
            set(year, monthZeroBased, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun formatsAllEnglishOrdinalSuffixesCorrectly() {
        assertEquals("1st", DateTimeFormatHelper.englishOrdinal(1))
        assertEquals("2nd", DateTimeFormatHelper.englishOrdinal(2))
        assertEquals("3rd", DateTimeFormatHelper.englishOrdinal(3))
        assertEquals("4th", DateTimeFormatHelper.englishOrdinal(4))
        assertEquals("11th", DateTimeFormatHelper.englishOrdinal(11))
        assertEquals("12th", DateTimeFormatHelper.englishOrdinal(12))
        assertEquals("13th", DateTimeFormatHelper.englishOrdinal(13))
        assertEquals("21st", DateTimeFormatHelper.englishOrdinal(21))
        assertEquals("22nd", DateTimeFormatHelper.englishOrdinal(22))
        assertEquals("23rd", DateTimeFormatHelper.englishOrdinal(23))
        assertEquals("31st", DateTimeFormatHelper.englishOrdinal(31))
    }

    @Test
    fun formatsUsEnglishDatesWithFullMonthWeekdayAndOrdinals() {
        val dec25 = epochOf(2026, Calendar.DECEMBER, 25)
        assertEquals("December 25th 2026", DateTimeFormatHelper.formatDateOnly(dec25, Locale.US))

        val dec23 = epochOf(2026, Calendar.DECEMBER, 23)
        assertEquals("December 23rd 2026", DateTimeFormatHelper.formatDateOnly(dec23, Locale.US))

        val dec27 = epochOf(2026, Calendar.DECEMBER, 27)
        assertEquals("Sunday December 27th 2026", DateTimeFormatHelper.formatFullDateWithWeekday(dec27, Locale.US))

        val feb21 = epochOf(2027, Calendar.FEBRUARY, 21)
        assertEquals("Sunday February 21st 2027", DateTimeFormatHelper.formatFullDateWithWeekday(feb21, Locale.US))
    }

    @Test
    fun formatsSpanishDatesWithFullUnabbreviatedNames() {
        val es = Locale.forLanguageTag("es-MX")
        val dec27 = epochOf(2026, Calendar.DECEMBER, 27)
        assertEquals("27 de diciembre de 2026", DateTimeFormatHelper.formatDateOnly(dec27, es))
        assertEquals("Domingo, 27 de diciembre de 2026", DateTimeFormatHelper.formatFullDateWithWeekday(dec27, es))
        assertFalse(DateTimeFormatHelper.formatDateOnly(dec27, es).contains("dic."))
    }
}
