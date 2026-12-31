package com.gymcore.app.export

import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.RoutineEntity
import com.gymcore.app.data.local.SetLogEntity
import com.gymcore.app.data.local.WorkoutSessionEntity
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.models.AnalyticsData
import com.gymcore.app.models.NutritionGoals
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.share.ShareLinkCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

class ReportExportManagerTest {

    @JvmField
    @Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun generatesValidMultiSheetRoutineXlsxAndPdfWithXmlSpecialChars() {
        val routine = ShareLinkCodec.SharePayload.forRoutine(
            "Push & Pull <Pro>",
            "RPE 8-9 & control excéntrico",
            listOf(
                ShareLinkCodec.SharedExercise("Press banca & mancuernas", 4, 120),
                ShareLinkCodec.SharedExercise("Remo con barra", 4, 90)
            )
        )

        val xlsx = tempFolder.newFile("routine.xlsx")
        ReportExportManager.writePayloadXlsx(xlsx, routine, null, null, false)
        val entries = readAndValidateXlsx(xlsx, 2)

        assertTrue(entries["xl/worksheets/sheet1.xml"]!!.contains("Push &amp; Pull &lt;Pro&gt;"))
        assertTrue(entries["xl/worksheets/sheet2.xml"]!!.contains("Press banca &amp; mancuernas"))
        assertTrue(entries["xl/worksheets/sheet2.xml"]!!.contains("Remo con barra"))
        assertTrue(entries["xl/worksheets/sheet2.xml"]!!.contains("state=\"frozen\""))

        val pdf = tempFolder.newFile("routine.pdf")
        ReportExportManager.writePayloadPdf(pdf, routine, null, null, false, isDarkTheme = false)
        assertValidPdf(pdf, "Press banca")

        val darkPdf = tempFolder.newFile("routine_dark.pdf")
        ReportExportManager.writePayloadPdf(darkPdf, routine, null, null, false, isDarkTheme = true)
        assertValidPdf(darkPdf, "Press banca")
        val lightText = String(Files.readAllBytes(pdf.toPath()), StandardCharsets.ISO_8859_1)
        val darkText = String(Files.readAllBytes(darkPdf.toPath()), StandardCharsets.ISO_8859_1)
        assertTrue("Expected light routine PDF page background", lightText.contains("1 1 1 rg 0 0 595 842 re f"))
        assertTrue("Expected dark routine PDF page background", darkText.contains("0.04 0.04 0.05 rg 0 0 595 842 re f"))

        val stylesXml = entries["xl/styles.xml"]!!
        assertTrue("Expected vertical=center in styles.xml", stylesXml.contains("vertical=\"center\""))
        assertTrue("Expected uniform 10pt data font", stylesXml.contains("<sz val=\"10\"/>"))
        assertTrue("Expected 13pt title font", stylesXml.contains("<sz val=\"13\"/>"))
        assertTrue("Expected formal navy banner fill #1B365D", stylesXml.contains("FF1B365D"))
        assertTrue("Expected formal header fill #243B53", stylesXml.contains("FF243B53"))
        assertTrue("Expected subtle zebra fill #F4F6F9", stylesXml.contains("FFF4F6F9"))
        assertTrue("Expected soft neutral highlight fill #EBF0F5", stylesXml.contains("FFEBF0F5"))
        assertTrue("Expected formal thin border #CBD5E1", stylesXml.contains("FFCBD5E1"))
        assertTrue("Expected merged banner cell in sheet2", entries["xl/worksheets/sheet2.xml"]!!.contains("<mergeCell ref=\"A1:E1\"/>"))
    }

    @Test
    fun routinePdfAndXlsxReflectLatestEditedSetsRepsAndMmSsRest() {
        val configs = listOf(
            RoutineExerciseConfig("Press inclinado", 4, "6-8", 120),
            RoutineExerciseConfig("Dominadas lastradas", 5, "5", 150)
        )
        val freshEntity = RoutineEntity().apply {
            id = 7L
            name = "Torso Actualizado"
            notes = "Editado"
            exerciseNames = RoutineExerciseConfig.toCsvNames(configs)
            exerciseConfigsJson = RoutineExerciseConfig.toJson(configs)
        }

        val freshPayload = ShareLinkCodec.SharePayload.fromRoutineEntity(freshEntity)

        val pdf = tempFolder.newFile("fresh_routine.pdf")
        ReportExportManager.writePayloadPdf(pdf, freshPayload, null, null, false)
        assertValidPdf(pdf, "4 series x 6-8 - 2:00")
        assertValidPdf(pdf, "Dominadas lastradas - 5 series x 5 - 2:30")

        val xlsx = tempFolder.newFile("fresh_routine.xlsx")
        ReportExportManager.writePayloadXlsx(xlsx, freshPayload, null, null, false)
        val entries = readAndValidateXlsx(xlsx, 2)
        val sheet1 = entries["xl/worksheets/sheet1.xml"]!!
        val sheet2 = entries["xl/worksheets/sheet2.xml"]!!
        assertTrue(sheet1.contains("Torso Actualizado"))
        assertTrue(sheet2.contains("6-8"))
        assertTrue(sheet2.contains("2:00"))
        assertTrue(sheet2.contains("2:30"))
    }

    @Test
    fun generatesValidMultiSheetNutritionXlsxAndPdfWithGoals() {
        val nutrition = ShareLinkCodec.SharePayload.forNutrition(
            "12/12/2026", 1980.0, 162.5, 210.0, 54.0,
            listOf(
                ShareLinkCodec.SharedMeal("DESAYUNO", "Avena con proteína", 460.0, 35.0, 58.0, 9.5),
                ShareLinkCodec.SharedMeal("COMIDA", "Salmón con arroz y aguacate", 690.0, 46.0, 62.0, 26.5)
            )
        )
        val goals = NutritionGoals(2200.0, 170.0, 240.0, 65.0)

        val xlsx = tempFolder.newFile("nutrition.xlsx")
        ReportExportManager.writePayloadXlsx(xlsx, nutrition, goals, null, true)
        val entries = readAndValidateXlsx(xlsx, 2)

        assertTrue(entries["xl/worksheets/sheet1.xml"]!!.contains("1980"))
        assertTrue(entries["xl/worksheets/sheet1.xml"]!!.contains("2200"))
        assertTrue(entries["xl/worksheets/sheet2.xml"]!!.contains("Salmón con arroz y aguacate"))

        val pdf = tempFolder.newFile("nutrition.pdf")
        ReportExportManager.writePayloadPdf(pdf, nutrition, goals, null, true)
        assertValidPdf(pdf, "1980 kcal")
    }

    @Test
    fun generatesValidMultiSheetAnalyticsAndPrReports() {
        val v1 = AnalyticsData.SessionVolume().apply {
            date = "10/12/2026"
            volumeKg = 9200.0
        }
        val v2 = AnalyticsData.SessionVolume().apply {
            date = "12/12/2026"
            volumeKg = 10450.0
        }

        val analytics = ShareLinkCodec.SharePayload.forAnalytics(
            "Semana", 2, 19650.0, "KG",
            listOf(
                ShareLinkCodec.SharedExerciseSummary(
                    "Press de banca", 100.0, 116.7, 4, "12/12/2026"
                )
            )
        )

        val xlsx = tempFolder.newFile("analytics.xlsx")
        ReportExportManager.writePayloadXlsx(xlsx, analytics, null, listOf(v1, v2), false)
        val entries = readAndValidateXlsx(xlsx, 3)

        assertTrue(entries["xl/worksheets/sheet1.xml"]!!.contains("Semana"))
        assertTrue(entries["xl/worksheets/sheet2.xml"]!!.contains("10450"))
        assertTrue(entries["xl/worksheets/sheet3.xml"]!!.contains("Press de banca"))

        val pdf = tempFolder.newFile("analytics.pdf")
        ReportExportManager.writePayloadPdf(pdf, analytics, null, listOf(v1, v2), false)
        assertValidPdf(pdf, "Press de banca")

        val pr = ShareLinkCodec.SharePayload.forPr(
            "Peso muerto", 180.0, 3, 198.0, "KG", "12/12/2026"
        )
        val prXlsx = tempFolder.newFile("pr.xlsx")
        ReportExportManager.writePayloadXlsx(prXlsx, pr, null, null, false)
        readAndValidateXlsx(prXlsx, 1)

        val prPdf = tempFolder.newFile("pr.pdf")
        ReportExportManager.writePayloadPdf(prPdf, pr, null, null, false)
        assertValidPdf(prPdf, "Peso muerto")
    }

    @Test
    fun generatesCompleteAccountExcelAndPdfReports() {
        val routine = RoutineEntity().apply {
            uuid = "r-uuid"
            name = "Push/Pull Fuerza"
            category = "Fuerza"
            exerciseNames = "Press banca, Dominadas"
            scheduledOrCreatedAt = 1_735_000_000_000L
        }

        val session = WorkoutSessionEntity().apply {
            uuid = "s-uuid"
            routineUuid = routine.uuid
            sessionName = "Push/Pull Fuerza"
            category = "Fuerza"
            startTimestamp = 1_735_000_000_000L
            isFinished = true
        }

        val set = SetLogEntity().apply {
            uuid = "set-uuid"
            sessionUuid = session.uuid
            exerciseName = "Press banca"
            setNumber = 1
            weightKg = 100.0
            reps = 5
            isCompleted = true
        }

        val meal = MealLogEntity().apply {
            uuid = "m-uuid"
            dateEpochMillis = 1_735_000_000_000L
            mealType = "COMIDA"
            foodName = "Enchiladas rojas de pollo"
            calories = 510.0
            proteinGrams = 32.0
            carbsGrams = 46.0
            fatGrams = 21.5
            mealTag = "HIGH_PROTEIN"
        }

        val snapshot = GymRepository.BackupSnapshot(
            listOf(routine),
            listOf(session),
            listOf(set),
            listOf(meal)
        )

        val xlsx = tempFolder.newFile("account_report.xlsx")
        ReportExportManager.writeAccountReportXlsx(xlsx, snapshot, false)
        val entries = readAndValidateXlsx(xlsx, 4)
        assertTrue(entries["xl/worksheets/sheet1.xml"]!!.contains("Resumen") || entries["xl/worksheets/sheet1.xml"]!!.contains("Volumen total"))
        assertTrue(entries["xl/worksheets/sheet2.xml"]!!.contains("Push/Pull Fuerza"))
        assertTrue(entries["xl/worksheets/sheet3.xml"]!!.contains("Press banca"))
        assertTrue(entries["xl/worksheets/sheet3.xml"]!!.contains("Efectiva"))
        assertTrue(entries["xl/worksheets/sheet4.xml"]!!.contains("Enchiladas rojas de pollo"))
        assertTrue(entries["xl/styles.xml"]!!.contains("wrapText=\"1\""))

        val pdf = tempFolder.newFile("account_report.pdf")
        ReportExportManager.writeAccountReportPdf(pdf, snapshot, false)
        assertValidPdf(pdf, "Push/Pull Fuerza")
        assertValidPdf(pdf, "1. Press banca")
        assertValidPdf(pdf, "Serie 1 | Efectiva | 100.0 kg | 5 reps | 500.0 kg")
        assertValidPdf(pdf, "2. Dominadas")
        assertValidPdf(pdf, "Enchiladas rojas de pollo")
    }

    @Test
    fun accountPdfPaginatesCleanlyForLargeMultiExerciseReports() {
        val routineConfigs = (1..20).map { idx ->
            RoutineExerciseConfig("Ejercicio Largo Numero $idx", 4, "8-12", 90)
        }
        val routine = RoutineEntity().apply {
            uuid = "r-large"
            name = "Rutina Completa"
            category = "Hipertrofia"
            exerciseNames = RoutineExerciseConfig.toCsvNames(routineConfigs)
            exerciseConfigsJson = RoutineExerciseConfig.toJson(routineConfigs)
        }
        val session = WorkoutSessionEntity().apply {
            uuid = "s-large"
            routineUuid = routine.uuid
            sessionName = "Sesion Completa"
            startTimestamp = 1_735_000_000_000L
            durationSeconds = 3600L
            isFinished = true
        }
        val sets = (1..25).map { idx ->
            SetLogEntity().apply {
                uuid = "set-$idx"
                sessionUuid = session.uuid
                exerciseName = "Ejercicio Sesion $idx"
                setNumber = 1
                weightKg = 50.0 + idx
                reps = 10
                isCompleted = true
            }
        }
        val snapshot = GymRepository.BackupSnapshot(listOf(routine), listOf(session), sets)
        val pdf = tempFolder.newFile("large_account_report.pdf")
        ReportExportManager.writeAccountReportPdf(pdf, snapshot, false)
        assertValidPdf(pdf, "Ejercicio Largo Numero 1")
        assertValidPdf(pdf, "Ejercicio Sesion 25")
        val text = String(Files.readAllBytes(pdf.toPath()), StandardCharsets.ISO_8859_1)
        assertTrue("Expected multi-page PDF (/Count >= 2)", Regex("/Count [2-9]\\d*").containsMatchIn(text))
    }

    @Test
    fun preservesExecutionOrderOfExercisesWithoutAlphabeticalSorting() {
        val s1 = SetLogEntity().apply {
            id = 1L
            sessionUuid = "sess-order"
            exerciseName = "Remo en máquina"
            setNumber = 1
            weightKg = 60.0
            reps = 10
            isCompleted = true
        }
        val s2 = SetLogEntity().apply {
            id = 2L
            sessionUuid = "sess-order"
            exerciseName = "Press de banca"
            setNumber = 1
            weightKg = 80.0
            reps = 8
            isCompleted = true
        }
        val s3 = SetLogEntity().apply {
            id = 3L
            sessionUuid = "sess-order"
            exerciseName = "Curl de bíceps"
            setNumber = 1
            weightKg = 15.0
            reps = 12
            isCompleted = true
        }
        val s4 = SetLogEntity().apply {
            id = 4L
            sessionUuid = "sess-order"
            exerciseName = "Remo en máquina"
            setNumber = 2
            weightKg = 65.0
            reps = 8
            isCompleted = true
        }

        val expectedOrder = listOf(
            "Remo en máquina",
            "Press de banca",
            "Curl de bíceps"
        )
        val actualOrder = ReportExportManager.groupExerciseNamesInExecutionOrder(
            listOf(s1, s2, s3, s4)
        )
        assertEquals(expectedOrder, actualOrder)

        // Verify analytics PDF preserves the exact non-alphabetical order passed in.
        val analytics = ShareLinkCodec.SharePayload.forAnalytics(
            "Sesión", 1, 1500.0, "KG",
            listOf(
                ShareLinkCodec.SharedExerciseSummary("Remo en máquina", 65.0, 82.3, 2, "24/12/2026"),
                ShareLinkCodec.SharedExerciseSummary("Press de banca", 80.0, 101.3, 1, "24/12/2026"),
                ShareLinkCodec.SharedExerciseSummary("Curl de bíceps", 15.0, 21.0, 1, "24/12/2026")
            )
        )
        val pdf = tempFolder.newFile("ordered_analytics.pdf")
        ReportExportManager.writePayloadPdf(pdf, analytics, null, null, false)
        val pdfText = String(Files.readAllBytes(pdf.toPath()), StandardCharsets.ISO_8859_1)
        val idxRemo = pdfText.indexOf("Remo en")
        val idxPress = pdfText.indexOf("Press de banca")
        val idxCurl = pdfText.indexOf("Curl de")
        assertTrue("Expected Remo before Press in PDF", idxRemo > 0 && idxPress > idxRemo)
        assertTrue("Expected Press before Curl in PDF", idxCurl > idxPress)
    }

    @Test
    fun generatesExecutedSessionLightDarkPdfAndFormalXlsx() {
        val sessionPayload = ShareLinkCodec.SharePayload.forSession(
            sessionName = "Empuje Pesado",
            category = "Fuerza",
            dateLabel = "25/12/2026 19:15",
            durationSeconds = 3600L,
            unit = "KG",
            sessionExercises = listOf(
                ShareLinkCodec.SharedExecutedExercise(
                    "Press inclinado",
                    listOf(
                        ShareLinkCodec.SharedExecutedSet(1, "NORMAL", 80.0, 8, false, ""),
                        ShareLinkCodec.SharedExecutedSet(2, "FAILURE", 85.0, 6, true, "Nuevo PR")
                    )
                ),
                ShareLinkCodec.SharedExecutedExercise(
                    "Fondos lastrados",
                    listOf(
                        ShareLinkCodec.SharedExecutedSet(1, "NORMAL", 20.0, 10, false, "")
                    )
                )
            )
        )

        val lightPdf = tempFolder.newFile("executed_session_light.pdf")
        ReportExportManager.writePayloadPdf(lightPdf, sessionPayload, null, null, false, isDarkTheme = false)
        assertValidPdf(lightPdf, "Empuje Pesado")
        assertValidPdf(lightPdf, "1. Press inclinado")
        assertValidPdf(lightPdf, "2. Fondos lastrados")
        val lightText = String(Files.readAllBytes(lightPdf.toPath()), StandardCharsets.ISO_8859_1)
        assertTrue(lightText.contains("1 1 1 rg 0 0 595 842 re f"))
        assertTrue(lightText.indexOf("Press inclinado") < lightText.indexOf("Fondos lastrados"))

        val darkPdf = tempFolder.newFile("executed_session_dark.pdf")
        ReportExportManager.writePayloadPdf(darkPdf, sessionPayload, null, null, false, isDarkTheme = true)
        assertValidPdf(darkPdf, "Empuje Pesado")
        val darkText = String(Files.readAllBytes(darkPdf.toPath()), StandardCharsets.ISO_8859_1)
        assertTrue(darkText.contains("0.04 0.04 0.05 rg 0 0 595 842 re f"))

        val xlsx = tempFolder.newFile("executed_session.xlsx")
        ReportExportManager.writePayloadXlsx(xlsx, sessionPayload, null, null, false)
        val entries = readAndValidateXlsx(xlsx, 2)
        assertTrue(entries["xl/workbook.xml"]!!.contains("Resumen"))
        assertTrue(entries["xl/workbook.xml"]!!.contains("Detalle de series"))
        assertTrue(entries["xl/worksheets/sheet1.xml"]!!.contains("Empuje Pesado"))
        assertTrue(entries["xl/worksheets/sheet2.xml"]!!.contains("Press inclinado"))
        assertTrue(entries["xl/worksheets/sheet2.xml"]!!.contains("Fondos lastrados"))
        assertTrue(entries["xl/worksheets/sheet2.xml"]!!.contains("state=\"frozen\""))
        assertTrue(entries["xl/styles.xml"]!!.contains("vertical=\"center\""))
        assertTrue(entries["xl/styles.xml"]!!.contains("FF1B365D"))
        assertTrue(entries["xl/styles.xml"]!!.contains("FF243B53"))
        assertTrue(entries["xl/styles.xml"]!!.contains("FFCBD5E1"))
    }

    companion object {
        private fun readAndValidateXlsx(xlsxFile: File, expectedSheets: Int): Map<String, String> {
            assertTrue("XLSX file missing", xlsxFile.exists())
            assertTrue("XLSX file empty", xlsxFile.length() > 500)

            val contents = HashMap<String, String>()
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
            }

            ZipFile(xlsxFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    zip.getInputStream(entry).use { input ->
                        val bytes = readAllBytes(input)
                        val xml = String(bytes, StandardCharsets.UTF_8)
                        contents[entry.name] = xml
                        // Parse every XML entry to guarantee strict well-formedness for Excel / Sheets
                        dbf.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
                    }
                }
            }

            assertNotNull(contents["[Content_Types].xml"])
            assertNotNull(contents["_rels/.rels"])
            assertNotNull(contents["xl/workbook.xml"])
            assertNotNull(contents["xl/_rels/workbook.xml.rels"])
            assertNotNull(contents["xl/styles.xml"])
            for (i in 1..expectedSheets) {
                assertNotNull("Missing sheet $i", contents["xl/worksheets/sheet$i.xml"])
            }
            assertEquals(5 + expectedSheets, contents.size)
            return contents
        }

        private fun assertValidPdf(pdfFile: File, expectedContentSnippet: String) {
            assertTrue("PDF file missing", pdfFile.exists())
            val bytes = Files.readAllBytes(pdfFile.toPath())
            assertTrue("PDF too small", bytes.size > 200)
            val text = String(bytes, StandardCharsets.ISO_8859_1)
            assertTrue("Missing %PDF- header", text.startsWith("%PDF-"))
            assertTrue("Missing /Type /Page", text.contains("/Type /Page"))
            assertTrue("Missing expected snippet: $expectedContentSnippet", text.contains(expectedContentSnippet))
            assertTrue("Missing %%EOF trailer", text.trim().endsWith("%%EOF"))
        }

        private fun readAllBytes(input: InputStream): ByteArray {
            val baos = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var n: Int
            while (input.read(buf).also { n = it } != -1) {
                baos.write(buf, 0, n)
            }
            return baos.toByteArray()
        }
    }

    @Test
    fun buildsAndExportsNutritionReportsForWeekMonthAndYear() {
        val anchor = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 27, 13, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis

        fun mealOn(month: Int, day: Int, name: String, kcal: Double, p: Double, c: Double, f: Double): MealLogEntity {
            val cal = java.util.Calendar.getInstance().apply {
                set(2026, month, day, 12, 0, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            return MealLogEntity().apply {
                id = (month * 100 + day).toLong()
                foodName = name
                calories = kcal
                proteinGrams = p
                carbsGrams = c
                fatGrams = f
                dateEpochMillis = cal.timeInMillis
            }
        }

        val meals = listOf(
            mealOn(java.util.Calendar.DECEMBER, 25, "Tacos al pastor", 600.0, 36.0, 48.0, 26.0),
            mealOn(java.util.Calendar.DECEMBER, 27, "Chilaquiles", 500.0, 28.0, 44.0, 22.0),
            mealOn(java.util.Calendar.DECEMBER, 5, "Pozole", 450.0, 30.0, 42.0, 12.0),
            mealOn(java.util.Calendar.MARCH, 10, "Avena", 350.0, 14.0, 56.0, 8.0)
        )
        val goals = NutritionGoals(2200.0, 160.0, 230.0, 70.0)

        // Week: Dec 21 - Dec 27 -> 2 meals (2 days)
        val weekReport = ReportExportManager.buildNutritionPeriodReport(
            meals, anchor, ReportExportManager.NutritionExportPeriod.WEEK, english = true
        )
        assertEquals(2, weekReport.totalDaysWithLogs)
        assertEquals(1100.0, weekReport.totalCalories, 0.01)
        assertEquals(550.0, weekReport.avgDailyCalories, 0.01)
        assertTrue(weekReport.rangeLabel.contains("December 27th 2026"))

        val weekPdf = tempFolder.newFile("nutrition_week.pdf")
        ReportExportManager.writeNutritionPeriodPdf(weekPdf, weekReport, goals, english = true, isDarkTheme = false)
        assertValidPdf(weekPdf, "December 27th 2026")

        val weekXlsx = tempFolder.newFile("nutrition_week.xlsx")
        ReportExportManager.writeNutritionPeriodXlsx(weekXlsx, weekReport, goals, english = true)
        val weekEntries = readAndValidateXlsx(weekXlsx, 2)
        assertTrue(weekEntries["xl/worksheets/sheet2.xml"]!!.contains("December 25th 2026"))

        // Month: Dec 1 - Dec 31 -> 3 meals (3 days)
        val monthReport = ReportExportManager.buildNutritionPeriodReport(
            meals, anchor, ReportExportManager.NutritionExportPeriod.MONTH, english = false
        )
        assertEquals(3, monthReport.totalDaysWithLogs)
        assertEquals(1550.0, monthReport.totalCalories, 0.01)

        // Year: Jan 1 - Dec 31 -> 4 meals (4 days)
        val yearReport = ReportExportManager.buildNutritionPeriodReport(
            meals, anchor, ReportExportManager.NutritionExportPeriod.YEAR, english = false
        )
        assertEquals(4, yearReport.totalDaysWithLogs)
        assertEquals(1900.0, yearReport.totalCalories, 0.01)
        val yearXlsx = tempFolder.newFile("nutrition_year.xlsx")
        ReportExportManager.writeNutritionPeriodXlsx(yearXlsx, yearReport, goals, english = false)
        readAndValidateXlsx(yearXlsx, 2)
    }

    @Test
    fun exportsSameSessionAndAccountConsistentlyInKgAndLbExplicitly() {
        val session = WorkoutSessionEntity().apply {
            uuid = "sess-unit-test"
            sessionName = "Push Día A"
            category = "PUSH"
            startTimestamp = 1_735_000_000_000L
            durationSeconds = 3600L
            isFinished = true
        }
        val set1 = SetLogEntity().apply {
            uuid = "s1"
            sessionUuid = session.uuid
            exerciseName = "Press de banca"
            setNumber = 1
            weightKg = 60.0 // 60 kg -> 132.5 lb cleanly
            reps = 10
            setType = "NORMAL"
            isCompleted = true
        }
        val payload = ShareLinkCodec.SharePayload.fromExecutedSession(
            session = session,
            sets = listOf(set1),
            unit = "KG",
            dateLabel = "25 diciembre 2026 · 16:00",
            defaultTitle = "Entrenamiento"
        )

        // Same payload exported explicitly in KG vs LB (ignoring payload's default KG)
        val kgPdf = tempFolder.newFile("session_explicit_kg.pdf")
        val lbPdf = tempFolder.newFile("session_explicit_lb.pdf")
        ReportExportManager.writePayloadPdf(kgPdf, payload, null, null, false, isDarkTheme = false, weightUnit = "KG")
        ReportExportManager.writePayloadPdf(lbPdf, payload, null, null, false, isDarkTheme = false, weightUnit = "LB")
        assertValidPdf(kgPdf, "60.0 kg | 10 reps | 600 kg")
        assertValidPdf(lbPdf, "132.5 lb | 10 reps | 1325 lb")

        val kgXlsx = tempFolder.newFile("session_explicit_kg.xlsx")
        val lbXlsx = tempFolder.newFile("session_explicit_lb.xlsx")
        ReportExportManager.writePayloadXlsx(kgXlsx, payload, null, null, false, weightUnit = "KG")
        ReportExportManager.writePayloadXlsx(lbXlsx, payload, null, null, false, weightUnit = "LB")
        val kgEntries = readAndValidateXlsx(kgXlsx, 2)
        val lbEntries = readAndValidateXlsx(lbXlsx, 2)
        assertTrue(kgEntries["xl/worksheets/sheet1.xml"]!!.contains("Volumen total (kg)"))
        assertTrue(kgEntries["xl/worksheets/sheet2.xml"]!!.contains("Peso (kg)"))
        assertTrue(lbEntries["xl/worksheets/sheet1.xml"]!!.contains("Volumen total (lb)"))
        assertTrue(lbEntries["xl/worksheets/sheet2.xml"]!!.contains("Peso (lb)"))
        assertTrue(lbEntries["xl/worksheets/sheet2.xml"]!!.contains("132.5"))
        assertTrue(lbEntries["xl/worksheets/sheet2.xml"]!!.contains("1325"))

        // Same consolidated account report exported explicitly in KG vs LB
        val snapshot = GymRepository.BackupSnapshot(emptyList(), listOf(session), listOf(set1), emptyList())
        val acctKgPdf = tempFolder.newFile("acct_kg.pdf")
        val acctLbPdf = tempFolder.newFile("acct_lb.pdf")
        ReportExportManager.writeAccountReportPdf(acctKgPdf, snapshot, false, isDarkTheme = false, weightUnit = "KG")
        ReportExportManager.writeAccountReportPdf(acctLbPdf, snapshot, false, isDarkTheme = false, weightUnit = "LB")
        assertValidPdf(acctKgPdf, "60.0 kg | 10 reps | 600.0 kg")
        assertValidPdf(acctLbPdf, "132.5 lb | 10 reps | 1325.0 lb")

        val acctLbXlsx = tempFolder.newFile("acct_lb.xlsx")
        ReportExportManager.writeAccountReportXlsx(acctLbXlsx, snapshot, false, weightUnit = "LB")
        val acctLbEntries = readAndValidateXlsx(acctLbXlsx, 4)
        assertTrue(acctLbEntries["xl/worksheets/sheet1.xml"]!!.contains("Volumen total (lb)"))
        assertTrue(acctLbEntries["xl/worksheets/sheet3.xml"]!!.contains("Peso (lb)"))
        assertTrue(acctLbEntries["xl/worksheets/sheet3.xml"]!!.contains("132.5"))
    }
}
