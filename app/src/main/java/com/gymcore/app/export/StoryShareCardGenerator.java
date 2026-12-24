package com.gymcore.app.export;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.gymcore.app.R;
import com.gymcore.app.utils.ThemePreferences;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Generates a crisp 1080x1920 vertical PNG summary card using Gym Core's exact
 * active light/dark theme colors, ready to share to Stories or messaging apps via FileProvider.
 */
public final class StoryShareCardGenerator {

    public static final int CARD_WIDTH = 1080;
    public static final int CARD_HEIGHT = 1920;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public interface Callback {
        void onComplete(@Nullable Throwable error);
    }

    private StoryShareCardGenerator() {
    }

    public static void generateAndShareAsync(@NonNull Context context,
                                             @NonNull String title,
                                             @NonNull String dateLabel,
                                             int sessionsCount,
                                             double totalVolumeDisplay,
                                             @NonNull String unitLabel,
                                             @Nullable String topPrExercise,
                                             @Nullable String topPrValue,
                                             @Nullable Callback callback) {
        generateAndShareAsync(context, title, dateLabel, sessionsCount, totalVolumeDisplay,
                unitLabel, topPrExercise, topPrValue,
                ThemePreferences.isDarkActive(context), callback);
    }

    public static void generateAndShareAsync(@NonNull Context context,
                                             @NonNull String title,
                                             @NonNull String dateLabel,
                                             int sessionsCount,
                                             double totalVolumeDisplay,
                                             @NonNull String unitLabel,
                                             @Nullable String topPrExercise,
                                             @Nullable String topPrValue,
                                             boolean isDarkTheme,
                                             @Nullable Callback callback) {
        final Context appCtx = context.getApplicationContext();
        final int bgColor = isDarkTheme ? 0xFF09090B : 0xFFFFFFFF;
        final int cardColor = isDarkTheme ? 0xFF121216 : 0xFFF2F2F7;
        final int borderColor = isDarkTheme ? 0xFF262632 : 0xFFE2E2EC;
        final int textPrimary = isDarkTheme ? 0xFFFFFFFF : 0xFF09090B;
        final int textSecondary = isDarkTheme ? 0xFFD4D4DD : 0xFF3F3F46;
        final int accentWorkout = isDarkTheme ? 0xFF00B4FF : 0xFF0070F3;
        final int accentAnalytics = isDarkTheme ? 0xFFB55CFF : 0xFF7C2AE8;
        final int accentPro = isDarkTheme ? 0xFFFFD600 : 0xFFE6A800;
        final String appName = context.getString(R.string.app_name);
        final String sessionsLabel = context.getString(R.string.story_card_sessions_label);
        final String volumeLabel = context.getString(R.string.story_card_volume_label);
        final String prBadgeLabel = context.getString(R.string.story_card_pr_badge);
        final String shareChooserTitle = context.getString(R.string.story_card_share_chooser);

        EXECUTOR.execute(() -> {
            try {
                File outDir = new File(appCtx.getCacheDir(), "exports");
                if (!outDir.exists() && !outDir.mkdirs()) {
                    throw new IOException("Cannot create exports cache directory");
                }
                File outFile = new File(outDir, "GymCore_Story_" + System.currentTimeMillis() + ".png");

                Bitmap bitmap = renderBitmap(
                        appName, title, dateLabel,
                        sessionsLabel, String.valueOf(sessionsCount),
                        volumeLabel, String.format(Locale.US, "%.0f %s", totalVolumeDisplay, unitLabel),
                        prBadgeLabel, topPrExercise, topPrValue,
                        bgColor, cardColor, borderColor, textPrimary, textSecondary,
                        accentWorkout, accentAnalytics, accentPro
                );

                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
                    fos.flush();
                } finally {
                    bitmap.recycle();
                }

                Uri uri = FileProvider.getUriForFile(
                        appCtx, appCtx.getPackageName() + ".fileprovider", outFile);
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("image/png");
                share.putExtra(Intent.EXTRA_STREAM, uri);
                share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);

                MAIN.post(() -> {
                    Intent chooser = Intent.createChooser(share, shareChooserTitle);
                    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(chooser);
                    if (callback != null) callback.onComplete(null);
                });
            } catch (Exception e) {
                MAIN.post(() -> {
                    if (callback != null) callback.onComplete(e);
                });
            }
        });
    }

    @NonNull
    public static Bitmap renderBitmap(@NonNull String appName,
                                      @NonNull String title,
                                      @NonNull String dateLabel,
                                      @NonNull String sessionsLabel,
                                      @NonNull String sessionsValue,
                                      @NonNull String volumeLabel,
                                      @NonNull String volumeValue,
                                      @NonNull String prBadgeLabel,
                                      @Nullable String topPrExercise,
                                      @Nullable String topPrValue,
                                      int bgColor,
                                      int cardColor,
                                      int borderColor,
                                      int textPrimary,
                                      int textSecondary,
                                      int accentWorkout,
                                      int accentAnalytics,
                                      int accentPro) {
        Bitmap bmp = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(bgColor);

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(3f);
        stroke.setColor(borderColor);

        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setFontFeatureSettings("tnum");

        // Brand header top
        drawVectorDumbbell(c, 96f, 150f, 64f, accentWorkout);
        text.setColor(textPrimary);
        text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        text.setTextSize(46f);
        c.drawText(appName, 184f, 198f, text);

        text.setColor(textSecondary);
        text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        text.setTextSize(32f);
        c.drawText(dateLabel, 96f, 266f, text);

        // Hero title
        text.setColor(textPrimary);
        text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        text.setTextSize(68f);
        c.drawText(title, 96f, 430f, text);

        // Main metrics card (20dp scaled style)
        RectF mainCard = new RectF(84f, 520f, CARD_WIDTH - 84f, 1080f);
        fill.setColor(cardColor);
        c.drawRoundRect(mainCard, 48f, 48f, fill);
        c.drawRoundRect(mainCard, 48f, 48f, stroke);

        // Metric 1: Sessions
        text.setColor(textSecondary);
        text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        text.setTextSize(34f);
        c.drawText(sessionsLabel, 148f, 636f, text);

        text.setColor(accentWorkout);
        text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        text.setTextSize(108f);
        c.drawText(sessionsValue, 148f, 760f, text);

        // Divider
        fill.setColor(borderColor);
        c.drawRect(148f, 820f, CARD_WIDTH - 148f, 823f, fill);

        // Metric 2: Volume
        text.setColor(textSecondary);
        text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        text.setTextSize(34f);
        c.drawText(volumeLabel, 148f, 900f, text);

        text.setColor(accentAnalytics);
        text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        text.setTextSize(92f);
        c.drawText(volumeValue, 148f, 1012f, text);

        // Optional PR highlight card
        if (topPrExercise != null && !topPrExercise.trim().isEmpty()
                && topPrValue != null && !topPrValue.trim().isEmpty()) {
            RectF prCard = new RectF(84f, 1140f, CARD_WIDTH - 84f, 1440f);
            fill.setColor(cardColor);
            c.drawRoundRect(prCard, 48f, 48f, fill);
            c.drawRoundRect(prCard, 48f, 48f, stroke);

            fill.setColor(accentPro);
            c.drawRoundRect(new RectF(84f, 1140f, 104f, 1440f), 12f, 12f, fill);

            text.setColor(accentPro);
            text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            text.setTextSize(30f);
            c.drawText(prBadgeLabel, 148f, 1230f, text);

            text.setColor(textPrimary);
            text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            text.setTextSize(42f);
            String cleanName = topPrExercise.trim();
            if (cleanName.length() > 30) cleanName = cleanName.substring(0, 29) + "…";
            c.drawText(cleanName, 148f, 1304f, text);

            text.setColor(accentPro);
            text.setTextSize(56f);
            c.drawText(topPrValue.trim(), 148f, 1384f, text);
        }

        // Clean footer watermark
        text.setColor(textSecondary);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        text.setTextSize(28f);
        c.drawText(appName + "  ·  Offline-First", CARD_WIDTH / 2f, CARD_HEIGHT - 120f, text);
        return bmp;
    }

    private static void drawVectorDumbbell(Canvas c, float x, float y, float size, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        float cy = y + size * 0.5f;
        c.drawRoundRect(new RectF(x + size * 0.24f, cy - size * 0.08f,
                x + size * 0.76f, cy + size * 0.08f), 6f, 6f, p);
        c.drawRoundRect(new RectF(x + size * 0.05f, cy - size * 0.34f,
                x + size * 0.19f, cy + size * 0.34f), 8f, 8f, p);
        c.drawRoundRect(new RectF(x + size * 0.81f, cy - size * 0.34f,
                x + size * 0.95f, cy + size * 0.34f), 8f, 8f, p);
        c.drawRoundRect(new RectF(x + size * 0.21f, cy - size * 0.24f,
                x + size * 0.31f, cy + size * 0.24f), 6f, 6f, p);
        c.drawRoundRect(new RectF(x + size * 0.69f, cy - size * 0.24f,
                x + size * 0.79f, cy + size * 0.24f), 6f, 6f, p);
    }
}
