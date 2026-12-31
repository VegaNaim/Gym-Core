package com.gymcore.app.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import com.gymcore.app.data.local.MealLogEntity
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.app.ShareCompat
import androidx.core.content.FileProvider
import com.gymcore.app.data.local.RoutineEntity
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.SetType
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.models.AnalyticsData
import com.gymcore.app.models.NutritionGoals
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.share.ShareLinkCodec
import com.gymcore.app.ui.WorkoutTimerController
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.util.WorkoutVolumeCalculator
import com.gymcore.app.utils.ThemePreferences
import com.gymcore.app.utils.UnitConverter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.LinkedHashMap
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Native report generator for Gym Core supporting crisp vector PDF documents ([PdfDocument])
 * and standards-compliant multi-sheet OpenXML Excel (`.xlsx`) workbooks via [ZipOutputStream].
 */
object ReportExportManager {

    const val MIME_PDF = "application/pdf"
    const val MIME_XLSX =
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    private const val PAGE_WIDTH = 595  // A4 portrait width (pt)
    private const val PAGE_HEIGHT = 842 // A4 portrait height (pt)
    private const val MARGIN = 36f

    private const val COLOR_DARK = 0xFF09090B.toInt()
    private const val COLOR_SURFACE = 0xFFF2F2F7.toInt()
    private const val COLOR_BORDER = 0xFFE2E2EC.toInt()
    private const val COLOR_MUTED = 0xFF6B6B76.toInt()
    private const val COLOR_TEXT = 0xFF09090B.toInt()
    private const val COLOR_BLUE = 0xFF0070F3.toInt()
    private const val COLOR_GREEN = 0xFF00B86B.toInt()
    private const val COLOR_VIOLET = 0xFF7C2AE8.toInt()
    private const val COLOR_AMBER = 0xFFE6A800.toInt()

    // Dark neon PDF palette
    private const val DARK_PAGE_BG = 0xFF09090B.toInt()
    private const val DARK_CARD_BG = 0xFF121216.toInt()
    private const val DARK_BANNER_BG = 0xFF14141A.toInt()
    private const val DARK_BORDER = 0xFF262632.toInt()
    private const val DARK_TEXT_PRIMARY = 0xFFFFFFFF.toInt()
    private const val DARK_TEXT_SECONDARY = 0xFFD4D4DD.toInt()
    private const val DARK_TEXT_MUTED = 0xFF8E8E9E.toInt()
    private const val DARK_BLUE = 0xFF00B4FF.toInt()
    private const val DARK_GREEN = 0xFF00F59B.toInt()
    private const val DARK_VIOLET = 0xFFB55CFF.toInt()
    private const val DARK_AMBER = 0xFFFFD600.toInt()

    @JvmStatic
    @Throws(IOException::class)
    fun getExportsDir(context: Context): File {
        val dir = File(context.cacheDir, "exports")
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Unable to create exports cache directory.")
        }
        return dir
    }

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun exportPayloadToPdf(
        context: Context,
        payload: ShareLinkCodec.SharePayload,
        nutritionGoals: NutritionGoals?,
        sessionVolumes: List<AnalyticsData.SessionVolume>?,
        english: Boolean,
        isDarkTheme: Boolean = ThemePreferences.isDarkActive(context),
        weightUnit: String? = null
    ): File {
        val dir = getExportsDir(context)
        val file = File(dir, buildFileName(payload, "pdf"))
        writePayloadPdf(file, payload, nutritionGoals, sessionVolumes, english, isDarkTheme, weightUnit)
        return file
    }

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun exportPayloadToXlsx(
        context: Context,
        payload: ShareLinkCodec.SharePayload,
        nutritionGoals: NutritionGoals?,
        sessionVolumes: List<AnalyticsData.SessionVolume>?,
        english: Boolean,
        weightUnit: String? = null
    ): File {
        val dir = getExportsDir(context)
        val file = File(dir, buildFileName(payload, "xlsx"))
        writePayloadXlsx(file, payload, nutritionGoals, sessionVolumes, english, weightUnit)
        return file
    }

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun exportAccountReportToXlsx(
        context: Context,
        snapshot: GymRepository.BackupSnapshot,
        english: Boolean,
        weightUnit: String = UnitConverter.getPreferredUnit(context)
    ): File {
        val dir = getExportsDir(context)
        val name = (if (english) "GymCore_Report_" else "GymCore_Reporte_") + todaySlug() + ".xlsx"
        val file = File(dir, name)
        writeAccountReportXlsx(file, snapshot, english, weightUnit)
        return file
    }

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun writeAccountReportXlsx(
        outputFile: File,
        snapshot: GymRepository.BackupSnapshot,
        english: Boolean,
        weightUnit: String = UnitConverter.UNIT_KG
    ) {
        val sheets = buildAccountReportSheets(snapshot, english, weightUnit)
        writeXlsxWorkbook(outputFile, sheets)
    }

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun exportAccountReportToPdf(
        context: Context,
        snapshot: GymRepository.BackupSnapshot,
        english: Boolean,
        isDarkTheme: Boolean = ThemePreferences.isDarkActive(context),
        weightUnit: String = UnitConverter.getPreferredUnit(context)
    ): File {
        val dir = getExportsDir(context)
        val name = (if (english) "GymCore_Report_" else "GymCore_Reporte_") + todaySlug() + ".pdf"
        val file = File(dir, name)
        writeAccountReportPdf(file, snapshot, english, isDarkTheme, weightUnit)
        return file
    }

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun writeAccountReportPdf(
        outputFile: File,
        snapshot: GymRepository.BackupSnapshot,
        english: Boolean,
        isDarkTheme: Boolean = false,
        weightUnit: String = UnitConverter.UNIT_KG
    ) {
        val unitLabel = if (UnitConverter.UNIT_LB.equals(weightUnit, ignoreCase = true)) "lb" else "kg"
        val activeMealsSorted = WorkoutVolumeCalculator.sortMealsChronologically(
            snapshot.meals.filterNot { it.isDeleted }
        )
        val activeRoutines = snapshot.routines.count { !it.isDeleted }
        val finishedSessions = snapshot.sessions.count { !it.isDeleted && it.isFinished }
        val totalRoundedVol = WorkoutVolumeCalculator.sumRoundedDisplayVolumes(
            snapshot.sets, unitLabel, includeWarmups = false
        )

        try {
            val document = PdfDocument()
            try {
                val accentBlue = if (isDarkTheme) DARK_BLUE else COLOR_BLUE
                val cur = PdfCursor(
                    document,
                    if (english) "Training & nutrition report" else "Reporte de entrenamiento y nutrición",
                    "",
                    accentBlue,
                    english,
                    isDarkTheme
                )

                cur.drawKpiRow(
                    arrayOf(
                        if (english) "Routines" else "Rutinas",
                        if (english) "Sessions" else "Sesiones",
                        if (english) "Logged meals" else "Comidas",
                        if (english) "Total volume" else "Volumen total"
                    ),
                    arrayOf(
                        activeRoutines.toString(),
                        finishedSessions.toString(),
                        activeMealsSorted.size.toString(),
                        "$totalRoundedVol $unitLabel"
                    ),
                    COLOR_BLUE
                )

                cur.drawSectionTitle(if (english) "Routines" else "Rutinas")
                val activeRoutineList = snapshot.routines.filterNot { it.isDeleted }
                if (activeRoutineList.isEmpty()) {
                    cur.drawMutedNotice(if (english) "No routines yet" else "Sin rutinas registradas")
                } else {
                    // Clean borderless columns without empty Peso column (sum = 523f)
                    val rExCols = floatArrayOf(30f, 253f, 70f, 90f, 80f)
                    val rExRightAlign = booleanArrayOf(false, false, true, true, true)
                    val rExHeaders = if (english) {
                        arrayOf("#", "Exercise", "Sets", "Reps", "Rest")
                    } else {
                        arrayOf("#", "Ejercicio", "Series", "Repeticiones", "Descanso")
                    }
                    for (r in activeRoutineList) {
                        val catText = if (r.category.isNullOrBlank()) "" else r.category
                        cur.drawSubSectionHeader(r.name, catText)
                        val configs = RoutineExerciseConfig.fromEntity(r.exerciseNames, r.exerciseConfigsJson)
                        if (configs.isEmpty()) {
                            cur.drawMutedNotice(
                                if (english) "No exercises configured" else "Sin ejercicios configurados"
                            )
                        } else {
                            cur.drawTableHeader(rExHeaders, rExCols, COLOR_DARK, rExRightAlign)
                            for (i in configs.indices) {
                                val ex = configs[i]
                                cur.drawTableRow(
                                    arrayOf(
                                        (i + 1).toString(),
                                        ex.name,
                                        ex.targetSets.toString(),
                                        ex.targetReps,
                                        ex.formattedRestMmSs
                                    ),
                                    rExCols,
                                    false,
                                    rExHeaders,
                                    COLOR_DARK,
                                    rExRightAlign
                                )
                            }
                        }
                        cur.addVerticalGap(12f)
                    }
                }

                // Workout Sessions (individual row per set, matching "Editar entrenamiento")
                val setsBySessionUuid = HashMap<String, MutableList<SetLogEntity>>()
                for (set in snapshot.sets) {
                    if (!set.isDeleted) {
                        setsBySessionUuid.getOrPut(set.sessionUuid) { ArrayList() }.add(set)
                    }
                }
                val finishedSessionList = snapshot.sessions
                    .filter { !it.isDeleted && it.isFinished }
                    .sortedByDescending { it.startTimestamp ?: it.updatedAt }

                cur.drawSectionTitle(
                    if (english) "Workout Sessions" else "Sesiones de Entrenamiento",
                    minFollowingHeight = 118f
                )
                if (finishedSessionList.isEmpty()) {
                    cur.drawMutedNotice(
                        if (english) "No completed sessions yet" else "Sin sesiones completadas"
                    )
                } else {
                    // Sum = 523f: Serie, Tipo, Peso, Reps, Volumen
                    val sCols = floatArrayOf(52f, 135f, 112f, 94f, 130f)
                    val sRightAlign = booleanArrayOf(false, false, true, true, true)
                    val sHeaders = if (english) {
                        arrayOf("Set", "Type", "Weight", "Reps", "Volume")
                    } else {
                        arrayOf("Serie", "Tipo", "Peso", "Reps", "Volumen")
                    }
                    for (session in finishedSessionList) {
                        val ts = session.startTimestamp?.takeIf { it > 0L } ?: session.updatedAt
                        val dateStr = DateTimeFormatHelper.formatDateTime(ts)
                        val durStr = if (session.durationSeconds > 0L) {
                            " · ${UnitConverter.formatDuration(session.durationSeconds)}"
                        } else {
                            ""
                        }
                        val sessionTitle = session.sessionName?.takeIf { it.isNotBlank() }
                            ?: if (english) "Workout Session" else "Sesión de entrenamiento"
                        val datePrefix = if (english) "Workout date: " else "Fecha de entrenamiento: "
                        cur.drawSubSectionHeader(sessionTitle, "$datePrefix$dateStr$durStr", minFollowingHeight = 98f)

                        val sessionSets = setsBySessionUuid[session.uuid] ?: emptyList()
                        val grouped = groupSetsByExerciseInExecutionOrder(sessionSets)
                        if (grouped.isEmpty()) {
                            cur.drawMutedNotice(if (english) "No logged sets" else "Sin series registradas")
                        } else {
                            for ((exName, exSets) in grouped) {
                                val completedSets = exSets.filter { it.isCompleted }
                                val activeList = completedSets.ifEmpty { exSets }
                                val exVolRounded = WorkoutVolumeCalculator.sumRoundedDisplayVolumes(
                                    activeList, unitLabel, includeWarmups = false
                                )
                                val volLabel = "$exVolRounded $unitLabel"

                                // Atomic pagination for small exercise blocks (<= 6 sets)
                                val displayExName = normalizePdfExerciseName(exName)
                                cur.drawExerciseHeader(displayExName, "$exVolRounded\u00A0$unitLabel", activeList.size)
                                cur.drawTableHeader(sHeaders, sCols, COLOR_DARK, sRightAlign)

                                for (setIdx in activeList.indices) {
                                    val set = activeList[setIdx]
                                    val safeWeightKg = max(0.0, set.weightKg)
                                    val safeReps = max(0, set.reps)
                                    val cleanWeight = WorkoutVolumeCalculator.roundDisplayWeight(safeWeightKg, unitLabel)
                                    val setVol = WorkoutVolumeCalculator.computeRoundedSetDisplayVolume(
                                        safeWeightKg, safeReps, unitLabel
                                    )
                                    val weightStr = formatCleanPdfWeight(cleanWeight, unitLabel)
                                    cur.drawTableRow(
                                        arrayOf(
                                            (setIdx + 1).toString(),
                                            formatSetTypeLabel(set.setType, english),
                                            weightStr,
                                            safeReps.toString(),
                                            "$setVol\u00A0$unitLabel"
                                        ),
                                        sCols,
                                        false,
                                        sHeaders,
                                        COLOR_DARK,
                                        sRightAlign
                                    )
                                }
                                cur.addVerticalGap(8f)
                            }
                        }
                        cur.addVerticalGap(10f)
                    }
                }

                cur.drawSectionTitle(if (english) "Recent Meals" else "Comidas Registradas")
                val mCols = floatArrayOf(136f, 174f, 55f, 52f, 53f, 53f)
                val mRightAlign = booleanArrayOf(false, false, true, true, true, true)
                val mHeaders = if (english) {
                    arrayOf("Date", "Food", "Kcal", "Prot", "Carbs", "Fat")
                } else {
                    arrayOf("Fecha", "Alimento", "Kcal", "Prot", "Carbs", "Grasas")
                }
                if (activeMealsSorted.isEmpty()) {
                    cur.drawMutedNotice(
                        if (english) "No meals logged" else "Sin comidas registradas"
                    )
                } else {
                    cur.drawTableHeader(mHeaders, mCols, COLOR_DARK, mRightAlign)
                    for (m in activeMealsSorted) {
                        val cal = WorkoutVolumeCalculator.consistentCalories(
                            m.calories, m.proteinGrams, m.carbsGrams, m.fatGrams
                        )
                        cur.drawTableRow(
                            arrayOf(
                                "${formatMealTypeLabel(m.mealType, english)} · ${DateTimeFormatHelper.formatDateTime(m.dateEpochMillis)}",
                                m.foodName,
                                String.format(Locale.US, "%.0f", cal),
                                String.format(Locale.US, "%.1f g", m.proteinGrams),
                                String.format(Locale.US, "%.1f g", m.carbsGrams),
                                String.format(Locale.US, "%.1f g", m.fatGrams)
                            ),
                            mCols,
                            false,
                            mHeaders,
                            COLOR_DARK,
                            mRightAlign
                        )
                    }
                }

                cur.finish()
                val parent = outputFile.parentFile
                if (parent != null && !parent.exists()) {
                    parent.mkdirs()
                }
                FileOutputStream(outputFile).use { fos ->
                    document.writeTo(fos)
                }
            } finally {
                document.close()
            }
        } catch (_: RuntimeException) {
            writePureJavaAccountPdf(outputFile, snapshot, english, weightUnit)
        } catch (_: LinkageError) {
            writePureJavaAccountPdf(outputFile, snapshot, english, weightUnit)
        }
    }

    /**
     * Groups sets by exercise name while strictly preserving the order in which
     * exercises were first executed during the session (no alphabetical sorting).
     */
    @JvmStatic
    fun groupSetsByExerciseInExecutionOrder(
        sets: List<SetLogEntity?>
    ): Map<String, List<SetLogEntity>> {
        val grouped = LinkedHashMap<String, MutableList<SetLogEntity>>()
        val canonicalKey = LinkedHashMap<String, String>()
        for (set in sets) {
            if (set == null || set.isDeleted || set.exerciseName == null) {
                continue
            }
            val cleanName = set.exerciseName.trim()
            if (cleanName.isEmpty()) {
                continue
            }
            val lower = cleanName.lowercase(Locale.US)
            var displayKey = canonicalKey[lower]
            if (displayKey == null) {
                displayKey = cleanName
                canonicalKey[lower] = displayKey
                grouped[displayKey] = ArrayList()
            }
            grouped[displayKey]!!.add(set)
        }
        return grouped
    }

    @JvmStatic
    fun groupExerciseNamesInExecutionOrder(sets: List<SetLogEntity?>): List<String> =
        ArrayList(groupSetsByExerciseInExecutionOrder(sets).keys)

    private fun buildAccountReportSheets(
        snapshot: GymRepository.BackupSnapshot,
        en: Boolean,
        weightUnit: String = UnitConverter.UNIT_KG
    ): List<ExcelSheet> {
        val unit = resolveEffectiveUnit(weightUnit, null)
        val sheets = ArrayList<ExcelSheet>()
        val activeRoutines = snapshot.routines.filterNot { it.isDeleted }
        val activeSessions = snapshot.sessions
            .filter { !it.isDeleted && it.isFinished }
            .sortedByDescending { it.startTimestamp ?: it.updatedAt }
        val activeMeals = WorkoutVolumeCalculator.sortMealsChronologically(
            snapshot.meals.filterNot { it.isDeleted }
        )
        val totalRoundedVol = WorkoutVolumeCalculator.sumRoundedDisplayVolumes(
            snapshot.sets, unit, includeWarmups = false
        ).toDouble()

        // Sheet 1: Summary / Resumen
        val summarySheet = ExcelSheet(
            if (en) "Summary" else "Resumen",
            doubleArrayOf(30.0, 22.0)
        )
        summarySheet.addBannerRow(
            listOf("Gym Core · " + if (en) "Training & Nutrition Report" else "Reporte de Entrenamiento y Nutrición")
        )
        summarySheet.addEmptyRow()
        summarySheet.addHeaderRow(
            if (en) listOf("Metric", "Value") else listOf("Métrica", "Valor")
        )
        summarySheet.addRow(
            listOf(ExcelCell.str(if (en) "Generated" else "Generado"), ExcelCell.str(generatedTimestamp(en))), 0
        )
        summarySheet.addRow(
            listOf(ExcelCell.str(if (en) "Active routines" else "Rutinas activas"), ExcelCell.num(activeRoutines.size.toDouble())), 3
        )
        summarySheet.addRow(
            listOf(ExcelCell.str(if (en) "Completed sessions" else "Sesiones completadas"), ExcelCell.num(activeSessions.size.toDouble())), 0
        )
        summarySheet.addRow(
            listOf(ExcelCell.str(if (en) "Logged meals" else "Comidas registradas"), ExcelCell.num(activeMeals.size.toDouble())), 3
        )
        summarySheet.addRow(
            listOf(ExcelCell.str(if (en) "Total volume ($unit)" else "Volumen total ($unit)"), ExcelCell.num(totalRoundedVol)), 4
        )
        sheets.add(summarySheet)

        // Sheet 2: Routines (one row per exercise, blank separator between routines)
        val routinesSheet = ExcelSheet(
            if (en) "Routines" else "Rutinas",
            doubleArrayOf(26.0, 16.0, 8.0, 32.0, 12.0, 16.0, 16.0)
        )
        routinesSheet.addBannerRow(
            listOf("Gym Core · " + if (en) "Training Routines" else "Rutinas de Entrenamiento")
        )
        routinesSheet.addEmptyRow()
        routinesSheet.addHeaderRow(
            if (en) listOf("Routine", "Category", "#", "Exercise", "Sets", "Reps", "Rest (mm:ss)")
            else listOf("Rutina", "Categoría", "#", "Ejercicio", "Series", "Repeticiones", "Descanso (mm:ss)")
        )
        var rRow = 0
        for (rIdx in activeRoutines.indices) {
            val r = activeRoutines[rIdx]
            if (rIdx > 0) routinesSheet.addEmptyRow()
            val configs = RoutineExerciseConfig.fromEntity(r.exerciseNames, r.exerciseConfigsJson)
            if (configs.isEmpty()) {
                routinesSheet.addRow(
                    listOf(
                        ExcelCell.str(r.name),
                        ExcelCell.str(r.category ?: ""),
                        ExcelCell.str("—"),
                        ExcelCell.str(if (en) "No exercises" else "Sin ejercicios"),
                        ExcelCell.num(0.0),
                        ExcelCell.str("—"),
                        ExcelCell.str("—")
                    ),
                    if (rRow % 2 == 1) 3 else 0
                )
                rRow++
            } else {
                for (i in configs.indices) {
                    val ex = configs[i]
                    routinesSheet.addRow(
                        listOf(
                            ExcelCell.str(r.name),
                            ExcelCell.str(r.category ?: ""),
                            ExcelCell.num((i + 1).toDouble()),
                            ExcelCell.str(ex.name),
                            ExcelCell.num(ex.targetSets.toDouble()),
                            ExcelCell.str(ex.targetReps),
                            ExcelCell.str(ex.formattedRestMmSs)
                        ),
                        if (rRow % 2 == 1) 3 else 0
                    )
                    rRow++
                }
            }
        }
        sheets.add(routinesSheet)

        // Sheet 3: Workout Sessions & Individual Sets (exact execution order, blank row between sessions)
        val workoutsSheet = ExcelSheet(
            if (en) "Workouts" else "Entrenamientos",
            doubleArrayOf(24.0, 24.0, 16.0, 32.0, 10.0, 16.0, 14.0, 10.0, 16.0, 28.0)
        )
        workoutsSheet.addBannerRow(
            listOf("Gym Core · " + if (en) "Workout History (Set Detail)" else "Historial de Entrenamientos (Detalle por Serie)")
        )
        workoutsSheet.addEmptyRow()
        workoutsSheet.addHeaderRow(
            if (en) listOf("Date & time", "Session", "Category", "Exercise", "Set", "Type", "Weight ($unit)", "Reps", "Volume ($unit)", "Notes")
            else listOf("Fecha y hora", "Sesión", "Categoría", "Ejercicio", "Serie", "Tipo", "Peso ($unit)", "Reps", "Volumen ($unit)", "Notas")
        )
        val setsBySessionUuid = HashMap<String, MutableList<SetLogEntity>>()
        for (set in snapshot.sets) {
            if (!set.isDeleted) {
                setsBySessionUuid.getOrPut(set.sessionUuid) { ArrayList() }.add(set)
            }
        }
        var sRow = 0
        var writtenSessions = 0
        for (session in activeSessions) {
            val sessionSets = setsBySessionUuid[session.uuid] ?: continue
            val grouped = groupSetsByExerciseInExecutionOrder(sessionSets)
            if (grouped.isEmpty()) continue
            if (writtenSessions > 0) workoutsSheet.addEmptyRow()
            writtenSessions++
            val ts = session.startTimestamp?.takeIf { it > 0L } ?: session.updatedAt
            val dateStr = DateTimeFormatHelper.formatDateTime(ts)
            for ((exName, exSets) in grouped) {
                for (idx in exSets.indices) {
                    val set = exSets[idx]
                    val cleanW = WorkoutVolumeCalculator.roundDisplayWeight(set.weightKg, unit)
                    val cleanVol = WorkoutVolumeCalculator.computeRoundedSetDisplayVolume(set.weightKg, set.reps, unit).toDouble()
                    workoutsSheet.addRow(
                        listOf(
                            ExcelCell.str(dateStr),
                            ExcelCell.str(session.sessionName ?: ""),
                            ExcelCell.str(session.category ?: ""),
                            ExcelCell.str(exName),
                            ExcelCell.num((idx + 1).toDouble()),
                            ExcelCell.str(formatSetTypeLabel(set.setType, en)),
                            ExcelCell.num(cleanW),
                            ExcelCell.num(set.reps.toDouble()),
                            ExcelCell.num(cleanVol),
                            ExcelCell.str(set.notes)
                        ),
                        if (sRow % 2 == 1) 3 else 0
                    )
                    sRow++
                }
            }
        }
        sheets.add(workoutsSheet)

        // Sheet 4: Nutrition / Meals
        val mealsSheet = ExcelSheet(
            if (en) "Nutrition" else "Nutricion",
            doubleArrayOf(24.0, 16.0, 32.0, 18.0, 14.0, 14.0, 14.0, 14.0)
        )
        mealsSheet.addBannerRow(
            listOf("Gym Core · " + if (en) "Meal Logs" else "Registro de Comidas")
        )
        mealsSheet.addEmptyRow()
        mealsSheet.addHeaderRow(
            if (en) listOf("Date & time", "Group", "Food", "Tag", "Calories", "Protein (g)", "Carbs (g)", "Fat (g)")
            else listOf("Fecha y hora", "Grupo", "Alimento", "Etiqueta", "Calorías", "Proteína (g)", "Carbs (g)", "Grasas (g)")
        )
        var mRow = 0
        for (m in activeMeals) {
            mealsSheet.addRow(
                listOf(
                    ExcelCell.str(DateTimeFormatHelper.formatDateTime(m.dateEpochMillis)),
                    ExcelCell.str(formatMealTypeLabel(m.mealType, en)),
                    ExcelCell.str(m.foodName),
                    ExcelCell.str(m.mealTag ?: ""),
                    ExcelCell.num(round1(m.calories)),
                    ExcelCell.num(round1(m.proteinGrams)),
                    ExcelCell.num(round1(m.carbsGrams)),
                    ExcelCell.num(round1(m.fatGrams))
                ),
                if (mRow % 2 == 1) 3 else 0
            )
            mRow++
        }
        sheets.add(mealsSheet)

        return sheets
    }

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun writePayloadPdf(
        outputFile: File,
        payload: ShareLinkCodec.SharePayload,
        nutritionGoals: NutritionGoals?,
        sessionVolumes: List<AnalyticsData.SessionVolume>?,
        english: Boolean,
        isDarkTheme: Boolean = false,
        weightUnit: String? = null
    ) {
        try {
            writeAndroidPdfDocument(outputFile, payload, nutritionGoals, sessionVolumes, english, isDarkTheme, weightUnit)
        } catch (_: RuntimeException) {
            // Clean fallback for local JVM unit tests where android.graphics.pdf.PdfDocument is stubbed
            writePureJavaPdf(outputFile, payload, nutritionGoals, sessionVolumes, english, isDarkTheme, weightUnit)
        } catch (_: LinkageError) {
            writePureJavaPdf(outputFile, payload, nutritionGoals, sessionVolumes, english, isDarkTheme, weightUnit)
        }
    }

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun writePayloadXlsx(
        outputFile: File,
        payload: ShareLinkCodec.SharePayload,
        nutritionGoals: NutritionGoals?,
        sessionVolumes: List<AnalyticsData.SessionVolume>?,
        english: Boolean,
        weightUnit: String? = null
    ) {
        val sheets = buildSheetsForPayload(payload, nutritionGoals, sessionVolumes, english, weightUnit)
        writeXlsxWorkbook(outputFile, sheets)
    }

    @JvmStatic
    fun shareExportedFile(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String
    ) {
        val uri = FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", file
        )
        val intent = ShareCompat.IntentBuilder(context)
            .setType(mimeType)
            .setStream(uri)
            .setChooserTitle(chooserTitle)
            .createChooserIntent()
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(intent)
    }

    @JvmStatic
    @Throws(IOException::class)
    fun saveFileToDownloads(
        context: Context,
        sourceFile: File,
        mimeType: String
    ): String {
        val displayName = sourceFile.name
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/GymCore")
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Could not create entry in Downloads.")
            resolver.openOutputStream(uri).use { out ->
                if (out == null) {
                    throw IOException("Could not open Downloads output stream.")
                }
                FileInputStream(sourceFile).use { input ->
                    copyStream(input, out)
                }
            }
            displayName
        } else {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            )
            var targetDir = File(downloadsDir, "GymCore")
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                targetDir = downloadsDir
            }
            val dest = File(targetDir, displayName)
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(dest).use { out ->
                    copyStream(input, out)
                }
            }
            dest.name
        }
    }

    @Throws(IOException::class)
    private fun copyStream(input: FileInputStream, out: OutputStream) {
        val buf = ByteArray(8192)
        var read: Int
        while (input.read(buf).also { read = it } != -1) {
            out.write(buf, 0, read)
        }
        out.flush()
    }

    @JvmStatic
    fun buildFileName(payload: ShareLinkCodec.SharePayload, extension: String): String {
        val base = when (payload.type) {
            ShareLinkCodec.PayloadType.ROUTINE ->
                "GymCore_Routine_${sanitizeFileSlug(payload.title)}"
            ShareLinkCodec.PayloadType.PR ->
                "GymCore_PR_${sanitizeFileSlug(payload.title)}"
            ShareLinkCodec.PayloadType.NUTRITION ->
                "GymCore_Nutrition_${sanitizeFileSlug(if (payload.dateLabel.isEmpty()) todaySlug() else payload.dateLabel)}"
            ShareLinkCodec.PayloadType.ANALYTICS ->
                "GymCore_Analytics_${sanitizeFileSlug(if (payload.periodLabel.isEmpty()) todaySlug() else payload.periodLabel)}"
            ShareLinkCodec.PayloadType.SESSION ->
                "GymCore_Session_${sanitizeFileSlug(payload.title)}"
        }
        return "$base.$extension"
    }

    private fun sanitizeFileSlug(raw: String?): String {
        if (raw.isNullOrBlank()) {
            return todaySlug()
        }
        var clean = raw.trim().replace(Regex("[^a-zA-Z0-9_-]+"), "_")
        clean = clean.replace(Regex("^_+|_+$"), "")
        if (clean.length > 32) {
            clean = clean.substring(0, 32)
        }
        return clean.ifEmpty { todaySlug() }
    }

    private fun todaySlug(): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    private fun generatedTimestamp(english: Boolean): String =
        SimpleDateFormat(
            if (english) "MMMM d, yyyy · HH:mm" else "d MMMM yyyy · HH:mm",
            if (english) Locale.US else Locale("es", "MX")
        ).format(Date())

    // =========================================================================
    // 1. NATIVE ANDROID VECTOR PDF GENERATOR (android.graphics.pdf.PdfDocument)
    // =========================================================================

    @Throws(IOException::class)
    private fun writeAndroidPdfDocument(
        outputFile: File,
        payload: ShareLinkCodec.SharePayload,
        goals: NutritionGoals?,
        sessionVolumes: List<AnalyticsData.SessionVolume>?,
        english: Boolean,
        isDarkTheme: Boolean,
        weightUnit: String? = null
    ) {
        val document = PdfDocument()
        try {
            when (payload.type) {
                ShareLinkCodec.PayloadType.ROUTINE -> renderRoutinePdf(document, payload, english, isDarkTheme, weightUnit)
                ShareLinkCodec.PayloadType.PR -> renderPrPdf(document, payload, english, isDarkTheme, weightUnit)
                ShareLinkCodec.PayloadType.NUTRITION -> renderNutritionPdf(document, payload, goals, english, isDarkTheme)
                ShareLinkCodec.PayloadType.ANALYTICS -> renderAnalyticsPdf(document, payload, sessionVolumes, english, isDarkTheme, weightUnit)
                ShareLinkCodec.PayloadType.SESSION -> renderSessionPdf(document, payload, english, isDarkTheme, weightUnit)
            }
            val parent = outputFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            FileOutputStream(outputFile).use { fos ->
                document.writeTo(fos)
            }
        } finally {
            document.close()
        }
    }

    private fun renderRoutinePdf(
        doc: PdfDocument,
        p: ShareLinkCodec.SharePayload,
        en: Boolean,
        isDarkTheme: Boolean,
        weightUnit: String? = null
    ) {
        val accent = if (isDarkTheme) DARK_BLUE else COLOR_BLUE
        val cur = PdfCursor(
            doc,
            if (en) "Training Routine" else "Rutina de Entrenamiento",
            p.title,
            accent,
            en,
            isDarkTheme
        )

        val totalSets = p.exercises.sumOf { it.suggestedSets }
        cur.drawKpiRow(
            arrayOf(
                if (en) "Exercises" else "Ejercicios",
                if (en) "Total sets" else "Series totales",
                if (en) "Est. time" else "Duración est."
            ),
            arrayOf(
                p.exercises.size.toString(),
                totalSets.toString(),
                "${max(20, totalSets * 3)} ${if (en) "minutes" else "minutos"}"
            ),
            COLOR_BLUE
        )

        if (p.notes.isNotEmpty()) {
            cur.drawCalloutCard(if (en) "Routine notes" else "Notas de la rutina", p.notes, COLOR_BLUE)
        }

        val colWidths = floatArrayOf(30f, 210f, 74f, 56f, 74f, 79f)
        val unitLabel = resolveEffectiveUnit(weightUnit, p.unit)
        val headers = if (en) {
            arrayOf("#", "Exercise", "Weight ($unitLabel)", "Sets", "Reps", "Rest")
        } else {
            arrayOf("#", "Ejercicio", "Peso ($unitLabel)", "Series", "Reps", "Descanso")
        }
        cur.drawTableHeader(headers, colWidths, COLOR_DARK)

        for (i in p.exercises.indices) {
            val ex = p.exercises[i]
            val weightText = if (ex.targetWeightKg > 0.0) {
                val dispW = WorkoutVolumeCalculator.roundDisplayWeight(ex.targetWeightKg, unitLabel)
                formatCleanPdfWeight(dispW, unitLabel)
            } else {
                "—"
            }
            val row = arrayOf(
                (i + 1).toString(),
                normalizePdfExerciseName(ex.name),
                weightText,
                ex.suggestedSets.toString(),
                ex.targetReps,
                WorkoutTimerController.formatRestSecondsMmSs(ex.restSeconds)
            )
            cur.drawTableRow(row, colWidths, i % 2 == 1, headers, COLOR_DARK)
        }

        cur.finish()
    }

    private fun renderSessionPdf(
        doc: PdfDocument,
        p: ShareLinkCodec.SharePayload,
        en: Boolean,
        isDarkTheme: Boolean,
        weightUnit: String? = null
    ) {
        val unit = resolveEffectiveUnit(weightUnit, p.unit)
        val accent = if (isDarkTheme) DARK_BLUE else COLOR_BLUE
        val cur = PdfCursor(
            doc,
            if (en) "Completed Workout" else "Entrenamiento Realizado",
            p.title,
            accent,
            en,
            isDarkTheme
        )

        var totalDisplayVolRounded = 0L
        for (ex in p.sessionExercises) {
            for (s in ex.sets) {
                if (!WorkoutVolumeCalculator.isWarmup(s.setType)) {
                    totalDisplayVolRounded += WorkoutVolumeCalculator.computeRoundedSetDisplayVolume(
                        s.weightKg, s.reps, unit
                    )
                }
            }
        }
        val durationText = if (p.durationSeconds > 0L) {
            UnitConverter.formatDuration(p.durationSeconds)
        } else {
            "—"
        }

        cur.drawKpiRow(
            arrayOf(
                if (en) "Workout date" else "Fecha de entrenamiento",
                if (en) "Duration" else "Duración",
                if (en) "Exercises" else "Ejercicios",
                if (en) "Total volume" else "Volumen total"
            ),
            arrayOf(
                p.dateLabel.ifEmpty { "—" },
                durationText,
                p.sessionExercises.size.toString(),
                "$totalDisplayVolRounded $unit"
            ),
            COLOR_BLUE
        )

        if (p.sessionExercises.isEmpty()) {
            cur.drawMutedNotice(if (en) "No exercises recorded" else "Sin ejercicios registrados")
        } else {
            // Sum = 523f: Serie, Tipo, Peso, Reps, Volumen, PR
            val colWidths = floatArrayOf(42f, 118f, 92f, 64f, 117f, 90f)
            val rightAlign = booleanArrayOf(false, false, true, true, true, true)
            val headers = if (en) {
                arrayOf("Set", "Type", "Weight ($unit)", "Reps", "Volume ($unit)", "PR")
            } else {
                arrayOf("Serie", "Tipo", "Peso ($unit)", "Reps", "Volumen ($unit)", "PR")
            }
            for (exIdx in p.sessionExercises.indices) {
                val ex = p.sessionExercises[exIdx]
                var exVolRounded = 0L
                for (s in ex.sets) {
                    if (!WorkoutVolumeCalculator.isWarmup(s.setType)) {
                        exVolRounded += WorkoutVolumeCalculator.computeRoundedSetDisplayVolume(
                            s.weightKg, s.reps, unit
                        )
                    }
                }
                cur.drawExerciseHeader(
                    "${exIdx + 1}. ${normalizePdfExerciseName(ex.name)}",
                    "$exVolRounded\u00A0$unit",
                    ex.sets.size
                )
                cur.drawTableHeader(headers, colWidths, COLOR_DARK, rightAlign)
                for (s in ex.sets) {
                    val cleanW = WorkoutVolumeCalculator.roundDisplayWeight(s.weightKg, unit)
                    val setVol = WorkoutVolumeCalculator.computeRoundedSetDisplayVolume(
                        s.weightKg, s.reps, unit
                    )
                    cur.drawTableRow(
                        arrayOf(
                            s.setNumber.toString(),
                            formatSetTypeLabel(s.setType, en),
                            formatCleanPdfWeight(cleanW, unit),
                            s.reps.toString(),
                            "$setVol\u00A0$unit",
                            if (s.isPr) "PR" else "—"
                        ),
                        colWidths,
                        false,
                        headers,
                        COLOR_DARK,
                        rightAlign
                    )
                }
                cur.addVerticalGap(10f)
            }
        }

        cur.finish()
    }

    private fun renderPrPdf(
        doc: PdfDocument,
        p: ShareLinkCodec.SharePayload,
        en: Boolean,
        isDarkTheme: Boolean,
        weightUnit: String? = null
    ) {
        val accent = if (isDarkTheme) DARK_AMBER else COLOR_AMBER
        val cur = PdfCursor(
            doc,
            if (en) "Personal Record Certificate" else "Certificado de Récord Personal",
            p.title,
            accent,
            en,
            isDarkTheme
        )

        val unit = resolveEffectiveUnit(weightUnit, p.unit)
        val displayW = WorkoutVolumeCalculator.roundDisplayWeight(p.weightKg, unit)
        val display1RM = WorkoutVolumeCalculator.roundDisplayWeight(p.estimated1RMKg, unit)

        cur.drawHighlightHeroCard(
            "PR · ${p.title}",
            String.format(Locale.US, "%.1f %s × %d %s", displayW, unit, p.reps, "reps"),
            (if (en) "Estimated 1RM: " else "1RM estimado: ") +
                String.format(Locale.US, "%.1f %s", display1RM, unit) +
                if (p.dateLabel.isEmpty()) "" else "  ·  ${p.dateLabel}",
            COLOR_AMBER
        )

        cur.drawKpiRow(
            arrayOf(
                if (en) "Lifted weight" else "Peso levantado",
                if (en) "Repetitions" else "Repeticiones",
                if (en) "Estimated 1RM" else "1RM estimado"
            ),
            arrayOf(
                String.format(Locale.US, "%.1f %s", displayW, unit),
                p.reps.toString(),
                String.format(Locale.US, "%.1f %s", display1RM, unit)
            ),
            COLOR_AMBER
        )

        cur.finish()
    }

    private fun renderNutritionPdf(
        doc: PdfDocument,
        p: ShareLinkCodec.SharePayload,
        goals: NutritionGoals?,
        en: Boolean,
        isDarkTheme: Boolean
    ) {
        val subtitle = p.dateLabel.ifEmpty {
            if (en) "Daily nutrition & macros" else "Plan nutricional y macros del día"
        }
        val accent = if (isDarkTheme) DARK_GREEN else COLOR_GREEN
        val cur = PdfCursor(
            doc,
            if (en) "Nutrition Plan & Daily Macros" else "Plan Nutricional y Macros del Día",
            subtitle,
            accent,
            en,
            isDarkTheme
        )

        val sortedMeals = p.meals.sortedBy { WorkoutVolumeCalculator.mealTypeChronologicalRank(it.mealType) }
        val consistentTotalCal = WorkoutVolumeCalculator.consistentCalories(
            p.totalCalories, p.totalProtein, p.totalCarbs, p.totalFat
        )
        cur.drawKpiRow(
            arrayOf(
                if (en) "Calories" else "Calorías",
                if (en) "Protein" else "Proteína",
                if (en) "Carbs" else "Carbohidratos",
                if (en) "Fat" else "Grasas"
            ),
            arrayOf(
                String.format(Locale.US, "%.0f kcal", consistentTotalCal),
                String.format(Locale.US, "%.1f g", p.totalProtein),
                String.format(Locale.US, "%.1f g", p.totalCarbs),
                String.format(Locale.US, "%.1f g", p.totalFat)
            ),
            COLOR_GREEN
        )

        cur.drawMacroVisualCard(p, goals, en)

        val colWidths = floatArrayOf(92f, 203f, 64f, 54f, 55f, 55f)
        val headers = if (en) {
            arrayOf("Meal", "Food item", "Kcal", "Prot", "Carbs", "Fat")
        } else {
            arrayOf("Comida", "Alimento", "Kcal", "Prot", "Carbs", "Grasas")
        }
        cur.drawTableHeader(headers, colWidths, COLOR_DARK)

        if (sortedMeals.isEmpty()) {
            cur.drawTableRow(
                arrayOf(
                    "-",
                    if (en) "No meals logged for this day" else "Sin comidas registradas este día",
                    "0", "0 g", "0 g", "0 g"
                ),
                colWidths,
                false,
                headers,
                COLOR_DARK
            )
        } else {
            for (i in sortedMeals.indices) {
                val m = sortedMeals[i]
                val mealCal = WorkoutVolumeCalculator.consistentCalories(
                    m.calories, m.proteinGrams, m.carbsGrams, m.fatGrams
                )
                val row = arrayOf(
                    formatMealTypeLabel(m.mealType, en),
                    m.foodName,
                    String.format(Locale.US, "%.0f", mealCal),
                    String.format(Locale.US, "%.1fg", m.proteinGrams),
                    String.format(Locale.US, "%.1fg", m.carbsGrams),
                    String.format(Locale.US, "%.1fg", m.fatGrams)
                )
                cur.drawTableRow(row, colWidths, i % 2 == 1, headers, COLOR_DARK)
            }
        }

        cur.finish()
    }

    private fun renderAnalyticsPdf(
        doc: PdfDocument,
        p: ShareLinkCodec.SharePayload,
        sessionVolumes: List<AnalyticsData.SessionVolume>?,
        en: Boolean,
        isDarkTheme: Boolean,
        weightUnit: String? = null
    ) {
        val unit = resolveEffectiveUnit(weightUnit, p.unit)
        val displayVol = if (!sessionVolumes.isNullOrEmpty()) {
            sessionVolumes.sumOf { WorkoutVolumeCalculator.roundDisplayWeight(it.volumeKg, unit).roundToLong() }
        } else {
            WorkoutVolumeCalculator.roundDisplayWeight(p.totalVolumeKg, unit).roundToLong()
        }
        val accent = if (isDarkTheme) DARK_VIOLET else COLOR_VIOLET
        val cur = PdfCursor(
            doc,
            if (en) "Workout Analytics & Personal Records" else "Reporte de Entrenamientos y Récords",
            (if (en) "Period: " else "Periodo: ") + p.periodLabel,
            accent,
            en,
            isDarkTheme
        )

        cur.drawKpiRow(
            arrayOf(
                if (en) "Sessions" else "Sesiones",
                if (en) "Total volume" else "Volumen total",
                if (en) "Exercises tracked" else "Ejercicios"
            ),
            arrayOf(
                p.sessionsCompleted.toString(),
                "$displayVol\u00A0$unit",
                p.analyticsExercises.size.toString()
            ),
            COLOR_VIOLET
        )

        val prCards = min(3, p.analyticsExercises.size)
        if (prCards > 0) {
            cur.drawSectionTitle(if (en) "Highlighted Personal Records" else "Récords Personales Destacados")
            for (i in 0 until prCards) {
                val ex = p.analyticsExercises[i]
                val maxW = WorkoutVolumeCalculator.roundDisplayWeight(ex.maxWeightKg, unit)
                val est1RM = WorkoutVolumeCalculator.roundDisplayWeight(ex.estimated1RMKg, unit)
                cur.drawPrCardRow(
                    normalizePdfExerciseName(ex.exerciseName),
                    formatCleanPdfWeight(maxW, unit),
                    "1RM: ${formatCleanPdfWeight(est1RM, unit)}",
                    ex.latestDate
                )
            }
            cur.addVerticalGap(10f)
        }

        if (!sessionVolumes.isNullOrEmpty()) {
            cur.drawSessionVolumeChart(sessionVolumes, unit, en)
            cur.addVerticalGap(8f)
        }

        cur.drawSectionTitle(if (en) "Exercise Breakdown" else "Detalle por Ejercicio")
        val colWidths = floatArrayOf(222f, 84f, 86f, 52f, 79f)
        val headers = if (en) {
            arrayOf("Exercise", "Max ($unit)", "Est. 1RM", "Sets", "Date")
        } else {
            arrayOf("Ejercicio", "Máx ($unit)", "1RM est.", "Series", "Fecha")
        }
        cur.drawTableHeader(headers, colWidths, COLOR_DARK)

        for (i in p.analyticsExercises.indices) {
            val ex = p.analyticsExercises[i]
            val cleanMax = WorkoutVolumeCalculator.roundDisplayWeight(ex.maxWeightKg, unit)
            val clean1Rm = WorkoutVolumeCalculator.roundDisplayWeight(ex.estimated1RMKg, unit)
            val row = arrayOf(
                normalizePdfExerciseName(ex.exerciseName),
                formatCleanPdfNumber(cleanMax),
                formatCleanPdfNumber(clean1Rm),
                ex.latestSetsCount.toString(),
                ex.latestDate.ifEmpty { "-" }
            )
            cur.drawTableRow(row, colWidths, i % 2 == 1, headers, COLOR_DARK)
        }

        cur.finish()
    }

    private class PdfCursor(
        private val document: PdfDocument,
        private val docTitle: String,
        private val docSubtitle: String,
        private val accentColor: Int,
        private val english: Boolean,
        private val isDarkTheme: Boolean
    ) {
        private val pageBg = if (isDarkTheme) DARK_PAGE_BG else Color.WHITE
        private val cardBg = if (isDarkTheme) DARK_CARD_BG else COLOR_SURFACE
        private val bannerBg = if (isDarkTheme) DARK_BANNER_BG else COLOR_DARK
        private val borderCol = if (isDarkTheme) DARK_BORDER else COLOR_BORDER
        private val textPrimaryCol = if (isDarkTheme) DARK_TEXT_PRIMARY else COLOR_DARK
        private val textBodyCol = if (isDarkTheme) DARK_TEXT_SECONDARY else COLOR_TEXT
        private val textMutedCol = if (isDarkTheme) DARK_TEXT_MUTED else COLOR_MUTED
        private val accentBlue = if (isDarkTheme) DARK_BLUE else COLOR_BLUE
        private val accentGreen = if (isDarkTheme) DARK_GREEN else COLOR_GREEN
        private val accentViolet = if (isDarkTheme) DARK_VIOLET else COLOR_VIOLET
        private val accentAmber = if (isDarkTheme) DARK_AMBER else COLOR_AMBER

        private var pageNumber = 0
        private var currentPage: PdfDocument.Page? = null
        private lateinit var canvas: Canvas
        private var y = 0f

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            startNewPage(true)
        }

        private fun startNewPage(fullHeader: Boolean) {
            currentPage?.let {
                drawFooter()
                document.finishPage(it)
            }
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = document.startPage(info)
            currentPage = page
            canvas = page.canvas
            canvas.drawColor(pageBg)

            if (fullHeader) {
                drawFullHeader()
            } else {
                drawCompactHeader()
            }
        }

        private fun drawFullHeader() {
            val banner = RectF(MARGIN, MARGIN, PAGE_WIDTH - MARGIN, MARGIN + 74f)
            fillPaint.color = bannerBg
            canvas.drawRoundRect(banner, 12f, 12f, fillPaint)

            fillPaint.color = accentColor
            canvas.drawRoundRect(
                RectF(MARGIN + 16f, banner.bottom - 5f, banner.right - 16f, banner.bottom),
                2.5f, 2.5f, fillPaint
            )

            drawVectorDumbbellLogo(canvas, MARGIN + 20f, MARGIN + 20f, 30f, Color.WHITE)

            // Left: "Gym Core" large + subtitle bounded cleanly so timestamp never overlaps
            val genLabel = if (english) "Generated on: " else "Generado el: "
            val genFull = "$genLabel${generatedTimestamp(english)}"
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textPaint.textSize = 8.8f
            val genWidth = textPaint.measureText(genFull)
            val leftMaxW = max(120, (PAGE_WIDTH - MARGIN * 2f - 62f - genWidth - 28f).roundToInt())

            textPaint.color = Color.WHITE
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textPaint.textSize = 19f
            canvas.drawText("Gym Core", MARGIN + 62f, MARGIN + 31f, textPaint)

            val subtitleLine = if (docSubtitle.isNotBlank()) "$docTitle · $docSubtitle" else docTitle
            val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFD4D4DD.toInt()
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                textSize = 9.8f
            }
            val subLayout = StaticLayout.Builder
                .obtain(subtitleLine, 0, subtitleLine.length, subPaint, leftMaxW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(1.0f, 1.05f)
                .setIncludePad(false)
                .setMaxLines(2)
                .build()
            canvas.save()
            canvas.translate(MARGIN + 62f, MARGIN + 37f)
            subLayout.draw(canvas)
            canvas.restore()

            // Right: generated date & time ALWAYS rendered cleanly in the banner
            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.color = 0xFFB8B8C2.toInt()
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textPaint.textSize = 8.8f
            canvas.drawText(genFull, PAGE_WIDTH - MARGIN - 16f, MARGIN + 36f, textPaint)
            textPaint.textAlign = Paint.Align.LEFT

            val headerBottom = max(banner.bottom, MARGIN + 42f + subLayout.height + 10f)
            y = headerBottom + 18f
        }

        private fun drawCompactHeader() {
            drawVectorDumbbellLogo(canvas, MARGIN, MARGIN, 18f, textPrimaryCol)
            textPaint.color = textPrimaryCol
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textPaint.textSize = 12f
            canvas.drawText("Gym Core · $docTitle", MARGIN + 26f, MARGIN + 13f, textPaint)

            strokePaint.color = borderCol
            strokePaint.strokeWidth = 1f
            canvas.drawLine(MARGIN, MARGIN + 22f, PAGE_WIDTH - MARGIN, MARGIN + 22f, strokePaint)
            y = MARGIN + 36f
        }

        private fun drawFooter() {
            val footerY = PAGE_HEIGHT - 24f
            strokePaint.color = borderCol
            strokePaint.strokeWidth = 0.8f
            canvas.drawLine(MARGIN, footerY - 12f, PAGE_WIDTH - MARGIN, footerY - 12f, strokePaint)

            textPaint.color = textMutedCol
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textPaint.textSize = 8.5f
            canvas.drawText(
                if (english) "Generated natively by Gym Core · Offline-First Fitness & Nutrition"
                else "Generado nativamente por Gym Core · Entrenamiento y Nutrición",
                MARGIN, footerY, textPaint
            )

            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(
                (if (english) "Page " else "Página ") + pageNumber,
                PAGE_WIDTH - MARGIN, footerY, textPaint
            )
            textPaint.textAlign = Paint.Align.LEFT
        }

        private fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > PAGE_HEIGHT - 48f) {
                startNewPage(false)
            }
        }

        fun drawSectionTitle(title: String, minFollowingHeight: Float = 86f) {
            // Orphan prevention: guarantee title + column header + at least 2 rows fit
            ensureSpace(22f + minFollowingHeight)
            textPaint.color = textPrimaryCol
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textPaint.textSize = 12.5f
            canvas.drawText(title, MARGIN, y + 12f, textPaint)
            y += 22f
        }

        fun drawKpiRow(labels: Array<String>, values: Array<String>, accent: Int) {
            val count = labels.size
            val gap = 10f
            val totalW = PAGE_WIDTH - MARGIN * 2f
            val cardW = (totalW - gap * (count - 1)) / count
            val innerW = max(36, (cardW - 20f).roundToInt())
            val resolvedAccent = if (isDarkTheme) accentColor else accent

            val lblPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textMutedCol
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                textSize = 8.8f
            }

            // Pre-measure every card with StaticLayout so dates like "23 de diciembre de 2026" never truncate
            val valueLayouts = Array(count) { i ->
                val v = values[i]
                val vp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (i == 0) resolvedAccent else textPrimaryCol
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textSize = when {
                        v.length > 20 -> 10.2f
                        v.length > 14 -> 11.4f
                        else -> 13.5f
                    }
                }
                StaticLayout.Builder
                    .obtain(v, 0, v.length, vp, innerW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(1.0f, 1.08f)
                    .setIncludePad(false)
                    .build()
            }
            val labelLayouts = Array(count) { i ->
                val lbl = labels[i]
                StaticLayout.Builder
                    .obtain(lbl, 0, lbl.length, lblPaint, innerW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(1.0f, 1.05f)
                    .setIncludePad(false)
                    .build()
            }
            var cardH = 54f
            for (i in 0 until count) {
                cardH = max(cardH, 10f + labelLayouts[i].height + 4f + valueLayouts[i].height + 10f)
            }
            ensureSpace(cardH + 16f)

            for (i in 0 until count) {
                val left = MARGIN + i * (cardW + gap)
                val rect = RectF(left, y, left + cardW, y + cardH)
                fillPaint.color = cardBg
                canvas.drawRoundRect(rect, 9f, 9f, fillPaint)
                strokePaint.color = borderCol
                strokePaint.strokeWidth = 1f
                canvas.drawRoundRect(rect, 9f, 9f, strokePaint)

                canvas.save()
                canvas.translate(left + 10f, y + 10f)
                labelLayouts[i].draw(canvas)
                canvas.restore()

                canvas.save()
                canvas.translate(left + 10f, y + 10f + labelLayouts[i].height + 4f)
                valueLayouts[i].draw(canvas)
                canvas.restore()
            }
            y += cardH + 16f
        }

        fun drawCalloutCard(title: String, body: String, accent: Int) {
            ensureSpace(58f)
            val resolvedAccent = if (isDarkTheme) accentColor else accent
            val rect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 48f)
            fillPaint.color = cardBg
            canvas.drawRoundRect(rect, 9f, 9f, fillPaint)
            fillPaint.color = resolvedAccent
            canvas.drawRoundRect(RectF(MARGIN, y, MARGIN + 4f, y + 48f), 2f, 2f, fillPaint)

            textPaint.color = resolvedAccent
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textPaint.textSize = 10f
            canvas.drawText(title, MARGIN + 14f, y + 18f, textPaint)

            textPaint.color = textBodyCol
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textPaint.textSize = 10.5f
            canvas.drawText(ellipsize(body, 82), MARGIN + 14f, y + 36f, textPaint)
            y += 60f
        }

        fun drawHighlightHeroCard(badge: String, headline: String, subline: String, accent: Int) {
            ensureSpace(108f)
            val resolvedAccent = if (isDarkTheme) accentColor else accent
            val rect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 96f)
            fillPaint.color = cardBg
            canvas.drawRoundRect(rect, 12f, 12f, fillPaint)
            strokePaint.color = resolvedAccent
            strokePaint.strokeWidth = 1.5f
            canvas.drawRoundRect(rect, 12f, 12f, strokePaint)

            textPaint.color = resolvedAccent
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textPaint.textSize = 11f
            canvas.drawText(badge, MARGIN + 18f, y + 25f, textPaint)

            textPaint.color = textPrimaryCol
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textPaint.textSize = 24f
            canvas.drawText(headline, MARGIN + 18f, y + 58f, textPaint)

            textPaint.color = textMutedCol
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textPaint.textSize = 11.5f
            canvas.drawText(subline, MARGIN + 18f, y + 80f, textPaint)
            y += 110f
        }

        fun drawPrCardRow(exercise: String?, maxLabel: String, rmLabel: String, date: String?) {
            val contentWidth = PAGE_WIDTH - MARGIN * 2f
            val padX = 14f
            val padY = 9f
            val rightColW = 165f
            val leftColW = max(80f, contentWidth - padX * 2f - rightColW - 12f)

            val leftPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimaryCol
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = 10.8f
            }

            val titleText = "PR · ${(exercise ?: "").trim()}"
            val leftLayout = StaticLayout.Builder
                .obtain(titleText, 0, titleText.length, leftPaint, leftColW.roundToInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(1.5f, 1.08f)
                .setIncludePad(false)
                .build()

            val rightBlockH = if (!date.isNullOrEmpty()) 27f else 14f
            val cardH = max(38f, max(leftLayout.height.toFloat(), rightBlockH) + padY * 2f)
            ensureSpace(cardH + 8f)

            val rect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + cardH)
            fillPaint.color = cardBg
            canvas.drawRoundRect(rect, 6f, 6f, fillPaint)
            strokePaint.color = borderCol
            strokePaint.strokeWidth = 0.7f
            canvas.drawRoundRect(rect, 6f, 6f, strokePaint)
            fillPaint.color = accentAmber
            canvas.drawRoundRect(RectF(MARGIN, y, MARGIN + 4f, y + cardH), 2f, 2f, fillPaint)

            val textTop = y + (cardH - leftLayout.height) / 2f
            canvas.save()
            canvas.translate(MARGIN + padX, textTop)
            leftLayout.draw(canvas)
            canvas.restore()

            val rightCenterY = y + cardH / 2f
            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.color = accentAmber
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textPaint.textSize = 10.8f
            if (!date.isNullOrEmpty()) {
                canvas.drawText(
                    "$maxLabel   ($rmLabel)",
                    PAGE_WIDTH - MARGIN - padX, rightCenterY - 2f, textPaint
                )
                textPaint.color = textMutedCol
                textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                textPaint.textSize = 8.5f
                canvas.drawText(date, PAGE_WIDTH - MARGIN - padX, rightCenterY + 11f, textPaint)
            } else {
                canvas.drawText(
                    "$maxLabel   ($rmLabel)",
                    PAGE_WIDTH - MARGIN - padX, rightCenterY + 4f, textPaint
                )
            }
            textPaint.textAlign = Paint.Align.LEFT
            y += cardH + 6f
        }

        fun drawMacroVisualCard(
            p: ShareLinkCodec.SharePayload,
            goals: NutritionGoals?,
            en: Boolean
        ) {
            ensureSpace(if (goals != null) 132f else 74f)
            val cardH = if (goals != null) 124f else 66f
            val card = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + cardH)
            fillPaint.color = cardBg
            canvas.drawRoundRect(card, 10f, 10f, fillPaint)
            strokePaint.color = borderCol
            strokePaint.strokeWidth = 1f
            canvas.drawRoundRect(card, 10f, 10f, strokePaint)

            val innerLeft = MARGIN + 14f
            val innerRight = PAGE_WIDTH - MARGIN - 14f
            val barW = innerRight - innerLeft

            textPaint.color = textPrimaryCol
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textPaint.textSize = 10.5f
            canvas.drawText(
                if (en) "Macro distribution (% kcal)" else "Distribución de macros (% kcal)",
                innerLeft, y + 18f, textPaint
            )

            val pCal = p.totalProtein * 4.0
            val cCal = p.totalCarbs * 4.0
            val fCal = p.totalFat * 9.0
            val sum = pCal + cCal + fCal

            val barTop = y + 26f
            val barH = 12f
            fillPaint.color = borderCol
            canvas.drawRoundRect(RectF(innerLeft, barTop, innerRight, barTop + barH), 6f, 6f, fillPaint)

            var pPct = 0
            var cPct = 0
            var fPct = 0
            if (sum > 0.0) {
                pPct = (pCal * 100.0 / sum).roundToInt()
                cPct = min(100 - pPct, (cCal * 100.0 / sum).roundToInt())
                fPct = max(0, 100 - pPct - cPct)

                var x = innerLeft
                val pw = (barW * (pCal / sum)).toFloat()
                val cw = (barW * (cCal / sum)).toFloat()
                val fw = max(0f, barW - pw - cw)

                if (pw > 0.5f) {
                    fillPaint.color = accentBlue
                    canvas.drawRoundRect(RectF(x, barTop, x + pw, barTop + barH), 4f, 4f, fillPaint)
                    x += pw
                }
                if (cw > 0.5f) {
                    fillPaint.color = accentGreen
                    canvas.drawRect(x, barTop, x + cw, barTop + barH, fillPaint)
                    x += cw
                }
                if (fw > 0.5f) {
                    fillPaint.color = accentAmber
                    canvas.drawRoundRect(RectF(x, barTop, x + fw, barTop + barH), 4f, 4f, fillPaint)
                }
            }

            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textPaint.textSize = 9.5f
            val legY = barTop + 26f
            fillPaint.color = accentBlue
            canvas.drawCircle(innerLeft + 4f, legY - 3f, 3.5f, fillPaint)
            textPaint.color = textBodyCol
            canvas.drawText((if (en) "Protein " else "Proteína ") + "$pPct%", innerLeft + 12f, legY, textPaint)

            fillPaint.color = accentGreen
            canvas.drawCircle(innerLeft + 145f, legY - 3f, 3.5f, fillPaint)
            canvas.drawText("Carbs $cPct%", innerLeft + 153f, legY, textPaint)

            fillPaint.color = accentAmber
            canvas.drawCircle(innerLeft + 275f, legY - 3f, 3.5f, fillPaint)
            canvas.drawText((if (en) "Fat " else "Grasas ") + "$fPct%", innerLeft + 283f, legY, textPaint)

            if (goals != null && goals.calories > 0) {
                val gy = legY + 18f
                drawGoalMiniBar(
                    innerLeft, gy, barW * 0.46f,
                    if (en) "Calories goal" else "Meta calorías",
                    p.totalCalories, goals.calories.toDouble(), accentGreen
                )
                drawGoalMiniBar(
                    innerLeft + barW * 0.54f, gy, barW * 0.46f,
                    if (en) "Protein goal" else "Meta proteína",
                    p.totalProtein, goals.proteinGrams.toDouble(), accentBlue
                )
            }

            y += cardH + 14f
        }

        private fun drawGoalMiniBar(
            x: Float,
            top: Float,
            width: Float,
            label: String,
            actual: Double,
            goal: Double,
            color: Int
        ) {
            val ratio = if (goal > 0) min(1.0, actual / goal) else 0.0
            textPaint.color = textMutedCol
            textPaint.textSize = 8.8f
            canvas.drawText(
                String.format(
                    Locale.US, "%s: %.0f / %.0f (%.0f%%)",
                    label, actual, goal, if (goal > 0) actual * 100.0 / goal else 0.0
                ),
                x, top, textPaint
            )

            fillPaint.color = borderCol
            canvas.drawRoundRect(RectF(x, top + 6f, x + width, top + 13f), 3.5f, 3.5f, fillPaint)
            if (ratio > 0.01) {
                fillPaint.color = color
                canvas.drawRoundRect(
                    RectF(x, top + 6f, x + (width * ratio).toFloat(), top + 13f),
                    3.5f, 3.5f, fillPaint
                )
            }
        }

        fun drawSessionVolumeChart(
            volumes: List<AnalyticsData.SessionVolume>,
            unit: String,
            en: Boolean
        ) {
            val maxBars = min(8, volumes.size)
            val slice = volumes.subList(volumes.size - maxBars, volumes.size)
            var maxVol = 1.0
            for (v in slice) {
                maxVol = max(maxVol, WorkoutVolumeCalculator.roundDisplayWeight(v.volumeKg, unit))
            }

            ensureSpace(152f)
            drawSectionTitle(
                if (en) "Recent Session Volume ($unit)" else "Volumen Reciente por Sesión ($unit)",
                minFollowingHeight = 114f
            )
            val box = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 96f)
            fillPaint.color = cardBg
            canvas.drawRoundRect(box, 10f, 10f, fillPaint)

            val chartLeft = MARGIN + 16f
            val chartRight = PAGE_WIDTH - MARGIN - 16f
            val chartBottom = y + 74f
            val maxBarH = 52f
            val slotW = (chartRight - chartLeft) / maxBars
            val barW = min(34f, slotW * 0.56f)

            for (i in 0 until maxBars) {
                val item = slice[i]
                val value = WorkoutVolumeCalculator.roundDisplayWeight(item.volumeKg, unit)
                val bh = max(4.0, (value / maxVol) * maxBarH).toFloat()
                val cx = chartLeft + slotW * i + slotW * 0.5f

                fillPaint.color = accentViolet
                canvas.drawRoundRect(
                    RectF(cx - barW * 0.5f, chartBottom - bh, cx + barW * 0.5f, chartBottom),
                    4f, 4f, fillPaint
                )

                textPaint.textAlign = Paint.Align.CENTER
                textPaint.color = textPrimaryCol
                textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textPaint.textSize = 7.8f
                canvas.drawText(
                    String.format(Locale.US, "%.0f", value), cx, chartBottom - bh - 4f, textPaint
                )

                textPaint.color = textMutedCol
                textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                textPaint.textSize = 7.5f
                val cleanDate = (item.date ?: "").replace("$", "").trim()
                val shortDate = if (cleanDate.length >= 5) {
                    cleanDate.substring(0, 5)
                } else {
                    cleanDate
                }
                canvas.drawText(shortDate, cx, chartBottom + 13f, textPaint)
            }
            textPaint.textAlign = Paint.Align.LEFT
            y += 110f
        }

        fun addVerticalGap(gap: Float) {
            y += gap
        }

        fun drawSubSectionHeader(title: String, meta: String, minFollowingHeight: Float = 76f) {
            val contentW = (PAGE_WIDTH - MARGIN * 2f).roundToInt()
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimaryCol
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = 11.2f
            }
            val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textMutedCol
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                textSize = 9.0f
            }
            val titleLayout = StaticLayout.Builder
                .obtain(title, 0, title.length, titlePaint, contentW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(1.0f, 1.08f)
                .setIncludePad(false)
                .build()
            val metaLayout = if (meta.isNotBlank()) {
                StaticLayout.Builder
                    .obtain(meta, 0, meta.length, metaPaint, contentW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(1.0f, 1.06f)
                    .setIncludePad(false)
                    .build()
            } else null

            val headerH = titleLayout.height + (metaLayout?.let { it.height + 3f } ?: 0f) + 6f
            ensureSpace(headerH + minFollowingHeight)

            canvas.save()
            canvas.translate(MARGIN, y)
            titleLayout.draw(canvas)
            canvas.restore()
            y += titleLayout.height + 2f

            if (metaLayout != null) {
                canvas.save()
                canvas.translate(MARGIN, y)
                metaLayout.draw(canvas)
                canvas.restore()
                y += metaLayout.height + 4f
            } else {
                y += 4f
            }
        }

        fun drawExerciseHeader(name: String, totalVolumeText: String, expectedSetCount: Int = 2) {
            val contentW = PAGE_WIDTH - MARGIN * 2f
            val volW = 92f
            val nameW = max(120, (contentW - volW - 8f).roundToInt())
            val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentBlue
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = 10.5f
            }
            val nameLayout = StaticLayout.Builder
                .obtain(name, 0, name.length, namePaint, nameW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(1.0f, 1.08f)
                .setIncludePad(false)
                .build()
            val headerH = max(18f, nameLayout.height + 6f)
            val rowsToKeepTogether = if (expectedSetCount <= 6) max(1, expectedSetCount) else 3
            ensureSpace(headerH + 26f + 27f * rowsToKeepTogether)

            canvas.save()
            canvas.translate(MARGIN + 2f, y)
            nameLayout.draw(canvas)
            canvas.restore()

            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.color = textPrimaryCol
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textPaint.textSize = 9.5f
            canvas.drawText(totalVolumeText, PAGE_WIDTH - MARGIN - 2f, y + 11f, textPaint)
            textPaint.textAlign = Paint.Align.LEFT
            y += headerH
        }

        fun drawMutedNotice(message: String) {
            ensureSpace(22f)
            textPaint.color = textMutedCol
            textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textPaint.textSize = 9.5f
            canvas.drawText(message, MARGIN + 4f, y + 12f, textPaint)
            y += 22f
        }

        fun drawTableHeader(
            headers: Array<String>,
            widths: FloatArray,
            @Suppress("UNUSED_PARAMETER") bgColor: Int,
            rightAlignedCols: BooleanArray? = null
        ) {
            val cellPadX = 6f
            val cellPadY = 6f
            val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textMutedCol
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = 8.5f
            }

            var maxTextH = 11f
            val layouts = Array(headers.size) { i ->
                val label = headers[i]
                val innerW = max(12, (widths[i] - cellPadX * 2f).roundToInt())
                val align = if (rightAlignedCols != null && i < rightAlignedCols.size && rightAlignedCols[i]) {
                    Layout.Alignment.ALIGN_OPPOSITE
                } else {
                    Layout.Alignment.ALIGN_NORMAL
                }
                StaticLayout.Builder
                    .obtain(label, 0, label.length, headerPaint, innerW)
                    .setAlignment(align)
                    .setLineSpacing(1.0f, 1.05f)
                    .setIncludePad(false)
                    .build()
                    .also { maxTextH = max(maxTextH, it.height.toFloat()) }
            }

            val rowH = max(24f, maxTextH + cellPadY * 2f)
            ensureSpace(rowH + 22f)

            var tableRight = MARGIN
            for (w in widths) tableRight += w

            // Subtle borderless digital header strip (no grid boxes or vertical lines)
            val rect = RectF(MARGIN, y, tableRight, y + rowH)
            fillPaint.color = if (isDarkTheme) DARK_CARD_BG else 0xFFF5F5F7.toInt()
            canvas.drawRoundRect(rect, 6f, 6f, fillPaint)

            var x = MARGIN
            for (i in headers.indices) {
                val ty = y + (rowH - layouts[i].height) / 2f
                canvas.save()
                canvas.translate(x + cellPadX, ty)
                layouts[i].draw(canvas)
                canvas.restore()
                x += widths[i]
            }
            y += rowH + 2f
        }

        fun drawTableRow(
            cells: Array<String>,
            widths: FloatArray,
            @Suppress("UNUSED_PARAMETER") zebra: Boolean,
            repeatHeaders: Array<String>,
            headerBg: Int,
            rightAlignedCols: BooleanArray? = null
        ) {
            val cellPadX = 6f
            val cellPadY = 7f
            val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textBodyCol
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                textSize = 9.2f
            }

            var maxTextH = 12f
            val layouts = Array(cells.size) { i ->
                val value = cells[i]
                val innerW = max(12, (widths[i] - cellPadX * 2f).roundToInt())
                val align = if (rightAlignedCols != null && i < rightAlignedCols.size && rightAlignedCols[i]) {
                    Layout.Alignment.ALIGN_OPPOSITE
                } else {
                    Layout.Alignment.ALIGN_NORMAL
                }
                StaticLayout.Builder
                    .obtain(value, 0, value.length, cellPaint, innerW)
                    .setAlignment(align)
                    .setLineSpacing(1.5f, 1.12f)
                    .setIncludePad(false)
                    .build()
                    .also { maxTextH = max(maxTextH, it.height.toFloat()) }
            }

            val rowH = max(26f, maxTextH + cellPadY * 2f)
            if (y + rowH > PAGE_HEIGHT - 48f) {
                startNewPage(false)
                drawTableHeader(repeatHeaders, widths, headerBg, rightAlignedCols)
            }

            var tableRight = MARGIN
            for (w in widths) tableRight += w

            var x = MARGIN
            for (i in cells.indices) {
                val ty = y + (rowH - layouts[i].height) / 2f
                canvas.save()
                canvas.translate(x + cellPadX, ty)
                layouts[i].draw(canvas)
                canvas.restore()
                x += widths[i]
            }

            // Ultra-subtle hairline below row only (zero vertical lines, zero grid boxes)
            strokePaint.color = borderCol
            strokePaint.strokeWidth = 0.4f
            canvas.drawLine(MARGIN + 4f, y + rowH, tableRight - 4f, y + rowH, strokePaint)
            y += rowH
        }

        fun finish() {
            currentPage?.let {
                drawFooter()
                document.finishPage(it)
                currentPage = null
            }
        }

        companion object {
            private fun drawVectorDumbbellLogo(c: Canvas, x: Float, y: Float, size: Float, color: Int) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = color
                    style = Paint.Style.FILL
                }
                val cy = y + size * 0.5f
                c.drawRoundRect(
                    RectF(x + size * 0.24f, cy - size * 0.08f, x + size * 0.76f, cy + size * 0.08f),
                    2f, 2f, p
                )
                c.drawRoundRect(
                    RectF(x + size * 0.05f, cy - size * 0.34f, x + size * 0.19f, cy + size * 0.34f),
                    3f, 3f, p
                )
                c.drawRoundRect(
                    RectF(x + size * 0.81f, cy - size * 0.34f, x + size * 0.95f, cy + size * 0.34f),
                    3f, 3f, p
                )
                c.drawRoundRect(
                    RectF(x + size * 0.21f, cy - size * 0.24f, x + size * 0.31f, cy + size * 0.24f),
                    2f, 2f, p
                )
                c.drawRoundRect(
                    RectF(x + size * 0.69f, cy - size * 0.24f, x + size * 0.79f, cy + size * 0.24f),
                    2f, 2f, p
                )
            }

            private fun ellipsize(text: String?, maxChars: Int): String {
                if (text == null) return ""
                if (text.length <= maxChars) return text
                return text.substring(0, max(1, maxChars - 1)) + "…"
            }
        }
    }

    // =========================================================================
    // 2. PURE-JAVA PDF 1.4 FALLBACK WRITER (for local JVM unit tests)
    // =========================================================================

    @Throws(IOException::class)
    private fun writePureJavaAccountPdf(
        outputFile: File,
        snapshot: GymRepository.BackupSnapshot,
        english: Boolean,
        weightUnit: String = UnitConverter.UNIT_KG
    ) {
        val unit = resolveEffectiveUnit(weightUnit, null)
        val lines = ArrayList<String>()
        lines.add(if (english) "Gym Core Complete Report" else "Gym Core Reporte Completo")
        lines.add(generatedTimestamp(english))

        lines.add(if (english) "Routines" else "Rutinas")
        for (r in snapshot.routines) {
            if (r.isDeleted) continue
            lines.add("Routine: ${r.name}")
            val configs = RoutineExerciseConfig.fromEntity(r.exerciseNames, r.exerciseConfigsJson)
            for (i in configs.indices) {
                val ex = configs[i]
                lines.add("  ${i + 1}. ${ex.name} | ${ex.targetSets}x${ex.targetReps} | ${ex.formattedRestMmSs}")
            }
        }

        val setsBySessionUuid = HashMap<String, MutableList<SetLogEntity>>()
        for (set in snapshot.sets) {
            if (!set.isDeleted) {
                setsBySessionUuid.getOrPut(set.sessionUuid) { ArrayList() }.add(set)
            }
        }
        lines.add(if (english) "Workout Sessions" else "Sesiones de Entrenamiento")
        for (session in snapshot.sessions) {
            if (session.isDeleted || !session.isFinished) continue
            val ts = session.startTimestamp?.takeIf { it > 0L } ?: session.updatedAt
            lines.add("Session: ${session.sessionName ?: ""} | ${DateTimeFormatHelper.formatDateTime(ts)}")
            val grouped = groupSetsByExerciseInExecutionOrder(setsBySessionUuid[session.uuid] ?: emptyList())
            var idx = 1
            for ((exName, exSets) in grouped) {
                val activeList = exSets.filter { it.isCompleted }.ifEmpty { exSets }
                val exVol = WorkoutVolumeCalculator.sumRoundedDisplayVolumes(activeList, unit, includeWarmups = false)
                lines.add(String.format(Locale.US, "  %d. %s | %.1f %s", idx, exName, exVol.toDouble(), unit))
                for (setIdx in activeList.indices) {
                    val s = activeList[setIdx]
                    val w = WorkoutVolumeCalculator.roundDisplayWeight(max(0.0, s.weightKg), unit)
                    val r = max(0, s.reps)
                    val setVol = WorkoutVolumeCalculator.computeRoundedSetDisplayVolume(max(0.0, s.weightKg), r, unit)
                    lines.add(
                        String.format(
                            Locale.US,
                            "    Serie %d | %s | %.1f %s | %d reps | %.1f %s",
                            setIdx + 1,
                            formatSetTypeLabel(s.setType, english),
                            w,
                            unit,
                            r,
                            setVol.toDouble(),
                            unit
                        )
                    )
                }
                idx++
            }
        }

        lines.add(if (english) "Recent Meals" else "Comidas Registradas")
        for (m in WorkoutVolumeCalculator.sortMealsChronologically(snapshot.meals.filterNot { it.isDeleted })) {
            lines.add("- ${DateTimeFormatHelper.formatDateTime(m.dateEpochMillis)} | ${m.foodName} (${m.calories.roundToLong()} kcal)")
        }

        writePureJavaPdfLines(outputFile, lines)
    }

    @Throws(IOException::class)
    private fun writePureJavaPdf(
        outputFile: File,
        payload: ShareLinkCodec.SharePayload,
        @Suppress("UNUSED_PARAMETER") goals: NutritionGoals?,
        @Suppress("UNUSED_PARAMETER") sessionVolumes: List<AnalyticsData.SessionVolume>?,
        english: Boolean,
        isDarkTheme: Boolean = false,
        weightUnit: String? = null
    ) {
        val effectiveUnit = resolveEffectiveUnit(weightUnit, payload.unit)
        val lines = ArrayList<String>()
        lines.add("Gym Core Report")
        lines.add("Type: ${payload.type.name}")
        when (payload.type) {
            ShareLinkCodec.PayloadType.ROUTINE -> {
                lines.add("Routine: ${payload.title}")
                for (i in payload.exercises.indices) {
                    val ex = payload.exercises[i]
                    lines.add(
                        "${i + 1}. ${ex.name} - ${ex.suggestedSets}" +
                            (if (english) " sets x " else " series x ") +
                            "${ex.targetReps} - ${WorkoutTimerController.formatRestSecondsMmSs(ex.restSeconds)}"
                    )
                }
            }
            ShareLinkCodec.PayloadType.PR -> {
                lines.add("PR: ${payload.title} ${payload.weightKg} kg x ${payload.reps}")
                lines.add("1RM: ${payload.estimated1RMKg} kg")
            }
            ShareLinkCodec.PayloadType.NUTRITION -> {
                lines.add("Date: ${payload.dateLabel}")
                lines.add(
                    String.format(
                        Locale.US, "Totals: %.0f kcal | P %.1fg | C %.1fg | F %.1fg",
                        payload.totalCalories, payload.totalProtein, payload.totalCarbs, payload.totalFat
                    )
                )
                for (m in payload.meals) {
                    lines.add("- ${m.foodName} (${m.calories.roundToLong()} kcal)")
                }
            }
            ShareLinkCodec.PayloadType.ANALYTICS -> {
                lines.add("Period: ${payload.periodLabel} | Sessions: ${payload.sessionsCompleted}")
                lines.add(String.format(Locale.US, "Total Volume: %.1f kg", payload.totalVolumeKg))
                for (ex in payload.analyticsExercises) {
                    lines.add("- ${ex.exerciseName}: max ${ex.maxWeightKg} kg")
                }
            }
            ShareLinkCodec.PayloadType.SESSION -> {
                lines.add("Session: ${payload.title}")
                if (payload.dateLabel.isNotEmpty()) lines.add("Date: ${payload.dateLabel}")
                val unit = if ("LB".equals(payload.unit, ignoreCase = true)) "lb" else "kg"
                for (i in payload.sessionExercises.indices) {
                    val ex = payload.sessionExercises[i]
                    lines.add("${i + 1}. ${ex.name}")
                    for (s in ex.sets) {
                        val dispW = WorkoutVolumeCalculator.roundDisplayWeight(s.weightKg, effectiveUnit)
                        val dispVol = WorkoutVolumeCalculator.computeRoundedSetDisplayVolume(s.weightKg, s.reps, effectiveUnit)
                        val prSuffix = if (s.isPr) " | PR" else ""
                        lines.add(
                            String.format(
                                Locale.US,
                                "  Serie %d | %s | %.1f %s | %d reps | %d %s%s",
                                s.setNumber,
                                formatSetTypeLabel(s.setType, english),
                                dispW,
                                effectiveUnit,
                                s.reps,
                                dispVol,
                                effectiveUnit,
                                prSuffix
                            )
                        )
                    }
                }
            }
        }
        writePureJavaPdfLines(outputFile, lines, isDarkTheme)
    }

    @Throws(IOException::class)
    private fun writePureJavaPdfLines(
        outputFile: File,
        lines: List<String>,
        isDarkTheme: Boolean = false
    ) {
        val linesPerPage = 36
        val pageChunks = if (lines.isEmpty()) listOf(emptyList()) else lines.chunked(linesPerPage)
        val pageCount = pageChunks.size

        val pdf = ByteArrayOutputStream()
        val offsets = ArrayList<Int>()
        writeAscii(pdf, "%PDF-1.4\n")

        // Obj 1: Catalog, Obj 2: Pages, Obj 3: Font, then pairs of (Page, Content) starting at 4
        val pageObjIds = (0 until pageCount).map { 4 + it * 2 }
        val kidsStr = pageObjIds.joinToString(" ") { "$it 0 R" }

        offsets.add(pdf.size())
        writeAscii(pdf, "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")

        offsets.add(pdf.size())
        writeAscii(pdf, "2 0 obj << /Type /Pages /Kids [$kidsStr] /Count $pageCount >> endobj\n")

        offsets.add(pdf.size())
        writeAscii(pdf, "3 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj\n")

        for (pIdx in 0 until pageCount) {
            val pageObjId = 4 + pIdx * 2
            val contentObjId = pageObjId + 1
            val stream = StringBuilder()
            if (isDarkTheme) {
                stream.append("0.04 0.04 0.05 rg 0 0 595 842 re f\n")
            } else {
                stream.append("1 1 1 rg 0 0 595 842 re f\n")
            }
            if (pIdx == 0) {
                stream.append(if (isDarkTheme) "0.08 0.08 0.10 rg 36 748 523 58 re f\n" else "0.04 0.04 0.05 rg 36 748 523 58 re f\n")
                stream.append("1 1 1 rg BT /F1 16 Tf 52 772 Td (Gym Core) Tj ET\n")
            }
            stream.append(if (isDarkTheme) "1 1 1 rg\n" else "0.09 0.09 0.11 rg\n")
            var ty = if (pIdx == 0) 716 else 780
            for (line in pageChunks[pIdx]) {
                stream.append("BT /F1 11 Tf 42 ").append(ty).append(" Td (")
                    .append(escapePdfText(line)).append(") Tj ET\n")
                ty -= 18
            }
            val contentBytes = stream.toString().toByteArray(StandardCharsets.ISO_8859_1)

            offsets.add(pdf.size())
            writeAscii(
                pdf,
                "$pageObjId 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
                    "/Resources << /Font << /F1 3 0 R >> >> /Contents $contentObjId 0 R >> endobj\n"
            )

            offsets.add(pdf.size())
            writeAscii(pdf, "$contentObjId 0 obj << /Length ${contentBytes.size} >> stream\n")
            pdf.write(contentBytes)
            writeAscii(pdf, "endstream endobj\n")
        }

        val xrefPos = pdf.size()
        writeAscii(pdf, "xref\n0 ${offsets.size + 1}\n")
        writeAscii(pdf, "0000000000 65535 f \n")
        for (off in offsets) {
            writeAscii(pdf, String.format(Locale.US, "%010d 00000 n \n", off))
        }
        writeAscii(pdf, "trailer << /Size ${offsets.size + 1} /Root 1 0 R >>\n")
        writeAscii(pdf, "startxref\n$xrefPos\n%%EOF\n")

        val parent = outputFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        FileOutputStream(outputFile).use { fos ->
            fos.write(pdf.toByteArray())
        }
    }

    @Throws(IOException::class)
    private fun writeAscii(out: OutputStream, text: String) {
        out.write(text.toByteArray(StandardCharsets.ISO_8859_1))
    }

    private fun escapePdfText(text: String): String {
        val sb = StringBuilder()
        for (c in text) {
            when {
                c == '(' || c == ')' || c == '\\' -> sb.append('\\').append(c)
                c.code in 32..126 -> sb.append(c)
                else -> sb.append(' ')
            }
        }
        return sb.toString()
    }

    // =========================================================================
    // 3. NATIVE MULTI-SHEET OPENXML EXCEL (.xlsx) GENERATOR (ZipOutputStream)
    // =========================================================================

    private fun buildSheetsForPayload(
        p: ShareLinkCodec.SharePayload,
        goals: NutritionGoals?,
        sessionVolumes: List<AnalyticsData.SessionVolume>?,
        en: Boolean,
        weightUnit: String? = null
    ): List<ExcelSheet> {
        val resolvedUnit = resolveEffectiveUnit(weightUnit, p.unit)
        val sheets = ArrayList<ExcelSheet>()
        when (p.type) {
            ShareLinkCodec.PayloadType.ROUTINE -> {
                val totalSets = p.exercises.sumOf { it.suggestedSets }
                val summary = ExcelSheet(
                    if (en) "Summary" else "Resumen",
                    doubleArrayOf(28.0, 36.0)
                )
                summary.addBannerRow(listOf("Gym Core · ${p.title}"))
                summary.addEmptyRow()
                summary.addHeaderRow(if (en) listOf("Field", "Value") else listOf("Campo", "Valor"))
                summary.addRow(listOf(ExcelCell.str(if (en) "Routine" else "Rutina"), ExcelCell.str(p.title)), 0)
                summary.addRow(listOf(ExcelCell.str(if (en) "Exercises" else "Ejercicios"), ExcelCell.num(p.exercises.size.toDouble())), 3)
                summary.addRow(listOf(ExcelCell.str(if (en) "Total sets" else "Series totales"), ExcelCell.num(totalSets.toDouble())), 0)
                if (p.notes.isNotBlank()) {
                    summary.addRow(listOf(ExcelCell.str(if (en) "Notes" else "Notas"), ExcelCell.str(p.notes)), 3)
                }
                sheets.add(summary)

                val exercisesSheet = ExcelSheet(
                    if (en) "Exercises" else "Ejercicios",
                    doubleArrayOf(8.0, 34.0, 14.0, 16.0, 18.0)
                )
                exercisesSheet.addBannerRow(listOf("Gym Core · ${p.title}"))
                exercisesSheet.addEmptyRow()
                exercisesSheet.addHeaderRow(
                    if (en) listOf("#", "Exercise", "Sets", "Reps", "Rest (mm:ss)")
                    else listOf("#", "Ejercicio", "Series", "Repeticiones", "Descanso (mm:ss)")
                )
                for (i in p.exercises.indices) {
                    val ex = p.exercises[i]
                    exercisesSheet.addRow(
                        listOf(
                            ExcelCell.num((i + 1).toDouble()),
                            ExcelCell.str(ex.name),
                            ExcelCell.num(ex.suggestedSets.toDouble()),
                            ExcelCell.str(ex.targetReps),
                            ExcelCell.str(WorkoutTimerController.formatRestSecondsMmSs(ex.restSeconds))
                        ),
                        if (i % 2 == 1) 3 else 0
                    )
                }
                sheets.add(exercisesSheet)
            }

            ShareLinkCodec.PayloadType.PR -> {
                val unit = resolvedUnit
                val sheet = ExcelSheet(
                    if (en) "Personal Record" else "Record Personal",
                    doubleArrayOf(30.0, 18.0, 14.0, 18.0, 18.0)
                )
                sheet.addBannerRow(listOf("Gym Core · PR · ${p.title}"))
                sheet.addEmptyRow()
                sheet.addHeaderRow(
                    if (en) listOf("Exercise", "Weight ($unit)", "Reps", "Est. 1RM ($unit)", "Date")
                    else listOf("Ejercicio", "Peso ($unit)", "Reps", "1RM Est. ($unit)", "Fecha")
                )
                sheet.addRow(
                    listOf(
                        ExcelCell.str(p.title),
                        ExcelCell.num(round1(convertWeight(p.weightKg, unit))),
                        ExcelCell.num(p.reps.toDouble()),
                        ExcelCell.num(round1(convertWeight(p.estimated1RMKg, unit))),
                        ExcelCell.str(p.dateLabel)
                    ),
                    4
                )
                sheets.add(sheet)
            }

            ShareLinkCodec.PayloadType.NUTRITION -> {
                val summary = ExcelSheet(
                    if (en) "Daily Summary" else "Resumen Diario",
                    doubleArrayOf(24.0, 16.0, 16.0, 16.0)
                )
                summary.addBannerRow(
                    listOf(
                        "Gym Core · " + (if (en) "Nutrition Summary" else "Resumen Nutricional") +
                            if (p.dateLabel.isEmpty()) "" else " (${p.dateLabel})"
                    )
                )
                summary.addEmptyRow()
                summary.addHeaderRow(
                    if (en) listOf("Metric", "Consumed", "Daily Goal", "Progress (%)")
                    else listOf("Métrica", "Consumido", "Meta Diaria", "Avance (%)")
                )

                val calGoal = goals?.calories?.toDouble() ?: 0.0
                val proGoal = goals?.proteinGrams?.toDouble() ?: 0.0
                val carbGoal = goals?.carbsGrams?.toDouble() ?: 0.0
                val fatGoal = goals?.fatGrams?.toDouble() ?: 0.0

                summary.addRow(
                    listOf(
                        ExcelCell.str(if (en) "Calories (kcal)" else "Calorías (kcal)"),
                        ExcelCell.num(round1(p.totalCalories)),
                        ExcelCell.num(round1(calGoal)),
                        ExcelCell.num(pct(p.totalCalories, calGoal))
                    ),
                    4
                )
                summary.addRow(
                    listOf(
                        ExcelCell.str(if (en) "Protein (g)" else "Proteína (g)"),
                        ExcelCell.num(round1(p.totalProtein)),
                        ExcelCell.num(round1(proGoal)),
                        ExcelCell.num(pct(p.totalProtein, proGoal))
                    ),
                    0
                )
                summary.addRow(
                    listOf(
                        ExcelCell.str(if (en) "Carbohydrates (g)" else "Carbohidratos (g)"),
                        ExcelCell.num(round1(p.totalCarbs)),
                        ExcelCell.num(round1(carbGoal)),
                        ExcelCell.num(pct(p.totalCarbs, carbGoal))
                    ),
                    3
                )
                summary.addRow(
                    listOf(
                        ExcelCell.str(if (en) "Fat (g)" else "Grasas (g)"),
                        ExcelCell.num(round1(p.totalFat)),
                        ExcelCell.num(round1(fatGoal)),
                        ExcelCell.num(pct(p.totalFat, fatGoal))
                    ),
                    0
                )
                sheets.add(summary)

                val mealsSheet = ExcelSheet(
                    if (en) "Meals" else "Comidas",
                    doubleArrayOf(16.0, 34.0, 14.0, 14.0, 14.0, 14.0)
                )
                mealsSheet.addBannerRow(
                    listOf(if (en) "Logged Meals Detail" else "Detalle de Comidas Registradas")
                )
                mealsSheet.addEmptyRow()
                mealsSheet.addHeaderRow(
                    if (en) listOf("Meal type", "Food item", "Calories", "Protein (g)", "Carbs (g)", "Fat (g)")
                    else listOf("Tiempo", "Alimento", "Calorías", "Proteína (g)", "Carbs (g)", "Grasas (g)")
                )
                for (i in p.meals.indices) {
                    val m = p.meals[i]
                    mealsSheet.addRow(
                        listOf(
                            ExcelCell.str(formatMealTypeLabel(m.mealType, en)),
                            ExcelCell.str(m.foodName),
                            ExcelCell.num(round1(m.calories)),
                            ExcelCell.num(round1(m.proteinGrams)),
                            ExcelCell.num(round1(m.carbsGrams)),
                            ExcelCell.num(round1(m.fatGrams))
                        ),
                        if (i % 2 == 1) 3 else 0
                    )
                }
                sheets.add(mealsSheet)
            }

            ShareLinkCodec.PayloadType.ANALYTICS -> {
                val unit = resolvedUnit

                // Sheet 1: Summary / Resumen
                val summary = ExcelSheet(
                    if (en) "Summary" else "Resumen",
                    doubleArrayOf(28.0, 22.0)
                )
                summary.addBannerRow(
                    listOf("Gym Core · " + (if (en) "Analytics Report" else "Reporte de Análisis") + " (${p.periodLabel})")
                )
                summary.addEmptyRow()
                summary.addHeaderRow(if (en) listOf("Metric", "Value") else listOf("Métrica", "Valor"))
                summary.addRow(listOf(ExcelCell.str(if (en) "Period" else "Periodo"), ExcelCell.str(p.periodLabel)), 0)
                summary.addRow(listOf(ExcelCell.str(if (en) "Completed sessions" else "Sesiones completadas"), ExcelCell.num(p.sessionsCompleted.toDouble())), 3)
                summary.addRow(listOf(ExcelCell.str(if (en) "Total volume ($unit)" else "Volumen total ($unit)"), ExcelCell.num(round1(convertWeight(p.totalVolumeKg, unit)))), 0)
                summary.addRow(listOf(ExcelCell.str(if (en) "Tracked exercises" else "Ejercicios registrados"), ExcelCell.num(p.analyticsExercises.size.toDouble())), 3)
                sheets.add(summary)

                // Sheet 2: Sessions / Sesiones
                val volSheet = ExcelSheet(
                    if (en) "Sessions" else "Sesiones",
                    doubleArrayOf(22.0, 22.0)
                )
                volSheet.addBannerRow(
                    listOf(if (en) "Session Volume History" else "Historial de Volumen por Sesión")
                )
                volSheet.addEmptyRow()
                volSheet.addHeaderRow(
                    if (en) listOf("Date", "Volume ($unit)")
                    else listOf("Fecha", "Volumen ($unit)")
                )
                if (sessionVolumes != null) {
                    for (i in sessionVolumes.indices) {
                        val v = sessionVolumes[i]
                        volSheet.addRow(
                            listOf(
                                ExcelCell.str(v.date),
                                ExcelCell.num(round1(convertWeight(v.volumeKg, unit)))
                            ),
                            if (i % 2 == 1) 3 else 0
                        )
                    }
                }
                sheets.add(volSheet)

                // Sheet 3: Personal Records / Récords PR
                val prs = ExcelSheet(
                    if (en) "Personal Records" else "Records PR",
                    doubleArrayOf(34.0, 16.0, 18.0, 14.0, 20.0)
                )
                prs.addBannerRow(
                    listOf("Gym Core · " + (if (en) "Personal Records" else "Récords Personales"))
                )
                prs.addEmptyRow()
                prs.addHeaderRow(
                    if (en) listOf("Exercise", "Max ($unit)", "Est. 1RM ($unit)", "Sets", "Last date")
                    else listOf("Ejercicio", "Máx ($unit)", "1RM Est. ($unit)", "Series", "Fecha")
                )
                for (i in p.analyticsExercises.indices) {
                    val ex = p.analyticsExercises[i]
                    prs.addRow(
                        listOf(
                            ExcelCell.str(ex.exerciseName),
                            ExcelCell.num(round1(convertWeight(ex.maxWeightKg, unit))),
                            ExcelCell.num(round1(convertWeight(ex.estimated1RMKg, unit))),
                            ExcelCell.num(ex.latestSetsCount.toDouble()),
                            ExcelCell.str(ex.latestDate)
                        ),
                        if (i % 2 == 1) 3 else 0
                    )
                }
                sheets.add(prs)
            }

            ShareLinkCodec.PayloadType.SESSION -> {
                val unit = resolvedUnit
                val totalSets = p.sessionExercises.sumOf { it.sets.size }
                var totalVolDisplay = 0L
                for (ex in p.sessionExercises) {
                    for (s in ex.sets) {
                        if (!WorkoutVolumeCalculator.isWarmup(s.setType)) {
                            totalVolDisplay += WorkoutVolumeCalculator.computeRoundedSetDisplayVolume(
                                s.weightKg, s.reps, unit
                            )
                        }
                    }
                }

                // Sheet 1: Resumen / Summary
                val summary = ExcelSheet(
                    if (en) "Summary" else "Resumen",
                    doubleArrayOf(28.0, 36.0)
                )
                summary.addBannerRow(listOf("Gym Core · ${p.title}"))
                summary.addEmptyRow()
                summary.addHeaderRow(if (en) listOf("Field", "Value") else listOf("Campo", "Valor"))
                summary.addRow(listOf(ExcelCell.str(if (en) "Workout" else "Entrenamiento"), ExcelCell.str(p.title)), 0)
                if (p.category.isNotBlank()) {
                    summary.addRow(listOf(ExcelCell.str(if (en) "Category" else "Categoría"), ExcelCell.str(p.category)), 3)
                }
                if (p.dateLabel.isNotBlank()) {
                    summary.addRow(listOf(ExcelCell.str(if (en) "Date" else "Fecha"), ExcelCell.str(p.dateLabel)), 0)
                }
                if (p.durationSeconds > 0L) {
                    summary.addRow(
                        listOf(
                            ExcelCell.str(if (en) "Duration" else "Duración"),
                            ExcelCell.str(UnitConverter.formatDuration(p.durationSeconds))
                        ),
                        3
                    )
                }
                summary.addRow(
                    listOf(
                        ExcelCell.str(if (en) "Exercises" else "Ejercicios"),
                        ExcelCell.num(p.sessionExercises.size.toDouble())
                    ),
                    0
                )
                summary.addRow(
                    listOf(
                        ExcelCell.str(if (en) "Total sets" else "Series totales"),
                        ExcelCell.num(totalSets.toDouble())
                    ),
                    3
                )
                summary.addRow(
                    listOf(
                        ExcelCell.str(if (en) "Total volume ($unit)" else "Volumen total ($unit)"),
                        ExcelCell.num(totalVolDisplay.toDouble())
                    ),
                    4
                )
                sheets.add(summary)

                // Sheet 2: Detalle de series / Set Details
                val details = ExcelSheet(
                    if (en) "Set Details" else "Detalle de series",
                    doubleArrayOf(32.0, 10.0, 16.0, 14.0, 10.0, 16.0, 10.0, 28.0)
                )
                details.addBannerRow(listOf("Gym Core · ${p.title}"))
                details.addEmptyRow()
                details.addHeaderRow(
                    if (en) listOf("Exercise", "Set", "Type", "Weight ($unit)", "Reps", "Volume ($unit)", "PR", "Notes")
                    else listOf("Ejercicio", "Serie", "Tipo", "Peso ($unit)", "Reps", "Volumen ($unit)", "PR", "Notas")
                )
                var rowIdx = 0
                for (exIdx in p.sessionExercises.indices) {
                    if (exIdx > 0) details.addEmptyRow()
                    val ex = p.sessionExercises[exIdx]
                    for (s in ex.sets) {
                        val dispW = WorkoutVolumeCalculator.roundDisplayWeight(s.weightKg, unit)
                        val dispVol = WorkoutVolumeCalculator.computeRoundedSetDisplayVolume(s.weightKg, s.reps, unit).toDouble()
                        details.addRow(
                            listOf(
                                ExcelCell.str(ex.name),
                                ExcelCell.num(s.setNumber.toDouble()),
                                ExcelCell.str(formatSetTypeLabel(s.setType, en)),
                                ExcelCell.num(dispW),
                                ExcelCell.num(s.reps.toDouble()),
                                ExcelCell.num(dispVol),
                                ExcelCell.str(if (s.isPr) "PR" else ""),
                                ExcelCell.str(s.notes)
                            ),
                            if (rowIdx % 2 == 1) 3 else 0
                        )
                        rowIdx++
                    }
                }
                sheets.add(details)
            }
        }
        return sheets
    }

    @JvmStatic
    @Throws(IOException::class)
    internal fun writeXlsxWorkbook(outputFile: File, sheets: List<ExcelSheet>) {
        val parent = outputFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
            putZipEntry(zos, "[Content_Types].xml", buildContentTypesXml(sheets.size))
            putZipEntry(zos, "_rels/.rels", buildRootRelsXml())
            putZipEntry(zos, "xl/workbook.xml", buildWorkbookXml(sheets))
            putZipEntry(zos, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(sheets.size))
            putZipEntry(zos, "xl/styles.xml", buildStylesXml())
            for (i in sheets.indices) {
                putZipEntry(zos, "xl/worksheets/sheet${i + 1}.xml", buildWorksheetXml(sheets[i]))
            }
        }
    }

    @Throws(IOException::class)
    private fun putZipEntry(zos: ZipOutputStream, path: String, content: String) {
        zos.putNextEntry(ZipEntry(path))
        zos.write(content.toByteArray(StandardCharsets.UTF_8))
        zos.closeEntry()
    }

    private fun buildContentTypesXml(sheetCount: Int): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            .append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
            .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
            .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
            .append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
            .append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
        for (i in 1..sheetCount) {
            sb.append("<Override PartName=\"/xl/worksheets/sheet").append(i)
                .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
        }
        sb.append("</Types>")
        return sb.toString()
    }

    private fun buildRootRelsXml(): String =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
            "</Relationships>"

    private fun buildWorkbookXml(sheets: List<ExcelSheet>): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            .append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ")
            .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">")
            .append("<sheets>")
        for (i in sheets.indices) {
            sb.append("<sheet name=\"").append(escapeXml(sanitizeSheetName(sheets[i].name)))
                .append("\" sheetId=\"").append(i + 1)
                .append("\" r:id=\"rId").append(i + 1).append("\"/>")
        }
        sb.append("</sheets></workbook>")
        return sb.toString()
    }

    private fun buildWorkbookRelsXml(sheetCount: Int): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            .append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
        for (i in 1..sheetCount) {
            sb.append("<Relationship Id=\"rId").append(i)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                .append(i).append(".xml\"/>")
        }
        sb.append("<Relationship Id=\"rId").append(sheetCount + 1)
            .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
            .append("</Relationships>")
        return sb.toString()
    }

    private fun buildStylesXml(): String =
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
            "<fonts count=\"4\">" +
            // fontId 0: regular data & lists (10pt Calibri, dark charcoal #111827)
            "<font><sz val=\"10\"/><color rgb=\"FF111827\"/><name val=\"Calibri\"/></font>" +
            // fontId 1: sheet main title / section banner (13pt bold Calibri, white #FFFFFF)
            "<font><b/><sz val=\"13\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font>" +
            // fontId 2: table column headers (10pt bold Calibri, white #FFFFFF)
            "<font><b/><sz val=\"10\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font>" +
            // fontId 3: totals / summary / highlighted row (10pt bold Calibri, #111827)
            "<font><b/><sz val=\"10\"/><color rgb=\"FF111827\"/><name val=\"Calibri\"/></font>" +
            "</fonts>" +
            "<fills count=\"7\">" +
            "<fill><patternFill patternType=\"none\"/></fill>" +
            "<fill><patternFill patternType=\"gray125\"/></fill>" +
            // fillId 2: formal navy title/section bar (#1B365D)
            "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF1B365D\"/><bgColor indexed=\"64\"/></patternFill></fill>" +
            // fillId 3: formal slate/steel dark header (#243B53)
            "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF243B53\"/><bgColor indexed=\"64\"/></patternFill></fill>" +
            // fillId 4: subtle zebra row (#F4F6F9)
            "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFF4F6F9\"/><bgColor indexed=\"64\"/></patternFill></fill>" +
            // fillId 5: soft neutral highlight / summary / totals (#EBF0F5)
            "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFEBF0F5\"/><bgColor indexed=\"64\"/></patternFill></fill>" +
            // fillId 6: explicit crisp white background (#FFFFFF)
            "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFFFFFFF\"/><bgColor indexed=\"64\"/></patternFill></fill>" +
            "</fills>" +
            "<borders count=\"2\">" +
            "<border><left/><right/><top/><bottom/><diagonal/></border>" +
            "<border>" +
            "<left style=\"thin\"><color rgb=\"FFCBD5E1\"/></left>" +
            "<right style=\"thin\"><color rgb=\"FFCBD5E1\"/></right>" +
            "<top style=\"thin\"><color rgb=\"FFCBD5E1\"/></top>" +
            "<bottom style=\"thin\"><color rgb=\"FFCBD5E1\"/></bottom>" +
            "<diagonal/>" +
            "</border>" +
            "</borders>" +
            "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
            "<cellXfs count=\"8\">" +
            // s=0: text cell (even row, white #FFFFFF, left, vertical center, thin #CBD5E1 border)
            "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"6\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\" wrapText=\"1\"/></xf>" +
            // s=1: main title banner (navy #1B365D, 13pt bold white, left, vertical center)
            "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\" wrapText=\"1\"/></xf>" +
            // s=2: table column header (dark slate #243B53, 10pt bold white, center, vertical center)
            "<xf numFmtId=\"0\" fontId=\"2\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\" wrapText=\"1\"/></xf>" +
            // s=3: text cell (zebra odd row #F4F6F9, left, vertical center)
            "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"4\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\" wrapText=\"1\"/></xf>" +
            // s=4: summary / totals text cell (soft neutral #EBF0F5, 10pt bold #111827, left, vertical center)
            "<xf numFmtId=\"0\" fontId=\"3\" fillId=\"5\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\" wrapText=\"1\"/></xf>" +
            // s=5: numeric cell (even row, white #FFFFFF, right, vertical center)
            "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"6\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\" wrapText=\"1\"/></xf>" +
            // s=6: numeric cell (zebra odd row #F4F6F9, right, vertical center)
            "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"4\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\" wrapText=\"1\"/></xf>" +
            // s=7: summary / totals numeric cell (soft neutral #EBF0F5, 10pt bold #111827, right, vertical center)
            "<xf numFmtId=\"0\" fontId=\"3\" fillId=\"5\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"right\" vertical=\"center\" wrapText=\"1\"/></xf>" +
            "</cellXfs>" +
            "</styleSheet>"

    private fun buildWorksheetXml(sheet: ExcelSheet): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")

        if (sheet.freezeRow > 0) {
            sb.append("<sheetViews><sheetView workbookViewId=\"0\">")
                .append("<pane ySplit=\"").append(sheet.freezeRow)
                .append("\" topLeftCell=\"A").append(sheet.freezeRow + 1)
                .append("\" activePane=\"bottomLeft\" state=\"frozen\"/>")
                .append("</sheetView></sheetViews>")
        }

        // Auto-compute generous column widths from actual content + padding so nothing truncates or shows ###
        val maxCols = max(
            sheet.columnWidths?.size ?: 0,
            sheet.rows.maxOfOrNull { it.cells.size } ?: 0
        )
        if (maxCols > 0) {
            sb.append("<cols>")
            for (c in 0 until maxCols) {
                val baseW = sheet.columnWidths?.getOrNull(c) ?: 16.0
                var maxLen = 0
                for (r in sheet.rows) {
                    if (r.styleIndex == 1) continue // Banner spans row 1, don't bloat col A
                    val cell = r.cells.getOrNull(c) ?: continue
                    val len = if (cell.isNumeric) formatExcelNumber(cell.numValue).length else cell.strValue.length
                    if (len > maxLen) maxLen = len
                }
                val computed = min(48.0, max(baseW, maxLen + 5.0))
                sb.append("<col min=\"").append(c + 1).append("\" max=\"").append(c + 1)
                    .append("\" width=\"").append(String.format(Locale.US, "%.1f", computed))
                    .append("\" customWidth=\"1\"/>")
            }
            sb.append("</cols>")
        }

        val mergeRefs = ArrayList<String>()
        sb.append("<sheetData>")
        for (r in sheet.rows.indices) {
            val row = sheet.rows[r]
            val rowNum = r + 1
            sb.append("<row r=\"").append(rowNum)
                .append("\" ht=\"").append(String.format(Locale.US, "%.1f", row.heightPt))
                .append("\" customHeight=\"1\">")
            if (row.styleIndex == 1 && row.cells.size == 1 && maxCols > 1) {
                // Span formal navy banner cleanly across all table columns
                mergeRefs.add("A$rowNum:${columnRef(maxCols - 1)}$rowNum")
                for (c in 0 until maxCols) {
                    val ref = columnRef(c) + rowNum
                    val text = if (c == 0) row.cells[0].strValue else ""
                    sb.append("<c r=\"").append(ref).append("\" s=\"1\" t=\"inlineStr\"><is><t>")
                        .append(escapeXml(text)).append("</t></is></c>")
                }
            } else {
                for (c in row.cells.indices) {
                    val cell = row.cells[c]
                    val ref = columnRef(c) + rowNum
                    val cellStyle = when {
                        cell.isNumeric && row.styleIndex == 0 -> 5
                        cell.isNumeric && row.styleIndex == 3 -> 6
                        cell.isNumeric && row.styleIndex == 4 -> 7
                        else -> row.styleIndex
                    }
                    if (cell.isNumeric) {
                        sb.append("<c r=\"").append(ref).append("\" s=\"").append(cellStyle)
                            .append("\"><v>").append(formatExcelNumber(cell.numValue)).append("</v></c>")
                    } else {
                        sb.append("<c r=\"").append(ref).append("\" s=\"").append(cellStyle)
                            .append("\" t=\"inlineStr\"><is><t>")
                            .append(escapeXml(cell.strValue)).append("</t></is></c>")
                    }
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData>")
        if (mergeRefs.isNotEmpty()) {
            sb.append("<mergeCells count=\"").append(mergeRefs.size).append("\">")
            for (ref in mergeRefs) {
                sb.append("<mergeCell ref=\"").append(ref).append("\"/>")
            }
            sb.append("</mergeCells>")
        }
        sb.append("</worksheet>")
        return sb.toString()
    }

    private fun columnRef(zeroBasedCol: Int): String {
        val sb = StringBuilder()
        var col = zeroBasedCol
        while (col >= 0) {
            sb.insert(0, ('A'.code + (col % 26)).toChar())
            col = (col / 26) - 1
        }
        return sb.toString()
    }

    private fun sanitizeSheetName(raw: String?): String {
        var clean = (raw ?: "Sheet").replace(Regex("[:\\\\/?*\\[\\]]"), " ").trim()
        if (clean.isEmpty()) clean = "Sheet"
        return if (clean.length > 31) clean.substring(0, 31) else clean
    }

    private fun formatExcelNumber(value: Double): String {
        if (!value.isFinite()) return "0"
        return if (abs(value - Math.rint(value)) < 1e-6) {
            value.roundToLong().toString()
        } else {
            String.format(Locale.US, "%.2f", value)
        }
    }

    private fun escapeXml(input: String?): String {
        if (input == null) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> if (ch.code >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    private fun formatSetTypeLabel(rawType: String?, english: Boolean): String {
        val type = SetType.fromValue(rawType)
        return if (english) {
            when (type) {
                SetType.WARMUP -> "Warm-up"
                SetType.FAILURE -> "Failure"
                SetType.DROPSET -> "Drop set"
                SetType.NORMAL -> "Effective"
            }
        } else {
            type.displayName()
        }
    }

    private fun formatMealTypeLabel(raw: String?, english: Boolean): String {
        if (raw == null) return if (english) "Lunch" else "Comida"
        return when (raw.uppercase(Locale.US)) {
            "DESAYUNO" -> if (english) "Breakfast" else "Desayuno"
            "COMIDA" -> if (english) "Lunch" else "Comida"
            "CENA" -> if (english) "Dinner" else "Cena"
            "SNACK" -> "Snack"
            else -> raw
        }
    }

    private fun convertWeight(kg: Double, unit: String): Double =
        if ("lb".equals(unit, ignoreCase = true)) kg * 2.2046226218 else kg

    private fun round1(v: Double): Double = Math.round(v * 10.0) / 10.0

    private fun pct(consumed: Double, goal: Double): Double =
        if (goal > 0) Math.round((consumed * 1000.0) / goal) / 10.0 else 0.0

    internal class ExcelSheet(
        val name: String,
        val columnWidths: DoubleArray?
    ) {
        val rows = ArrayList<ExcelRow>()
        var freezeRow: Int = 0

        fun addBannerRow(values: List<String>) {
            rows.add(ExcelRow(values.map { ExcelCell.str(it) }, 1, 28.0))
        }

        fun addHeaderRow(values: List<String>) {
            rows.add(ExcelRow(values.map { ExcelCell.str(it) }, 2, 24.0))
            if (freezeRow == 0) {
                freezeRow = rows.size
            }
        }

        fun addRow(cells: List<ExcelCell>, styleIndex: Int) {
            rows.add(ExcelRow(cells, styleIndex, 20.0))
        }

        fun addEmptyRow() {
            rows.add(ExcelRow(emptyList(), 0, 12.0))
        }
    }

    internal class ExcelRow(
        val cells: List<ExcelCell>,
        val styleIndex: Int,
        val heightPt: Double = 20.0
    )

    internal class ExcelCell private constructor(
        val isNumeric: Boolean,
        val strValue: String,
        val numValue: Double
    ) {
        companion object {
            fun str(value: String?): ExcelCell = ExcelCell(false, value ?: "", 0.0)
            fun num(value: Double): ExcelCell = ExcelCell(true, "", value)
        }
    }

    private fun formatRoutineExercisesSummary(r: RoutineEntity): String {
        val configs = RoutineExerciseConfig.fromEntity(r.exerciseNames, r.exerciseConfigsJson)
        if (configs.isEmpty()) {
            val rawNames = r.exerciseNames
            return if (rawNames.isNullOrEmpty()) "-" else rawNames
        }
        val sb = StringBuilder()
        for (i in configs.indices) {
            val c = configs[i]
            if (i > 0) sb.append(", ")
            sb.append(i + 1).append(". ").append(c.name).append(" (")
            if (c.targetWeightKg > 0.0) {
                sb.append(String.format(Locale.US, "%.1f kg · ", c.targetWeightKg))
            }
            sb.append(c.targetSets).append("x").append(c.targetReps)
                .append(" · ").append(c.formattedRestMmSs).append(")")
        }
        return sb.toString()
    }

    // ==================== REPORTES NUTRICIONALES POR PERIODO E IMPRESIÓN ====================

    enum class NutritionExportPeriod {
        DAY,
        WEEK,
        MONTH,
        YEAR
    }

    data class NutritionDaySummary(
        val dayEpochMillis: Long,
        val dateLabel: String,
        val mealCount: Int,
        val calories: Double,
        val proteinGrams: Double,
        val carbsGrams: Double,
        val fatGrams: Double
    )

    data class NutritionPeriodReport(
        val period: NutritionExportPeriod,
        val periodTitle: String,
        val rangeLabel: String,
        val totalDaysWithLogs: Int,
        val totalMeals: Int,
        val totalCalories: Double,
        val totalProtein: Double,
        val totalCarbs: Double,
        val totalFat: Double,
        val avgDailyCalories: Double,
        val avgDailyProtein: Double,
        val avgDailyCarbs: Double,
        val avgDailyFat: Double,
        val dailyBreakdown: List<NutritionDaySummary>,
        val meals: List<MealLogEntity>
    )

    @JvmStatic
    fun computeNutritionPeriodBounds(
        anchorEpochMillis: Long,
        period: NutritionExportPeriod
    ): Pair<Long, Long> {
        val safe = if (anchorEpochMillis > 0L) anchorEpochMillis else System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            timeInMillis = safe
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return when (period) {
            NutritionExportPeriod.DAY -> {
                val start = cal.timeInMillis
                cal.add(Calendar.DAY_OF_MONTH, 1)
                start to cal.timeInMillis
            }
            NutritionExportPeriod.WEEK -> {
                val endCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
                cal.add(Calendar.DAY_OF_MONTH, -6)
                cal.timeInMillis to endCal.timeInMillis
            }
            NutritionExportPeriod.MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                val start = cal.timeInMillis
                cal.add(Calendar.MONTH, 1)
                start to cal.timeInMillis
            }
            NutritionExportPeriod.YEAR -> {
                cal.set(Calendar.MONTH, Calendar.JANUARY)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                val start = cal.timeInMillis
                cal.add(Calendar.YEAR, 1)
                start to cal.timeInMillis
            }
        }
    }

    @JvmStatic
    fun buildNutritionPeriodReport(
        meals: List<MealLogEntity>,
        anchorEpochMillis: Long,
        period: NutritionExportPeriod,
        english: Boolean
    ): NutritionPeriodReport {
        val (startMs, endMs) = computeNutritionPeriodBounds(anchorEpochMillis, period)
        val locale = if (english) Locale.US else Locale.forLanguageTag("es-MX")
        val filtered = meals
            .filter { !it.isDeleted && it.dateEpochMillis in startMs until endMs }
            .sortedWith(compareBy<MealLogEntity> { it.dateEpochMillis }.thenBy { it.id })

        val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val byDay = LinkedHashMap<String, MutableList<MealLogEntity>>()
        for (m in filtered) {
            val key = dayFmt.format(Date(m.dateEpochMillis))
            byDay.getOrPut(key) { ArrayList() }.add(m)
        }

        val dailySummaries = ArrayList<NutritionDaySummary>(byDay.size)
        var totalCal = 0.0
        var totalP = 0.0
        var totalC = 0.0
        var totalF = 0.0

        for ((_, dayMeals) in byDay) {
            var dCal = 0.0
            var dP = 0.0
            var dC = 0.0
            var dF = 0.0
            for (m in dayMeals) {
                dCal += m.calories
                dP += m.proteinGrams
                dC += m.carbsGrams
                dF += m.fatGrams
            }
            totalCal += dCal
            totalP += dP
            totalC += dC
            totalF += dF
            val sampleEpoch = dayMeals[0].dateEpochMillis
            dailySummaries.add(
                NutritionDaySummary(
                    dayEpochMillis = sampleEpoch,
                    dateLabel = DateTimeFormatHelper.formatDateOnly(sampleEpoch, locale),
                    mealCount = dayMeals.size,
                    calories = dCal,
                    proteinGrams = round1(dP),
                    carbsGrams = round1(dC),
                    fatGrams = round1(dF)
                )
            )
        }

        val activeDays = dailySummaries.size
        val div = max(1, activeDays).toDouble()
        val lastIncludedDayMs = endMs - 1L
        val rangeLabel = if (period == NutritionExportPeriod.DAY) {
            DateTimeFormatHelper.formatDateOnly(startMs, locale)
        } else {
            "${DateTimeFormatHelper.formatDateOnly(startMs, locale)} – ${DateTimeFormatHelper.formatDateOnly(lastIncludedDayMs, locale)}"
        }
        val periodTitle = when (period) {
            NutritionExportPeriod.DAY -> if (english) "Nutrition report · Day" else "Reporte nutricional · Día"
            NutritionExportPeriod.WEEK -> if (english) "Nutrition report · Week" else "Reporte nutricional · Semana"
            NutritionExportPeriod.MONTH -> if (english) "Nutrition report · Month" else "Reporte nutricional · Mes"
            NutritionExportPeriod.YEAR -> if (english) "Nutrition report · Year" else "Reporte nutricional · Año"
        }

        return NutritionPeriodReport(
            period = period,
            periodTitle = periodTitle,
            rangeLabel = rangeLabel,
            totalDaysWithLogs = activeDays,
            totalMeals = filtered.size,
            totalCalories = totalCal,
            totalProtein = round1(totalP),
            totalCarbs = round1(totalC),
            totalFat = round1(totalF),
            avgDailyCalories = if (activeDays > 0) totalCal / div else 0.0,
            avgDailyProtein = if (activeDays > 0) round1(totalP / div) else 0.0,
            avgDailyCarbs = if (activeDays > 0) round1(totalC / div) else 0.0,
            avgDailyFat = if (activeDays > 0) round1(totalF / div) else 0.0,
            dailyBreakdown = dailySummaries,
            meals = filtered
        )
    }

    private fun formatOneDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)

    @JvmStatic
    @Throws(IOException::class)
    fun exportNutritionPeriodToPdf(
        context: Context,
        report: NutritionPeriodReport,
        goals: NutritionGoals?,
        english: Boolean,
        isDarkTheme: Boolean = false
    ): File {
        val dir = getExportsDir(context)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val file = File(dir, "gymcore_nutrition_${report.period.name.lowercase(Locale.US)}_$stamp.pdf")
        writeNutritionPeriodPdf(file, report, goals, english, isDarkTheme)
        return file
    }

    @JvmStatic
    @Throws(IOException::class)
    fun writeNutritionPeriodPdf(
        outputFile: File,
        report: NutritionPeriodReport,
        goals: NutritionGoals?,
        english: Boolean,
        isDarkTheme: Boolean = false
    ) {
        try {
            writeAndroidNutritionPeriodPdf(outputFile, report, goals, english, isDarkTheme)
        } catch (_: RuntimeException) {
            writeFallbackNutritionPeriodPdf(outputFile, report, goals, english, isDarkTheme)
        } catch (_: LinkageError) {
            writeFallbackNutritionPeriodPdf(outputFile, report, goals, english, isDarkTheme)
        }
    }

    @Throws(IOException::class)
    private fun writeAndroidNutritionPeriodPdf(
        outputFile: File,
        report: NutritionPeriodReport,
        @Suppress("UNUSED_PARAMETER") goals: NutritionGoals?,
        english: Boolean,
        isDarkTheme: Boolean
    ) {
        val doc = PdfDocument()
        try {
            val accent = if (isDarkTheme) DARK_GREEN else COLOR_GREEN
            val totalW = PAGE_WIDTH - MARGIN * 2f
            val cur = PdfCursor(doc, report.periodTitle, report.rangeLabel, accent, english, isDarkTheme)
            cur.drawKpiRow(
                if (english) arrayOf("Calories", "Protein", "Carbs", "Fat")
                else arrayOf("Calorías", "Proteína", "Carbs", "Grasas"),
                arrayOf(
                    "${report.totalCalories.roundToInt()} kcal",
                    "${formatOneDecimal(report.totalProtein)} g",
                    "${formatOneDecimal(report.totalCarbs)} g",
                    "${formatOneDecimal(report.totalFat)} g"
                ),
                accent
            )
            cur.drawSectionTitle(
                if (english) "Period summary (${report.totalDaysWithLogs} logged days)"
                else "Resumen del periodo (${report.totalDaysWithLogs} días registrados)"
            )
            val summaryHeaders = if (english) arrayOf("Metric", "Total", "Daily average")
            else arrayOf("Métrica", "Total", "Promedio diario")
            val summaryWidths = floatArrayOf(totalW * 0.40f, totalW * 0.30f, totalW * 0.30f)
            val summaryAlign = booleanArrayOf(false, true, true)
            cur.drawTableHeader(summaryHeaders, summaryWidths, accent, summaryAlign)
            cur.drawTableRow(
                arrayOf(
                    if (english) "Calories" else "Calorías",
                    "${report.totalCalories.roundToInt()} kcal",
                    "${report.avgDailyCalories.roundToInt()} kcal"
                ),
                summaryWidths, false, summaryHeaders, accent, summaryAlign
            )
            cur.drawTableRow(
                arrayOf(
                    if (english) "Protein" else "Proteína",
                    "${formatOneDecimal(report.totalProtein)} g",
                    "${formatOneDecimal(report.avgDailyProtein)} g"
                ),
                summaryWidths, true, summaryHeaders, accent, summaryAlign
            )
            cur.drawTableRow(
                arrayOf(
                    if (english) "Carbs" else "Carbohidratos",
                    "${formatOneDecimal(report.totalCarbs)} g",
                    "${formatOneDecimal(report.avgDailyCarbs)} g"
                ),
                summaryWidths, false, summaryHeaders, accent, summaryAlign
            )
            cur.drawTableRow(
                arrayOf(
                    if (english) "Fat" else "Grasas",
                    "${formatOneDecimal(report.totalFat)} g",
                    "${formatOneDecimal(report.avgDailyFat)} g"
                ),
                summaryWidths, true, summaryHeaders, accent, summaryAlign
            )

            if (report.dailyBreakdown.isNotEmpty()) {
                cur.drawSectionTitle(if (english) "Daily breakdown" else "Desglose por día")
                val cols = if (english) arrayOf("Date", "Meals", "Calories", "P / C / F (g)")
                else arrayOf("Fecha", "Comidas", "Calorías", "P / C / G (g)")
                val widths = floatArrayOf(totalW * 0.36f, totalW * 0.14f, totalW * 0.20f, totalW * 0.30f)
                val align = booleanArrayOf(false, true, true, true)
                cur.drawTableHeader(cols, widths, accent, align)
                report.dailyBreakdown.forEachIndexed { idx, d ->
                    cur.drawTableRow(
                        arrayOf(
                            d.dateLabel,
                            d.mealCount.toString(),
                            "${d.calories.roundToInt()} kcal",
                            "${formatOneDecimal(d.proteinGrams)} / ${formatOneDecimal(d.carbsGrams)} / ${formatOneDecimal(d.fatGrams)}"
                        ),
                        widths, idx % 2 == 1, cols, accent, align
                    )
                }
            }
            cur.finish()
            FileOutputStream(outputFile).use { fos -> doc.writeTo(fos) }
        } finally {
            doc.close()
        }
    }

    @Throws(IOException::class)
    private fun writeFallbackNutritionPeriodPdf(
        outputFile: File,
        report: NutritionPeriodReport,
        @Suppress("UNUSED_PARAMETER") goals: NutritionGoals?,
        english: Boolean,
        isDarkTheme: Boolean
    ) {
        val lines = ArrayList<String>()
        lines.add(report.periodTitle)
        lines.add(report.rangeLabel)
        lines.add(
            String.format(
                Locale.US,
                "Totals: %.0f kcal | P %.1fg | C %.1fg | F %.1fg",
                report.totalCalories, report.totalProtein, report.totalCarbs, report.totalFat
            )
        )
        lines.add(
            String.format(
                Locale.US,
                "Daily avg (%d days): %.0f kcal | P %.1fg | C %.1fg | F %.1fg",
                report.totalDaysWithLogs,
                report.avgDailyCalories, report.avgDailyProtein, report.avgDailyCarbs, report.avgDailyFat
            )
        )
        for (d in report.dailyBreakdown) {
            lines.add(
                "${d.dateLabel} | ${d.mealCount} meals | ${d.calories.roundToInt()} kcal | " +
                    "P ${formatOneDecimal(d.proteinGrams)}g C ${formatOneDecimal(d.carbsGrams)}g F ${formatOneDecimal(d.fatGrams)}g"
            )
        }
        val bgStream = if (isDarkTheme) "0.04 0.04 0.05 rg 0 0 595 842 re f\n" else "1 1 1 rg 0 0 595 842 re f\n"
        val textRgb = if (isDarkTheme) "1 1 1 rg\n" else "0.05 0.05 0.07 rg\n"
        val stream = StringBuilder(bgStream).append(textRgb).append("BT /F1 11 Tf 42 790 Td 16 TL\n")
        for (line in lines) {
            val safe = line.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
            stream.append("(").append(safe).append(") Tj T*\n")
        }
        stream.append("ET\n")
        val contentBytes = stream.toString().toByteArray(StandardCharsets.ISO_8859_1)
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(StandardCharsets.ISO_8859_1))
        val offsets = IntArray(6)
        w("%PDF-1.4\n")
        offsets[1] = out.size(); w("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
        offsets[2] = out.size(); w("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n")
        offsets[3] = out.size(); w("3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >> endobj\n")
        offsets[4] = out.size(); w("4 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj\n")
        offsets[5] = out.size(); w("5 0 obj << /Length ${contentBytes.size} >> stream\n"); out.write(contentBytes); w("endstream endobj\n")
        val xrefPos = out.size()
        w("xref\n0 6\n0000000000 65535 f \n")
        for (i in 1..5) w(String.format(Locale.US, "%010d 00000 n \n", offsets[i]))
        w("trailer << /Size 6 /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
        FileOutputStream(outputFile).use { it.write(out.toByteArray()) }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun exportNutritionPeriodToXlsx(
        context: Context,
        report: NutritionPeriodReport,
        goals: NutritionGoals?,
        english: Boolean
    ): File {
        val dir = getExportsDir(context)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val file = File(dir, "gymcore_nutrition_${report.period.name.lowercase(Locale.US)}_$stamp.xlsx")
        writeNutritionPeriodXlsx(file, report, goals, english)
        return file
    }

    @JvmStatic
    @Throws(IOException::class)
    fun writeNutritionPeriodXlsx(
        outputFile: File,
        report: NutritionPeriodReport,
        goals: NutritionGoals?,
        english: Boolean
    ) {
        val sheets = ArrayList<ExcelSheet>()

        val summary = ExcelSheet(
            if (english) "Summary" else "Resumen",
            doubleArrayOf(28.0, 20.0, 20.0, 20.0)
        )
        summary.addBannerRow(listOf("Gym Core · ${report.periodTitle} (${report.rangeLabel})"))
        summary.addEmptyRow()
        summary.addHeaderRow(
            if (english) listOf("Metric", "Period total", "Daily average", "Daily goal")
            else listOf("Métrica", "Total del periodo", "Promedio diario", "Meta diaria")
        )
        summary.addRow(
            listOf(
                ExcelCell.str(if (english) "Logged days" else "Días registrados"),
                ExcelCell.num(report.totalDaysWithLogs.toDouble()),
                ExcelCell.str("-"),
                ExcelCell.str("-")
            ),
            0
        )
        summary.addRow(
            listOf(
                ExcelCell.str(if (english) "Total meals" else "Comidas registradas"),
                ExcelCell.num(report.totalMeals.toDouble()),
                ExcelCell.str("-"),
                ExcelCell.str("-")
            ),
            3
        )
        summary.addRow(
            listOf(
                ExcelCell.str(if (english) "Calories (kcal)" else "Calorías (kcal)"),
                ExcelCell.num(round1(report.totalCalories)),
                ExcelCell.num(round1(report.avgDailyCalories)),
                if (goals != null) ExcelCell.num(round1(goals.calories)) else ExcelCell.str("-")
            ),
            0
        )
        summary.addRow(
            listOf(
                ExcelCell.str(if (english) "Protein (g)" else "Proteína (g)"),
                ExcelCell.num(report.totalProtein),
                ExcelCell.num(report.avgDailyProtein),
                if (goals != null) ExcelCell.num(round1(goals.proteinGrams)) else ExcelCell.str("-")
            ),
            3
        )
        summary.addRow(
            listOf(
                ExcelCell.str(if (english) "Carbs (g)" else "Carbohidratos (g)"),
                ExcelCell.num(report.totalCarbs),
                ExcelCell.num(report.avgDailyCarbs),
                if (goals != null) ExcelCell.num(round1(goals.carbsGrams)) else ExcelCell.str("-")
            ),
            0
        )
        summary.addRow(
            listOf(
                ExcelCell.str(if (english) "Fat (g)" else "Grasas (g)"),
                ExcelCell.num(report.totalFat),
                ExcelCell.num(report.avgDailyFat),
                if (goals != null) ExcelCell.num(round1(goals.fatGrams)) else ExcelCell.str("-")
            ),
            3
        )
        sheets.add(summary)

        val daily = ExcelSheet(
            if (english) "Daily Breakdown" else "Desglose Diario",
            doubleArrayOf(28.0, 14.0, 16.0, 14.0, 14.0, 14.0)
        )
        daily.addBannerRow(listOf("Gym Core · ${report.periodTitle}"))
        daily.addEmptyRow()
        daily.addHeaderRow(
            if (english) listOf("Date", "Meals", "Calories", "Protein (g)", "Carbs (g)", "Fat (g)")
            else listOf("Fecha", "Comidas", "Calorías", "Proteína (g)", "Carbos (g)", "Grasas (g)")
        )
        report.dailyBreakdown.forEachIndexed { idx, d ->
            daily.addRow(
                listOf(
                    ExcelCell.str(d.dateLabel),
                    ExcelCell.num(d.mealCount.toDouble()),
                    ExcelCell.num(round1(d.calories)),
                    ExcelCell.num(d.proteinGrams),
                    ExcelCell.num(d.carbsGrams),
                    ExcelCell.num(d.fatGrams)
                ),
                if (idx % 2 == 1) 3 else 0
            )
        }
        sheets.add(daily)

        writeXlsxWorkbook(outputFile, sheets)
    }

    @JvmStatic
    fun printPdfFile(context: Context, pdfFile: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(pdfFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                if (cancellationSignal?.isCanceled == true) {
                                    callback.onWriteCancelled()
                                    return
                                }
                                val read = input.read(buf)
                                if (read == -1) break
                                output.write(buf, 0, read)
                            }
                            output.flush()
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }

    private fun resolveEffectiveUnit(explicitUnit: String?, payloadUnit: String?): String {
        val chosen = explicitUnit?.takeIf { it.isNotBlank() } ?: payloadUnit
        return if (UnitConverter.UNIT_LB.equals(chosen?.trim(), ignoreCase = true)) "lb" else "kg"
    }

    private fun formatCleanPdfNumber(cleanValue: Double): String {
        val isWhole = kotlin.math.abs(cleanValue - kotlin.math.round(cleanValue)) < 0.05
        return if (isWhole) {
            String.format(Locale.US, "%.0f", cleanValue)
        } else {
            String.format(Locale.US, "%.1f", cleanValue)
        }
    }

    private fun formatCleanPdfWeight(cleanWeight: Double, unitLabel: String): String =
        "${formatCleanPdfNumber(cleanWeight)}\u00A0$unitLabel"

    private fun normalizePdfExerciseName(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var text = com.gymcore.app.util.ExerciseCatalogSeeder.canonicalizeLegacyExerciseName(raw.trim())
        text = text.replace(Regex("\\bbiceps\\b", RegexOption.IGNORE_CASE)) { m ->
            if (m.value.first().isUpperCase()) "Bíceps" else "bíceps"
        }
        text = text.replace(Regex("\\bbarra\\s+z\\b", RegexOption.IGNORE_CASE)) { "barra Z" }
        text = text.replace(Regex("\\bm[aá]quina\\s+smith\\b", RegexOption.IGNORE_CASE)) { "máquina Smith" }
        text = text.replace(Regex("\\bElevacion\\s+de\\s+talones\\b"), "Elevación de talones")
        return text
    }
}
