package com.gymcore.app.export;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ShareCompat;
import androidx.core.content.FileProvider;

import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.RoutineEntity;
import com.gymcore.app.data.local.SetLogEntity;
import com.gymcore.app.data.local.WorkoutSessionEntity;
import com.gymcore.app.data.repository.GymRepository;
import com.gymcore.app.models.AnalyticsData;
import com.gymcore.app.models.NutritionGoals;
import com.gymcore.app.models.RoutineExerciseConfig;
import com.gymcore.app.share.ShareLinkCodec;
import com.gymcore.app.ui.WorkoutTimerController;
import com.gymcore.app.util.DateTimeFormatHelper;
import com.gymcore.app.utils.ThemePreferences;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Native report generator for Gym Core supporting crisp vector PDF documents (android.graphics.pdf.PdfDocument)
 * and standards-compliant multi-sheet OpenXML Excel (.xlsx) workbooks via ZipOutputStream.
 */
public final class ReportExportManager {

    public static final String MIME_PDF = "application/pdf";
    public static final String MIME_XLSX =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private static final int PAGE_WIDTH = 595;  // A4 portrait width (pt)
    private static final int PAGE_HEIGHT = 842; // A4 portrait height (pt)
    private static final float MARGIN = 36f;

    private static final int COLOR_DARK = 0xFF09090B;
    private static final int COLOR_SURFACE = 0xFFF2F2F7;
    private static final int COLOR_BORDER = 0xFFE2E2EC;
    private static final int COLOR_MUTED = 0xFF6B6B76;
    private static final int COLOR_TEXT = 0xFF09090B;
    private static final int COLOR_BLUE = 0xFF0070F3;
    private static final int COLOR_GREEN = 0xFF00B86B;
    private static final int COLOR_VIOLET = 0xFF7C2AE8;
    private static final int COLOR_AMBER = 0xFFE6A800;

    // Dark neon PDF palette
    private static final int DARK_PAGE_BG = 0xFF09090B;
    private static final int DARK_CARD_BG = 0xFF121216;
    private static final int DARK_BANNER_BG = 0xFF14141A;
    private static final int DARK_BORDER = 0xFF262632;
    private static final int DARK_TEXT_PRIMARY = 0xFFFFFFFF;
    private static final int DARK_TEXT_SECONDARY = 0xFFD4D4DD;
    private static final int DARK_TEXT_MUTED = 0xFF8E8E9E;
    private static final int DARK_BLUE = 0xFF00B4FF;
    private static final int DARK_GREEN = 0xFF00F59B;
    private static final int DARK_VIOLET = 0xFFB55CFF;
    private static final int DARK_AMBER = 0xFFFFD600;

    private ReportExportManager() {
    }

    @NonNull
    public static File getExportsDir(@NonNull Context context) throws IOException {
        File dir = new File(context.getCacheDir(), "exports");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Unable to create exports cache directory.");
        }
        return dir;
    }

    @NonNull
    public static File exportPayloadToPdf(
            @NonNull Context context,
            @NonNull ShareLinkCodec.SharePayload payload,
            @Nullable NutritionGoals nutritionGoals,
            @Nullable List<AnalyticsData.SessionVolume> sessionVolumes,
            boolean english
    ) throws IOException {
        return exportPayloadToPdf(context, payload, nutritionGoals, sessionVolumes,
                english, ThemePreferences.isDarkActive(context));
    }

    @NonNull
    public static File exportPayloadToPdf(
            @NonNull Context context,
            @NonNull ShareLinkCodec.SharePayload payload,
            @Nullable NutritionGoals nutritionGoals,
            @Nullable List<AnalyticsData.SessionVolume> sessionVolumes,
            boolean english,
            boolean isDarkTheme
    ) throws IOException {
        File dir = getExportsDir(context);
        File file = new File(dir, buildFileName(payload, "pdf"));
        writePayloadPdf(file, payload, nutritionGoals, sessionVolumes, english, isDarkTheme);
        return file;
    }

    @NonNull
    public static File exportPayloadToXlsx(
            @NonNull Context context,
            @NonNull ShareLinkCodec.SharePayload payload,
            @Nullable NutritionGoals nutritionGoals,
            @Nullable List<AnalyticsData.SessionVolume> sessionVolumes,
            boolean english
    ) throws IOException {
        File dir = getExportsDir(context);
        File file = new File(dir, buildFileName(payload, "xlsx"));
        writePayloadXlsx(file, payload, nutritionGoals, sessionVolumes, english);
        return file;
    }

    @NonNull
    public static File exportAccountReportToXlsx(
            @NonNull Context context,
            @NonNull GymRepository.BackupSnapshot snapshot,
            boolean english
    ) throws IOException {
        File dir = getExportsDir(context);
        String name = (english ? "GymCore_Report_" : "GymCore_Reporte_") + todaySlug() + ".xlsx";
        File file = new File(dir, name);
        writeAccountReportXlsx(file, snapshot, english);
        return file;
    }

    public static void writeAccountReportXlsx(
            @NonNull File outputFile,
            @NonNull GymRepository.BackupSnapshot snapshot,
            boolean english
    ) throws IOException {
        List<ExcelSheet> sheets = buildAccountReportSheets(snapshot, english);
        writeXlsxWorkbook(outputFile, sheets);
    }

    @NonNull
    public static File exportAccountReportToPdf(
            @NonNull Context context,
            @NonNull GymRepository.BackupSnapshot snapshot,
            boolean english
    ) throws IOException {
        return exportAccountReportToPdf(context, snapshot, english,
                ThemePreferences.isDarkActive(context));
    }

    @NonNull
    public static File exportAccountReportToPdf(
            @NonNull Context context,
            @NonNull GymRepository.BackupSnapshot snapshot,
            boolean english,
            boolean isDarkTheme
    ) throws IOException {
        File dir = getExportsDir(context);
        String name = (english ? "GymCore_Report_" : "GymCore_Reporte_") + todaySlug() + ".pdf";
        File file = new File(dir, name);
        writeAccountReportPdf(file, snapshot, english, isDarkTheme);
        return file;
    }

    public static void writeAccountReportPdf(
            @NonNull File outputFile,
            @NonNull GymRepository.BackupSnapshot snapshot,
            boolean english
    ) throws IOException {
        writeAccountReportPdf(outputFile, snapshot, english, false);
    }

    public static void writeAccountReportPdf(
            @NonNull File outputFile,
            @NonNull GymRepository.BackupSnapshot snapshot,
            boolean english,
            boolean isDarkTheme
    ) throws IOException {
        List<ShareLinkCodec.SharedMeal> sharedMeals = new ArrayList<>();
        double totalCal = 0, totalPro = 0, totalCarb = 0, totalFat = 0;
        for (MealLogEntity m : snapshot.meals) {
            if (m.isDeleted) continue;
            sharedMeals.add(new ShareLinkCodec.SharedMeal(
                    m.mealType, m.foodName, m.calories, m.proteinGrams, m.carbsGrams, m.fatGrams));
            totalCal += m.calories;
            totalPro += m.proteinGrams;
            totalCarb += m.carbsGrams;
            totalFat += m.fatGrams;
        }
        int activeRoutines = 0;
        for (RoutineEntity r : snapshot.routines) {
            if (!r.isDeleted) activeRoutines++;
        }
        int finishedSessions = 0;
        double totalVolumeKg = 0;
        for (WorkoutSessionEntity s : snapshot.sessions) {
            if (!s.isDeleted && s.isFinished) finishedSessions++;
        }
        for (SetLogEntity set : snapshot.sets) {
            if (!set.isDeleted && set.isCompleted) {
                totalVolumeKg += set.weightKg * set.reps;
            }
        }

        try {
            PdfDocument document = new PdfDocument();
            try {
                int accentBlue = isDarkTheme ? DARK_BLUE : COLOR_BLUE;
                PdfCursor cur = new PdfCursor(document,
                        english ? "Complete Fitness & Nutrition Report" : "Reporte Completo de Entrenamiento y Nutrición",
                        generatedTimestamp(english), accentBlue, english, isDarkTheme);

                cur.drawKpiRow(
                        new String[]{
                                english ? "Routines" : "Rutinas",
                                english ? "Sessions" : "Sesiones",
                                english ? "Logged meals" : "Comidas",
                                english ? "Total volume" : "Volumen total"
                        },
                        new String[]{
                                String.valueOf(activeRoutines),
                                String.valueOf(finishedSessions),
                                String.valueOf(sharedMeals.size()),
                                String.format(Locale.US, "%.0f kg", totalVolumeKg)
                        },
                        COLOR_BLUE
                );

                cur.drawSectionTitle(english ? "Routines" : "Rutinas");
                float[] rCols = {185f, 95f, 243f};
                String[] rHeaders = english
                        ? new String[]{"Name", "Category", "Exercises"}
                        : new String[]{"Nombre", "Categoría", "Ejercicios"};
                cur.drawTableHeader(rHeaders, rCols, COLOR_DARK);
                int rIdx = 0;
                for (RoutineEntity r : snapshot.routines) {
                    if (r.isDeleted) continue;
                    cur.drawTableRow(new String[]{
                            r.name,
                            r.category == null || r.category.isEmpty() ? "-" : r.category,
                            formatRoutineExercisesSummary(r)
                    }, rCols, rIdx % 2 == 1, rHeaders, COLOR_DARK);
                    rIdx++;
                }
                if (rIdx == 0) {
                    cur.drawTableRow(new String[]{
                            "-", "-", english ? "No routines yet" : "Sin rutinas registradas"
                    }, rCols, false, rHeaders, COLOR_DARK);
                }

                cur.drawSectionTitle(english ? "Recent Meals" : "Comidas Registradas");
                float[] mCols = {108f, 192f, 62f, 52f, 54f, 55f};
                String[] mHeaders = english
                        ? new String[]{"Date", "Food", "Kcal", "Prot", "Carbs", "Fat"}
                        : new String[]{"Fecha", "Alimento", "Kcal", "Prot", "Carbs", "Grasas"};
                cur.drawTableHeader(mHeaders, mCols, COLOR_DARK);
                int mIdx = 0;
                for (MealLogEntity m : snapshot.meals) {
                    if (m.isDeleted) continue;
                    cur.drawTableRow(new String[]{
                            DateTimeFormatHelper.formatDateTime(m.dateEpochMillis),
                            m.foodName,
                            String.format(Locale.US, "%.0f", m.calories),
                            String.format(Locale.US, "%.1fg", m.proteinGrams),
                            String.format(Locale.US, "%.1fg", m.carbsGrams),
                            String.format(Locale.US, "%.1fg", m.fatGrams)
                    }, mCols, mIdx % 2 == 1, mHeaders, COLOR_DARK);
                    mIdx++;
                }
                if (mIdx == 0) {
                    cur.drawTableRow(new String[]{
                            "-", english ? "No meals logged" : "Sin comidas registradas",
                            "0", "0 g", "0 g", "0 g"
                    }, mCols, false, mHeaders, COLOR_DARK);
                }

                cur.finish();
                File parent = outputFile.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
                try (FileOutputStream fos = new FileOutputStream(outputFile)) {
                    document.writeTo(fos);
                }
            } finally {
                document.close();
            }
        } catch (RuntimeException | LinkageError jvmFallback) {
            ShareLinkCodec.SharePayload fallbackPayload = ShareLinkCodec.SharePayload.forNutrition(
                    todaySlug(), totalCal, totalPro, totalCarb, totalFat, sharedMeals);
            writePureJavaPdf(outputFile, fallbackPayload, null, null, english);
        }
    }

    /**
     * Groups sets by exercise name while strictly preserving the order in which
     * exercises were first executed during the session (no alphabetical sorting).
     */
    @NonNull
    public static java.util.Map<String, List<SetLogEntity>> groupSetsByExerciseInExecutionOrder(
            @NonNull List<SetLogEntity> sets) {
        java.util.Map<String, List<SetLogEntity>> grouped = new LinkedHashMap<>();
        java.util.Map<String, String> canonicalKey = new LinkedHashMap<>();
        for (SetLogEntity set : sets) {
            if (set == null || set.isDeleted || set.exerciseName == null) {
                continue;
            }
            String cleanName = set.exerciseName.trim();
            if (cleanName.isEmpty()) {
                continue;
            }
            String lower = cleanName.toLowerCase(Locale.US);
            String displayKey = canonicalKey.get(lower);
            if (displayKey == null) {
                displayKey = cleanName;
                canonicalKey.put(lower, displayKey);
                grouped.put(displayKey, new ArrayList<>());
            }
            grouped.get(displayKey).add(set);
        }
        return grouped;
    }

    @NonNull
    public static List<String> groupExerciseNamesInExecutionOrder(@NonNull List<SetLogEntity> sets) {
        return new ArrayList<>(groupSetsByExerciseInExecutionOrder(sets).keySet());
    }

    private static List<ExcelSheet> buildAccountReportSheets(
            GymRepository.BackupSnapshot snapshot,
            boolean en
    ) {
        List<ExcelSheet> sheets = new ArrayList<>();

        // Sheet 1: Routines
        ExcelSheet routinesSheet = new ExcelSheet(en ? "Routines" : "Rutinas",
                new double[]{28, 18, 22, 46});
        routinesSheet.addBannerRow(Collections.singletonList(
                "Gym Core · " + (en ? "Training Routines" : "Rutinas de Entrenamiento")));
        routinesSheet.addEmptyRow();
        routinesSheet.addHeaderRow(en
                ? Arrays.asList("Routine", "Category", "Date & time", "Exercises")
                : Arrays.asList("Rutina", "Categoría", "Fecha y hora", "Ejercicios"));
        int rRow = 0;
        for (RoutineEntity r : snapshot.routines) {
            if (r.isDeleted) continue;
            long ts = r.scheduledOrCreatedAt > 0 ? r.scheduledOrCreatedAt : r.updatedAt;
            routinesSheet.addRow(Arrays.asList(
                    ExcelCell.str(r.name),
                    ExcelCell.str(r.category == null ? "" : r.category),
                    ExcelCell.str(ts > 0 ? DateTimeFormatHelper.formatDateTime(ts) : ""),
                    ExcelCell.str(formatRoutineExercisesSummary(r))
            ), rRow % 2 == 1 ? 3 : 0);
            rRow++;
        }
        sheets.add(routinesSheet);

        // Sheet 2: Workout Sessions & Sets
        ExcelSheet workoutsSheet = new ExcelSheet(en ? "Workouts" : "Entrenamientos",
                new double[]{22, 24, 16, 26, 10, 12, 10, 14});
        workoutsSheet.addBannerRow(Collections.singletonList(
                "Gym Core · " + (en ? "Workout History" : "Historial de Entrenamientos")));
        workoutsSheet.addEmptyRow();
        workoutsSheet.addHeaderRow(en
                ? Arrays.asList("Date & time", "Session", "Category", "Exercise", "Set", "Weight (kg)", "Reps", "Volume (kg)")
                : Arrays.asList("Fecha y hora", "Sesión", "Categoría", "Ejercicio", "Serie", "Peso (kg)", "Reps", "Volumen (kg)"));
        java.util.Map<String, WorkoutSessionEntity> sessionByUuid = new java.util.HashMap<>();
        for (WorkoutSessionEntity s : snapshot.sessions) {
            if (!s.isDeleted) {
                sessionByUuid.put(s.uuid, s);
            }
        }
        int sRow = 0;
        for (SetLogEntity set : snapshot.sets) {
            if (set.isDeleted) continue;
            WorkoutSessionEntity session = sessionByUuid.get(set.sessionUuid);
            if (session == null) continue;
            long ts = session.startTimestamp != null && session.startTimestamp > 0
                    ? session.startTimestamp : session.updatedAt;
            workoutsSheet.addRow(Arrays.asList(
                    ExcelCell.str(DateTimeFormatHelper.formatDateTime(ts)),
                    ExcelCell.str(session.sessionName == null ? "" : session.sessionName),
                    ExcelCell.str(session.category == null ? "" : session.category),
                    ExcelCell.str(set.exerciseName),
                    ExcelCell.num(set.setNumber),
                    ExcelCell.num(round1(set.weightKg)),
                    ExcelCell.num(set.reps),
                    ExcelCell.num(round1(set.weightKg * set.reps))
            ), sRow % 2 == 1 ? 3 : 0);
            sRow++;
        }
        sheets.add(workoutsSheet);

        // Sheet 3: Nutrition / Meals
        ExcelSheet mealsSheet = new ExcelSheet(en ? "Nutrition" : "Nutricion",
                new double[]{22, 16, 30, 16, 12, 12, 12, 12});
        mealsSheet.addBannerRow(Collections.singletonList(
                "Gym Core · " + (en ? "Meal Logs" : "Registro de Comidas")));
        mealsSheet.addEmptyRow();
        mealsSheet.addHeaderRow(en
                ? Arrays.asList("Date & time", "Group", "Food", "Tag", "Calories", "Protein (g)", "Carbs (g)", "Fat (g)")
                : Arrays.asList("Fecha y hora", "Grupo", "Alimento", "Etiqueta", "Calorías", "Proteína (g)", "Carbs (g)", "Grasas (g)"));
        int mRow = 0;
        for (MealLogEntity m : snapshot.meals) {
            if (m.isDeleted) continue;
            mealsSheet.addRow(Arrays.asList(
                    ExcelCell.str(DateTimeFormatHelper.formatDateTime(m.dateEpochMillis)),
                    ExcelCell.str(formatMealTypeLabel(m.mealType, en)),
                    ExcelCell.str(m.foodName),
                    ExcelCell.str(m.mealTag == null ? "" : m.mealTag),
                    ExcelCell.num(round1(m.calories)),
                    ExcelCell.num(round1(m.proteinGrams)),
                    ExcelCell.num(round1(m.carbsGrams)),
                    ExcelCell.num(round1(m.fatGrams))
            ), mRow % 2 == 1 ? 3 : 0);
            mRow++;
        }
        sheets.add(mealsSheet);

        return sheets;
    }

    public static void writePayloadPdf(
            @NonNull File outputFile,
            @NonNull ShareLinkCodec.SharePayload payload,
            @Nullable NutritionGoals nutritionGoals,
            @Nullable List<AnalyticsData.SessionVolume> sessionVolumes,
            boolean english
    ) throws IOException {
        writePayloadPdf(outputFile, payload, nutritionGoals, sessionVolumes, english, false);
    }

    public static void writePayloadPdf(
            @NonNull File outputFile,
            @NonNull ShareLinkCodec.SharePayload payload,
            @Nullable NutritionGoals nutritionGoals,
            @Nullable List<AnalyticsData.SessionVolume> sessionVolumes,
            boolean english,
            boolean isDarkTheme
    ) throws IOException {
        try {
            writeAndroidPdfDocument(outputFile, payload, nutritionGoals, sessionVolumes, english, isDarkTheme);
        } catch (RuntimeException | LinkageError jvmTestStubError) {
            // Clean fallback for local JVM unit tests where android.graphics.pdf.PdfDocument is stubbed
            writePureJavaPdf(outputFile, payload, nutritionGoals, sessionVolumes, english);
        }
    }

    public static void writePayloadXlsx(
            @NonNull File outputFile,
            @NonNull ShareLinkCodec.SharePayload payload,
            @Nullable NutritionGoals nutritionGoals,
            @Nullable List<AnalyticsData.SessionVolume> sessionVolumes,
            boolean english
    ) throws IOException {
        List<ExcelSheet> sheets = buildSheetsForPayload(payload, nutritionGoals, sessionVolumes, english);
        writeXlsxWorkbook(outputFile, sheets);
    }

    public static void shareExportedFile(
            @NonNull Context context,
            @NonNull File file,
            @NonNull String mimeType,
            @NonNull String chooserTitle
    ) {
        Uri uri = FileProvider.getUriForFile(
                context, context.getPackageName() + ".fileprovider", file);
        Intent intent = new ShareCompat.IntentBuilder(context)
                .setType(mimeType)
                .setStream(uri)
                .setChooserTitle(chooserTitle)
                .createChooserIntent()
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        context.startActivity(intent);
    }

    @NonNull
    public static String saveFileToDownloads(
            @NonNull Context context,
            @NonNull File sourceFile,
            @NonNull String mimeType
    ) throws IOException {
        String displayName = sourceFile.getName();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, displayName);
            values.put(MediaStore.Downloads.MIME_TYPE, mimeType);
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/GymCore");
            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IOException("Could not create entry in Downloads.");
            }
            try (OutputStream out = resolver.openOutputStream(uri);
                 FileInputStream in = new FileInputStream(sourceFile)) {
                if (out == null) {
                    throw new IOException("Could not open Downloads output stream.");
                }
                copyStream(in, out);
            }
            return displayName;
        } else {
            File downloadsDir = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS);
            File targetDir = new File(downloadsDir, "GymCore");
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                targetDir = downloadsDir;
            }
            File dest = new File(targetDir, displayName);
            try (FileInputStream in = new FileInputStream(sourceFile);
                 FileOutputStream out = new FileOutputStream(dest)) {
                copyStream(in, out);
            }
            return dest.getName();
        }
    }

    private static void copyStream(FileInputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[8192];
        int read;
        while ((read = in.read(buf)) != -1) {
            out.write(buf, 0, read);
        }
        out.flush();
    }

    static String buildFileName(ShareLinkCodec.SharePayload payload, String extension) {
        String base;
        switch (payload.type) {
            case ROUTINE:
                base = "GymCore_Routine_" + sanitizeFileSlug(payload.title);
                break;
            case PR:
                base = "GymCore_PR_" + sanitizeFileSlug(payload.title);
                break;
            case NUTRITION:
                base = "GymCore_Nutrition_" + sanitizeFileSlug(
                        payload.dateLabel.isEmpty() ? todaySlug() : payload.dateLabel);
                break;
            case ANALYTICS:
            default:
                base = "GymCore_Analytics_" + sanitizeFileSlug(
                        payload.periodLabel.isEmpty() ? todaySlug() : payload.periodLabel);
                break;
        }
        return base + "." + extension;
    }

    private static String sanitizeFileSlug(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return todaySlug();
        }
        String clean = raw.trim().replaceAll("[^a-zA-Z0-9_-]+", "_");
        clean = clean.replaceAll("^_+|_+$", "");
        if (clean.length() > 32) {
            clean = clean.substring(0, 32);
        }
        return clean.isEmpty() ? todaySlug() : clean;
    }

    private static String todaySlug() {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    private static String generatedTimestamp(boolean english) {
        return new SimpleDateFormat(
                english ? "MMM d, yyyy · HH:mm" : "d MMM yyyy · HH:mm",
                english ? Locale.US : new Locale("es", "MX")
        ).format(new Date());
    }

    // =========================================================================
    // 1. NATIVE ANDROID VECTOR PDF GENERATOR (android.graphics.pdf.PdfDocument)
    // =========================================================================

    private static void writeAndroidPdfDocument(
            File outputFile,
            ShareLinkCodec.SharePayload payload,
            @Nullable NutritionGoals goals,
            @Nullable List<AnalyticsData.SessionVolume> sessionVolumes,
            boolean english,
            boolean isDarkTheme
    ) throws IOException {
        PdfDocument document = new PdfDocument();
        try {
            switch (payload.type) {
                case ROUTINE:
                    renderRoutinePdf(document, payload, english, isDarkTheme);
                    break;
                case PR:
                    renderPrPdf(document, payload, english, isDarkTheme);
                    break;
                case NUTRITION:
                    renderNutritionPdf(document, payload, goals, english, isDarkTheme);
                    break;
                case ANALYTICS:
                    renderAnalyticsPdf(document, payload, sessionVolumes, english, isDarkTheme);
                    break;
            }
            File parent = outputFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            try (FileOutputStream fos = new FileOutputStream(outputFile)) {
                document.writeTo(fos);
            }
        } finally {
            document.close();
        }
    }

    private static void renderRoutinePdf(
            PdfDocument doc, ShareLinkCodec.SharePayload p, boolean en, boolean isDarkTheme) {
        int accent = isDarkTheme ? DARK_BLUE : COLOR_BLUE;
        PdfCursor cur = new PdfCursor(doc,
                en ? "Training Routine" : "Rutina de Entrenamiento",
                p.title, accent, en, isDarkTheme);

        // Summary KPI strip
        int totalSets = 0;
        for (ShareLinkCodec.SharedExercise ex : p.exercises) {
            totalSets += ex.suggestedSets;
        }
        cur.drawKpiRow(
                new String[]{
                        en ? "Exercises" : "Ejercicios",
                        en ? "Total sets" : "Series totales",
                        en ? "Est. time" : "Duración est."
                },
                new String[]{
                        String.valueOf(p.exercises.size()),
                        String.valueOf(totalSets),
                        Math.max(20, totalSets * 3) + " min"
                },
                COLOR_BLUE
        );

        if (!p.notes.isEmpty()) {
            cur.drawCalloutCard(en ? "Routine notes" : "Notas de la rutina", p.notes, COLOR_BLUE);
        }

        float[] colWidths = {30f, 210f, 74f, 56f, 74f, 79f};
        String unitLabel = "LB".equalsIgnoreCase(p.unit) ? "lb" : "kg";
        String[] headers = en
                ? new String[]{"#", "Exercise", "Weight (" + unitLabel + ")", "Sets", "Reps", "Rest"}
                : new String[]{"#", "Ejercicio", "Peso (" + unitLabel + ")", "Series", "Reps", "Descanso"};
        cur.drawTableHeader(headers, colWidths, COLOR_DARK);

        for (int i = 0; i < p.exercises.size(); i++) {
            ShareLinkCodec.SharedExercise ex = p.exercises.get(i);
            String weightText;
            if (ex.targetWeightKg > 0.0) {
                double dispW = convertWeight(ex.targetWeightKg, unitLabel);
                weightText = String.format(Locale.US, "%.1f %s", dispW, unitLabel);
            } else {
                weightText = "—";
            }
            String[] row = {
                    String.valueOf(i + 1),
                    ex.name,
                    weightText,
                    String.valueOf(ex.suggestedSets),
                    ex.targetReps,
                    WorkoutTimerController.formatRestSecondsMmSs(ex.restSeconds)
            };
            cur.drawTableRow(row, colWidths, i % 2 == 1, headers, COLOR_DARK);
        }

        cur.finish();
    }

    private static void renderPrPdf(
            PdfDocument doc, ShareLinkCodec.SharePayload p, boolean en, boolean isDarkTheme) {
        int accent = isDarkTheme ? DARK_AMBER : COLOR_AMBER;
        PdfCursor cur = new PdfCursor(doc,
                en ? "Personal Record Certificate" : "Certificado de Récord Personal",
                p.title, accent, en, isDarkTheme);

        String unit = "LB".equalsIgnoreCase(p.unit) ? "lb" : "kg";
        double displayW = convertWeight(p.weightKg, unit);
        double display1RM = convertWeight(p.estimated1RMKg, unit);

        cur.drawHighlightHeroCard(
                "PR · " + p.title,
                String.format(Locale.US, "%.1f %s × %d %s",
                        displayW, unit, p.reps, en ? "reps" : "reps"),
                (en ? "Estimated 1RM: " : "1RM estimado: ")
                        + String.format(Locale.US, "%.1f %s", display1RM, unit)
                        + (p.dateLabel.isEmpty() ? "" : "  ·  " + p.dateLabel),
                COLOR_AMBER
        );

        cur.drawKpiRow(
                new String[]{
                        en ? "Lifted weight" : "Peso levantado",
                        en ? "Repetitions" : "Repeticiones",
                        en ? "Estimated 1RM" : "1RM estimado"
                },
                new String[]{
                        String.format(Locale.US, "%.1f %s", displayW, unit),
                        String.valueOf(p.reps),
                        String.format(Locale.US, "%.1f %s", display1RM, unit)
                },
                COLOR_AMBER
        );

        cur.finish();
    }

    private static void renderNutritionPdf(
            PdfDocument doc,
            ShareLinkCodec.SharePayload p,
            @Nullable NutritionGoals goals,
            boolean en,
            boolean isDarkTheme
    ) {
        String subtitle = p.dateLabel.isEmpty()
                ? (en ? "Daily nutrition & macros" : "Plan nutricional y macros del día")
                : p.dateLabel;
        int accent = isDarkTheme ? DARK_GREEN : COLOR_GREEN;
        PdfCursor cur = new PdfCursor(doc,
                en ? "Nutrition Plan & Daily Macros" : "Plan Nutricional y Macros del Día",
                subtitle, accent, en, isDarkTheme);

        cur.drawKpiRow(
                new String[]{
                        en ? "Calories" : "Calorías",
                        en ? "Protein" : "Proteína",
                        en ? "Carbs" : "Carbohidratos",
                        en ? "Fat" : "Grasas"
                },
                new String[]{
                        String.format(Locale.US, "%.0f kcal", p.totalCalories),
                        String.format(Locale.US, "%.1f g", p.totalProtein),
                        String.format(Locale.US, "%.1f g", p.totalCarbs),
                        String.format(Locale.US, "%.1f g", p.totalFat)
                },
                COLOR_GREEN
        );

        // Vector stacked macro distribution bar + goal progress bars
        cur.drawMacroVisualCard(p, goals, en);

        float[] colWidths = {92f, 203f, 64f, 54f, 55f, 55f};
        String[] headers = en
                ? new String[]{"Meal", "Food item", "Kcal", "Prot", "Carbs", "Fat"}
                : new String[]{"Comida", "Alimento", "Kcal", "Prot", "Carbs", "Grasas"};
        cur.drawTableHeader(headers, colWidths, COLOR_DARK);

        if (p.meals.isEmpty()) {
            cur.drawTableRow(new String[]{
                    "-", en ? "No meals logged for this day" : "Sin comidas registradas este día",
                    "0", "0 g", "0 g", "0 g"
            }, colWidths, false, headers, COLOR_DARK);
        } else {
            for (int i = 0; i < p.meals.size(); i++) {
                ShareLinkCodec.SharedMeal m = p.meals.get(i);
                String[] row = {
                        formatMealTypeLabel(m.mealType, en),
                        m.foodName,
                        String.format(Locale.US, "%.0f", m.calories),
                        String.format(Locale.US, "%.1fg", m.proteinGrams),
                        String.format(Locale.US, "%.1fg", m.carbsGrams),
                        String.format(Locale.US, "%.1fg", m.fatGrams)
                };
                cur.drawTableRow(row, colWidths, i % 2 == 1, headers, COLOR_DARK);
            }
        }

        cur.finish();
    }

    private static void renderAnalyticsPdf(
            PdfDocument doc,
            ShareLinkCodec.SharePayload p,
            @Nullable List<AnalyticsData.SessionVolume> sessionVolumes,
            boolean en,
            boolean isDarkTheme
    ) {
        String unit = "LB".equalsIgnoreCase(p.unit) ? "lb" : "kg";
        double displayVol = convertWeight(p.totalVolumeKg, unit);
        int accent = isDarkTheme ? DARK_VIOLET : COLOR_VIOLET;
        PdfCursor cur = new PdfCursor(doc,
                en ? "Workout Analytics & Personal Records" : "Reporte de Entrenamientos y Récords",
                (en ? "Period: " : "Periodo: ") + p.periodLabel,
                accent, en, isDarkTheme);

        cur.drawKpiRow(
                new String[]{
                        en ? "Sessions" : "Sesiones",
                        en ? "Total volume" : "Volumen total",
                        en ? "Exercises tracked" : "Ejercicios"
                },
                new String[]{
                        String.valueOf(p.sessionsCompleted),
                        String.format(Locale.US, "%.0f %s", displayVol, unit),
                        String.valueOf(p.analyticsExercises.size())
                },
                COLOR_VIOLET
        );

        // Top 3 PR highlight cards
        int prCards = Math.min(3, p.analyticsExercises.size());
        if (prCards > 0) {
            cur.drawSectionTitle(en ? "Highlighted Personal Records" : "Récords Personales Destacados");
            for (int i = 0; i < prCards; i++) {
                ShareLinkCodec.SharedExerciseSummary ex = p.analyticsExercises.get(i);
                double maxW = convertWeight(ex.maxWeightKg, unit);
                double est1RM = convertWeight(ex.estimated1RMKg, unit);
                cur.drawPrCardRow(
                        ex.exerciseName,
                        String.format(Locale.US, "%.1f %s", maxW, unit),
                        String.format(Locale.US, "1RM: %.1f %s", est1RM, unit),
                        ex.latestDate
                );
            }
        }

        // Vector session volume bar chart if available
        if (sessionVolumes != null && !sessionVolumes.isEmpty()) {
            cur.drawSessionVolumeChart(sessionVolumes, unit, en);
        }

        // Detailed exercise table
        cur.drawSectionTitle(en ? "Exercise Breakdown" : "Detalle por Ejercicio");
        float[] colWidths = {215f, 88f, 92f, 54f, 74f};
        String[] headers = en
                ? new String[]{"Exercise", "Max (" + unit + ")", "Est. 1RM", "Sets", "Date"}
                : new String[]{"Ejercicio", "Máx (" + unit + ")", "1RM est.", "Series", "Fecha"};
        cur.drawTableHeader(headers, colWidths, COLOR_DARK);

        for (int i = 0; i < p.analyticsExercises.size(); i++) {
            ShareLinkCodec.SharedExerciseSummary ex = p.analyticsExercises.get(i);
            String[] row = {
                    ex.exerciseName,
                    String.format(Locale.US, "%.1f", convertWeight(ex.maxWeightKg, unit)),
                    String.format(Locale.US, "%.1f", convertWeight(ex.estimated1RMKg, unit)),
                    String.valueOf(ex.latestSetsCount),
                    ex.latestDate.isEmpty() ? "-" : ex.latestDate
            };
            cur.drawTableRow(row, colWidths, i % 2 == 1, headers, COLOR_DARK);
        }

        cur.finish();
    }

    private static final class PdfCursor {
        private final PdfDocument document;
        private final String docTitle;
        private final String docSubtitle;
        private final int accentColor;
        private final boolean english;
        private final boolean isDarkTheme;
        private final int pageBg;
        private final int cardBg;
        private final int bannerBg;
        private final int borderCol;
        private final int textPrimaryCol;
        private final int textBodyCol;
        private final int textMutedCol;
        private final int accentBlue;
        private final int accentGreen;
        private final int accentViolet;
        private final int accentAmber;
        private int pageNumber = 0;
        private PdfDocument.Page currentPage;
        private Canvas canvas;
        private float y;

        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        PdfCursor(PdfDocument doc, String title, String subtitle,
                  int accentColor, boolean english, boolean isDarkTheme) {
            this.document = doc;
            this.docTitle = title;
            this.docSubtitle = subtitle;
            this.accentColor = accentColor;
            this.english = english;
            this.isDarkTheme = isDarkTheme;
            this.pageBg = isDarkTheme ? DARK_PAGE_BG : Color.WHITE;
            this.cardBg = isDarkTheme ? DARK_CARD_BG : COLOR_SURFACE;
            this.bannerBg = isDarkTheme ? DARK_BANNER_BG : COLOR_DARK;
            this.borderCol = isDarkTheme ? DARK_BORDER : COLOR_BORDER;
            this.textPrimaryCol = isDarkTheme ? DARK_TEXT_PRIMARY : COLOR_DARK;
            this.textBodyCol = isDarkTheme ? DARK_TEXT_SECONDARY : COLOR_TEXT;
            this.textMutedCol = isDarkTheme ? DARK_TEXT_MUTED : COLOR_MUTED;
            this.accentBlue = isDarkTheme ? DARK_BLUE : COLOR_BLUE;
            this.accentGreen = isDarkTheme ? DARK_GREEN : COLOR_GREEN;
            this.accentViolet = isDarkTheme ? DARK_VIOLET : COLOR_VIOLET;
            this.accentAmber = isDarkTheme ? DARK_AMBER : COLOR_AMBER;
            strokePaint.setStyle(Paint.Style.STROKE);
            startNewPage(true);
        }

        private void startNewPage(boolean fullHeader) {
            if (currentPage != null) {
                drawFooter();
                document.finishPage(currentPage);
            }
            pageNumber++;
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(
                    PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create();
            currentPage = document.startPage(info);
            canvas = currentPage.getCanvas();
            canvas.drawColor(pageBg);

            if (fullHeader) {
                drawFullHeader();
            } else {
                drawCompactHeader();
            }
        }

        private void drawFullHeader() {
            // Top editorial banner with rounded corners
            RectF banner = new RectF(MARGIN, MARGIN, PAGE_WIDTH - MARGIN, MARGIN + 78f);
            fillPaint.setColor(bannerBg);
            canvas.drawRoundRect(banner, 12f, 12f, fillPaint);

            // Accent stripe along bottom of banner
            fillPaint.setColor(accentColor);
            canvas.drawRoundRect(new RectF(MARGIN + 16f, banner.bottom - 5f,
                    banner.right - 16f, banner.bottom), 2.5f, 2.5f, fillPaint);

            // Minimalist Gym Core vector dumbbell emblem
            drawVectorDumbbellLogo(canvas, MARGIN + 20f, MARGIN + 22f, 30f, Color.WHITE);

            textPaint.setColor(Color.WHITE);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            textPaint.setTextSize(17f);
            canvas.drawText(docTitle, MARGIN + 62f, MARGIN + 36f, textPaint);

            textPaint.setColor(0xFFD4D4DD);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            textPaint.setTextSize(11f);
            canvas.drawText(ellipsize(docSubtitle, 56), MARGIN + 62f, MARGIN + 55f, textPaint);

            textPaint.setTextAlign(Paint.Align.RIGHT);
            textPaint.setColor(0xFFA1A1AA);
            textPaint.setTextSize(9.5f);
            canvas.drawText("Gym Core", PAGE_WIDTH - MARGIN - 16f, MARGIN + 30f, textPaint);
            canvas.drawText(generatedTimestamp(english), PAGE_WIDTH - MARGIN - 16f, MARGIN + 46f, textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);

            y = banner.bottom + 18f;
        }

        private void drawCompactHeader() {
            drawVectorDumbbellLogo(canvas, MARGIN, MARGIN, 18f, textPrimaryCol);
            textPaint.setColor(textPrimaryCol);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            textPaint.setTextSize(12f);
            canvas.drawText("Gym Core · " + docTitle, MARGIN + 26f, MARGIN + 13f, textPaint);

            strokePaint.setColor(borderCol);
            strokePaint.setStrokeWidth(1f);
            canvas.drawLine(MARGIN, MARGIN + 22f, PAGE_WIDTH - MARGIN, MARGIN + 22f, strokePaint);
            y = MARGIN + 36f;
        }

        private void drawFooter() {
            float footerY = PAGE_HEIGHT - 24f;
            strokePaint.setColor(borderCol);
            strokePaint.setStrokeWidth(0.8f);
            canvas.drawLine(MARGIN, footerY - 12f, PAGE_WIDTH - MARGIN, footerY - 12f, strokePaint);

            textPaint.setColor(textMutedCol);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            textPaint.setTextSize(8.5f);
            canvas.drawText(english
                    ? "Generated natively by Gym Core · Offline-First Fitness & Nutrition"
                    : "Generado nativamente por Gym Core · Entrenamiento y Nutrición",
                    MARGIN, footerY, textPaint);

            textPaint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText((english ? "Page " : "Página ") + pageNumber,
                    PAGE_WIDTH - MARGIN, footerY, textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
        }

        private void ensureSpace(float neededHeight) {
            if (y + neededHeight > PAGE_HEIGHT - 48f) {
                startNewPage(false);
            }
        }

        void drawSectionTitle(String title) {
            ensureSpace(26f);
            textPaint.setColor(textPrimaryCol);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            textPaint.setTextSize(12.5f);
            canvas.drawText(title, MARGIN, y + 12f, textPaint);
            y += 22f;
        }

        void drawKpiRow(String[] labels, String[] values, int accent) {
            ensureSpace(64f);
            int count = labels.length;
            float gap = 10f;
            float totalW = PAGE_WIDTH - MARGIN * 2f;
            float cardW = (totalW - gap * (count - 1)) / count;
            float cardH = 54f;
            int resolvedAccent = isDarkTheme ? accentColor : accent;

            for (int i = 0; i < count; i++) {
                float left = MARGIN + i * (cardW + gap);
                RectF rect = new RectF(left, y, left + cardW, y + cardH);
                fillPaint.setColor(cardBg);
                canvas.drawRoundRect(rect, 9f, 9f, fillPaint);
                strokePaint.setColor(borderCol);
                strokePaint.setStrokeWidth(1f);
                canvas.drawRoundRect(rect, 9f, 9f, strokePaint);

                textPaint.setColor(textMutedCol);
                textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
                textPaint.setTextSize(9.5f);
                canvas.drawText(labels[i], left + 12f, y + 19f, textPaint);

                textPaint.setColor(i == 0 ? resolvedAccent : textPrimaryCol);
                textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
                textPaint.setTextSize(14f);
                canvas.drawText(ellipsize(values[i], 18), left + 12f, y + 40f, textPaint);
            }
            y += cardH + 16f;
        }

        void drawCalloutCard(String title, String body, int accent) {
            ensureSpace(58f);
            int resolvedAccent = isDarkTheme ? accentColor : accent;
            RectF rect = new RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 48f);
            fillPaint.setColor(cardBg);
            canvas.drawRoundRect(rect, 9f, 9f, fillPaint);
            fillPaint.setColor(resolvedAccent);
            canvas.drawRoundRect(new RectF(MARGIN, y, MARGIN + 4f, y + 48f), 2f, 2f, fillPaint);

            textPaint.setColor(resolvedAccent);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            textPaint.setTextSize(10f);
            canvas.drawText(title, MARGIN + 14f, y + 18f, textPaint);

            textPaint.setColor(textBodyCol);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            textPaint.setTextSize(10.5f);
            canvas.drawText(ellipsize(body, 82), MARGIN + 14f, y + 36f, textPaint);
            y += 60f;
        }

        void drawHighlightHeroCard(String badge, String headline, String subline, int accent) {
            ensureSpace(108f);
            int resolvedAccent = isDarkTheme ? accentColor : accent;
            RectF rect = new RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 96f);
            fillPaint.setColor(cardBg);
            canvas.drawRoundRect(rect, 12f, 12f, fillPaint);
            strokePaint.setColor(resolvedAccent);
            strokePaint.setStrokeWidth(1.5f);
            canvas.drawRoundRect(rect, 12f, 12f, strokePaint);

            textPaint.setColor(resolvedAccent);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            textPaint.setTextSize(11f);
            canvas.drawText(badge, MARGIN + 18f, y + 25f, textPaint);

            textPaint.setColor(textPrimaryCol);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            textPaint.setTextSize(24f);
            canvas.drawText(headline, MARGIN + 18f, y + 58f, textPaint);

            textPaint.setColor(textMutedCol);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            textPaint.setTextSize(11.5f);
            canvas.drawText(subline, MARGIN + 18f, y + 80f, textPaint);
            y += 110f;
        }

        void drawPrCardRow(String exercise, String maxLabel, String rmLabel, String date) {
            float contentWidth = PAGE_WIDTH - (MARGIN * 2f);
            float padX = 14f;
            float padY = 9f;
            float rightColW = 165f;
            float leftColW = Math.max(80f, contentWidth - (padX * 2f) - rightColW - 12f);

            TextPaint leftPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            leftPaint.setColor(textPrimaryCol);
            leftPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            leftPaint.setTextSize(10.8f);

            String titleText = "PR · " + (exercise == null ? "" : exercise.trim());
            StaticLayout leftLayout = StaticLayout.Builder
                    .obtain(titleText, 0, titleText.length(), leftPaint, Math.round(leftColW))
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(1.5f, 1.08f)
                    .setIncludePad(false)
                    .build();

            float rightBlockH = date != null && !date.isEmpty() ? 27f : 14f;
            float cardH = Math.max(38f, Math.max(leftLayout.getHeight(), rightBlockH) + padY * 2f);
            ensureSpace(cardH + 8f);

            RectF rect = new RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + cardH);
            fillPaint.setColor(cardBg);
            canvas.drawRoundRect(rect, 6f, 6f, fillPaint);
            strokePaint.setColor(borderCol);
            strokePaint.setStrokeWidth(0.7f);
            canvas.drawRoundRect(rect, 6f, 6f, strokePaint);
            fillPaint.setColor(accentAmber);
            canvas.drawRoundRect(new RectF(MARGIN, y, MARGIN + 4f, y + cardH), 2f, 2f, fillPaint);

            float textTop = y + (cardH - leftLayout.getHeight()) / 2f;
            canvas.save();
            canvas.translate(MARGIN + padX, textTop);
            leftLayout.draw(canvas);
            canvas.restore();

            float rightCenterY = y + cardH / 2f;
            textPaint.setTextAlign(Paint.Align.RIGHT);
            textPaint.setColor(accentAmber);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            textPaint.setTextSize(10.8f);
            if (date != null && !date.isEmpty()) {
                canvas.drawText(maxLabel + "   (" + rmLabel + ")",
                        PAGE_WIDTH - MARGIN - padX, rightCenterY - 2f, textPaint);
                textPaint.setColor(textMutedCol);
                textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
                textPaint.setTextSize(8.5f);
                canvas.drawText(date, PAGE_WIDTH - MARGIN - padX, rightCenterY + 11f, textPaint);
            } else {
                canvas.drawText(maxLabel + "   (" + rmLabel + ")",
                        PAGE_WIDTH - MARGIN - padX, rightCenterY + 4f, textPaint);
            }
            textPaint.setTextAlign(Paint.Align.LEFT);
            y += cardH + 6f;
        }

        void drawMacroVisualCard(ShareLinkCodec.SharePayload p,
                                 @Nullable NutritionGoals goals, boolean en) {
            ensureSpace(goals != null ? 132f : 74f);
            float cardH = goals != null ? 124f : 66f;
            RectF card = new RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + cardH);
            fillPaint.setColor(cardBg);
            canvas.drawRoundRect(card, 10f, 10f, fillPaint);
            strokePaint.setColor(borderCol);
            strokePaint.setStrokeWidth(1f);
            canvas.drawRoundRect(card, 10f, 10f, strokePaint);

            float innerLeft = MARGIN + 14f;
            float innerRight = PAGE_WIDTH - MARGIN - 14f;
            float barW = innerRight - innerLeft;

            textPaint.setColor(textPrimaryCol);
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            textPaint.setTextSize(10.5f);
            canvas.drawText(en ? "Macro distribution (% kcal)" : "Distribución de macros (% kcal)",
                    innerLeft, y + 18f, textPaint);

            double pCal = p.totalProtein * 4.0;
            double cCal = p.totalCarbs * 4.0;
            double fCal = p.totalFat * 9.0;
            double sum = pCal + cCal + fCal;

            float barTop = y + 26f;
            float barH = 12f;
            fillPaint.setColor(borderCol);
            canvas.drawRoundRect(new RectF(innerLeft, barTop, innerRight, barTop + barH),
                    6f, 6f, fillPaint);

            int pPct = 0, cPct = 0, fPct = 0;
            if (sum > 0.0) {
                pPct = (int) Math.round(pCal * 100.0 / sum);
                cPct = Math.min(100 - pPct, (int) Math.round(cCal * 100.0 / sum));
                fPct = Math.max(0, 100 - pPct - cPct);

                float x = innerLeft;
                float pw = (float) (barW * (pCal / sum));
                float cw = (float) (barW * (cCal / sum));
                float fw = Math.max(0f, barW - pw - cw);

                if (pw > 0.5f) {
                    fillPaint.setColor(accentBlue);
                    canvas.drawRoundRect(new RectF(x, barTop, x + pw, barTop + barH), 4f, 4f, fillPaint);
                    x += pw;
                }
                if (cw > 0.5f) {
                    fillPaint.setColor(accentGreen);
                    canvas.drawRect(x, barTop, x + cw, barTop + barH, fillPaint);
                    x += cw;
                }
                if (fw > 0.5f) {
                    fillPaint.setColor(accentAmber);
                    canvas.drawRoundRect(new RectF(x, barTop, x + fw, barTop + barH), 4f, 4f, fillPaint);
                }
            }

            // Legend
            textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            textPaint.setTextSize(9.5f);
            float legY = barTop + 26f;
            fillPaint.setColor(accentBlue);
            canvas.drawCircle(innerLeft + 4f, legY - 3f, 3.5f, fillPaint);
            textPaint.setColor(textBodyCol);
            canvas.drawText((en ? "Protein " : "Proteína ") + pPct + "%", innerLeft + 12f, legY, textPaint);

            fillPaint.setColor(accentGreen);
            canvas.drawCircle(innerLeft + 145f, legY - 3f, 3.5f, fillPaint);
            canvas.drawText((en ? "Carbs " : "Carbs ") + cPct + "%", innerLeft + 153f, legY, textPaint);

            fillPaint.setColor(accentAmber);
            canvas.drawCircle(innerLeft + 275f, legY - 3f, 3.5f, fillPaint);
            canvas.drawText((en ? "Fat " : "Grasas ") + fPct + "%", innerLeft + 283f, legY, textPaint);

            if (goals != null && goals.calories > 0) {
                float gy = legY + 18f;
                drawGoalMiniBar(innerLeft, gy, barW * 0.46f,
                        en ? "Calories goal" : "Meta calorías",
                        p.totalCalories, goals.calories, accentGreen);
                drawGoalMiniBar(innerLeft + barW * 0.54f, gy, barW * 0.46f,
                        en ? "Protein goal" : "Meta proteína",
                        p.totalProtein, goals.proteinGrams, accentBlue);
            }

            y += cardH + 14f;
        }

        private void drawGoalMiniBar(float x, float top, float width, String label,
                                     double actual, double goal, int color) {
            double ratio = goal > 0 ? Math.min(1.0, actual / goal) : 0.0;
            textPaint.setColor(textMutedCol);
            textPaint.setTextSize(8.8f);
            canvas.drawText(String.format(Locale.US, "%s: %.0f / %.0f (%.0f%%)",
                    label, actual, goal, goal > 0 ? actual * 100.0 / goal : 0.0), x, top, textPaint);

            fillPaint.setColor(borderCol);
            canvas.drawRoundRect(new RectF(x, top + 6f, x + width, top + 13f), 3.5f, 3.5f, fillPaint);
            if (ratio > 0.01) {
                fillPaint.setColor(color);
                canvas.drawRoundRect(new RectF(x, top + 6f, x + (float) (width * ratio), top + 13f),
                        3.5f, 3.5f, fillPaint);
            }
        }

        void drawSessionVolumeChart(List<AnalyticsData.SessionVolume> volumes, String unit, boolean en) {
            int maxBars = Math.min(8, volumes.size());
            List<AnalyticsData.SessionVolume> slice = volumes.subList(volumes.size() - maxBars, volumes.size());
            double maxVol = 1.0;
            for (AnalyticsData.SessionVolume v : slice) {
                maxVol = Math.max(maxVol, convertWeight(v.volumeKg, unit));
            }

            ensureSpace(124f);
            drawSectionTitle(en ? "Recent Session Volume (" + unit + ")" : "Volumen Reciente por Sesión (" + unit + ")");
            RectF box = new RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 96f);
            fillPaint.setColor(cardBg);
            canvas.drawRoundRect(box, 10f, 10f, fillPaint);

            float chartLeft = MARGIN + 16f;
            float chartRight = PAGE_WIDTH - MARGIN - 16f;
            float chartBottom = y + 74f;
            float maxBarH = 52f;
            float slotW = (chartRight - chartLeft) / maxBars;
            float barW = Math.min(34f, slotW * 0.56f);

            for (int i = 0; i < maxBars; i++) {
                AnalyticsData.SessionVolume item = slice.get(i);
                double val = convertWeight(item.volumeKg, unit);
                float bh = (float) Math.max(4.0, (val / maxVol) * maxBarH);
                float cx = chartLeft + slotW * i + slotW * 0.5f;

                fillPaint.setColor(accentViolet);
                canvas.drawRoundRect(new RectF(cx - barW * 0.5f, chartBottom - bh,
                        cx + barW * 0.5f, chartBottom), 4f, 4f, fillPaint);

                textPaint.setTextAlign(Paint.Align.CENTER);
                textPaint.setColor(textPrimaryCol);
                textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
                textPaint.setTextSize(7.8f);
                canvas.drawText(String.format(Locale.US, "%.0f", val), cx, chartBottom - bh - 4f, textPaint);

                textPaint.setColor(textMutedCol);
                textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
                textPaint.setTextSize(7.5f);
                String shortDate = item.date != null && item.date.length() >= 5
                        ? item.date.substring(0, 5) : "";
                canvas.drawText(shortDate, cx, chartBottom + 13f, textPaint);
            }
            textPaint.setTextAlign(Paint.Align.LEFT);
            y += 110f;
        }

        void drawTableHeader(String[] headers, float[] widths, int bgColor) {
            float cellPadX = 7f;
            float cellPadY = 6f;
            TextPaint headerPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            headerPaint.setColor(Color.WHITE);
            headerPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            headerPaint.setTextSize(9.0f);

            StaticLayout[] layouts = new StaticLayout[headers.length];
            float maxTextH = 12f;
            for (int i = 0; i < headers.length; i++) {
                String label = headers[i] == null ? "" : headers[i];
                int innerW = Math.max(12, Math.round(widths[i] - cellPadX * 2f));
                layouts[i] = StaticLayout.Builder
                        .obtain(label, 0, label.length(), headerPaint, innerW)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(1.0f, 1.05f)
                        .setIncludePad(false)
                        .build();
                maxTextH = Math.max(maxTextH, layouts[i].getHeight());
            }

            float rowH = Math.max(26f, maxTextH + cellPadY * 2f);
            ensureSpace(rowH + 18f);

            float tableRight = MARGIN;
            for (float w : widths) tableRight += w;

            RectF rect = new RectF(MARGIN, y, tableRight, y + rowH);
            fillPaint.setColor(isDarkTheme ? DARK_BANNER_BG : bgColor);
            canvas.drawRect(rect, fillPaint);

            strokePaint.setColor(borderCol);
            strokePaint.setStrokeWidth(0.7f);
            canvas.drawRect(rect, strokePaint);

            float x = MARGIN;
            for (int i = 0; i < headers.length; i++) {
                if (i > 0) {
                    canvas.drawLine(x, y, x, y + rowH, strokePaint);
                }
                float ty = y + (rowH - layouts[i].getHeight()) / 2f;
                canvas.save();
                canvas.translate(x + cellPadX, ty);
                layouts[i].draw(canvas);
                canvas.restore();
                x += widths[i];
            }
            y += rowH;
        }

        void drawTableRow(String[] cells, float[] widths, boolean zebra,
                          String[] repeatHeaders, int headerBg) {
            float cellPadX = 7f;
            float cellPadY = 6f;
            TextPaint cellPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            cellPaint.setColor(textBodyCol);
            cellPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            cellPaint.setTextSize(9.0f);

            StaticLayout[] layouts = new StaticLayout[cells.length];
            float maxTextH = 12f;
            for (int i = 0; i < cells.length; i++) {
                String value = cells[i] == null ? "" : cells[i];
                int innerW = Math.max(12, Math.round(widths[i] - cellPadX * 2f));
                layouts[i] = StaticLayout.Builder
                        .obtain(value, 0, value.length(), cellPaint, innerW)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(1.2f, 1.06f)
                        .setIncludePad(false)
                        .build();
                maxTextH = Math.max(maxTextH, layouts[i].getHeight());
            }

            float rowH = Math.max(24f, maxTextH + cellPadY * 2f);
            if (y + rowH > PAGE_HEIGHT - 48f) {
                startNewPage(false);
                drawTableHeader(repeatHeaders, widths, headerBg);
            }

            float tableRight = MARGIN;
            for (float w : widths) tableRight += w;

            RectF rect = new RectF(MARGIN, y, tableRight, y + rowH);
            if (zebra) {
                fillPaint.setColor(cardBg);
                canvas.drawRect(rect, fillPaint);
            }

            strokePaint.setColor(borderCol);
            strokePaint.setStrokeWidth(0.6f);
            canvas.drawRect(rect, strokePaint);

            float x = MARGIN;
            for (int i = 0; i < cells.length; i++) {
                if (i > 0) {
                    canvas.drawLine(x, y, x, y + rowH, strokePaint);
                }
                float ty = y + (rowH - layouts[i].getHeight()) / 2f;
                canvas.save();
                canvas.translate(x + cellPadX, ty);
                layouts[i].draw(canvas);
                canvas.restore();
                x += widths[i];
            }
            y += rowH;
        }

        void finish() {
            if (currentPage != null) {
                drawFooter();
                document.finishPage(currentPage);
                currentPage = null;
            }
        }

        private static void drawVectorDumbbellLogo(Canvas c, float x, float y, float size, int color) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(color);
            p.setStyle(Paint.Style.FILL);
            float cy = y + size * 0.5f;
            // Bar
            c.drawRoundRect(new RectF(x + size * 0.24f, cy - size * 0.08f,
                    x + size * 0.76f, cy + size * 0.08f), 2f, 2f, p);
            // Outer plates
            c.drawRoundRect(new RectF(x + size * 0.05f, cy - size * 0.34f,
                    x + size * 0.19f, cy + size * 0.34f), 3f, 3f, p);
            c.drawRoundRect(new RectF(x + size * 0.81f, cy - size * 0.34f,
                    x + size * 0.95f, cy + size * 0.34f), 3f, 3f, p);
            // Inner plates
            c.drawRoundRect(new RectF(x + size * 0.21f, cy - size * 0.24f,
                    x + size * 0.31f, cy + size * 0.24f), 2f, 2f, p);
            c.drawRoundRect(new RectF(x + size * 0.69f, cy - size * 0.24f,
                    x + size * 0.79f, cy + size * 0.24f), 2f, 2f, p);
        }

        private static String ellipsize(String text, int maxChars) {
            if (text == null) return "";
            if (text.length() <= maxChars) return text;
            return text.substring(0, Math.max(1, maxChars - 1)) + "…";
        }
    }

    // =========================================================================
    // 2. PURE-JAVA PDF 1.4 FALLBACK WRITER (for local JVM unit tests)
    // =========================================================================

    private static void writePureJavaPdf(
            File outputFile,
            ShareLinkCodec.SharePayload payload,
            @Nullable NutritionGoals goals,
            @Nullable List<AnalyticsData.SessionVolume> sessionVolumes,
            boolean english
    ) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("Gym Core Report");
        lines.add("Type: " + payload.type.name());
        switch (payload.type) {
            case ROUTINE:
                lines.add("Routine: " + payload.title);
                for (int i = 0; i < payload.exercises.size(); i++) {
                    ShareLinkCodec.SharedExercise ex = payload.exercises.get(i);
                    lines.add((i + 1) + ". " + ex.name + " - "
                            + ex.suggestedSets + (english ? " sets x " : " series x ")
                            + ex.targetReps + " - "
                            + WorkoutTimerController.formatRestSecondsMmSs(ex.restSeconds));
                }
                break;
            case PR:
                lines.add("PR: " + payload.title + " " + payload.weightKg + " kg x " + payload.reps);
                lines.add("1RM: " + payload.estimated1RMKg + " kg");
                break;
            case NUTRITION:
                lines.add("Date: " + payload.dateLabel);
                lines.add(String.format(Locale.US, "Totals: %.0f kcal | P %.1fg | C %.1fg | F %.1fg",
                        payload.totalCalories, payload.totalProtein, payload.totalCarbs, payload.totalFat));
                for (ShareLinkCodec.SharedMeal m : payload.meals) {
                    lines.add("- " + m.foodName + " (" + Math.round(m.calories) + " kcal)");
                }
                break;
            case ANALYTICS:
                lines.add("Period: " + payload.periodLabel + " | Sessions: " + payload.sessionsCompleted);
                lines.add(String.format(Locale.US, "Total Volume: %.1f kg", payload.totalVolumeKg));
                for (ShareLinkCodec.SharedExerciseSummary ex : payload.analyticsExercises) {
                    lines.add("- " + ex.exerciseName + ": max " + ex.maxWeightKg + " kg");
                }
                break;
        }

        StringBuilder stream = new StringBuilder();
        stream.append("0.04 0.04 0.05 rg 36 748 523 58 re f\n");
        stream.append("1 1 1 rg BT /F1 16 Tf 52 772 Td (Gym Core) Tj ET\n");
        stream.append("0.09 0.09 0.11 rg\n");
        int ty = 716;
        for (String line : lines) {
            if (ty < 48) break;
            stream.append("BT /F1 11 Tf 42 ").append(ty).append(" Td (")
                    .append(escapePdfText(line)).append(") Tj ET\n");
            ty -= 18;
        }
        byte[] contentBytes = stream.toString().getBytes(StandardCharsets.ISO_8859_1);

        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        writeAscii(pdf, "%PDF-1.4\n");

        offsets.add(pdf.size());
        writeAscii(pdf, "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n");

        offsets.add(pdf.size());
        writeAscii(pdf, "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n");

        offsets.add(pdf.size());
        writeAscii(pdf, "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                + "/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >> endobj\n");

        offsets.add(pdf.size());
        writeAscii(pdf, "4 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj\n");

        offsets.add(pdf.size());
        writeAscii(pdf, "5 0 obj << /Length " + contentBytes.length + " >> stream\n");
        pdf.write(contentBytes);
        writeAscii(pdf, "endstream endobj\n");

        int xrefPos = pdf.size();
        writeAscii(pdf, "xref\n0 " + (offsets.size() + 1) + "\n");
        writeAscii(pdf, "0000000000 65535 f \n");
        for (int off : offsets) {
            writeAscii(pdf, String.format(Locale.US, "%010d 00000 n \n", off));
        }
        writeAscii(pdf, "trailer << /Size " + (offsets.size() + 1) + " /Root 1 0 R >>\n");
        writeAscii(pdf, "startxref\n" + xrefPos + "\n%%EOF\n");

        File parent = outputFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (FileOutputStream fos = new FileOutputStream(outputFile)) {
            fos.write(pdf.toByteArray());
        }
    }

    private static void writeAscii(OutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.ISO_8859_1));
    }

    private static String escapePdfText(String text) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '(' || c == ')' || c == '\\') {
                sb.append('\\').append(c);
            } else if (c >= 32 && c <= 126) {
                sb.append(c);
            } else {
                sb.append(' ');
            }
        }
        return sb.toString();
    }

    // =========================================================================
    // 3. NATIVE MULTI-SHEET OPENXML EXCEL (.xlsx) GENERATOR (ZipOutputStream)
    // =========================================================================

    private static List<ExcelSheet> buildSheetsForPayload(
            ShareLinkCodec.SharePayload p,
            @Nullable NutritionGoals goals,
            @Nullable List<AnalyticsData.SessionVolume> sessionVolumes,
            boolean en
    ) {
        List<ExcelSheet> sheets = new ArrayList<>();
        switch (p.type) {
            case ROUTINE: {
                ExcelSheet main = new ExcelSheet(en ? "Routine" : "Rutina",
                        new double[]{8, 34, 12, 14, 16, 26});
                main.addBannerRow(Collections.singletonList("Gym Core · " + p.title));
                main.addEmptyRow();
                main.addHeaderRow(en
                        ? Arrays.asList("#", "Exercise", "Sets", "Reps", "Rest (mm:ss)", "Notes")
                        : Arrays.asList("#", "Ejercicio", "Series", "Reps", "Descanso (mm:ss)", "Notas"));
                int maxSets = 4;
                for (int i = 0; i < p.exercises.size(); i++) {
                    ShareLinkCodec.SharedExercise ex = p.exercises.get(i);
                    maxSets = Math.max(maxSets, Math.min(10, ex.suggestedSets));
                    main.addRow(Arrays.asList(
                            ExcelCell.num(i + 1),
                            ExcelCell.str(ex.name),
                            ExcelCell.num(ex.suggestedSets),
                            ExcelCell.str(ex.targetReps),
                            ExcelCell.str(WorkoutTimerController.formatRestSecondsMmSs(ex.restSeconds)),
                            ExcelCell.str(i == 0 ? p.notes : "")
                    ), i % 2 == 1 ? 3 : 0);
                }
                sheets.add(main);

                double[] trackerWidths = new double[1 + maxSets];
                trackerWidths[0] = 34;
                for (int s = 1; s <= maxSets; s++) {
                    trackerWidths[s] = 13;
                }
                ExcelSheet tracker = new ExcelSheet(en ? "Training Log" : "Bitacora", trackerWidths);
                tracker.addBannerRow(Collections.singletonList(
                        (en ? "Printable Workout Log - " : "Hoja de Registro - ") + p.title));
                tracker.addEmptyRow();
                List<String> trackerHeaders = new ArrayList<>();
                trackerHeaders.add(en ? "Exercise" : "Ejercicio");
                for (int s = 1; s <= maxSets; s++) {
                    trackerHeaders.add((en ? "Set " : "Serie ") + s);
                }
                tracker.addHeaderRow(trackerHeaders);
                for (int i = 0; i < p.exercises.size(); i++) {
                    ShareLinkCodec.SharedExercise ex = p.exercises.get(i);
                    List<ExcelCell> rowCells = new ArrayList<>();
                    rowCells.add(ExcelCell.str(ex.name + " (" + ex.suggestedSets + "x" + ex.targetReps + ")"));
                    for (int s = 0; s < maxSets; s++) {
                        rowCells.add(ExcelCell.str(""));
                    }
                    tracker.addRow(rowCells, i % 2 == 1 ? 3 : 0);
                }
                sheets.add(tracker);
                break;
            }
            case PR: {
                String unit = "LB".equalsIgnoreCase(p.unit) ? "lb" : "kg";
                ExcelSheet sheet = new ExcelSheet(en ? "Personal Record" : "Record Personal",
                        new double[]{30, 18, 14, 18, 18});
                sheet.addBannerRow(Collections.singletonList("Gym Core · PR · " + p.title));
                sheet.addEmptyRow();
                sheet.addHeaderRow(en
                        ? Arrays.asList("Exercise", "Weight (" + unit + ")", "Reps", "Est. 1RM (" + unit + ")", "Date")
                        : Arrays.asList("Ejercicio", "Peso (" + unit + ")", "Reps", "1RM Est. (" + unit + ")", "Fecha"));
                sheet.addRow(Arrays.asList(
                        ExcelCell.str(p.title),
                        ExcelCell.num(round1(convertWeight(p.weightKg, unit))),
                        ExcelCell.num(p.reps),
                        ExcelCell.num(round1(convertWeight(p.estimated1RMKg, unit))),
                        ExcelCell.str(p.dateLabel)
                ), 4);
                sheets.add(sheet);
                break;
            }
            case NUTRITION: {
                ExcelSheet summary = new ExcelSheet(en ? "Daily Summary" : "Resumen Diario",
                        new double[]{24, 16, 16, 16});
                summary.addBannerRow(Collections.singletonList(
                        "Gym Core · " + (en ? "Nutrition Summary" : "Resumen Nutricional")
                                + (p.dateLabel.isEmpty() ? "" : " (" + p.dateLabel + ")")));
                summary.addEmptyRow();
                summary.addHeaderRow(en
                        ? Arrays.asList("Metric", "Consumed", "Daily Goal", "Progress (%)")
                        : Arrays.asList("Métrica", "Consumido", "Meta Diaria", "Avance (%)"));

                double calGoal = goals != null ? goals.calories : 0;
                double proGoal = goals != null ? goals.proteinGrams : 0;
                double carbGoal = goals != null ? goals.carbsGrams : 0;
                double fatGoal = goals != null ? goals.fatGrams : 0;

                summary.addRow(Arrays.asList(
                        ExcelCell.str(en ? "Calories (kcal)" : "Calorías (kcal)"),
                        ExcelCell.num(round1(p.totalCalories)),
                        ExcelCell.num(round1(calGoal)),
                        ExcelCell.num(pct(p.totalCalories, calGoal))
                ), 4);
                summary.addRow(Arrays.asList(
                        ExcelCell.str(en ? "Protein (g)" : "Proteína (g)"),
                        ExcelCell.num(round1(p.totalProtein)),
                        ExcelCell.num(round1(proGoal)),
                        ExcelCell.num(pct(p.totalProtein, proGoal))
                ), 0);
                summary.addRow(Arrays.asList(
                        ExcelCell.str(en ? "Carbohydrates (g)" : "Carbohidratos (g)"),
                        ExcelCell.num(round1(p.totalCarbs)),
                        ExcelCell.num(round1(carbGoal)),
                        ExcelCell.num(pct(p.totalCarbs, carbGoal))
                ), 3);
                summary.addRow(Arrays.asList(
                        ExcelCell.str(en ? "Fat (g)" : "Grasas (g)"),
                        ExcelCell.num(round1(p.totalFat)),
                        ExcelCell.num(round1(fatGoal)),
                        ExcelCell.num(pct(p.totalFat, fatGoal))
                ), 0);
                sheets.add(summary);

                ExcelSheet mealsSheet = new ExcelSheet(en ? "Meals" : "Comidas",
                        new double[]{16, 34, 14, 14, 14, 14});
                mealsSheet.addBannerRow(Collections.singletonList(
                        en ? "Logged Meals Detail" : "Detalle de Comidas Registradas"));
                mealsSheet.addEmptyRow();
                mealsSheet.addHeaderRow(en
                        ? Arrays.asList("Meal type", "Food item", "Calories", "Protein (g)", "Carbs (g)", "Fat (g)")
                        : Arrays.asList("Tiempo", "Alimento", "Calorías", "Proteína (g)", "Carbs (g)", "Grasas (g)"));
                for (int i = 0; i < p.meals.size(); i++) {
                    ShareLinkCodec.SharedMeal m = p.meals.get(i);
                    mealsSheet.addRow(Arrays.asList(
                            ExcelCell.str(formatMealTypeLabel(m.mealType, en)),
                            ExcelCell.str(m.foodName),
                            ExcelCell.num(round1(m.calories)),
                            ExcelCell.num(round1(m.proteinGrams)),
                            ExcelCell.num(round1(m.carbsGrams)),
                            ExcelCell.num(round1(m.fatGrams))
                    ), i % 2 == 1 ? 3 : 0);
                }
                sheets.add(mealsSheet);
                break;
            }
            case ANALYTICS: {
                String unit = "LB".equalsIgnoreCase(p.unit) ? "lb" : "kg";
                ExcelSheet prs = new ExcelSheet(en ? "Summary & PRs" : "Resumen y PRs",
                        new double[]{32, 16, 16, 12, 16});
                prs.addBannerRow(Collections.singletonList(
                        "Gym Core · " + (en ? "Analytics Report" : "Reporte de Analítica")
                                + " (" + p.periodLabel + ")"));
                prs.addRow(Arrays.asList(
                        ExcelCell.str(en ? "Completed sessions" : "Sesiones completadas"),
                        ExcelCell.num(p.sessionsCompleted),
                        ExcelCell.str(en ? "Total volume (" + unit + ")" : "Volumen total (" + unit + ")"),
                        ExcelCell.num(round1(convertWeight(p.totalVolumeKg, unit))),
                        ExcelCell.str("")
                ), 4);
                prs.addEmptyRow();
                prs.addHeaderRow(en
                        ? Arrays.asList("Exercise", "Max (" + unit + ")", "Est. 1RM (" + unit + ")", "Sets", "Last date")
                        : Arrays.asList("Ejercicio", "Máx (" + unit + ")", "1RM Est. (" + unit + ")", "Series", "Fecha"));
                for (int i = 0; i < p.analyticsExercises.size(); i++) {
                    ShareLinkCodec.SharedExerciseSummary ex = p.analyticsExercises.get(i);
                    prs.addRow(Arrays.asList(
                            ExcelCell.str(ex.exerciseName),
                            ExcelCell.num(round1(convertWeight(ex.maxWeightKg, unit))),
                            ExcelCell.num(round1(convertWeight(ex.estimated1RMKg, unit))),
                            ExcelCell.num(ex.latestSetsCount),
                            ExcelCell.str(ex.latestDate)
                    ), i % 2 == 1 ? 3 : 0);
                }
                sheets.add(prs);

                ExcelSheet volSheet = new ExcelSheet(en ? "Session Volume" : "Volumen Sesiones",
                        new double[]{18, 22});
                volSheet.addBannerRow(Collections.singletonList(
                        en ? "Session Volume History" : "Historial de Volumen por Sesión"));
                volSheet.addEmptyRow();
                volSheet.addHeaderRow(en
                        ? Arrays.asList("Date", "Volume (" + unit + ")")
                        : Arrays.asList("Fecha", "Volumen (" + unit + ")"));
                if (sessionVolumes != null) {
                    for (int i = 0; i < sessionVolumes.size(); i++) {
                        AnalyticsData.SessionVolume v = sessionVolumes.get(i);
                        volSheet.addRow(Arrays.asList(
                                ExcelCell.str(v.date == null ? "" : v.date),
                                ExcelCell.num(round1(convertWeight(v.volumeKg, unit)))
                        ), i % 2 == 1 ? 3 : 0);
                    }
                }
                sheets.add(volSheet);
                break;
            }
        }
        return sheets;
    }

    static void writeXlsxWorkbook(@NonNull File outputFile, @NonNull List<ExcelSheet> sheets)
            throws IOException {
        File parent = outputFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(outputFile))) {
            putZipEntry(zos, "[Content_Types].xml", buildContentTypesXml(sheets.size()));
            putZipEntry(zos, "_rels/.rels", buildRootRelsXml());
            putZipEntry(zos, "xl/workbook.xml", buildWorkbookXml(sheets));
            putZipEntry(zos, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(sheets.size()));
            putZipEntry(zos, "xl/styles.xml", buildStylesXml());
            for (int i = 0; i < sheets.size(); i++) {
                putZipEntry(zos, "xl/worksheets/sheet" + (i + 1) + ".xml",
                        buildWorksheetXml(sheets.get(i)));
            }
        }
    }

    private static void putZipEntry(ZipOutputStream zos, String path, String content)
            throws IOException {
        zos.putNextEntry(new ZipEntry(path));
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private static String buildContentTypesXml(int sheetCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
                .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
                .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
                .append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
                .append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
        for (int i = 1; i <= sheetCount; i++) {
            sb.append("<Override PartName=\"/xl/worksheets/sheet").append(i)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
        }
        sb.append("</Types>");
        return sb.toString();
    }

    private static String buildRootRelsXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>";
    }

    private static String buildWorkbookXml(List<ExcelSheet> sheets) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ")
                .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">")
                .append("<sheets>");
        for (int i = 0; i < sheets.size(); i++) {
            sb.append("<sheet name=\"").append(escapeXml(sanitizeSheetName(sheets.get(i).name)))
                    .append("\" sheetId=\"").append(i + 1)
                    .append("\" r:id=\"rId").append(i + 1).append("\"/>");
        }
        sb.append("</sheets></workbook>");
        return sb.toString();
    }

    private static String buildWorkbookRelsXml(int sheetCount) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
        for (int i = 1; i <= sheetCount; i++) {
            sb.append("<Relationship Id=\"rId").append(i)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                    .append(i).append(".xml\"/>");
        }
        sb.append("<Relationship Id=\"rId").append(sheetCount + 1)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
                .append("</Relationships>");
        return sb.toString();
    }

    private static String buildStylesXml() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<fonts count=\"4\">"
                + "<font><sz val=\"11\"/><color rgb=\"FF18181B\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"13\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"11\"/><color rgb=\"FF059669\"/><name val=\"Calibri\"/></font>"
                + "</fonts>"
                + "<fills count=\"6\">"
                + "<fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF09090B\"/><bgColor indexed=\"64\"/></patternFill></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF27272A\"/><bgColor indexed=\"64\"/></patternFill></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFF4F4F5\"/><bgColor indexed=\"64\"/></patternFill></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFECFDF5\"/><bgColor indexed=\"64\"/></patternFill></fill>"
                + "</fills>"
                + "<borders count=\"2\">"
                + "<border><left/><right/><top/><bottom/><diagonal/></border>"
                + "<border>"
                + "<left style=\"thin\"><color rgb=\"FFE4E4E7\"/></left>"
                + "<right style=\"thin\"><color rgb=\"FFE4E4E7\"/></right>"
                + "<top style=\"thin\"><color rgb=\"FFE4E4E7\"/></top>"
                + "<bottom style=\"thin\"><color rgb=\"FFE4E4E7\"/></bottom>"
                + "<diagonal/>"
                + "</border>"
                + "</borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"5\">"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\"/>"
                + "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\"/>"
                + "<xf numFmtId=\"0\" fontId=\"2\" fillId=\"3\" borderId=\"1\" xfId=\"0\"/>"
                + "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"4\" borderId=\"1\" xfId=\"0\"/>"
                + "<xf numFmtId=\"0\" fontId=\"3\" fillId=\"5\" borderId=\"1\" xfId=\"0\"/>"
                + "</cellXfs>"
                + "</styleSheet>";
    }

    private static String buildWorksheetXml(ExcelSheet sheet) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");

        if (sheet.columnWidths != null && sheet.columnWidths.length > 0) {
            sb.append("<cols>");
            for (int i = 0; i < sheet.columnWidths.length; i++) {
                sb.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1)
                        .append("\" width=\"").append(String.format(Locale.US, "%.1f", sheet.columnWidths[i]))
                        .append("\" customWidth=\"1\"/>");
            }
            sb.append("</cols>");
        }

        sb.append("<sheetData>");
        for (int r = 0; r < sheet.rows.size(); r++) {
            ExcelRow row = sheet.rows.get(r);
            int rowNum = r + 1;
            sb.append("<row r=\"").append(rowNum).append("\">");
            for (int c = 0; c < row.cells.size(); c++) {
                ExcelCell cell = row.cells.get(c);
                String ref = columnRef(c) + rowNum;
                if (cell.isNumeric) {
                    sb.append("<c r=\"").append(ref).append("\" s=\"").append(row.styleIndex)
                            .append("\"><v>").append(formatExcelNumber(cell.numValue)).append("</v></c>");
                } else {
                    sb.append("<c r=\"").append(ref).append("\" s=\"").append(row.styleIndex)
                            .append("\" t=\"inlineStr\"><is><t>")
                            .append(escapeXml(cell.strValue)).append("</t></is></c>");
                }
            }
            sb.append("</row>");
        }
        sb.append("</sheetData></worksheet>");
        return sb.toString();
    }

    private static String columnRef(int zeroBasedCol) {
        StringBuilder sb = new StringBuilder();
        int col = zeroBasedCol;
        while (col >= 0) {
            sb.insert(0, (char) ('A' + (col % 26)));
            col = (col / 26) - 1;
        }
        return sb.toString();
    }

    private static String sanitizeSheetName(String raw) {
        String clean = raw == null ? "Sheet" : raw.replaceAll("[:\\\\/?*\\[\\]]", " ").trim();
        if (clean.isEmpty()) clean = "Sheet";
        return clean.length() > 31 ? clean.substring(0, 31) : clean;
    }

    private static String formatExcelNumber(double val) {
        if (!Double.isFinite(val)) return "0";
        if (Math.abs(val - Math.rint(val)) < 1e-6) {
            return String.valueOf(Math.round(val));
        }
        return String.format(Locale.US, "%.2f", val);
    }

    private static String escapeXml(String input) {
        if (input == null) return "";
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            switch (ch) {
                case '&':
                    sb.append("&amp;");
                    break;
                case '<':
                    sb.append("&lt;");
                    break;
                case '>':
                    sb.append("&gt;");
                    break;
                case '"':
                    sb.append("&quot;");
                    break;
                case '\'':
                    sb.append("&apos;");
                    break;
                default:
                    if (ch >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') {
                        sb.append(ch);
                    }
                    break;
            }
        }
        return sb.toString();
    }

    private static String formatMealTypeLabel(String raw, boolean english) {
        if (raw == null) return english ? "Lunch" : "Comida";
        switch (raw.toUpperCase(Locale.US)) {
            case "DESAYUNO":
                return english ? "Breakfast" : "Desayuno";
            case "COMIDA":
                return english ? "Lunch" : "Comida";
            case "CENA":
                return english ? "Dinner" : "Cena";
            case "SNACK":
                return "Snack";
            default:
                return raw;
        }
    }

    private static double convertWeight(double kg, String unit) {
        return "lb".equalsIgnoreCase(unit) ? kg * 2.2046226218 : kg;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static double pct(double consumed, double goal) {
        return goal > 0 ? Math.round((consumed * 1000.0) / goal) / 10.0 : 0.0;
    }

    static final class ExcelSheet {
        final String name;
        final double[] columnWidths;
        final List<ExcelRow> rows = new ArrayList<>();

        ExcelSheet(String name, double[] columnWidths) {
            this.name = name;
            this.columnWidths = columnWidths;
        }

        void addBannerRow(List<String> values) {
            List<ExcelCell> cells = new ArrayList<>();
            for (String v : values) cells.add(ExcelCell.str(v));
            rows.add(new ExcelRow(cells, 1));
        }

        void addHeaderRow(List<String> values) {
            List<ExcelCell> cells = new ArrayList<>();
            for (String v : values) cells.add(ExcelCell.str(v));
            rows.add(new ExcelRow(cells, 2));
        }

        void addRow(List<ExcelCell> cells, int styleIndex) {
            rows.add(new ExcelRow(cells, styleIndex));
        }

        void addEmptyRow() {
            rows.add(new ExcelRow(Collections.emptyList(), 0));
        }
    }

    static final class ExcelRow {
        final List<ExcelCell> cells;
        final int styleIndex;

        ExcelRow(List<ExcelCell> cells, int styleIndex) {
            this.cells = cells;
            this.styleIndex = styleIndex;
        }
    }

    static final class ExcelCell {
        final boolean isNumeric;
        final String strValue;
        final double numValue;

        private ExcelCell(boolean isNumeric, String strValue, double numValue) {
            this.isNumeric = isNumeric;
            this.strValue = strValue;
            this.numValue = numValue;
        }

        static ExcelCell str(String value) {
            return new ExcelCell(false, value == null ? "" : value, 0.0);
        }

        static ExcelCell num(double value) {
            return new ExcelCell(true, "", value);
        }
    }

    private static String formatRoutineExercisesSummary(RoutineEntity r) {
        List<RoutineExerciseConfig> configs = RoutineExerciseConfig.fromEntity(
                r.exerciseNames, r.exerciseConfigsJson);
        if (configs.isEmpty()) {
            return r.exerciseNames == null || r.exerciseNames.isEmpty() ? "-" : r.exerciseNames;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < configs.size(); i++) {
            RoutineExerciseConfig c = configs.get(i);
            if (i > 0) sb.append(", ");
            sb.append(i + 1).append(". ").append(c.name)
                    .append(" (");
            if (c.targetWeightKg > 0.0) {
                sb.append(String.format(Locale.US, "%.1f kg · ", c.targetWeightKg));
            }
            sb.append(c.targetSets).append("x").append(c.targetReps)
                    .append(" · ").append(c.getFormattedRestMmSs()).append(")");
        }
        return sb.toString();
    }
}
