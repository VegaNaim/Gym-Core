package com.gymcore.app.ui.components

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import android.view.Window
import androidx.activity.ComponentDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymcore.app.R
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents
import com.gymcore.app.ui.theme.SectionTextSelectionScope
import java.util.Locale

object GymTimePickerDialog {

    @JvmStatic
    @JvmOverloads
    fun show(
        context: Context,
        initialHour: Int,
        initialMinute: Int,
        useAnalyticsAccent: Boolean = false,
        onTimeSelected: (hour: Int, minute: Int) -> Unit
    ) {
        show(
            context = context,
            initialHour = initialHour,
            initialMinute = initialMinute,
            accent = if (useAnalyticsAccent) DatePickerAccent.ANALYTICS else DatePickerAccent.WORKOUT,
            onTimeSelected = onTimeSelected
        )
    }

    @JvmStatic
    fun show(
        context: Context,
        initialHour: Int,
        initialMinute: Int,
        accent: DatePickerAccent,
        onTimeSelected: (hour: Int, minute: Int) -> Unit
    ) {
        val safeHour = initialHour.coerceIn(0, 23)
        val safeMinute = initialMinute.coerceIn(0, 59)
        val dialog = ComponentDialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                GymCoreTheme {
                    GymTimePickerDialogContent(
                        initialHour = safeHour,
                        initialMinute = safeMinute,
                        accent = accent,
                        onDismiss = { dialog.dismiss() },
                        onConfirm = { h, m ->
                            dialog.dismiss()
                            onTimeSelected(h, m)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GymTimePickerDialogContent(
    initialHour: Int,
    initialMinute: Int,
    accent: DatePickerAccent,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = LocalGymCoreAccents.current
    val isDark = colorScheme.background.luminance() < 0.5f
    val haptics = rememberGymHaptics()

    val containerBg = if (isDark) Color(0xFF141417) else Color(0xFFFFFFFF)
    val borderCol = if (isDark) Color(0xFF27272A) else Color(0xFFE4E4E7)
    val dialBg = if (isDark) Color(0xFF0E0E11) else Color(0xFFF4F4F5)
    val primaryText = if (isDark) Color(0xFFFAFAFA) else Color(0xFF09090B)
    val mutedText = if (isDark) Color(0xFFA1A1AA) else Color(0xFF52525B)
    val neonAccent = when (accent) {
        DatePickerAccent.NUTRITION -> accents.nutrition
        DatePickerAccent.ANALYTICS -> accents.analytics
        DatePickerAccent.WORKOUT -> accents.workout
    }
    val onAccent = when (accent) {
        DatePickerAccent.NUTRITION -> accents.onNutrition
        else -> if (isDark) Color(0xFF09090B) else Color(0xFFFFFFFF)
    }

    var digitalMode by remember { mutableStateOf(false) }
    var hourText by remember { mutableStateOf(String.format(Locale.US, "%02d", initialHour)) }
    var minuteText by remember { mutableStateOf(String.format(Locale.US, "%02d", initialMinute)) }
    val pickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true
    )

    var hourFocused by remember { mutableStateOf(false) }
    var minuteFocused by remember { mutableStateOf(false) }

    fun syncDigitalFromClock() {
        hourText = String.format(Locale.US, "%02d", pickerState.hour)
        minuteText = String.format(Locale.US, "%02d", pickerState.minute)
    }

    fun resolvedHour(): Int =
        if (digitalMode) (hourText.toIntOrNull() ?: pickerState.hour).coerceIn(0, 23)
        else pickerState.hour

    fun resolvedMinute(): Int =
        if (digitalMode) (minuteText.toIntOrNull() ?: pickerState.minute).coerceIn(0, 59)
        else pickerState.minute

    SectionTextSelectionScope(neonAccent) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = containerBg,
        border = BorderStroke(1.dp, borderCol),
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .widthIn(min = 310.dp, max = 356.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(
                    if (digitalMode) R.string.time_picker_title_digital
                    else R.string.time_picker_title_analog
                ),
                style = GymCoreTextStyles.CardTitle.copy(fontSize = 17.sp),
                color = primaryText,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(18.dp))

            if (!digitalMode) {
                TimePicker(
                    state = pickerState,
                    colors = TimePickerDefaults.colors(
                        clockDialColor = dialBg,
                        clockDialSelectedContentColor = onAccent,
                        clockDialUnselectedContentColor = primaryText,
                        selectorColor = neonAccent,
                        containerColor = containerBg,
                        periodSelectorBorderColor = borderCol,
                        periodSelectorSelectedContainerColor = neonAccent.copy(alpha = 0.20f),
                        periodSelectorUnselectedContainerColor = dialBg,
                        periodSelectorSelectedContentColor = neonAccent,
                        periodSelectorUnselectedContentColor = mutedText,
                        timeSelectorSelectedContainerColor = neonAccent.copy(alpha = 0.20f),
                        timeSelectorUnselectedContainerColor = dialBg,
                        timeSelectorSelectedContentColor = neonAccent,
                        timeSelectorUnselectedContentColor = primaryText
                    )
                )
            } else {
                // Perfectly centered digital mode (HH : MM + Hora / Minuto labels)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (hourFocused) neonAccent.copy(alpha = 0.14f) else dialBg,
                            border = BorderStroke(
                                width = if (hourFocused) 1.5.dp else 1.dp,
                                color = if (hourFocused) neonAccent else borderCol
                            ),
                            modifier = Modifier.size(width = 86.dp, height = 66.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                BasicTextField(
                                    value = hourText,
                                    onValueChange = { raw ->
                                        val digits = raw.filter { it.isDigit() }.take(2)
                                        val parsed = digits.toIntOrNull()
                                        if (digits.isEmpty() || (parsed != null && parsed in 0..23)) {
                                            hourText = digits
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    cursorBrush = SolidColor(neonAccent),
                                    textStyle = GymCoreTextStyles.TabularMetric.copy(
                                        fontSize = 30.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (hourFocused) neonAccent else primaryText,
                                        textAlign = TextAlign.Center
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged { hourFocused = it.isFocused }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.time_picker_hour_label),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = mutedText,
                            textAlign = TextAlign.Center
                        )
                    }

                    Text(
                        text = ":",
                        style = GymCoreTextStyles.TabularMetric.copy(
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = primaryText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (minuteFocused) neonAccent.copy(alpha = 0.14f) else dialBg,
                            border = BorderStroke(
                                width = if (minuteFocused) 1.5.dp else 1.dp,
                                color = if (minuteFocused) neonAccent else borderCol
                            ),
                            modifier = Modifier.size(width = 86.dp, height = 66.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                BasicTextField(
                                    value = minuteText,
                                    onValueChange = { raw ->
                                        val digits = raw.filter { it.isDigit() }.take(2)
                                        val parsed = digits.toIntOrNull()
                                        if (digits.isEmpty() || (parsed != null && parsed in 0..59)) {
                                            minuteText = digits
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    cursorBrush = SolidColor(neonAccent),
                                    textStyle = GymCoreTextStyles.TabularMetric.copy(
                                        fontSize = 30.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (minuteFocused) neonAccent else primaryText,
                                        textAlign = TextAlign.Center
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged { minuteFocused = it.isFocused }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.time_picker_minute_label),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = mutedText,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = {
                        haptics.timeControl()
                        if (!digitalMode) {
                            syncDigitalFromClock()
                        } else {
                            val h = resolvedHour()
                            val m = resolvedMinute()
                            pickerState.hour = h
                            pickerState.minute = m
                        }
                        digitalMode = !digitalMode
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, neonAccent.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = neonAccent.copy(alpha = 0.10f),
                        contentColor = neonAccent
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(38.dp)
                ) {
                    Icon(
                        painter = painterResource(
                            if (digitalMode) R.drawable.ic_timer else R.drawable.ic_edit
                        ),
                        contentDescription = stringResource(R.string.time_picker_toggle_input),
                        tint = neonAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = haptics.wrapTimeControl(onDismiss),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.common_cancel),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryText
                        )
                    }

                    Button(
                        onClick = {
                            haptics.timeControl()
                            onConfirm(resolvedHour(), resolvedMinute())
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = neonAccent,
                            contentColor = onAccent
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.common_ok),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
    }
}
