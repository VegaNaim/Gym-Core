package com.gymcore.app.ui.view;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.gymcore.app.R;
import com.gymcore.app.models.MuscleGroup;
import com.gymcore.app.utils.UiHelper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Hardware-accelerated organic anatomical vector map (Front &amp; Back athletic silhouettes)
 * built with smooth cubic Bézier curves ({@link Path#cubicTo}), subtle volumetric shading,
 * and heat coloring proportional to effective working sets across all 15 {@link MuscleGroup}s.
 */
public class BodyMuscleMapView extends View {

    public interface OnMuscleSelectedListener {
        void onMuscleSelected(@NonNull MuscleGroup muscleGroup);
    }

    private static final float SCENE_WIDTH = 380f;
    private static final float SCENE_HEIGHT = 292f;
    private static final float FRONT_CX = 98f;
    private static final float BACK_CX = 282f;
    private static final String ASSET_FRONT_MAP = "exercises_media/muscle_map_front.webp";
    private static final String ASSET_BACK_MAP = "exercises_media/muscle_map_back.webp";

    private static final class MuscleZone {
        final MuscleGroup group;
        final boolean isFront;
        final Path basePath;
        final Path transformedPath = new Path();
        final Region hitRegion = new Region();
        final float baseCenterX;
        final float baseCenterY;

        MuscleZone(@NonNull MuscleGroup group, boolean isFront,
                   @NonNull Path basePath, float cx, float cy) {
            this.group = group;
            this.isFront = isFront;
            this.basePath = basePath;
            this.baseCenterX = cx;
            this.baseCenterY = cy;
        }
    }

    private final List<MuscleZone> zones = new ArrayList<>();
    private final List<Path> frontSilhouetteBasePaths = new ArrayList<>();
    private final List<Path> frontSilhouetteTransformedPaths = new ArrayList<>();
    private final List<Path> backSilhouetteBasePaths = new ArrayList<>();
    private final List<Path> backSilhouetteTransformedPaths = new ArrayList<>();
    private final List<Path> detailBaseLines = new ArrayList<>();
    private final List<Path> detailTransformedLines = new ArrayList<>();

    @Nullable
    private Bitmap frontBaseBitmap;
    @Nullable
    private Bitmap backBaseBitmap;
    private boolean baseBitmapsChecked = false;
    private final RectF frontImageBounds = new RectF();
    private final RectF backImageBounds = new RectF();
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    private final Map<MuscleGroup, Double> effectiveSets = new EnumMap<>(MuscleGroup.class);
    private double maxEffectiveSets = 0.0;
    @Nullable
    private MuscleGroup selectedMuscle = null;
    @Nullable
    private OnMuscleSelectedListener listener;

    private final Matrix sceneMatrix = new Matrix();
    private final RectF sceneBounds = new RectF();
    private final float[] tempPoint = new float[2];

    private final Paint silhouetteFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint silhouetteStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zoneFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zoneHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zoneStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectedStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint detailLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint swatchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int colorSurfaceElevated;
    private int colorBorderSubtle;
    private int colorTextPrimary;
    private int colorTextMuted;
    private int colorAccentHeat;
    private int colorAccentHigh;

    private float animProgress = 1f;
    @Nullable
    private ValueAnimator heatAnimator;
    private float touchDownX;
    private float touchDownY;

    public BodyMuscleMapView(Context context) {
        super(context);
        init(context);
    }

    public BodyMuscleMapView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public BodyMuscleMapView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(@NonNull Context context) {
        colorSurfaceElevated = ContextCompat.getColor(context, R.color.surface_elevated);
        colorBorderSubtle = ContextCompat.getColor(context, R.color.border_subtle);
        colorTextPrimary = ContextCompat.getColor(context, R.color.text_primary);
        colorTextMuted = ContextCompat.getColor(context, R.color.text_muted);
        colorAccentHeat = ContextCompat.getColor(context, R.color.accent_analytics);
        colorAccentHigh = ContextCompat.getColor(context, R.color.accent_nutrition);

        silhouetteFillPaint.setStyle(Paint.Style.FILL);
        silhouetteFillPaint.setColor(ColorUtils.blendARGB(colorSurfaceElevated, colorBorderSubtle, 0.30f));

        silhouetteStrokePaint.setStyle(Paint.Style.STROKE);
        silhouetteStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        silhouetteStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        silhouetteStrokePaint.setColor(ColorUtils.blendARGB(colorBorderSubtle, colorTextMuted, 0.72f));

        zoneFillPaint.setStyle(Paint.Style.FILL);

        zoneHighlightPaint.setStyle(Paint.Style.FILL);

        zoneStrokePaint.setStyle(Paint.Style.STROKE);
        zoneStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        zoneStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        zoneStrokePaint.setColor(ColorUtils.setAlphaComponent(colorTextMuted, 105));

        selectedStrokePaint.setStyle(Paint.Style.STROKE);
        selectedStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        selectedStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        selectedStrokePaint.setColor(colorTextPrimary);

        detailLinePaint.setStyle(Paint.Style.STROKE);
        detailLinePaint.setStrokeCap(Paint.Cap.ROUND);
        detailLinePaint.setColor(ColorUtils.setAlphaComponent(colorTextPrimary, 42));

        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setColor(colorTextMuted);
        labelPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        legendPaint.setTextAlign(Paint.Align.LEFT);
        legendPaint.setColor(colorTextMuted);

        swatchPaint.setStyle(Paint.Style.FILL);

        buildGeometry();
        loadOptionalBaseBitmaps(context);
        setClickable(true);
    }

    private void loadOptionalBaseBitmaps(@NonNull Context context) {
        if (baseBitmapsChecked) {
            return;
        }
        baseBitmapsChecked = true;
        frontBaseBitmap = tryDecodeAssetBitmap(context, ASSET_FRONT_MAP);
        backBaseBitmap = tryDecodeAssetBitmap(context, ASSET_BACK_MAP);
    }

    @Nullable
    private static Bitmap tryDecodeAssetBitmap(@NonNull Context context, @NonNull String assetPath) {
        try (InputStream is = context.getAssets().open(assetPath)) {
            return BitmapFactory.decodeStream(is);
        } catch (IOException | SecurityException ignored) {
            return null;
        }
    }

    public void setOnMuscleSelectedListener(@Nullable OnMuscleSelectedListener listener) {
        this.listener = listener;
    }

    public void setSelectedMuscle(@Nullable MuscleGroup muscle) {
        if (this.selectedMuscle != muscle) {
            this.selectedMuscle = muscle;
            invalidate();
        }
    }

    public void setMuscleVolumes(@Nullable Map<MuscleGroup, Double> volumes, double maxSets) {
        effectiveSets.clear();
        if (volumes != null) {
            effectiveSets.putAll(volumes);
        }
        this.maxEffectiveSets = Math.max(0.0, maxSets);
        startDiscreteReveal();
    }

    private void startDiscreteReveal() {
        if (heatAnimator != null) {
            heatAnimator.cancel();
        }
        heatAnimator = ValueAnimator.ofFloat(0.25f, 1f);
        heatAnimator.setDuration(300L);
        heatAnimator.setInterpolator(new DecelerateInterpolator());
        heatAnimator.addUpdateListener(anim -> {
            animProgress = (float) anim.getAnimatedValue();
            invalidate();
        });
        heatAnimator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (heatAnimator != null) {
            heatAnimator.cancel();
            heatAnimator = null;
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildMatrix(w, h);
    }

    private void rebuildMatrix(int w, int h) {
        if (w <= 0 || h <= 0) {
            return;
        }
        float padX = w * 0.02f;
        float padY = h * 0.02f;
        float availW = Math.max(1f, w - 2f * padX);
        float availH = Math.max(1f, h - 2f * padY);
        float scale = Math.min(availW / SCENE_WIDTH, availH / SCENE_HEIGHT);
        float dx = (w - (SCENE_WIDTH * scale)) / 2f;
        float dy = (h - (SCENE_HEIGHT * scale)) / 2f;

        sceneMatrix.reset();
        sceneMatrix.postScale(scale, scale);
        sceneMatrix.postTranslate(dx, dy);
        sceneBounds.set(dx, dy, dx + SCENE_WIDTH * scale, dy + SCENE_HEIGHT * scale);

        int topTone = ColorUtils.blendARGB(colorSurfaceElevated, colorBorderSubtle, 0.16f);
        int bottomTone = ColorUtils.blendARGB(colorSurfaceElevated, colorBorderSubtle, 0.44f);
        silhouetteFillPaint.setShader(new LinearGradient(
                0f, sceneBounds.top, 0f, sceneBounds.bottom,
                topTone, bottomTone, Shader.TileMode.CLAMP));

        zoneHighlightPaint.setShader(new LinearGradient(
                0f, sceneBounds.top, 0f, sceneBounds.bottom,
                ColorUtils.setAlphaComponent(0xFFFFFFFF, 26),
                ColorUtils.setAlphaComponent(0xFF000000, 18),
                Shader.TileMode.CLAMP));

        silhouetteStrokePaint.setStrokeWidth(Math.max(1.1f, 1.3f * scale));
        zoneStrokePaint.setStrokeWidth(Math.max(0.85f, 0.9f * scale));
        selectedStrokePaint.setStrokeWidth(Math.max(2.0f, 2.2f * scale));
        detailLinePaint.setStrokeWidth(Math.max(0.8f, 0.85f * scale));
        labelPaint.setTextSize(10.5f * scale);
        legendPaint.setTextSize(9.5f * scale);

        Region clip = new Region(0, 0, w, h);
        frontImageBounds.set(FRONT_CX - 56f, 22f, FRONT_CX + 56f, 260f);
        sceneMatrix.mapRect(frontImageBounds);
        backImageBounds.set(BACK_CX - 56f, 22f, BACK_CX + 56f, 260f);
        sceneMatrix.mapRect(backImageBounds);

        frontSilhouetteTransformedPaths.clear();
        for (Path base : frontSilhouetteBasePaths) {
            Path p = new Path();
            base.transform(sceneMatrix, p);
            frontSilhouetteTransformedPaths.add(p);
        }
        backSilhouetteTransformedPaths.clear();
        for (Path base : backSilhouetteBasePaths) {
            Path p = new Path();
            base.transform(sceneMatrix, p);
            backSilhouetteTransformedPaths.add(p);
        }
        detailTransformedLines.clear();
        for (Path base : detailBaseLines) {
            Path p = new Path();
            base.transform(sceneMatrix, p);
            detailTransformedLines.add(p);
        }
        for (MuscleZone zone : zones) {
            zone.basePath.transform(sceneMatrix, zone.transformedPath);
            zone.hitRegion.setPath(zone.transformedPath, clip);
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() == 0 || getHeight() == 0) {
            return;
        }

        drawSceneText(canvas, getContext().getString(R.string.muscle_map_front), FRONT_CX, 16f, labelPaint);
        drawSceneText(canvas, getContext().getString(R.string.muscle_map_back), BACK_CX, 16f, labelPaint);

        if (frontBaseBitmap != null && !frontBaseBitmap.isRecycled()) {
            canvas.drawBitmap(frontBaseBitmap, null, frontImageBounds, bitmapPaint);
        } else {
            for (Path p : frontSilhouetteTransformedPaths) {
                canvas.drawPath(p, silhouetteFillPaint);
                canvas.drawPath(p, silhouetteStrokePaint);
            }
        }

        if (backBaseBitmap != null && !backBaseBitmap.isRecycled()) {
            canvas.drawBitmap(backBaseBitmap, null, backImageBounds, bitmapPaint);
        } else {
            for (Path p : backSilhouetteTransformedPaths) {
                canvas.drawPath(p, silhouetteFillPaint);
                canvas.drawPath(p, silhouetteStrokePaint);
            }
        }

        for (MuscleZone zone : zones) {
            double sets = getEffectiveSets(zone.group);
            boolean hasBaseBitmap = zone.isFront
                    ? (frontBaseBitmap != null && !frontBaseBitmap.isRecycled())
                    : (backBaseBitmap != null && !backBaseBitmap.isRecycled());
            int fillColor = computeFillColor(sets);
            if (hasBaseBitmap) {
                fillColor = sets > 0.0
                        ? ColorUtils.setAlphaComponent(fillColor, 175)
                        : ColorUtils.setAlphaComponent(fillColor, 28);
            }
            zoneFillPaint.setColor(fillColor);
            canvas.drawPath(zone.transformedPath, zoneFillPaint);
            if (sets > 0.0) {
                canvas.drawPath(zone.transformedPath, zoneHighlightPaint);
            }
            canvas.drawPath(zone.transformedPath, zoneStrokePaint);
        }

        for (Path line : detailTransformedLines) {
            canvas.drawPath(line, detailLinePaint);
        }

        if (selectedMuscle != null) {
            for (MuscleZone zone : zones) {
                if (zone.group == selectedMuscle) {
                    canvas.drawPath(zone.transformedPath, selectedStrokePaint);
                }
            }
        }

        drawIntensityLegend(canvas);
    }

    private void drawSceneText(@NonNull Canvas canvas, @NonNull String text,
                               float sceneX, float sceneY, @NonNull Paint paint) {
        tempPoint[0] = sceneX;
        tempPoint[1] = sceneY;
        sceneMatrix.mapPoints(tempPoint);
        canvas.drawText(text, tempPoint[0], tempPoint[1], paint);
    }

    private void drawIntensityLegend(@NonNull Canvas canvas) {
        float yTop = 272f;
        float boxSize = 9f;
        float startX = 64f;

        String lowLabel = getContext().getString(R.string.muscle_map_legend_low);
        String highLabel = getContext().getString(R.string.muscle_map_legend_high);

        legendPaint.setTextAlign(Paint.Align.RIGHT);
        drawSceneText(canvas, lowLabel, startX - 6f, yTop + 8f, legendPaint);

        float[] levels = {0f, 0.25f, 0.5f, 0.75f, 1f};
        float x = startX;
        RectF r = new RectF();
        for (float lvl : levels) {
            swatchPaint.setColor(colorForRatio(lvl));
            r.set(x, yTop, x + boxSize + 6f, yTop + boxSize);
            sceneMatrix.mapRect(r);
            float rad = r.height() * 0.35f;
            canvas.drawRoundRect(r, rad, rad, swatchPaint);
            canvas.drawRoundRect(r, rad, rad, zoneStrokePaint);
            x += boxSize + 10f;
        }

        legendPaint.setTextAlign(Paint.Align.LEFT);
        drawSceneText(canvas, highLabel, x + 2f, yTop + 8f, legendPaint);

        legendPaint.setTextAlign(Paint.Align.RIGHT);
        drawSceneText(canvas, getContext().getString(R.string.muscle_map_tap_hint),
                SCENE_WIDTH - 14f, yTop + 8f, legendPaint);
    }

    private double getEffectiveSets(@NonNull MuscleGroup group) {
        Double v = effectiveSets.get(group);
        return v == null ? 0.0 : Math.max(0.0, v);
    }

    private int computeFillColor(double sets) {
        if (sets <= 0.0 || maxEffectiveSets <= 0.0) {
            return colorForRatio(0f);
        }
        float ratio = (float) Math.min(1.0, Math.max(0.12, sets / maxEffectiveSets));
        return colorForRatio(ratio * animProgress);
    }

    private int colorForRatio(float ratio) {
        if (ratio <= 0.01f) {
            return ColorUtils.blendARGB(colorSurfaceElevated, colorBorderSubtle, 0.20f);
        }
        // 3-tier semantic scale: Low (indigo/slate) -> Secondary (amber) -> Primary (emerald)
        int lowTier = colorAccentHeat;       // Vivid purple for low volume
        int secondaryTier = ContextCompat.getColor(getContext(), R.color.accent_secondary_orange); // Vivid neon orange for secondary/medium volume
        int primaryTier = colorAccentHigh;   // Vivid neon green for primary/high volume
        if (ratio < 0.30f) {
            float t = ratio / 0.30f;
            int softLow = ColorUtils.blendARGB(colorSurfaceElevated, lowTier, 0.32f);
            int fullLow = ColorUtils.blendARGB(colorSurfaceElevated, lowTier, 0.72f);
            return ColorUtils.blendARGB(softLow, fullLow, t);
        } else if (ratio < 0.65f) {
            float t = (ratio - 0.30f) / 0.35f;
            int softAmber = ColorUtils.blendARGB(colorSurfaceElevated, secondaryTier, 0.58f);
            int fullAmber = ColorUtils.blendARGB(colorSurfaceElevated, secondaryTier, 0.90f);
            return ColorUtils.blendARGB(softAmber, fullAmber, t);
        } else {
            float t = (ratio - 0.65f) / 0.35f;
            int softEmerald = ColorUtils.blendARGB(colorSurfaceElevated, primaryTier, 0.72f);
            return ColorUtils.blendARGB(softEmerald, primaryTier, t);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touchDownX = event.getX();
            touchDownY = event.getY();
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            float dx = event.getX() - touchDownX;
            float dy = event.getY() - touchDownY;
            float slop = 18f * getResources().getDisplayMetrics().density;
            if ((dx * dx + dy * dy) <= (slop * slop)) {
                MuscleGroup hit = findMuscleAt(event.getX(), event.getY());
                if (hit != null) {
                    UiHelper.vibrateClick(getContext());
                    selectedMuscle = hit;
                    invalidate();
                    performClick();
                    if (listener != null) {
                        listener.onMuscleSelected(hit);
                    }
                    return true;
                }
            }
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Nullable
    private MuscleGroup findMuscleAt(float x, float y) {
        int ix = Math.round(x);
        int iy = Math.round(y);
        for (int i = zones.size() - 1; i >= 0; i--) {
            MuscleZone zone = zones.get(i);
            if (zone.hitRegion.contains(ix, iy)) {
                return zone.group;
            }
        }
        float maxDistPx = 22f * getResources().getDisplayMetrics().density;
        float bestDistSq = maxDistPx * maxDistPx;
        MuscleGroup best = null;
        for (MuscleZone zone : zones) {
            tempPoint[0] = zone.baseCenterX;
            tempPoint[1] = zone.baseCenterY;
            sceneMatrix.mapPoints(tempPoint);
            float dx = x - tempPoint[0];
            float dy = y - tempPoint[1];
            float dSq = dx * dx + dy * dy;
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = zone.group;
            }
        }
        return best;
    }

    private void buildGeometry() {
        zones.clear();
        frontSilhouetteBasePaths.clear();
        backSilhouetteBasePaths.clear();
        detailBaseLines.clear();

        addOrganicSilhouette(FRONT_CX, true);
        addOrganicSilhouette(BACK_CX, false);

        buildFrontZones(FRONT_CX);
        buildBackZones(BACK_CX);
    }

    private void addOrganicSilhouette(float cx, boolean isFront) {
        List<Path> target = isFront ? frontSilhouetteBasePaths : backSilhouetteBasePaths;

        Path head = new Path();
        head.moveTo(cx, 23.5f);
        head.cubicTo(cx + 9.5f, 23.5f, cx + 11.5f, 31.5f, cx + 10.6f, 38.8f);
        head.cubicTo(cx + 9.8f, 46.2f, cx + 5.6f, 51.2f, cx, 51.8f);
        head.cubicTo(cx - 5.6f, 51.2f, cx - 9.8f, 46.2f, cx - 10.6f, 38.8f);
        head.cubicTo(cx - 11.5f, 31.5f, cx - 9.5f, 23.5f, cx, 23.5f);
        head.close();
        target.add(head);

        // Unified athletic body silhouette (neck -> traps -> delts -> arms -> waist -> hips -> legs)
        Path body = new Path();
        body.moveTo(cx - 5.8f, 50f);
        body.cubicTo(cx - 6.8f, 56.5f, cx - 14f, 58.5f, cx - 25.5f, 63f);
        body.cubicTo(cx - 35f, 66f, cx - 40.5f, 73f, cx - 41f, 84f);
        body.cubicTo(cx - 42.5f, 96f, cx - 44f, 108f, cx - 46f, 118f);
        body.cubicTo(cx - 49.5f, 127f, cx - 50.5f, 137f, cx - 48f, 144f);
        body.cubicTo(cx - 53.5f, 146f, cx - 55f, 155f, cx - 52.5f, 161f);
        body.cubicTo(cx - 49.5f, 163.5f, cx - 45f, 161f, cx - 43.5f, 154f);
        body.cubicTo(cx - 42f, 145f, cx - 39f, 131f, cx - 35.5f, 116f);
        body.cubicTo(cx - 33f, 106f, cx - 30.5f, 95f, cx - 27f, 88f);
        body.cubicTo(cx - 24f, 98f, cx - 20f, 115f, cx - 18.5f, 131f);
        body.cubicTo(cx - 22f, 142f, cx - 25f, 156f, cx - 24.5f, 172f);
        body.cubicTo(cx - 23.5f, 184f, cx - 20f, 194f, cx - 18.5f, 202f);
        body.cubicTo(cx - 20.5f, 212f, cx - 19.5f, 226f, cx - 16f, 240f);
        body.cubicTo(cx - 21f, 249f, cx - 21.5f, 257f, cx - 16.5f, 258.5f);
        body.cubicTo(cx - 10.5f, 259.5f, cx - 6f, 256f, cx - 5.5f, 244f);
        body.cubicTo(cx - 5f, 226f, cx - 5f, 211f, cx - 5.8f, 198f);
        body.cubicTo(cx - 5f, 183f, cx - 3f, 168f, cx - 1.5f, 155f);
        body.cubicTo(cx - 0.5f, 153f, cx + 0.5f, 153f, cx + 1.5f, 155f);
        body.cubicTo(cx + 3f, 168f, cx + 5f, 183f, cx + 5.8f, 198f);
        body.cubicTo(cx + 5f, 211f, cx + 5f, 226f, cx + 5.5f, 244f);
        body.cubicTo(cx + 6f, 256f, cx + 10.5f, 259.5f, cx + 16.5f, 258.5f);
        body.cubicTo(cx + 21.5f, 257f, cx + 21f, 249f, cx + 16f, 240f);
        body.cubicTo(cx + 19.5f, 226f, cx + 20.5f, 212f, cx + 18.5f, 202f);
        body.cubicTo(cx + 20f, 194f, cx + 23.5f, 184f, cx + 24.5f, 172f);
        body.cubicTo(cx + 25f, 156f, cx + 22f, 142f, cx + 18.5f, 131f);
        body.cubicTo(cx + 20f, 115f, cx + 24f, 98f, cx + 27f, 88f);
        body.cubicTo(cx + 30.5f, 95f, cx + 33f, 106f, cx + 35.5f, 116f);
        body.cubicTo(cx + 39f, 131f, cx + 42f, 145f, cx + 43.5f, 154f);
        body.cubicTo(cx + 45f, 161f, cx + 49.5f, 163.5f, cx + 52.5f, 161f);
        body.cubicTo(cx + 55f, 155f, cx + 53.5f, 146f, cx + 48f, 144f);
        body.cubicTo(cx + 50.5f, 137f, cx + 49.5f, 127f, cx + 46f, 118f);
        body.cubicTo(cx + 44f, 108f, cx + 42.5f, 96f, cx + 41f, 84f);
        body.cubicTo(cx + 40.5f, 73f, cx + 35f, 66f, cx + 25.5f, 63f);
        body.cubicTo(cx + 14f, 58.5f, cx + 6.8f, 56.5f, cx + 5.8f, 50f);
        body.close();
        target.add(body);

        if (isFront) {
            Path clavicles = new Path();
            clavicles.moveTo(cx - 2f, 63f);
            clavicles.quadTo(cx - 12f, 61.5f, cx - 22f, 64.5f);
            clavicles.moveTo(cx + 2f, 63f);
            clavicles.quadTo(cx + 12f, 61.5f, cx + 22f, 64.5f);
            detailBaseLines.add(clavicles);
        }
    }

    private void buildFrontZones(float cx) {
        Path abs = new Path();
        abs.moveTo(cx - 14.5f, 92f);
        abs.cubicTo(cx - 7f, 94.5f, cx + 7f, 94.5f, cx + 14.5f, 92f);
        abs.cubicTo(cx + 18.5f, 106f, cx + 17.5f, 124f, cx + 14f, 139f);
        abs.cubicTo(cx + 9f, 146f, cx + 3f, 149.5f, cx, 150f);
        abs.cubicTo(cx - 3f, 149.5f, cx - 9f, 146f, cx - 14f, 139f);
        abs.cubicTo(cx - 17.5f, 124f, cx - 18.5f, 106f, cx - 14.5f, 92f);
        abs.close();
        zones.add(new MuscleZone(MuscleGroup.ABS_CORE, true, abs, cx, 118f));

        Path absLines = new Path();
        absLines.moveTo(cx, 95f);
        absLines.lineTo(cx, 144f);
        absLines.moveTo(cx - 9f, 104f);
        absLines.quadTo(cx, 106f, cx + 9f, 104f);
        absLines.moveTo(cx - 8.5f, 116f);
        absLines.quadTo(cx, 118f, cx + 8.5f, 116f);
        absLines.moveTo(cx - 7f, 128f);
        absLines.quadTo(cx, 130f, cx + 7f, 128f);
        detailBaseLines.add(absLines);

        for (int s : new int[]{-1, 1}) {
            Path pec = new Path();
            pec.moveTo(cx + s * 1.5f, 67f);
            pec.cubicTo(cx + s * 10f, 64.5f, cx + s * 20f, 66f, cx + s * 24f, 70f);
            pec.cubicTo(cx + s * 26.5f, 77f, cx + s * 25.5f, 86f, cx + s * 18.5f, 91f);
            pec.cubicTo(cx + s * 10f, 93.5f, cx + s * 3f, 92f, cx + s * 1.5f, 87f);
            pec.close();
            zones.add(new MuscleZone(MuscleGroup.CHEST, true, pec, cx + s * 13f, 79f));

            // Subtle internal fiber lines (pectorals, quads, delts)
            Path frontFibers = new Path();
            frontFibers.moveTo(cx + s * 4f, 73f);
            frontFibers.quadTo(cx + s * 14f, 71f, cx + s * 23f, 73f);
            frontFibers.moveTo(cx + s * 4f, 82f);
            frontFibers.quadTo(cx + s * 13f, 83f, cx + s * 21f, 79f);
            frontFibers.moveTo(cx + s * 16f, 152f);
            frontFibers.quadTo(cx + s * 18.5f, 169f, cx + s * 15f, 187f);
            frontFibers.moveTo(cx + s * 12f, 155f);
            frontFibers.quadTo(cx + s * 12.5f, 171f, cx + s * 10.5f, 186f);
            frontFibers.moveTo(cx + s * 26f, 69f);
            frontFibers.quadTo(cx + s * 29f, 75f, cx + s * 27f, 82f);
            detailBaseLines.add(frontFibers);

            Path frontDelt = new Path();
            frontDelt.moveTo(cx + s * 22f, 63f);
            frontDelt.cubicTo(cx + s * 29f, 63.5f, cx + s * 33f, 68f, cx + s * 33f, 76f);
            frontDelt.cubicTo(cx + s * 32.5f, 82f, cx + s * 27.5f, 86f, cx + s * 24.5f, 84f);
            frontDelt.cubicTo(cx + s * 23f, 76f, cx + s * 22f, 69f, cx + s * 22f, 63f);
            frontDelt.close();
            zones.add(new MuscleZone(MuscleGroup.FRONT_DELTS, true, frontDelt, cx + s * 27.5f, 74f));

            Path sideDelt = new Path();
            sideDelt.moveTo(cx + s * 31.5f, 65f);
            sideDelt.cubicTo(cx + s * 37.5f, 67f, cx + s * 40.5f, 74f, cx + s * 39.5f, 83f);
            sideDelt.cubicTo(cx + s * 38.5f, 87.5f, cx + s * 34f, 89f, cx + s * 32.5f, 86f);
            sideDelt.cubicTo(cx + s * 32.5f, 78f, cx + s * 32f, 71f, cx + s * 31.5f, 65f);
            sideDelt.close();
            zones.add(new MuscleZone(MuscleGroup.SIDE_DELTS, true, sideDelt, cx + s * 36f, 77f));

            Path bicep = new Path();
            bicep.moveTo(cx + s * 28f, 85f);
            bicep.cubicTo(cx + s * 35f, 85f, cx + s * 40f, 88f, cx + s * 41.5f, 96f);
            bicep.cubicTo(cx + s * 43f, 105f, cx + s * 42f, 112f, cx + s * 38f, 114.5f);
            bicep.cubicTo(cx + s * 34.5f, 114f, cx + s * 32f, 106f, cx + s * 29.5f, 96f);
            bicep.close();
            zones.add(new MuscleZone(MuscleGroup.BICEPS, true, bicep, cx + s * 36f, 100f));

            Path forearm = new Path();
            forearm.moveTo(cx + s * 36f, 114.5f);
            forearm.cubicTo(cx + s * 41f, 112.5f, cx + s * 46f, 115f, cx + s * 48.5f, 125f);
            forearm.cubicTo(cx + s * 50.5f, 134f, cx + s * 50f, 140f, cx + s * 47.5f, 143.5f);
            forearm.cubicTo(cx + s * 44.5f, 144f, cx + s * 42f, 139f, cx + s * 39f, 130f);
            forearm.cubicTo(cx + s * 37f, 123f, cx + s * 35.5f, 118f, cx + s * 36f, 114.5f);
            forearm.close();
            zones.add(new MuscleZone(MuscleGroup.FOREARMS, true, forearm, cx + s * 43.5f, 129f));

            Path quad = new Path();
            quad.moveTo(cx + s * 10.5f, 147f);
            quad.cubicTo(cx + s * 18f, 146f, cx + s * 23f, 149f, cx + s * 24.5f, 159f);
            quad.cubicTo(cx + s * 26f, 171f, cx + s * 23.5f, 183f, cx + s * 18.5f, 191f);
            quad.cubicTo(cx + s * 14f, 192.5f, cx + s * 8.5f, 191.5f, cx + s * 6.5f, 188f);
            quad.cubicTo(cx + s * 6f, 181f, cx + s * 8.5f, 172f, cx + s * 9.5f, 162f);
            quad.close();
            zones.add(new MuscleZone(MuscleGroup.QUADS, true, quad, cx + s * 16f, 169f));

            Path adductor = new Path();
            adductor.moveTo(cx + s * 1.5f, 151f);
            adductor.cubicTo(cx + s * 6.5f, 149f, cx + s * 10.5f, 149f, cx + s * 10.5f, 154f);
            adductor.cubicTo(cx + s * 10f, 166f, cx + s * 8.5f, 177f, cx + s * 6.2f, 184f);
            adductor.cubicTo(cx + s * 3.5f, 180f, cx + s * 2f, 168f, cx + s * 1.5f, 151f);
            adductor.close();
            zones.add(new MuscleZone(MuscleGroup.ADDUCTORS, true, adductor, cx + s * 6f, 165f));

            Path calf = new Path();
            calf.moveTo(cx + s * 6.5f, 203f);
            calf.cubicTo(cx + s * 11.5f, 202f, cx + s * 16f, 203f, cx + s * 17.5f, 208f);
            calf.cubicTo(cx + s * 19.5f, 216f, cx + s * 18.5f, 227f, cx + s * 15.5f, 239.5f);
            calf.cubicTo(cx + s * 12.5f, 240.5f, cx + s * 9f, 240.5f, cx + s * 7.5f, 239f);
            calf.cubicTo(cx + s * 5.5f, 226f, cx + s * 5f, 214f, cx + s * 6.5f, 203f);
            calf.close();
            zones.add(new MuscleZone(MuscleGroup.CALVES, true, calf, cx + s * 12f, 220f));
        }
    }

    private void buildBackZones(float cx) {
        Path upperBackLats = new Path();
        upperBackLats.moveTo(cx, 56f);
        upperBackLats.cubicTo(cx + 8f, 57f, cx + 16f, 61f, cx + 22f, 66f);
        upperBackLats.cubicTo(cx + 26.5f, 75f, cx + 27f, 88f, cx + 22f, 102f);
        upperBackLats.cubicTo(cx + 19f, 111f, cx + 14.5f, 116f, cx + 12.5f, 118f);
        upperBackLats.cubicTo(cx + 6f, 115f, cx + 2f, 113f, cx, 112.5f);
        upperBackLats.cubicTo(cx - 2f, 113f, cx - 6f, 115f, cx - 12.5f, 118f);
        upperBackLats.cubicTo(cx - 14.5f, 116f, cx - 19f, 111f, cx - 22f, 102f);
        upperBackLats.cubicTo(cx - 27f, 88f, cx - 26.5f, 75f, cx - 22f, 66f);
        upperBackLats.cubicTo(cx - 16f, 61f, cx - 8f, 57f, cx, 56f);
        upperBackLats.close();
        zones.add(new MuscleZone(MuscleGroup.UPPER_BACK_LATS, false, upperBackLats, cx, 86f));

        Path spine = new Path();
        spine.moveTo(cx, 60f);
        spine.lineTo(cx, 136f);
        spine.moveTo(cx - 14f, 73f);
        spine.quadTo(cx - 9f, 82f, cx - 11f, 92f);
        spine.moveTo(cx + 14f, 73f);
        spine.quadTo(cx + 9f, 82f, cx + 11f, 92f);
        // Subtle lat sweep & hamstring/calf fiber lines
        spine.moveTo(cx - 21f, 78f);
        spine.quadTo(cx - 14f, 94f, cx - 8f, 110f);
        spine.moveTo(cx + 21f, 78f);
        spine.quadTo(cx + 14f, 94f, cx + 8f, 110f);
        spine.moveTo(cx - 12f, 166f);
        spine.lineTo(cx - 13f, 189f);
        spine.moveTo(cx + 12f, 166f);
        spine.lineTo(cx + 13f, 189f);
        spine.moveTo(cx - 12f, 206f);
        spine.lineTo(cx - 12f, 229f);
        spine.moveTo(cx + 12f, 206f);
        spine.lineTo(cx + 12f, 229f);
        detailBaseLines.add(spine);

        Path lowerBack = new Path();
        lowerBack.moveTo(cx - 12.5f, 118f);
        lowerBack.cubicTo(cx - 6f, 114.5f, cx + 6f, 114.5f, cx + 12.5f, 118f);
        lowerBack.cubicTo(cx + 15.5f, 125f, cx + 16f, 132f, cx + 14f, 137f);
        lowerBack.cubicTo(cx + 6f, 139f, cx - 6f, 139f, cx - 14f, 137f);
        lowerBack.cubicTo(cx - 16f, 132f, cx - 15.5f, 125f, cx - 12.5f, 118f);
        lowerBack.close();
        zones.add(new MuscleZone(MuscleGroup.LOWER_BACK, false, lowerBack, cx, 127f));

        for (int s : new int[]{-1, 1}) {
            Path rearDelt = new Path();
            rearDelt.moveTo(cx + s * 21f, 64f);
            rearDelt.cubicTo(cx + s * 28f, 64f, cx + s * 32.5f, 68f, cx + s * 33f, 76f);
            rearDelt.cubicTo(cx + s * 32.5f, 82.5f, cx + s * 28f, 86f, cx + s * 24.5f, 84f);
            rearDelt.cubicTo(cx + s * 22.5f, 77f, cx + s * 21.5f, 70f, cx + s * 21f, 64f);
            rearDelt.close();
            zones.add(new MuscleZone(MuscleGroup.REAR_DELTS, false, rearDelt, cx + s * 27f, 74f));

            Path sideDelt = new Path();
            sideDelt.moveTo(cx + s * 31.5f, 65f);
            sideDelt.cubicTo(cx + s * 37.5f, 67f, cx + s * 40.5f, 74f, cx + s * 39.5f, 83f);
            sideDelt.cubicTo(cx + s * 38.5f, 87.5f, cx + s * 34f, 89f, cx + s * 32.5f, 86f);
            sideDelt.cubicTo(cx + s * 32.5f, 78f, cx + s * 32f, 71f, cx + s * 31.5f, 65f);
            sideDelt.close();
            zones.add(new MuscleZone(MuscleGroup.SIDE_DELTS, false, sideDelt, cx + s * 36f, 77f));

            Path tricep = new Path();
            tricep.moveTo(cx + s * 27f, 85f);
            tricep.cubicTo(cx + s * 34.5f, 84.5f, cx + s * 40f, 88f, cx + s * 41.5f, 96.5f);
            tricep.cubicTo(cx + s * 43f, 105f, cx + s * 41.5f, 112f, cx + s * 37.5f, 114.5f);
            tricep.cubicTo(cx + s * 34f, 113.5f, cx + s * 31f, 105f, cx + s * 28.5f, 95f);
            tricep.close();
            zones.add(new MuscleZone(MuscleGroup.TRICEPS, false, tricep, cx + s * 35.5f, 100f));

            Path forearm = new Path();
            forearm.moveTo(cx + s * 36f, 114.5f);
            forearm.cubicTo(cx + s * 41f, 112.5f, cx + s * 46f, 115f, cx + s * 48.5f, 125f);
            forearm.cubicTo(cx + s * 50.5f, 134f, cx + s * 50f, 140f, cx + s * 47.5f, 143.5f);
            forearm.cubicTo(cx + s * 44.5f, 144f, cx + s * 42f, 139f, cx + s * 39f, 130f);
            forearm.cubicTo(cx + s * 37f, 123f, cx + s * 35.5f, 118f, cx + s * 36f, 114.5f);
            forearm.close();
            zones.add(new MuscleZone(MuscleGroup.FOREARMS, false, forearm, cx + s * 43.5f, 129f));

            Path glute = new Path();
            glute.moveTo(cx + s * 1f, 138f);
            glute.cubicTo(cx + s * 8f, 136f, cx + s * 16f, 136.5f, cx + s * 20.5f, 141f);
            glute.cubicTo(cx + s * 24.5f, 148f, cx + s * 24.5f, 158f, cx + s * 20f, 163.5f);
            glute.cubicTo(cx + s * 13f, 166.5f, cx + s * 4.5f, 165f, cx + s * 1f, 158f);
            glute.close();
            zones.add(new MuscleZone(MuscleGroup.GLUTES, false, glute, cx + s * 12.5f, 151f));

            Path ham = new Path();
            ham.moveTo(cx + s * 4f, 163f);
            ham.cubicTo(cx + s * 11f, 164f, cx + s * 18f, 164f, cx + s * 21.5f, 163f);
            ham.cubicTo(cx + s * 23f, 174f, cx + s * 21f, 184f, cx + s * 18f, 192f);
            ham.cubicTo(cx + s * 13.5f, 193f, cx + s * 8.5f, 193f, cx + s * 6f, 191f);
            ham.cubicTo(cx + s * 4f, 182f, cx + s * 3.5f, 172f, cx + s * 4f, 163f);
            ham.close();
            zones.add(new MuscleZone(MuscleGroup.HAMSTRINGS, false, ham, cx + s * 13f, 178f));

            Path calf = new Path();
            calf.moveTo(cx + s * 6f, 202.5f);
            calf.cubicTo(cx + s * 10.5f, 200.5f, cx + s * 15f, 200.5f, cx + s * 18f, 204f);
            calf.cubicTo(cx + s * 21f, 212f, cx + s * 19.5f, 222f, cx + s * 15.5f, 239.5f);
            calf.cubicTo(cx + s * 12.5f, 240.5f, cx + s * 9.5f, 240.5f, cx + s * 7.5f, 239.5f);
            calf.cubicTo(cx + s * 4.5f, 223f, cx + s * 4f, 211f, cx + s * 6f, 202.5f);
            calf.close();
            zones.add(new MuscleZone(MuscleGroup.CALVES, false, calf, cx + s * 12f, 218f));
        }
    }
}
