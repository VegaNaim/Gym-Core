package com.gymcore.app.ui.components

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import android.view.Window
import androidx.activity.ComponentDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymcore.app.R
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.LocaleHelper
import java.util.Calendar
import java.util.Locale

enum class DatePickerAccent {
    WORKOUT,
    NUTRITION,
    ANALYTICS
}

/**
 * Minimalist digital date picker in Jetpack Compose with full unabbreviated month names,
 * tabular numerals (`tnum`), Light/Dark high contrast, and semantic module accent.
 */
object GymDatePickerDialog {

    @JvmStatic
    @JvmOverloads
    fun show(
        context: Context,
        initialEpochMillis: Long,
        accent: DatePickerAccent = DatePickerAccent.WORKOUT,
        onDateSelected: (year: Int, monthZeroBased: Int, dayOfMonth: Int) -> Unit
    ) {
        val cal = Calendar.getInstance().apply {
            timeInMillis = if (initialEpochMillis > 0L) initialEpochMillis else System.currentTimeMillis()
        }
        val initialYear = cal.get(Calendar.YEAR)
        val initialMonth = cal.get(Calendar.MONTH)
        val initialDay = cal.get(Calendar.DAY_OF_MONTH)
        val english = LocaleHelper.isEnglish(context)

        val dialog = ComponentDialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme {
                    GymDatePickerContent(
                        initialYear = initialYear,
                        initialMonth = initialMonth,
                        initialDay = initialDay,
                        accent = accent,
                        english = english,
                        onDismiss = { dialog.dismiss() },
                        onConfirm = { y, m, d ->
                            HapticFeedbackHelper.timeControlPulse(context)
                            dialog.dismiss()
                            onDateSelected(y, m, d)
                        }
                    )
                }
            }
        }
        dialog.setContentView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            setLayout(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        dialog.show()
    }
}

@Composable
private fun GymDatePickerContent(
    initialYear: Int,
    initialMonth: Int,
    initialDay: Int,
    accent: DatePickerAccent,
    english: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int, Int) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val isDark = cs.surface.luminance() < 0.5f

    val accentColor = when (accent) {
        DatePickerAccent.NUTRITION -> accents.nutrition
        DatePickerAccent.ANALYTICS -> accents.analytics
        DatePickerAccent.WORKOUT -> accents.workout
    }
    val onAccentColor = when (accent) {
        DatePickerAccent.NUTRITION -> accents.onNutrition
        else -> if (isDark) Color(0xFF000000) else Color.White
    }

    val currentYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val years = remember(currentYear) { ((currentYear - 10)..(currentYear + 5)).toList() }
    val months = remember(english) {
        if (english) {
            listOf(
                "January", "February", "March", "April", "May", "June",
                "July", "August", "September", "October", "November", "December"
            )
        } else {
            listOf(
                "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
                "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"
            )
        }
    }

    var selectedYear by remember { mutableIntStateOf(initialYear.coerceIn(years.first(), years.last())) }
    var selectedMonth by remember { mutableIntStateOf(initialMonth.coerceIn(0, 11)) }
    val maxDayInMonth = remember(selectedYear, selectedMonth) {
        Calendar.getInstance().apply {
            set(Calendar.YEAR, selectedYear)
            set(Calendar.MONTH, selectedMonth)
            set(Calendar.DAY_OF_MONTH, 1)
        }.getActualMaximum(Calendar.DAY_OF_MONTH)
    }
    var selectedDay by remember { mutableIntStateOf(initialDay.coerceIn(1, maxDayInMonth)) }
    LaunchedEffect(maxDayInMonth) {
        if (selectedDay > maxDayInMonth) selectedDay = maxDayInMonth
    }

    val days = remember(maxDayInMonth) { (1..maxDayInMonth).map { String.format(Locale.US, "%02d", it) } }
    val previewEpoch = remember(selectedYear, selectedMonth, selectedDay) {
        Calendar.getInstance().apply {
            set(selectedYear, selectedMonth, selectedDay, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val previewLocale = if (english) Locale.US else Locale.forLanguageTag("es-MX")
    val formattedHeader = remember(previewEpoch, english) {
        DateTimeFormatHelper.formatFullDateWithWeekday(previewEpoch, previewLocale)
    }

    Surface(
        modifier = Modifier
            .widthIn(min = 310.dp, max = 360.dp)
            .padding(12.dp),
        shape = RoundedCornerShape(22.dp),
        color = cs.surface,
        border = BorderStroke(1.dp, accents.borderSubtle),
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (english) "Select date" else "Seleccionar fecha",
                    style = GymCoreTextStyles.CaptionMuted.copy(fontWeight = FontWeight.SemiBold),
                    color = accents.textMuted
                )
                Text(
                    text = formattedHeader,
                    style = GymCoreTextStyles.CardTitle.copy(
                        fontSize = 17.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = accentColor,
                    maxLines = 2
                )
            }

            HorizontalDivider(color = accents.borderSubtle, thickness = 0.5.dp)

            // 3 digital columns: Day | Full Month | Year
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DigitalWheelColumn(
                    header = if (english) "Day" else "Día",
                    items = days,
                    selectedIndex = (selectedDay - 1).coerceIn(0, days.lastIndex),
                    accentColor = accentColor,
                    onAccentColor = onAccentColor,
                    onSelect = { selectedDay = it + 1 },
                    modifier = Modifier.weight(0.72f)
                )
                DigitalWheelColumn(
                    header = if (english) "Month" else "Mes",
                    items = months,
                    selectedIndex = selectedMonth,
                    accentColor = accentColor,
                    onAccentColor = onAccentColor,
                    onSelect = { selectedMonth = it },
                    modifier = Modifier.weight(1.42f)
                )
                DigitalWheelColumn(
                    header = if (english) "Year" else "Año",
                    items = years.map { it.toString() },
                    selectedIndex = years.indexOf(selectedYear).coerceAtLeast(0),
                    accentColor = accentColor,
                    onAccentColor = onAccentColor,
                    onSelect = { selectedYear = years[it] },
                    modifier = Modifier.weight(0.86f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = cs.surfaceVariant,
                        contentColor = cs.onSurface
                    )
                ) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1
                    )
                }

                Button(
                    onClick = { onConfirm(selectedYear, selectedMonth, selectedDay) },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = onAccentColor
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = if (english) "Confirm" else "Aceptar",
                        style = GymCoreTextStyles.BodyCompact.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun DigitalWheelColumn(
    header: String,
    items: List<String>,
    selectedIndex: Int,
    accentColor: Color,
    onAccentColor: Color,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (selectedIndex - 1).coerceAtLeast(0)
    )

    LaunchedEffect(selectedIndex) {
        val target = (selectedIndex - 1).coerceAtLeast(0)
        if (target != listState.firstVisibleItemIndex) {
            listState.animateScrollToItem(target)
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = header,
            style = GymCoreTextStyles.CaptionMuted.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = accents.textMuted,
            maxLines = 1
        )
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = cs.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, accents.borderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(items) { idx, label ->
                    val selected = idx == selectedIndex
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) accentColor else Color.Transparent)
                            .clickable { onSelect(idx) }
                            .padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = label,
                            style = GymCoreTextStyles.TabularMetric.copy(
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (selected) onAccentColor else cs.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
