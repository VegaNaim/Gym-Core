package com.gymcore.app.export;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.AnalyticsData;
import com.gymcore.app.models.NutritionGoals;
import com.gymcore.app.models.RoutineExerciseConfig;
import com.gymcore.app.share.ShareLinkCodec;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.xml.parsers.DocumentBuilderFactory;

public class ReportExportManagerTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void generatesValidMultiSheetRoutineXlsxAndPdfWithXmlSpecialChars() throws Exception {
        ShareLinkCodec.SharePayload routine = ShareLinkCodec.SharePayload.forRoutine(
                "Push & Pull <Pro>",
                "RPE 8-9 & control excéntrico",
                Arrays.asList(
                        new ShareLinkCodec.SharedExercise("Press banca & mancuernas", 4, 120),
                        new ShareLinkCodec.SharedExercise("Remo con barra", 4, 90)
                )
        );

        File xlsx = tempFolder.newFile("routine.xlsx");
        ReportExportManager.writePayloadXlsx(xlsx, routine, null, null, false);
        Map<String, String> entries = readAndValidateXlsx(xlsx, 2);

        assertTrue(entries.get("xl/worksheets/sheet1.xml").contains("Push &amp; Pull &lt;Pro&gt;"));
        assertTrue(entries.get("xl/worksheets/sheet1.xml").contains("Press banca &amp; mancuernas"));
        assertTrue(entries.get("xl/worksheets/sheet2.xml").contains("Remo con barra"));

        File pdf = tempFolder.newFile("routine.pdf");
        ReportExportManager.writePayloadPdf(pdf, routine, null, null, false);
        assertValidPdf(pdf, "Press banca");
    }

    @Test
    public void routinePdfAndXlsxReflectLatestEditedSetsRepsAndMmSsRest() throws Exception {
        RoutineEntity freshEntity = new RoutineEntity();
        freshEntity.id = 7L;
        freshEntity.name = "Torso Actualizado";
        freshEntity.notes = "Editado";
        java.util.List<RoutineExerciseConfig> configs = Arrays.asList(
                new RoutineExerciseConfig("Press inclinado", 4, "6-8", 120),
                new RoutineExerciseConfig("Dominadas lastradas", 5, "5", 150)
        );
        freshEntity.exerciseNames = RoutineExerciseConfig.toCsvNames(configs);
        freshEntity.exerciseConfigsJson = RoutineExerciseConfig.toJson(configs);

        ShareLinkCodec.SharePayload freshPayload = ShareLinkCodec.SharePayload.fromRoutineEntity(freshEntity);

        File pdf = tempFolder.newFile("fresh_routine.pdf");
        ReportExportManager.writePayloadPdf(pdf, freshPayload, null, null, false);
        assertValidPdf(pdf, "4 series x 6-8 - 2:00");
        assertValidPdf(pdf, "Dominadas lastradas - 5 series x 5 - 2:30");

        File xlsx = tempFolder.newFile("fresh_routine.xlsx");
        ReportExportManager.writePayloadXlsx(xlsx, freshPayload, null, null, false);
        Map<String, String> entries = readAndValidateXlsx(xlsx, 2);
        String sheet1 = entries.get("xl/worksheets/sheet1.xml");
        assertTrue(sheet1.contains("Torso Actualizado"));
        assertTrue(sheet1.contains("6-8"));
        assertTrue(sheet1.contains("2:00"));
        assertTrue(sheet1.contains("2:30"));
    }

    @Test
    public void generatesValidMultiSheetNutritionXlsxAndPdfWithGoals() throws Exception {
        ShareLinkCodec.SharePayload nutrition = ShareLinkCodec.SharePayload.forNutrition(
                "12/12/2026", 1980.0, 162.5, 210.0, 54.0,
                Arrays.asList(
                        new ShareLinkCodec.SharedMeal("DESAYUNO", "Avena con proteína", 460, 35.0, 58.0, 9.5),
                        new ShareLinkCodec.SharedMeal("COMIDA", "Salmón con arroz y aguacate", 690, 46.0, 62.0, 26.5)
                )
        );
        NutritionGoals goals = new NutritionGoals(2200, 170, 240, 65);

        File xlsx = tempFolder.newFile("nutrition.xlsx");
        ReportExportManager.writePayloadXlsx(xlsx, nutrition, goals, null, true);
        Map<String, String> entries = readAndValidateXlsx(xlsx, 2);

        assertTrue(entries.get("xl/worksheets/sheet1.xml").contains("1980"));
        assertTrue(entries.get("xl/worksheets/sheet1.xml").contains("2200"));
        assertTrue(entries.get("xl/worksheets/sheet2.xml").contains("Salmón con arroz y aguacate"));

        File pdf = tempFolder.newFile("nutrition.pdf");
        ReportExportManager.writePayloadPdf(pdf, nutrition, goals, null, true);
        assertValidPdf(pdf, "1980 kcal");
    }

    @Test
    public void generatesValidMultiSheetAnalyticsAndPrReports() throws Exception {
        AnalyticsData.SessionVolume v1 = new AnalyticsData.SessionVolume();
        v1.date = "10/12/2026";
        v1.volumeKg = 9200.0;
        AnalyticsData.SessionVolume v2 = new AnalyticsData.SessionVolume();
        v2.date = "12/12/2026";
        v2.volumeKg = 10450.0;

        ShareLinkCodec.SharePayload analytics = ShareLinkCodec.SharePayload.forAnalytics(
                "Semana", 2, 19650.0, "KG",
                Collections.singletonList(
                        new ShareLinkCodec.SharedExerciseSummary(
                                "Press de banca", 100.0, 116.7, 4, "12/12/2026")
                )
        );

        File xlsx = tempFolder.newFile("analytics.xlsx");
        ReportExportManager.writePayloadXlsx(xlsx, analytics, null, Arrays.asList(v1, v2), false);
        Map<String, String> entries = readAndValidateXlsx(xlsx, 2);

        assertTrue(entries.get("xl/worksheets/sheet1.xml").contains("Press de banca"));
        assertTrue(entries.get("xl/worksheets/sheet2.xml").contains("10450"));

        File pdf = tempFolder.newFile("analytics.pdf");
        ReportExportManager.writePayloadPdf(pdf, analytics, null, Arrays.asList(v1, v2), false);
        assertValidPdf(pdf, "Press de banca");

        ShareLinkCodec.SharePayload pr = ShareLinkCodec.SharePayload.forPr(
                "Peso muerto", 180.0, 3, 198.0, "KG", "12/12/2026");
        File prXlsx = tempFolder.newFile("pr.xlsx");
        ReportExportManager.writePayloadXlsx(prXlsx, pr, null, null, false);
        readAndValidateXlsx(prXlsx, 1);

        File prPdf = tempFolder.newFile("pr.pdf");
        ReportExportManager.writePayloadPdf(prPdf, pr, null, null, false);
        assertValidPdf(prPdf, "Peso muerto");
    }

    @Test
    public void generatesCompleteAccountExcelAndPdfReports() throws Exception {
        RoutineEntity routine = new RoutineEntity();
        routine.uuid = "r-uuid";
        routine.name = "Push/Pull Fuerza";
        routine.category = "Fuerza";
        routine.exerciseNames = "Press banca, Dominadas";
        routine.scheduledOrCreatedAt = 1_735_000_000_000L;

        WorkoutSessionEntity session = new WorkoutSessionEntity();
        session.uuid = "s-uuid";
        session.routineUuid = routine.uuid;
        session.sessionName = "Push/Pull Fuerza";
        session.category = "Fuerza";
        session.startTimestamp = 1_735_000_000_000L;
        session.isFinished = true;

        SetLogEntity set = new SetLogEntity();
        set.uuid = "set-uuid";
        set.sessionUuid = session.uuid;
        set.exerciseName = "Press banca";
        set.setNumber = 1;
        set.weightKg = 100.0;
        set.reps = 5;
        set.isCompleted = true;

        MealLogEntity meal = new MealLogEntity();
        meal.uuid = "m-uuid";
        meal.dateEpochMillis = 1_735_000_000_000L;
        meal.mealType = "COMIDA";
        meal.foodName = "Enchiladas rojas de pollo";
        meal.calories = 510.0;
        meal.proteinGrams = 32.0;
        meal.carbsGrams = 46.0;
        meal.fatGrams = 21.5;
        meal.mealTag = "HIGH_PROTEIN";

        GymRepository.BackupSnapshot snapshot = new GymRepository.BackupSnapshot(
                Collections.singletonList(routine),
                Collections.singletonList(session),
                Collections.singletonList(set),
                Collections.singletonList(meal)
        );

        File xlsx = tempFolder.newFile("account_report.xlsx");
        ReportExportManager.writeAccountReportXlsx(xlsx, snapshot, false);
        Map<String, String> entries = readAndValidateXlsx(xlsx, 3);
        assertTrue(entries.get("xl/worksheets/sheet1.xml").contains("Push/Pull Fuerza"));
        assertTrue(entries.get("xl/worksheets/sheet2.xml").contains("Press banca"));
        assertTrue(entries.get("xl/worksheets/sheet3.xml").contains("Enchiladas rojas de pollo"));

        File pdf = tempFolder.newFile("account_report.pdf");
        ReportExportManager.writeAccountReportPdf(pdf, snapshot, false);
        assertValidPdf(pdf, "Enchiladas rojas de pollo");
    }

    @Test
    public void preservesExecutionOrderOfExercisesWithoutAlphabeticalSorting() throws Exception {
        SetLogEntity s1 = new SetLogEntity();
        s1.id = 1L;
        s1.sessionUuid = "sess-order";
        s1.exerciseName = "Remo en máquina";
        s1.setNumber = 1;
        s1.weightKg = 60.0;
        s1.reps = 10;
        s1.isCompleted = true;

        SetLogEntity s2 = new SetLogEntity();
        s2.id = 2L;
        s2.sessionUuid = "sess-order";
        s2.exerciseName = "Press de banca";
        s2.setNumber = 1;
        s2.weightKg = 80.0;
        s2.reps = 8;
        s2.isCompleted = true;

        SetLogEntity s3 = new SetLogEntity();
        s3.id = 3L;
        s3.sessionUuid = "sess-order";
        s3.exerciseName = "Curl de bíceps";
        s3.setNumber = 1;
        s3.weightKg = 15.0;
        s3.reps = 12;
        s3.isCompleted = true;

        SetLogEntity s4 = new SetLogEntity();
        s4.id = 4L;
        s4.sessionUuid = "sess-order";
        s4.exerciseName = "Remo en máquina";
        s4.setNumber = 2;
        s4.weightKg = 65.0;
        s4.reps = 8;
        s4.isCompleted = true;

        java.util.List<String> expectedOrder = Arrays.asList(
                "Remo en máquina",
                "Press de banca",
                "Curl de bíceps"
        );
        java.util.List<String> actualOrder = ReportExportManager.groupExerciseNamesInExecutionOrder(
                Arrays.asList(s1, s2, s3, s4));
        assertEquals(expectedOrder, actualOrder);

        // Verify analytics PDF preserves the exact non-alphabetical order passed in.
        ShareLinkCodec.SharePayload analytics = ShareLinkCodec.SharePayload.forAnalytics(
                "Sesión", 1, 1500.0, "KG",
                Arrays.asList(
                        new ShareLinkCodec.SharedExerciseSummary("Remo en máquina", 65.0, 82.3, 2, "24/12/2026"),
                        new ShareLinkCodec.SharedExerciseSummary("Press de banca", 80.0, 101.3, 1, "24/12/2026"),
                        new ShareLinkCodec.SharedExerciseSummary("Curl de bíceps", 15.0, 21.0, 1, "24/12/2026")
                )
        );
        File pdf = tempFolder.newFile("ordered_analytics.pdf");
        ReportExportManager.writePayloadPdf(pdf, analytics, null, null, false);
        String pdfText = new String(Files.readAllBytes(pdf.toPath()), StandardCharsets.ISO_8859_1);
        int idxRemo = pdfText.indexOf("Remo en");
        int idxPress = pdfText.indexOf("Press de banca");
        int idxCurl = pdfText.indexOf("Curl de");
        assertTrue("Expected Remo before Press in PDF", idxRemo > 0 && idxPress > idxRemo);
        assertTrue("Expected Press before Curl in PDF", idxCurl > idxPress);
    }

    private static Map<String, String> readAndValidateXlsx(File xlsxFile, int expectedSheets)
            throws Exception {
        assertTrue("XLSX file missing", xlsxFile.exists());
        assertTrue("XLSX file empty", xlsxFile.length() > 500);

        Map<String, String> contents = new HashMap<>();
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);

        try (ZipFile zip = new ZipFile(xlsxFile)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                try (InputStream in = zip.getInputStream(entry)) {
                    byte[] bytes = readAllBytes(in);
                    String xml = new String(bytes, StandardCharsets.UTF_8);
                    contents.put(entry.getName(), xml);
                    // Parse every XML entry to guarantee strict well-formedness for Excel / Sheets
                    dbf.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
                }
            }
        }

        assertNotNull(contents.get("[Content_Types].xml"));
        assertNotNull(contents.get("_rels/.rels"));
        assertNotNull(contents.get("xl/workbook.xml"));
        assertNotNull(contents.get("xl/_rels/workbook.xml.rels"));
        assertNotNull(contents.get("xl/styles.xml"));
        for (int i = 1; i <= expectedSheets; i++) {
            assertNotNull("Missing sheet " + i, contents.get("xl/worksheets/sheet" + i + ".xml"));
        }
        assertEquals(5 + expectedSheets, contents.size());
        return contents;
    }

    private static void assertValidPdf(File pdfFile, String expectedContentSnippet) throws Exception {
        assertTrue("PDF file missing", pdfFile.exists());
        byte[] bytes = Files.readAllBytes(pdfFile.toPath());
        assertTrue("PDF too small", bytes.length > 200);
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        assertTrue("Missing %PDF- header", text.startsWith("%PDF-"));
        assertTrue("Missing /Type /Page", text.contains("/Type /Page"));
        assertTrue("Missing expected snippet: " + expectedContentSnippet,
                text.contains(expectedContentSnippet));
        assertTrue("Missing %%EOF trailer", text.trim().endsWith("%%EOF"));
    }

    private static byte[] readAllBytes(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            baos.write(buf, 0, n);
        }
        return baos.toByteArray();
    }
}
