package com.gymcore.app.ui.components

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import android.view.Window
import androidx.activity.ComponentDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymcore.app.R
import com.gymcore.app.ui.theme.GymCoreTextStyles
import com.gymcore.app.ui.theme.GymCoreTheme
import com.gymcore.app.ui.theme.LocalGymCoreAccents
import com.gymcore.app.ui.theme.SectionTextSelectionScope
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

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

    var selectedHour by remember { mutableIntStateOf(initialHour) }
    var selectedMinute by remember { mutableIntStateOf(initialMinute) }
    var selectingHour by remember { mutableStateOf(true) }
    var digitalMode by remember { mutableStateOf(false) }

    var hourText by remember { mutableStateOf(String.format(Locale.US, "%02d", initialHour)) }
    var minuteText by remember { mutableStateOf(String.format(Locale.US, "%02d", initialMinute)) }
    var hourFocused by remember { mutableStateOf(false) }
    var minuteFocused by remember { mutableStateOf(false) }

    fun syncDigitalFromClock() {
        hourText = String.format(Locale.US, "%02d", selectedHour)
        minuteText = String.format(Locale.US, "%02d", selectedMinute)
    }

    fun resolvedHour(): Int =
        if (digitalMode) (hourText.toIntOrNull() ?: selectedHour).coerceIn(0, 23)
        else selectedHour

    fun resolvedMinute(): Int =
        if (digitalMode) (minuteText.toIntOrNull() ?: selectedMinute).coerceIn(0, 59)
        else selectedMinute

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

                Spacer(modifier = Modifier.height(16.dp))

                if (!digitalMode) {
                    // Top HH : MM selector tiles
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TimeDisplayTile(
                            value = String.format(Locale.US, "%02d", selectedHour),
                            selected = selectingHour,
                            accent = neonAccent,
                            idleBg = dialBg,
                            borderCol = borderCol,
                            primaryText = primaryText,
                            onClick = {
                                haptics.timeControl()
                                selectingHour = true
                            }
                        )
                        Text(
                            text = ":",
                            style = GymCoreTextStyles.TabularMetric.copy(
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = primaryText,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                        TimeDisplayTile(
                            value = String.format(Locale.US, "%02d", selectedMinute),
                            selected = !selectingHour,
                            accent = neonAccent,
                            idleBg = dialBg,
                            borderCol = borderCol,
                            primaryText = primaryText,
                            onClick = {
                                haptics.timeControl()
                                selectingHour = false
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Pixel-exact analog clock dial: circle, hand tip, and digits share exact (x, y)
                    PixelExactClockDial(
                        selectedHour = selectedHour,
                        selectedMinute = selectedMinute,
                        selectingHour = selectingHour,
                        dialBg = dialBg,
                        accent = neonAccent,
                        onAccent = onAccent,
                        primaryText = primaryText,
                        mutedText = mutedText,
                        onHourChanged = { h ->
                            if (h != selectedHour) {
                                selectedHour = h
                                haptics.timeControl()
                            }
                        },
                        onHourSelectionFinished = {
                            selectingHour = false
                        },
                        onMinuteChanged = { m ->
                            if (m != selectedMinute) {
                                selectedMinute = m
                                haptics.timeControl()
                            }
                        }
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
                                selectedHour = resolvedHour()
                                selectedMinute = resolvedMinute()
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

@Composable
private fun TimeDisplayTile(
    value: String,
    selected: Boolean,
    accent: Color,
    idleBg: Color,
    borderCol: Color,
    primaryText: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.18f) else idleBg,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else borderCol
        ),
        modifier = Modifier
            .size(width = 88.dp, height = 64.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = value,
                style = GymCoreTextStyles.TabularMetric.copy(
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 38.sp
                ),
                color = if (selected) accent else primaryText,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun PixelExactClockDial(
    selectedHour: Int,
    selectedMinute: Int,
    selectingHour: Boolean,
    dialBg: Color,
    accent: Color,
    onAccent: Color,
    primaryText: Color,
    mutedText: Color,
    onHourChanged: (Int) -> Unit,
    onHourSelectionFinished: () -> Unit,
    onMinuteChanged: (Int) -> Unit
) {
    val textMeasurer = rememberTextMeasurer()

    fun resolveTouch(offset: Offset, sizePx: Float) {
        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val dx = offset.x - cx
        val dy = offset.y - cy
        val dist = hypot(dx, dy)
        val dialRadius = sizePx / 2f
        // Angle clockwise starting from 12 o'clock (0 radians at top)
        val angleRad = atan2(dy.toDouble(), dx.toDouble()) + PI / 2.0
        val normalizedRad = ((angleRad % (2.0 * PI)) + 2.0 * PI) % (2.0 * PI)

        if (selectingHour) {
            val step = ((normalizedRad / (2.0 * PI)) * 12.0).roundToInt() % 12
            val isInner = dist < dialRadius * 0.65f
            val hour = if (isInner) {
                if (step == 0) 12 else step + 12
            } else {
                step // 0..11 (00 at 12 o'clock)
            }
            onHourChanged(hour)
        } else {
            val minute = ((normalizedRad / (2.0 * PI)) * 60.0).roundToInt() % 60
            onMinuteChanged(minute)
        }
    }

    Canvas(
        modifier = Modifier
            .size(256.dp)
            .pointerInput(selectingHour) {
                detectTapGestures { pos ->
                    resolveTouch(pos, size.width.toFloat())
                    if (selectingHour) {
                        onHourSelectionFinished()
                    }
                }
            }
            .pointerInput(selectingHour) {
                detectDragGestures(
                    onDragStart = { pos -> resolveTouch(pos, size.width.toFloat()) },
                    onDrag = { change, _ ->
                        change.consume()
                        resolveTouch(change.position, size.width.toFloat())
                    },
                    onDragEnd = {
                        if (selectingHour) {
                            onHourSelectionFinished()
                        }
                    }
                )
            }
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val dialRadius = size.minDimension / 2f
        val outerRadius = dialRadius * 0.80f
        val innerRadius = dialRadius * 0.51f
        val selectorRadius = 20.dp.toPx()

        // 1. Dial background circle
        drawCircle(color = dialBg, radius = dialRadius, center = center)

        // 2. Single unified math for the active selector position
        val activeAngleRad: Double
        val activeRadius: Float
        if (selectingHour) {
            val isInner = selectedHour >= 12
            val slot = selectedHour % 12
            activeAngleRad = (slot * 30.0 - 90.0) * (PI / 180.0)
            activeRadius = if (isInner) innerRadius else outerRadius
        } else {
            activeAngleRad = (selectedMinute * 6.0 - 90.0) * (PI / 180.0)
            activeRadius = outerRadius
        }

        val activePos = Offset(
            x = center.x + (activeRadius * cos(activeAngleRad)).toFloat(),
            y = center.y + (activeRadius * sin(activeAngleRad)).toFloat()
        )

        // 3. Hand line from exact center to exact selector circle edge + center hub dot
        val handLen = (activeRadius - selectorRadius).coerceAtLeast(0f)
        val handEnd = Offset(
            x = center.x + (handLen * cos(activeAngleRad)).toFloat(),
            y = center.y + (handLen * sin(activeAngleRad)).toFloat()
        )
        drawLine(
            color = accent,
            start = center,
            end = handEnd,
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(color = accent, radius = 4.dp.toPx(), center = center)

        // 4. Selector circle centered at activePos
        drawCircle(color = accent, radius = selectorRadius, center = activePos)

        // Small center dot when minute is not a multiple of 5
        if (!selectingHour && selectedMinute % 5 != 0) {
            drawCircle(color = onAccent, radius = 3.dp.toPx(), center = activePos)
        }

        // 5. Draw digits centered at the EXACT same (x, y) coordinates using TextMeasurer
        val outerStyle = TextStyle(
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum"
        )
        val innerStyle = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum"
        )

        if (selectingHour) {
            // Outer ring: 00, 1..11
            for (slot in 0 until 12) {
                val angle = (slot * 30.0 - 90.0) * (PI / 180.0)
                val x = center.x + (outerRadius * cos(angle)).toFloat()
                val y = center.y + (outerRadius * sin(angle)).toFloat()
                val label = if (slot == 0) "00" else slot.toString()
                val isSelected = selectedHour == slot
                val layout = textMeasurer.measure(
                    text = label,
                    style = outerStyle.copy(color = if (isSelected) onAccent else primaryText)
                )
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(
                        x = x - layout.size.width / 2f,
                        y = y - layout.size.height / 2f
                    )
                )
            }
            // Inner ring: 12..23
            for (slot in 0 until 12) {
                val hourVal = 12 + slot
                val angle = (slot * 30.0 - 90.0) * (PI / 180.0)
                val x = center.x + (innerRadius * cos(angle)).toFloat()
                val y = center.y + (innerRadius * sin(angle)).toFloat()
                val label = hourVal.toString()
                val isSelected = selectedHour == hourVal
                val layout = textMeasurer.measure(
                    text = label,
                    style = innerStyle.copy(color = if (isSelected) onAccent else mutedText)
                )
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(
                        x = x - layout.size.width / 2f,
                        y = y - layout.size.height / 2f
                    )
                )
            }
        } else {
            // Minute ring: 00, 05, 10, ..., 55
            for (slot in 0 until 12) {
                val minVal = slot * 5
                val angle = (slot * 30.0 - 90.0) * (PI / 180.0)
                val x = center.x + (outerRadius * cos(angle)).toFloat()
                val y = center.y + (outerRadius * sin(angle)).toFloat()
                val label = String.format(Locale.US, "%02d", minVal)
                val isSelected = selectedMinute == minVal
                val layout = textMeasurer.measure(
                    text = label,
                    style = outerStyle.copy(color = if (isSelected) onAccent else primaryText)
                )
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(
                        x = x - layout.size.width / 2f,
                        y = y - layout.size.height / 2f
                    )
                )
            }
        }
    }
}
