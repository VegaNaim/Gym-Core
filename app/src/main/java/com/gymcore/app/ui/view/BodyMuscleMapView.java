package com.gymcore.app.ui.view;

import android.animation.ValueAnimator;
import android.content.Context;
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
import com.gymcore.app.util.BodyMapSilhouetteStore.BodySilhouette;
import com.gymcore.app.utils.UiHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Hardware-accelerated medical/fitness-grade anatomical vector map (Front &amp; Back)
 * with dedicated Male and Female full-body silhouettes, individually separated muscle bellies,
 * crisp anatomical linework in both Dark and Light modes, translucent neon volume heat coloring,
 * and accurate per-muscle hit testing across all 16 canonical {@link MuscleGroup}s.
 */
public class BodyMuscleMapView extends View {

    public interface OnMuscleSelectedListener {
        void onMuscleSelected(@NonNull MuscleGroup muscleGroup);
    }

    private static final float SCENE_WIDTH = 440f;
    private static final float SCENE_HEIGHT = 368f;
    private static final float FRONT_CX = 112f;
    private static final float BACK_CX = 328f;

    /**
     * Canonical set of muscle groups mapped interactively on both Male and Female silhouettes.
     */
    private static final Set<MuscleGroup> MAPPED_GROUPS = Collections.unmodifiableSet(
            EnumSet.of(
                    MuscleGroup.NECK,
                    MuscleGroup.CHEST,
                    MuscleGroup.UPPER_BACK_LATS,
                    MuscleGroup.LOWER_BACK,
                    MuscleGroup.FRONT_DELTS,
                    MuscleGroup.SIDE_DELTS,
                    MuscleGroup.REAR_DELTS,
                    MuscleGroup.BICEPS,
                    MuscleGroup.TRICEPS,
                    MuscleGroup.FOREARMS,
                    MuscleGroup.ABS_CORE,
                    MuscleGroup.GLUTES,
                    MuscleGroup.QUADS,
                    MuscleGroup.HAMSTRINGS,
                    MuscleGroup.ADDUCTORS,
                    MuscleGroup.CALVES
            )
    );

    @NonNull
    public static Set<MuscleGroup> getSupportedMuscleGroups(@NonNull BodySilhouette silhouette) {
        return silhouette == BodySilhouette.FEMALE ? MAPPED_GROUPS : MAPPED_GROUPS;
    }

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

    private BodySilhouette silhouette = BodySilhouette.MALE;

    private final List<MuscleZone> zones = new ArrayList<>();
    private final List<Path> frontSilhouetteBasePaths = new ArrayList<>();
    private final List<Path> frontSilhouetteTransformedPaths = new ArrayList<>();
    private final List<Path> backSilhouetteBasePaths = new ArrayList<>();
    private final List<Path> backSilhouetteTransformedPaths = new ArrayList<>();
    private final List<Path> detailBaseLines = new ArrayList<>();
    private final List<Path> detailTransformedLines = new ArrayList<>();
    private final List<Path> fiberBaseLines = new ArrayList<>();
    private final List<Path> fiberTransformedLines = new ArrayList<>();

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
    private final Paint workedZoneStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectedStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint detailLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fiberLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint swatchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int colorSurfaceCard;
    private int colorSurfaceElevated;
    private int colorBorderSubtle;
    private int colorTextPrimary;
    private int colorTextMuted;
    private int colorAccentLow;
    private int colorAccentMid;
    private int colorAccentHigh;
    private int colorBaseBodyFill;
    private int colorInactiveZoneFill;
    private int colorOuterContour;
    private int colorInnerContour;
    private boolean isDarkSurface;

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
        colorSurfaceCard = ContextCompat.getColor(context, R.color.surface_card);
        colorSurfaceElevated = ContextCompat.getColor(context, R.color.surface_elevated);
        colorBorderSubtle = ContextCompat.getColor(context, R.color.border_subtle);
        colorTextPrimary = ContextCompat.getColor(context, R.color.text_primary);
        colorTextMuted = ContextCompat.getColor(context, R.color.text_muted);
        colorAccentLow = ContextCompat.getColor(context, R.color.accent_analytics);
        colorAccentMid = ContextCompat.getColor(context, R.color.accent_secondary_orange);
        colorAccentHigh = ContextCompat.getColor(context, R.color.accent_nutrition);
        isDarkSurface = ColorUtils.calculateLuminance(colorSurfaceCard) < 0.35;

        // Crisp anatomical plate palette:
        // Dark Mode: #0E0E11 base, #71717A outer contour, #52525B inner contour, subtle white worked borders
        // Light Mode: #FFFFFF base, #18181B outer contour, #52525B inner contour, crisp charcoal worked borders
        colorBaseBodyFill = isDarkSurface ? 0xFF0E0E11 : 0xFFFFFFFF;
        colorInactiveZoneFill = isDarkSurface ? 0xFF141419 : 0xFFF7F7FA;
        colorOuterContour = isDarkSurface ? 0xFF71717A : 0xFF18181B;
        colorInnerContour = isDarkSurface ? 0xFF52525B : 0xFF52525B;

        silhouetteFillPaint.setStyle(Paint.Style.FILL);
        silhouetteStrokePaint.setStyle(Paint.Style.STROKE);
        silhouetteStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        silhouetteStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        silhouetteStrokePaint.setColor(colorOuterContour);

        zoneFillPaint.setStyle(Paint.Style.FILL);
        zoneHighlightPaint.setStyle(Paint.Style.FILL);

        zoneStrokePaint.setStyle(Paint.Style.STROKE);
        zoneStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        zoneStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        zoneStrokePaint.setColor(colorInnerContour);

        workedZoneStrokePaint.setStyle(Paint.Style.STROKE);
        workedZoneStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        workedZoneStrokePaint.setStrokeJoin(Paint.Join.ROUND);

        selectedStrokePaint.setStyle(Paint.Style.STROKE);
        selectedStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        selectedStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        selectedStrokePaint.setColor(isDarkSurface ? 0xFFFFFFFF : 0xFF09090B);

        detailLinePaint.setStyle(Paint.Style.STROKE);
        detailLinePaint.setStrokeCap(Paint.Cap.ROUND);
        detailLinePaint.setStrokeJoin(Paint.Join.ROUND);
        detailLinePaint.setColor(isDarkSurface
                ? ColorUtils.setAlphaComponent(0xFFA1A1AA, 145)
                : ColorUtils.setAlphaComponent(0xFF18181B, 175));

        fiberLinePaint.setStyle(Paint.Style.STROKE);
        fiberLinePaint.setStrokeCap(Paint.Cap.ROUND);
        fiberLinePaint.setStrokeJoin(Paint.Join.ROUND);
        fiberLinePaint.setColor(isDarkSurface
                ? ColorUtils.setAlphaComponent(0xFFFFFFFF, 44)
                : ColorUtils.setAlphaComponent(0xFF18181B, 42));

        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setColor(isDarkSurface ? 0xFFA1A1AA : 0xFF52525B);
        labelPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        legendPaint.setTextAlign(Paint.Align.LEFT);
        legendPaint.setColor(colorTextMuted);

        swatchPaint.setStyle(Paint.Style.FILL);

        buildGeometry();
        setClickable(true);
    }

    @NonNull
    public BodySilhouette getSilhouette() {
        return silhouette;
    }

    public void setSilhouette(@NonNull BodySilhouette newSilhouette) {
        if (this.silhouette == newSilhouette) {
            return;
        }
        this.silhouette = newSilhouette;
        buildGeometry();
        if (getWidth() > 0 && getHeight() > 0) {
            rebuildMatrix(getWidth(), getHeight());
        }
        invalidate();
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
        heatAnimator = ValueAnimator.ofFloat(0.28f, 1f);
        heatAnimator.setDuration(280L);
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
        float padX = w * 0.01f;
        float padY = h * 0.01f;
        float availW = Math.max(1f, w - 2f * padX);
        float availH = Math.max(1f, h - 2f * padY);
        float scale = Math.min(availW / SCENE_WIDTH, availH / SCENE_HEIGHT);
        float dx = (w - (SCENE_WIDTH * scale)) / 2f;
        float dy = (h - (SCENE_HEIGHT * scale)) / 2f;

        sceneMatrix.reset();
        sceneMatrix.postScale(scale, scale);
        sceneMatrix.postTranslate(dx, dy);
        sceneBounds.set(dx, dy, dx + SCENE_WIDTH * scale, dy + SCENE_HEIGHT * scale);

        int topTone = isDarkSurface ? 0xFF15151A : 0xFFFFFFFF;
        int bottomTone = isDarkSurface ? 0xFF0E0E11 : 0xFFF4F4F7;
        silhouetteFillPaint.setShader(new LinearGradient(
                0f, sceneBounds.top, 0f, sceneBounds.bottom,
                topTone, bottomTone, Shader.TileMode.CLAMP));

        zoneHighlightPaint.setShader(new LinearGradient(
                0f, sceneBounds.top, 0f, sceneBounds.bottom,
                ColorUtils.setAlphaComponent(0xFFFFFFFF, isDarkSurface ? 34 : 26),
                ColorUtils.setAlphaComponent(0xFF000000, isDarkSurface ? 26 : 12),
                Shader.TileMode.CLAMP));

        silhouetteStrokePaint.setStrokeWidth(Math.max(1.1f, 1.35f * scale));
        zoneStrokePaint.setStrokeWidth(Math.max(0.68f, 0.78f * scale));
        workedZoneStrokePaint.setStrokeWidth(Math.max(0.90f, 1.05f * scale));
        selectedStrokePaint.setStrokeWidth(Math.max(1.85f, 2.2f * scale));
        detailLinePaint.setStrokeWidth(Math.max(0.75f, 0.85f * scale));
        fiberLinePaint.setStrokeWidth(Math.max(0.55f, 0.65f * scale));
        labelPaint.setTextSize(11.2f * scale);
        legendPaint.setTextSize(10.2f * scale);

        Region clip = new Region(0, 0, w, h);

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
        fiberTransformedLines.clear();
        for (Path base : fiberBaseLines) {
            Path p = new Path();
            base.transform(sceneMatrix, p);
            fiberTransformedLines.add(p);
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

        drawSceneText(canvas, getContext().getString(R.string.muscle_map_front), FRONT_CX, 15f, labelPaint);
        drawSceneText(canvas, getContext().getString(R.string.muscle_map_back), BACK_CX, 15f, labelPaint);

        // 1. Base anatomical plate silhouettes (head, ears, body, hands, feet)
        for (Path p : frontSilhouetteTransformedPaths) {
            canvas.drawPath(p, silhouetteFillPaint);
            canvas.drawPath(p, silhouetteStrokePaint);
        }
        for (Path p : backSilhouetteTransformedPaths) {
            canvas.drawPath(p, silhouetteFillPaint);
            canvas.drawPath(p, silhouetteStrokePaint);
        }

        // 2. Individually separated anatomical muscle bellies
        for (MuscleZone zone : zones) {
            double sets = getEffectiveSets(zone.group);
            boolean worked = sets > 0.0 && maxEffectiveSets > 0.0;
            zoneFillPaint.setColor(computeFillColor(sets));
            canvas.drawPath(zone.transformedPath, zoneFillPaint);
            if (worked) {
                canvas.drawPath(zone.transformedPath, zoneHighlightPaint);
                int borderColor = isDarkSurface
                        ? ColorUtils.blendARGB(computeStrokeAccent(sets), 0xFFFFFFFF, 0.42f)
                        : ColorUtils.blendARGB(computeStrokeAccent(sets), 0xFF18181B, 0.55f);
                workedZoneStrokePaint.setColor(ColorUtils.setAlphaComponent(borderColor, 220));
                canvas.drawPath(zone.transformedPath, workedZoneStrokePaint);
            } else {
                canvas.drawPath(zone.transformedPath, zoneStrokePaint);
            }
        }

        // 3. Fine anatomical fiber striations & skeletal landmarks
        for (Path line : fiberTransformedLines) {
            canvas.drawPath(line, fiberLinePaint);
        }
        for (Path line : detailTransformedLines) {
            canvas.drawPath(line, detailLinePaint);
        }

        // 4. Crisp outer contour pass so silhouettes stay razor-sharp above zone edges
        for (Path p : frontSilhouetteTransformedPaths) {
            canvas.drawPath(p, silhouetteStrokePaint);
        }
        for (Path p : backSilhouetteTransformedPaths) {
            canvas.drawPath(p, silhouetteStrokePaint);
        }

        // 5. Active selection highlight across all bellies belonging to selected MuscleGroup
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
        float yTop = 345f;
        float boxSize = 9.5f;
        float startX = 68f;

        String lowLabel = getContext().getString(R.string.muscle_map_legend_low);
        String highLabel = getContext().getString(R.string.muscle_map_legend_high);

        legendPaint.setTextAlign(Paint.Align.RIGHT);
        drawSceneText(canvas, lowLabel, startX - 6f, yTop + 8.5f, legendPaint);

        float[] levels = {0f, 0.25f, 0.5f, 0.75f, 1f};
        float x = startX;
        RectF r = new RectF();
        for (float lvl : levels) {
            swatchPaint.setColor(colorForRatio(lvl));
            r.set(x, yTop, x + boxSize + 7f, yTop + boxSize);
            sceneMatrix.mapRect(r);
            float rad = r.height() * 0.4f;
            canvas.drawRoundRect(r, rad, rad, swatchPaint);
            canvas.drawRoundRect(r, rad, rad, zoneStrokePaint);
            x += boxSize + 11f;
        }

        legendPaint.setTextAlign(Paint.Align.LEFT);
        drawSceneText(canvas, highLabel, x + 2f, yTop + 8.5f, legendPaint);

        legendPaint.setTextAlign(Paint.Align.RIGHT);
        drawSceneText(canvas, getContext().getString(R.string.muscle_map_tap_hint),
                SCENE_WIDTH - 14f, yTop + 8.5f, legendPaint);
    }

    private double getEffectiveSets(@NonNull MuscleGroup group) {
        Double v = effectiveSets.get(group);
        return v == null ? 0.0 : Math.max(0.0, v);
    }

    private int computeFillColor(double sets) {
        if (sets <= 0.0 || maxEffectiveSets <= 0.0) {
            return colorForRatio(0f);
        }
        float ratio = (float) Math.min(1.0, Math.max(0.14, sets / maxEffectiveSets));
        return colorForRatio(ratio * animProgress);
    }

    private int computeStrokeAccent(double sets) {
        if (sets <= 0.0 || maxEffectiveSets <= 0.0) {
            return colorInnerContour;
        }
        float ratio = (float) Math.min(1.0, Math.max(0.14, sets / maxEffectiveSets)) * animProgress;
        if (ratio < 0.30f) {
            return colorAccentLow;
        } else if (ratio < 0.65f) {
            return colorAccentMid;
        }
        return colorAccentHigh;
    }

    private int colorForRatio(float ratio) {
        if (ratio <= 0.01f) {
            return colorInactiveZoneFill;
        }
        int base = isDarkSurface ? colorBaseBodyFill : 0xFFFFFFFF;
        if (ratio < 0.30f) {
            float t = ratio / 0.30f;
            int softLow = ColorUtils.blendARGB(base, colorAccentLow, isDarkSurface ? 0.44f : 0.34f);
            int fullLow = ColorUtils.blendARGB(base, colorAccentLow, isDarkSurface ? 0.84f : 0.72f);
            return ColorUtils.blendARGB(softLow, fullLow, t);
        } else if (ratio < 0.65f) {
            float t = (ratio - 0.30f) / 0.35f;
            int softMid = ColorUtils.blendARGB(base, colorAccentMid, isDarkSurface ? 0.62f : 0.56f);
            int fullMid = ColorUtils.blendARGB(base, colorAccentMid, isDarkSurface ? 0.94f : 0.88f);
            return ColorUtils.blendARGB(softMid, fullMid, t);
        } else {
            float t = (ratio - 0.65f) / 0.35f;
            int softHigh = ColorUtils.blendARGB(base, colorAccentHigh, isDarkSurface ? 0.76f : 0.70f);
            return ColorUtils.blendARGB(softHigh, colorAccentHigh, t);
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
        float maxDistPx = 20f * getResources().getDisplayMetrics().density;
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
        fiberBaseLines.clear();

        boolean female = (silhouette == BodySilhouette.FEMALE);
        addAnatomicalSilhouette(FRONT_CX, true, female);
        addAnatomicalSilhouette(BACK_CX, false, female);

        buildFrontZones(FRONT_CX, female);
        buildBackZones(BACK_CX, female);
    }

    // ==================== FULL-BODY ANATOMICAL SILHOUETTES (MALE & FEMALE) ====================

    private void addAnatomicalSilhouette(float cx, boolean isFront, boolean female) {
        List<Path> target = isFront ? frontSilhouetteBasePaths : backSilhouetteBasePaths;

        // 1. Cranium, jawline & chin (natural human proportions: ~7.5 heads tall)
        float headW = female ? 10.2f : 11.4f;
        float jawW = female ? 7.6f : 9.4f;
        float chinY = female ? 51.5f : 52.8f;

        Path head = new Path();
        head.moveTo(cx, 23.0f);
        head.cubicTo(cx + headW * 0.90f, 23.0f, cx + headW * 1.12f, 30.0f, cx + headW * 1.02f, 38.8f);
        head.cubicTo(cx + jawW * 1.10f, 45.8f, cx + jawW * 0.58f, chinY - 0.8f, cx, chinY);
        head.cubicTo(cx - jawW * 0.58f, chinY - 0.8f, cx - jawW * 1.10f, 45.8f, cx - headW * 1.02f, 38.8f);
        head.cubicTo(cx - headW * 1.12f, 30.0f, cx - headW * 0.90f, 23.0f, cx, 23.0f);
        head.close();
        target.add(head);

        // Clean minimalist anatomical head silhouette (no facial lines, no hair bun/ponytail)
        Path headDetail = new Path();
        for (int s : new int[]{-1, 1}) {
            headDetail.moveTo(cx + s * (headW * 0.98f), 35.8f);
            headDetail.cubicTo(cx + s * (headW * 1.24f), 36.2f, cx + s * (headW * 1.22f), 42.2f, cx + s * (jawW * 1.00f), 43.0f);
        }
        detailBaseLines.add(headDetail);

        // 2. Proportions for athletic Male (V-taper, broad shoulders) vs Female (defined waist, balanced hips)
        float neckW = female ? 5.2f : 7.0f;
        float trapX = female ? 23.5f : 30.0f;
        float trapY = female ? 66.8f : 65.5f;
        float deltOut = female ? 38.2f : 46.8f;
        float elbowOut = female ? 42.8f : 51.0f;
        float forearmOut = female ? 47.0f : 55.6f;
        float wristOut = female ? 48.2f : 56.6f;
        float wristIn = female ? 41.8f : 49.0f;
        float elbowIn = female ? 33.4f : 38.8f;
        float axillaX = female ? 23.5f : 29.8f;
        float ribX = female ? 19.6f : 25.5f;
        float waistX = female ? 14.5f : 20.4f;
        float hipTopX = female ? 24.4f : 22.8f;
        float hipMaxX = female ? 28.8f : 25.8f;
        float thighMidX = female ? 25.4f : 25.5f;
        float kneeOutX = female ? 18.2f : 19.8f;
        float calfOutX = female ? 19.2f : 21.4f;
        float ankleOutX = female ? 13.4f : 14.8f;
        float footOutX = female ? 20.2f : 22.4f;
        float footInX = female ? 7.2f : 7.8f;
        float ankleInX = female ? 7.6f : 8.2f;
        float calfInX = female ? 6.0f : 6.0f;
        float kneeInX = female ? 6.2f : 6.8f;
        float thighInX = female ? 3.2f : 3.6f;

        Path body = new Path();
        // Left neck under jaw
        body.moveTo(cx - neckW, chinY - 2.6f);
        body.cubicTo(cx - neckW - 1.0f, 58.0f, cx - trapX * 0.62f, 61.5f, cx - trapX, trapY);
        // Left shoulder cap -> upper arm -> elbow
        body.cubicTo(cx - deltOut * 0.90f, 70.0f, cx - deltOut, 77.5f, cx - deltOut, 88.5f);
        body.cubicTo(cx - deltOut - 0.8f, 102.0f, cx - elbowOut, 118.0f, cx - elbowOut, 130.5f);
        // Left forearm outer -> wrist
        body.cubicTo(cx - forearmOut, 142.0f, cx - forearmOut * 1.01f, 155.5f, cx - wristOut, 168.5f);
        // Left natural hand (outer palm, pinky/ring/middle/index fingers, thumb)
        body.cubicTo(cx - wristOut - 3.6f, 173.5f, cx - wristOut - 5.2f, 181.5f, cx - wristOut - 3.8f, 189.0f);
        body.cubicTo(cx - wristOut - 2.6f, 191.2f, cx - wristOut - 0.5f, 189.2f, cx - wristOut - 0.8f, 183.5f);
        body.cubicTo(cx - wristOut + 1.4f, 192.5f, cx - wristOut + 4.0f, 192.8f, cx - wristOut + 3.8f, 183.0f);
        body.cubicTo(cx - wristIn - 0.2f, 185.0f, cx - wristIn + 2.8f, 182.0f, cx - wristIn + 2.4f, 175.0f);
        body.cubicTo(cx - wristIn + 1.8f, 171.2f, cx - wristIn, 169.5f, cx - wristIn, 167.0f);
        // Left forearm inner -> elbow -> armpit
        body.cubicTo(cx - wristIn + 2.2f, 154.0f, cx - elbowIn - 2.5f, 140.5f, cx - elbowIn, 129.0f);
        body.cubicTo(cx - elbowIn + 3.2f, 116.0f, cx - axillaX - 2.4f, 102.0f, cx - axillaX, 94.0f);
        // Left lat / ribcage -> waist -> hip -> outer thigh
        body.cubicTo(cx - ribX, 107.0f, cx - waistX - 1.2f, 120.0f, cx - waistX, 130.5f);
        body.cubicTo(cx - waistX - 1.6f, 140.0f, cx - hipTopX, 147.5f, cx - hipMaxX, 164.0f);
        body.cubicTo(cx - hipMaxX - 0.4f, 178.0f, cx - thighMidX, 195.0f, cx - kneeOutX - 1.8f, 218.0f);
        // Left outer knee -> calf -> ankle
        body.cubicTo(cx - kneeOutX, 226.5f, cx - kneeOutX - 0.6f, 234.5f, cx - calfOutX, 246.5f);
        body.cubicTo(cx - calfOutX - 0.8f, 259.5f, cx - ankleOutX - 3.0f, 279.0f, cx - ankleOutX, 298.5f);
        // Left natural foot (outer arch -> toe ridge -> heel)
        body.cubicTo(cx - footOutX, 307.5f, cx - footOutX - 1.0f, 319.0f, cx - footOutX + 5.0f, 321.5f);
        body.cubicTo(cx - footInX - 3.8f, 323.0f, cx - footInX, 319.5f, cx - ankleInX, 300.5f);
        // Left inner ankle -> calf -> knee -> thigh -> crotch
        body.cubicTo(cx - ankleInX + 1.0f, 281.0f, cx - calfInX, 263.0f, cx - calfInX, 246.5f);
        body.cubicTo(cx - kneeInX, 235.5f, cx - kneeInX - 0.4f, 226.0f, cx - thighInX - 3.0f, 213.0f);
        body.cubicTo(cx - thighInX, 196.5f, cx - 2.2f, 181.0f, cx - 1.6f, 171.5f);
        // Crotch bridge
        body.cubicTo(cx - 0.6f, 169.8f, cx + 0.6f, 169.8f, cx + 1.6f, 171.5f);
        // Right inner thigh -> knee -> calf -> ankle
        body.cubicTo(cx + 2.2f, 181.0f, cx + thighInX, 196.5f, cx + thighInX + 3.0f, 213.0f);
        body.cubicTo(cx + kneeInX + 0.4f, 226.0f, cx + kneeInX, 235.5f, cx + calfInX, 246.5f);
        body.cubicTo(cx + calfInX, 263.0f, cx + ankleInX - 1.0f, 281.0f, cx + ankleInX, 300.5f);
        // Right foot
        body.cubicTo(cx + footInX, 319.5f, cx + footInX + 3.8f, 323.0f, cx + footOutX - 5.0f, 321.5f);
        body.cubicTo(cx + footOutX + 1.0f, 319.0f, cx + footOutX, 307.5f, cx + ankleOutX, 298.5f);
        // Right outer calf -> knee -> thigh -> hip -> waist -> axilla
        body.cubicTo(cx + ankleOutX + 3.0f, 279.0f, cx + calfOutX + 0.8f, 259.5f, cx + calfOutX, 246.5f);
        body.cubicTo(cx + kneeOutX + 0.6f, 234.5f, cx + kneeOutX, 226.5f, cx + kneeOutX + 1.8f, 218.0f);
        body.cubicTo(cx + thighMidX, 195.0f, cx + hipMaxX + 0.4f, 178.0f, cx + hipMaxX, 164.0f);
        body.cubicTo(cx + hipTopX, 147.5f, cx + waistX + 1.6f, 140.0f, cx + waistX, 130.5f);
        body.cubicTo(cx + waistX + 1.2f, 120.0f, cx + ribX, 107.0f, cx + axillaX, 94.0f);
        // Right arm inner -> natural hand -> arm outer -> shoulder -> neck
        body.cubicTo(cx + axillaX + 2.4f, 102.0f, cx + elbowIn - 3.2f, 116.0f, cx + elbowIn, 129.0f);
        body.cubicTo(cx + elbowIn + 2.5f, 140.5f, cx + wristIn - 2.2f, 154.0f, cx + wristIn, 167.0f);
        body.cubicTo(cx + wristIn, 169.5f, cx + wristIn - 1.8f, 171.2f, cx + wristIn - 2.4f, 175.0f);
        body.cubicTo(cx + wristIn - 2.8f, 182.0f, cx + wristIn + 0.2f, 185.0f, cx + wristOut - 3.8f, 183.0f);
        body.cubicTo(cx + wristOut - 4.0f, 192.8f, cx + wristOut - 1.4f, 192.5f, cx + wristOut + 0.8f, 183.5f);
        body.cubicTo(cx + wristOut + 0.5f, 189.2f, cx + wristOut + 2.6f, 191.2f, cx + wristOut + 3.8f, 189.0f);
        body.cubicTo(cx + wristOut + 5.2f, 181.5f, cx + wristOut + 3.6f, 173.5f, cx + wristOut, 168.5f);
        body.cubicTo(cx + forearmOut * 1.01f, 155.5f, cx + forearmOut, 142.0f, cx + elbowOut, 130.5f);
        body.cubicTo(cx + elbowOut, 118.0f, cx + deltOut + 0.8f, 102.0f, cx + deltOut, 88.5f);
        body.cubicTo(cx + deltOut, 77.5f, cx + deltOut * 0.90f, 70.0f, cx + trapX, trapY);
        body.cubicTo(cx + trapX * 0.62f, 61.5f, cx + neckW + 1.0f, 58.0f, cx + neckW, chinY - 2.6f);
        body.close();
        target.add(body);

        // Skeletal landmarks & joint creases
        Path landmarks = new Path();
        if (isFront) {
            float clavEnd = female ? 22.0f : 27.8f;
            landmarks.moveTo(cx - 2.0f, 68.5f);
            landmarks.quadTo(cx - clavEnd * 0.52f, 66.2f, cx - clavEnd, 70.0f);
            landmarks.moveTo(cx + 2.0f, 68.5f);
            landmarks.quadTo(cx + clavEnd * 0.52f, 66.2f, cx + clavEnd, 70.0f);
            // Suprasternal notch
            landmarks.moveTo(cx - 2.2f, 68.8f);
            landmarks.quadTo(cx, 70.5f, cx + 2.2f, 68.8f);
            // Kneecap (patella), wrist crease & foot instep
            for (int s : new int[]{-1, 1}) {
                float kx = cx + s * (female ? 12.2f : 13.4f);
                landmarks.moveTo(kx - 3.6f, 227.5f);
                landmarks.quadTo(kx, 224.2f, kx + 3.6f, 227.5f);
                landmarks.moveTo(kx - 2.9f, 236.0f);
                landmarks.quadTo(kx, 238.2f, kx + 2.9f, 236.0f);
                // Instep & toe divisions
                landmarks.moveTo(cx + s * (ankleInX + 1.5f), 309.5f);
                landmarks.quadTo(cx + s * (footOutX - 4.5f), 311.5f, cx + s * (footOutX - 2.0f), 316.5f);
                // Wrist crease
                landmarks.moveTo(cx + s * wristIn, 167.2f);
                landmarks.lineTo(cx + s * wristOut, 168.4f);
                // Elbow crease
                landmarks.moveTo(cx + s * (elbowIn + 0.5f), 129.0f);
                landmarks.quadTo(cx + s * ((elbowIn + elbowOut) * 0.5f), 131.5f, cx + s * (elbowOut - 1.5f), 130.0f);
            }
        } else {
            // Popliteal fossa, olecranon (elbow), ankle malleoli & Achilles tendon
            for (int s : new int[]{-1, 1}) {
                float kx = cx + s * (female ? 12.2f : 13.4f);
                landmarks.moveTo(kx - 4.0f, 231.0f);
                landmarks.quadTo(kx, 233.0f, kx + 4.0f, 231.0f);
                // Achilles tendon crisp V-taper
                float ax = cx + s * (female ? 10.6f : 11.5f);
                landmarks.moveTo(ax - 1.5f, 275.0f);
                landmarks.quadTo(ax, 286.0f, ax - 0.8f, 305.0f);
                landmarks.moveTo(ax + 1.5f, 275.0f);
                landmarks.quadTo(ax, 286.0f, ax + 0.8f, 305.0f);
                // Wrist & elbow
                landmarks.moveTo(cx + s * wristIn, 167.2f);
                landmarks.lineTo(cx + s * wristOut, 168.4f);
                landmarks.moveTo(cx + s * (elbowIn + 1.2f), 129.5f);
                landmarks.quadTo(cx + s * ((elbowIn + elbowOut) * 0.5f), 132.2f, cx + s * (elbowOut - 2.0f), 129.5f);
            }
            // Spine groove down back
            landmarks.moveTo(cx, 62.0f);
            landmarks.lineTo(cx, 152.0f);
        }
        detailBaseLines.add(landmarks);
    }

    // ==================== FRONT MUSCLE ZONES (SEPARATED ANATOMICAL BELLIES) ====================

    private void buildFrontZones(float cx, boolean female) {
        // 1. NECK — Twin Sternocleidomastoid (SCM) bellies
        float nW = female ? 5.2f : 6.9f;
        float nBase = female ? 7.2f : 9.6f;
        for (int s : new int[]{-1, 1}) {
            Path scm = new Path();
            scm.moveTo(cx + s * 0.6f, 52.0f);
            scm.cubicTo(cx + s * (nW * 0.72f), 51.2f, cx + s * nW, 52.0f, cx + s * (nW * 1.15f), 59.0f);
            scm.cubicTo(cx + s * nBase, 64.5f, cx + s * (nBase * 0.65f), 68.0f, cx + s * 1.4f, 67.8f);
            scm.cubicTo(cx + s * 0.8f, 62.0f, cx + s * 0.6f, 56.5f, cx + s * 0.6f, 52.0f);
            scm.close();
            zones.add(new MuscleZone(MuscleGroup.NECK, true, scm, cx + s * (nW * 0.58f), 60.0f));
        }

        // 2. ABS_CORE — 6 individually rounded Rectus Abdominis segments + lower pelvic abs
        float segTopW = female ? 10.6f : 13.0f;
        float segMidW = female ? 9.8f : 12.2f;
        float segBotW = female ? 8.8f : 11.0f;
        for (int s : new int[]{-1, 1}) {
            // Upper abs pair
            Path ab1 = new Path();
            ab1.moveTo(cx + s * 0.9f, 105.0f);
            ab1.cubicTo(cx + s * (segTopW * 0.55f), 104.2f, cx + s * segTopW, 105.8f, cx + s * segTopW, 111.5f);
            ab1.cubicTo(cx + s * (segTopW * 0.96f), 116.8f, cx + s * (segTopW * 0.52f), 117.6f, cx + s * 0.9f, 117.0f);
            ab1.close();
            zones.add(new MuscleZone(MuscleGroup.ABS_CORE, true, ab1, cx + s * (segTopW * 0.5f), 111.0f));

            // Middle abs pair
            Path ab2 = new Path();
            ab2.moveTo(cx + s * 0.9f, 118.4f);
            ab2.cubicTo(cx + s * (segMidW * 0.52f), 118.2f, cx + s * segMidW, 119.5f, cx + s * segMidW, 125.0f);
            ab2.cubicTo(cx + s * (segMidW * 0.95f), 130.5f, cx + s * (segMidW * 0.52f), 131.5f, cx + s * 0.9f, 130.8f);
            ab2.close();
            zones.add(new MuscleZone(MuscleGroup.ABS_CORE, true, ab2, cx + s * (segMidW * 0.5f), 124.5f));

            // Lower-middle abs pair
            Path ab3 = new Path();
            ab3.moveTo(cx + s * 0.9f, 132.2f);
            ab3.cubicTo(cx + s * (segBotW * 0.52f), 132.0f, cx + s * segBotW, 133.2f, cx + s * segBotW, 139.2f);
            ab3.cubicTo(cx + s * (segBotW * 0.92f), 144.8f, cx + s * (segBotW * 0.48f), 146.2f, cx + s * 0.9f, 145.6f);
            ab3.close();
            zones.add(new MuscleZone(MuscleGroup.ABS_CORE, true, ab3, cx + s * (segBotW * 0.5f), 139.0f));

            // Lower pelvic rectus taper (V-line)
            Path ab4 = new Path();
            ab4.moveTo(cx + s * 0.9f, 147.0f);
            ab4.cubicTo(cx + s * (segBotW * 0.48f), 147.0f, cx + s * (segBotW * 0.88f), 147.5f, cx + s * (segBotW * 0.80f), 154.5f);
            ab4.cubicTo(cx + s * (segBotW * 0.46f), 162.5f, cx + s * 1.8f, 166.5f, cx + s * 0.7f, 167.2f);
            ab4.close();
            zones.add(new MuscleZone(MuscleGroup.ABS_CORE, true, ab4, cx + s * (segBotW * 0.4f), 156.5f));

            // External Obliques (scalloped lateral abs)
            float obInTop = segTopW + 1.0f;
            float obOutTop = female ? 18.8f : 24.4f;
            float obOutWaist = female ? 14.5f : 20.2f;
            float obOutHip = female ? 22.8f : 22.4f;
            Path oblique = new Path();
            oblique.moveTo(cx + s * obInTop, 106.5f);
            oblique.cubicTo(cx + s * (obInTop + 3.8f), 107.8f, cx + s * obOutTop, 110.5f, cx + s * obOutTop, 117.5f);
            oblique.cubicTo(cx + s * obOutWaist, 128.0f, cx + s * (obOutWaist + 2.8f), 140.5f, cx + s * obOutHip, 152.5f);
            oblique.cubicTo(cx + s * (segBotW + 5.2f), 158.8f, cx + s * (segBotW + 1.2f), 159.2f, cx + s * (segBotW + 0.4f), 155.5f);
            oblique.cubicTo(cx + s * (segMidW + 1.0f), 137.0f, cx + s * (segTopW + 1.0f), 120.5f, cx + s * obInTop, 106.5f);
            oblique.close();
            zones.add(new MuscleZone(MuscleGroup.ABS_CORE, true, oblique, cx + s * ((obInTop + obOutWaist) * 0.5f), 133f));

            // Oblique serration & navel cues
            Path absDetail = new Path();
            absDetail.moveTo(cx + s * (obOutWaist + 0.5f), 116.0f);
            absDetail.lineTo(cx + s * (segTopW + 1.8f), 119.5f);
            absDetail.moveTo(cx + s * (obOutWaist + 0.2f), 127.0f);
            absDetail.lineTo(cx + s * (segMidW + 1.6f), 130.0f);
            fiberBaseLines.add(absDetail);
        }
        // Subtle navel point
        Path navel = new Path();
        navel.addCircle(cx, 147.2f, 1.15f, Path.Direction.CW);
        detailBaseLines.add(navel);

        for (int s : new int[]{-1, 1}) {
            // 3. UPPER_BACK_LATS — Anterior Upper Trapezius collar & Lat wings
            float trIn = female ? 6.8f : 9.2f;
            float trOut = female ? 23.2f : 29.8f;
            Path frontTrap = new Path();
            frontTrap.moveTo(cx + s * trIn, 58.2f);
            frontTrap.cubicTo(cx + s * (trIn + 5.8f), 61.2f, cx + s * (trOut - 4.0f), 63.8f, cx + s * trOut, 67.5f);
            frontTrap.cubicTo(cx + s * (trOut - 4.8f), 69.8f, cx + s * (trIn + 4.2f), 68.5f, cx + s * (trIn + 0.4f), 66.8f);
            frontTrap.close();
            zones.add(new MuscleZone(MuscleGroup.UPPER_BACK_LATS, true, frontTrap, cx + s * ((trIn + trOut) * 0.5f), 64.5f));

            // Anterior Lat wing beneath armpit
            float latTopX = female ? 23.0f : 29.2f;
            float latBotX = female ? 18.0f : 23.8f;
            Path frontLatWing = new Path();
            frontLatWing.moveTo(cx + s * (latTopX - 2.6f), 93.0f);
            frontLatWing.cubicTo(cx + s * latTopX, 95.8f, cx + s * (latTopX - 1.2f), 106.5f, cx + s * latBotX, 117.5f);
            frontLatWing.cubicTo(cx + s * (latBotX - 4.5f), 112.5f, cx + s * (latTopX - 5.5f), 102.5f, cx + s * (latTopX - 2.6f), 93.0f);
            frontLatWing.close();
            zones.add(new MuscleZone(MuscleGroup.UPPER_BACK_LATS, true, frontLatWing, cx + s * (latTopX - 2.5f), 105.0f));

            // 4. CHEST — Pectoralis Major split into Clavicular (upper) and Sternal (lower) heads
            float pecOut = female ? 22.8f : 27.6f;
            Path pecUpper = new Path();
            pecUpper.moveTo(cx + s * 1.4f, 72.2f);
            pecUpper.cubicTo(cx + s * (pecOut * 0.42f), 70.0f, cx + s * (pecOut * 0.84f), 71.2f, cx + s * pecOut, 76.2f);
            pecUpper.cubicTo(cx + s * (pecOut * 0.86f), 80.5f, cx + s * (pecOut * 0.45f), 81.2f, cx + s * 1.4f, 80.5f);
            pecUpper.close();
            zones.add(new MuscleZone(MuscleGroup.CHEST, true, pecUpper, cx + s * (pecOut * 0.5f), 76.2f));

            Path pecLower = new Path();
            pecLower.moveTo(cx + s * 1.4f, 81.6f);
            pecLower.cubicTo(cx + s * (pecOut * 0.46f), 82.0f, cx + s * (pecOut * 0.88f), 81.5f, cx + s * (pecOut * 1.01f), 78.8f);
            pecLower.cubicTo(cx + s * (pecOut * 1.04f), 88.0f, cx + s * (pecOut * 0.94f), 97.5f, cx + s * (pecOut * 0.72f), 102.5f);
            pecLower.cubicTo(cx + s * (pecOut * 0.42f), 105.0f, cx + s * 3.8f, 103.5f, cx + s * 1.4f, 97.8f);
            pecLower.close();
            zones.add(new MuscleZone(MuscleGroup.CHEST, true, pecLower, cx + s * (pecOut * 0.52f), 92.5f));

            // 5. FRONT_DELTS & SIDE_DELTS
            float fdIn = female ? 21.2f : 25.8f;
            float fdOut = female ? 31.8f : 38.6f;
            Path frontDelt = new Path();
            frontDelt.moveTo(cx + s * fdIn, 68.8f);
            frontDelt.cubicTo(cx + s * (fdIn + 6.8f), 69.2f, cx + s * fdOut, 74.5f, cx + s * fdOut, 83.8f);
            frontDelt.cubicTo(cx + s * (fdOut - 1.4f), 91.5f, cx + s * (fdIn + 4.8f), 95.8f, cx + s * (fdIn + 1.5f), 92.8f);
            frontDelt.cubicTo(cx + s * (fdIn + 0.8f), 83.5f, cx + s * fdIn, 75.8f, cx + s * fdIn, 68.8f);
            frontDelt.close();
            zones.add(new MuscleZone(MuscleGroup.FRONT_DELTS, true, frontDelt, cx + s * ((fdIn + fdOut) * 0.5f), 82.0f));

            float sdIn = female ? 30.2f : 36.8f;
            float sdOut = female ? 38.2f : 46.8f;
            Path sideDelt = new Path();
            sideDelt.moveTo(cx + s * sdIn, 70.5f);
            sideDelt.cubicTo(cx + s * (sdOut - 1.5f), 72.5f, cx + s * sdOut, 81.0f, cx + s * (sdOut - 0.5f), 92.0f);
            sideDelt.cubicTo(cx + s * (sdOut - 2.2f), 97.5f, cx + s * (sdIn + 2.5f), 98.8f, cx + s * (sdIn + 0.8f), 95.0f);
            sideDelt.cubicTo(cx + s * (sdIn + 1.0f), 85.5f, cx + s * sdIn, 77.8f, cx + s * sdIn, 70.5f);
            sideDelt.close();
            zones.add(new MuscleZone(MuscleGroup.SIDE_DELTS, true, sideDelt, cx + s * ((sdIn + sdOut) * 0.5f), 85.0f));

            // 6. BICEPS — Separated inner short head & outer long head
            float biInTop = female ? 24.4f : 30.4f;
            float biOutTop = female ? 37.8f : 46.2f;
            float biOutBot = female ? 42.2f : 50.6f;
            float biInBot = female ? 33.4f : 38.8f;
            Path bicep = new Path();
            bicep.moveTo(cx + s * biInTop, 94.5f);
            bicep.cubicTo(cx + s * (biOutTop - 3.6f), 93.8f, cx + s * biOutTop, 97.5f, cx + s * (biOutTop + 2.0f), 108.5f);
            bicep.cubicTo(cx + s * (biOutBot + 0.8f), 119.0f, cx + s * biOutBot, 127.2f, cx + s * (biInBot + 4.8f), 130.0f);
            bicep.cubicTo(cx + s * biInBot, 129.0f, cx + s * (biInTop + 3.6f), 118.0f, cx + s * biInTop, 94.5f);
            bicep.close();
            zones.add(new MuscleZone(MuscleGroup.BICEPS, true, bicep, cx + s * ((biInTop + biOutBot) * 0.5f), 112.0f));

            // 7. FOREARMS — Brachioradialis (outer) & Flexors (inner)
            float faInTop = biInBot;
            float faOutTop = biOutBot;
            float faOutMid = female ? 46.8f : 55.2f;
            float faOutBot = female ? 48.0f : 56.2f;
            float faInBot = female ? 41.8f : 49.0f;
            Path brachio = new Path();
            brachio.moveTo(cx + s * ((faInTop + faOutTop) * 0.5f), 129.5f);
            brachio.cubicTo(cx + s * (faOutTop - 1.5f), 127.5f, cx + s * (faOutTop + 1.8f), 131.5f, cx + s * faOutMid, 144.0f);
            brachio.cubicTo(cx + s * (faOutMid + 1.0f), 154.5f, cx + s * faOutBot, 163.0f, cx + s * (faOutBot - 1.0f), 167.8f);
            brachio.cubicTo(cx + s * (faInBot + 3.2f), 168.0f, cx + s * ((faInTop + faOutMid) * 0.5f), 149.0f, cx + s * ((faInTop + faOutTop) * 0.5f), 129.5f);
            brachio.close();
            zones.add(new MuscleZone(MuscleGroup.FOREARMS, true, brachio, cx + s * (faOutMid - 2.5f), 148.0f));

            Path flexors = new Path();
            flexors.moveTo(cx + s * faInTop, 129.5f);
            flexors.cubicTo(cx + s * ((faInTop + faOutTop) * 0.5f), 129.5f, cx + s * ((faInTop + faOutMid) * 0.5f), 149.0f, cx + s * (faInBot + 3.2f), 167.8f);
            flexors.cubicTo(cx + s * faInBot, 168.0f, cx + s * (faInBot - 2.5f), 151.0f, cx + s * (faInTop + 1.0f), 138.0f);
            flexors.close();
            zones.add(new MuscleZone(MuscleGroup.FOREARMS, true, flexors, cx + s * (faInBot + 0.5f), 149.0f));

            // 8. QUADS — Separated Vastus Lateralis, Rectus Femoris & Vastus Medialis (VMO)
            float qInTop = female ? 11.2f : 11.8f;
            float qOutTop = female ? 28.0f : 25.4f;
            float qOutMid = female ? 26.2f : 25.8f;
            float qOutBot = female ? 18.8f : 20.2f;
            float qInBot = female ? 6.8f : 7.4f;
            float qMidX = (qInTop + qOutTop) * 0.50f;

            // Vastus Lateralis (outer sweep)
            Path vastLat = new Path();
            vastLat.moveTo(cx + s * (qMidX + 1.6f), 164.0f);
            vastLat.cubicTo(cx + s * (qOutTop - 3.2f), 162.5f, cx + s * qOutTop, 166.5f, cx + s * qOutTop, 178.0f);
            vastLat.cubicTo(cx + s * qOutMid, 194.0f, cx + s * (qOutBot + 3.5f), 210.0f, cx + s * qOutBot, 222.0f);
            vastLat.cubicTo(cx + s * (qOutBot - 2.8f), 223.8f, cx + s * (qMidX + 0.2f), 205.0f, cx + s * (qMidX + 1.6f), 164.0f);
            vastLat.close();
            zones.add(new MuscleZone(MuscleGroup.QUADS, true, vastLat, cx + s * (qOutMid - 3.5f), 192.0f));

            // Rectus Femoris (central sculpted teardrop)
            Path rectFem = new Path();
            rectFem.moveTo(cx + s * (qInTop + 1.8f), 163.5f);
            rectFem.cubicTo(cx + s * (qMidX + 1.2f), 163.0f, cx + s * (qMidX + 1.8f), 182.0f, cx + s * (qOutBot - 2.6f), 222.0f);
            rectFem.cubicTo(cx + s * ((qInBot + qOutBot) * 0.5f), 224.8f, cx + s * (qInBot + 3.8f), 224.0f, cx + s * (qInBot + 3.4f), 218.0f);
            rectFem.cubicTo(cx + s * (qInTop + 0.5f), 194.0f, cx + s * (qInTop + 0.4f), 175.0f, cx + s * (qInTop + 1.8f), 163.5f);
            rectFem.close();
            zones.add(new MuscleZone(MuscleGroup.QUADS, true, rectFem, cx + s * (qMidX - 1.5f), 193.0f));

            // Vastus Medialis (VMO teardrop above inner knee)
            Path vastMed = new Path();
            vastMed.moveTo(cx + s * (qInTop - 0.5f), 188.0f);
            vastMed.cubicTo(cx + s * (qInTop + 1.8f), 192.0f, cx + s * (qInBot + 3.5f), 208.0f, cx + s * (qInBot + 3.4f), 221.5f);
            vastMed.cubicTo(cx + s * (qInBot + 1.5f), 224.2f, cx + s * (qInBot - 0.6f), 222.5f, cx + s * qInBot, 216.0f);
            vastMed.cubicTo(cx + s * (qInBot - 0.4f), 204.0f, cx + s * (qInTop - 1.4f), 194.0f, cx + s * (qInTop - 0.5f), 188.0f);
            vastMed.close();
            zones.add(new MuscleZone(MuscleGroup.QUADS, true, vastMed, cx + s * (qInBot + 1.8f), 209.0f));

            // 9. ADDUCTORS (medial thigh compartment)
            Path adductor = new Path();
            adductor.moveTo(cx + s * 1.8f, 170.0f);
            adductor.cubicTo(cx + s * 6.8f, 166.5f, cx + s * (qInTop + 1.0f), 164.5f, cx + s * (qInTop + 1.0f), 170.5f);
            adductor.cubicTo(cx + s * (qInTop - 0.8f), 182.0f, cx + s * (qInTop - 1.2f), 194.0f, cx + s * (qInBot + 0.2f), 207.0f);
            adductor.cubicTo(cx + s * 3.8f, 200.0f, cx + s * 2.2f, 184.0f, cx + s * 1.8f, 170.0f);
            adductor.close();
            zones.add(new MuscleZone(MuscleGroup.ADDUCTORS, true, adductor, cx + s * 6.4f, 185.0f));

            // 10. CALVES — Anterior Tibialis & lateral/medial Gastrocnemius flare
            float cInTop = female ? 6.6f : 7.0f;
            float cOutTop = female ? 18.0f : 19.6f;
            float cOutMid = female ? 19.2f : 21.2f;
            float cOutBot = female ? 13.8f : 15.2f;
            float cInBot = female ? 8.2f : 8.8f;
            Path calf = new Path();
            calf.moveTo(cx + s * cInTop, 240.5f);
            calf.cubicTo(cx + s * ((cInTop + cOutTop) * 0.5f), 238.5f, cx + s * cOutTop, 239.8f, cx + s * cOutMid, 249.5f);
            calf.cubicTo(cx + s * (cOutMid + 0.5f), 262.0f, cx + s * (cOutBot + 2.6f), 279.5f, cx + s * cOutBot, 296.5f);
            calf.cubicTo(cx + s * ((cInBot + cOutBot) * 0.5f), 298.2f, cx + s * cInBot, 297.5f, cx + s * cInBot, 295.5f);
            calf.cubicTo(cx + s * (cInTop - 0.6f), 276.5f, cx + s * (cInTop - 0.8f), 258.0f, cx + s * cInTop, 240.5f);
            calf.close();
            zones.add(new MuscleZone(MuscleGroup.CALVES, true, calf, cx + s * ((cInTop + cOutMid) * 0.5f), 267.0f));

            // Subtle anatomical muscle fiber striations (Pecs, Delts, Biceps, Quads, Tibialis)
            Path fibers = new Path();
            fibers.moveTo(cx + s * 3.8f, 75.5f);
            fibers.lineTo(cx + s * (pecOut * 0.85f), 74.0f);
            fibers.moveTo(cx + s * 3.6f, 89.5f);
            fibers.quadTo(cx + s * (pecOut * 0.52f), 91.5f, cx + s * (pecOut * 0.90f), 86.2f);
            fibers.moveTo(cx + s * ((biInTop + biOutTop) * 0.5f), 98.5f);
            fibers.quadTo(cx + s * ((biInTop + biOutBot) * 0.5f + 1.2f), 112.5f, cx + s * (biInBot + 4.4f), 125.0f);
            // Shin / tibialis contour
            fibers.moveTo(cx + s * ((cInTop + cOutTop) * 0.5f - 1.4f), 245.5f);
            fibers.lineTo(cx + s * ((cInBot + cOutBot) * 0.5f - 0.8f), 290.0f);
            fiberBaseLines.add(fibers);
        }
    }

    // ==================== BACK MUSCLE ZONES (SEPARATED ANATOMICAL BELLIES) ====================

    private void buildBackZones(float cx, boolean female) {
        // 1. NECK — Posterior neck column
        float nW = female ? 5.2f : 6.9f;
        Path backNeck = new Path();
        backNeck.moveTo(cx - nW, 50.0f);
        backNeck.cubicTo(cx - 2.5f, 49.0f, cx + 2.5f, 49.0f, cx + nW, 50.0f);
        backNeck.cubicTo(cx + nW * 1.15f, 54.8f, cx + nW * 1.28f, 58.8f, cx + nW * 1.35f, 61.5f);
        backNeck.cubicTo(cx + 3.0f, 60.2f, cx - 3.0f, 60.2f, cx - nW * 1.35f, 61.5f);
        backNeck.cubicTo(cx - nW * 1.28f, 58.8f, cx - nW * 1.15f, 54.8f, cx - nW, 50.0f);
        backNeck.close();
        zones.add(new MuscleZone(MuscleGroup.NECK, false, backNeck, cx, 55.5f));

        // 2. UPPER_BACK_LATS — Separated Kite Trapezius (upper/mid/lower diamond)
        float trapShX = female ? 19.2f : 23.8f;
        Path trapDiamond = new Path();
        trapDiamond.moveTo(cx, 59.5f);
        trapDiamond.cubicTo(cx + 6.5f, 60.8f, cx + trapShX * 0.72f, 64.0f, cx + trapShX, 70.0f);
        trapDiamond.cubicTo(cx + trapShX * 0.74f, 83.5f, cx + 8.5f, 102.0f, cx, 118.0f);
        trapDiamond.cubicTo(cx - 8.5f, 102.0f, cx - trapShX * 0.74f, 83.5f, cx - trapShX, 70.0f);
        trapDiamond.cubicTo(cx - trapShX * 0.72f, 64.0f, cx - 6.5f, 60.8f, cx, 59.5f);
        trapDiamond.close();
        zones.add(new MuscleZone(MuscleGroup.UPPER_BACK_LATS, false, trapDiamond, cx, 86.0f));

        // 3. LOWER_BACK — Twin Erector Spinae columns + thoracolumbar fascia
        float lbTopW = female ? 11.4f : 14.6f;
        float lbBotW = female ? 14.2f : 16.4f;
        for (int s : new int[]{-1, 1}) {
            Path erector = new Path();
            erector.moveTo(cx + s * 0.8f, 128.0f);
            erector.cubicTo(cx + s * (lbTopW * 0.65f), 127.0f, cx + s * lbTopW, 128.5f, cx + s * lbTopW, 134.0f);
            erector.cubicTo(cx + s * lbBotW, 141.0f, cx + s * (lbBotW * 1.02f), 148.0f, cx + s * (lbBotW * 0.90f), 153.5f);
            erector.cubicTo(cx + s * 5.2f, 155.8f, cx + s * 1.4f, 155.8f, cx + s * 0.8f, 153.0f);
            erector.close();
            zones.add(new MuscleZone(MuscleGroup.LOWER_BACK, false, erector, cx + s * (lbTopW * 0.56f), 141.5f));
        }

        // Back internal trapezius horizontal fiber & sacrum cues
        Path trapFibers = new Path();
        trapFibers.moveTo(cx - trapShX * 0.65f, 75.5f);
        trapFibers.quadTo(cx, 78.0f, cx + trapShX * 0.65f, 75.5f);
        trapFibers.moveTo(cx - trapShX * 0.42f, 92.0f);
        trapFibers.quadTo(cx, 94.5f, cx + trapShX * 0.42f, 92.0f);
        fiberBaseLines.add(trapFibers);

        for (int s : new int[]{-1, 1}) {
            // 4. UPPER_BACK_LATS — Infraspinatus / Teres / Rhomboids scapular plate
            float latW = female ? 24.0f : 30.6f;
            float waistLatW = female ? 14.2f : 19.2f;
            Path scapulaPlate = new Path();
            scapulaPlate.moveTo(cx + s * (trapShX * 0.94f), 71.0f);
            scapulaPlate.cubicTo(cx + s * (latW * 0.92f), 73.5f, cx + s * latW, 81.5f, cx + s * (latW * 0.96f), 90.0f);
            scapulaPlate.cubicTo(cx + s * (latW * 0.68f), 96.5f, cx + s * 11.2f, 98.5f, cx + s * (trapShX * 0.56f), 94.5f);
            scapulaPlate.cubicTo(cx + s * (trapShX * 0.72f), 85.0f, cx + s * (trapShX * 0.86f), 76.5f, cx + s * (trapShX * 0.94f), 71.0f);
            scapulaPlate.close();
            zones.add(new MuscleZone(MuscleGroup.UPPER_BACK_LATS, false, scapulaPlate, cx + s * (latW * 0.68f), 85.0f));

            // 5. UPPER_BACK_LATS — Sweeping Latissimus Dorsi wing
            Path latWing = new Path();
            latWing.moveTo(cx + s * (latW * 0.96f), 91.2f);
            latWing.cubicTo(cx + s * (latW * 1.00f), 102.0f, cx + s * (waistLatW + 4.8f), 117.0f, cx + s * (waistLatW + 1.2f), 127.5f);
            latWing.cubicTo(cx + s * (waistLatW - 1.8f), 132.0f, cx + s * (waistLatW - 4.2f), 133.5f, cx + s * (lbTopW * 0.86f), 131.0f);
            latWing.cubicTo(cx + s * 6.5f, 127.5f, cx + s * 1.6f, 125.0f, cx + s * 0.9f, 120.5f);
            latWing.cubicTo(cx + s * 7.8f, 108.5f, cx + s * (trapShX * 0.56f), 99.5f, cx + s * (trapShX * 0.58f), 95.8f);
            latWing.cubicTo(cx + s * 11.8f, 99.5f, cx + s * (latW * 0.70f), 97.5f, cx + s * (latW * 0.96f), 91.2f);
            latWing.close();
            zones.add(new MuscleZone(MuscleGroup.UPPER_BACK_LATS, false, latWing, cx + s * (waistLatW * 0.88f), 113.0f));

            // 6. REAR_DELTS & SIDE_DELTS
            float rdIn = female ? 21.0f : 25.4f;
            float rdOut = female ? 31.8f : 38.6f;
            Path rearDelt = new Path();
            rearDelt.moveTo(cx + s * rdIn, 69.2f);
            rearDelt.cubicTo(cx + s * (rdIn + 6.8f), 69.2f, cx + s * rdOut, 74.5f, cx + s * rdOut, 84.0f);
            rearDelt.cubicTo(cx + s * (rdOut - 1.6f), 91.5f, cx + s * (rdIn + 4.8f), 95.5f, cx + s * (rdIn + 1.5f), 92.5f);
            rearDelt.cubicTo(cx + s * (rdIn + 0.8f), 83.5f, cx + s * rdIn, 75.8f, cx + s * rdIn, 69.2f);
            rearDelt.close();
            zones.add(new MuscleZone(MuscleGroup.REAR_DELTS, false, rearDelt, cx + s * ((rdIn + rdOut) * 0.5f), 82.0f));

            float sdIn = female ? 30.2f : 36.8f;
            float sdOut = female ? 38.2f : 46.8f;
            Path sideDelt = new Path();
            sideDelt.moveTo(cx + s * sdIn, 70.5f);
            sideDelt.cubicTo(cx + s * (sdOut - 1.5f), 72.5f, cx + s * sdOut, 81.0f, cx + s * (sdOut - 0.5f), 92.0f);
            sideDelt.cubicTo(cx + s * (sdOut - 2.2f), 97.5f, cx + s * (sdIn + 2.5f), 98.8f, cx + s * (sdIn + 0.8f), 95.0f);
            sideDelt.cubicTo(cx + s * (sdIn + 1.0f), 85.5f, cx + s * sdIn, 77.8f, cx + s * sdIn, 70.5f);
            sideDelt.close();
            zones.add(new MuscleZone(MuscleGroup.SIDE_DELTS, false, sideDelt, cx + s * ((sdIn + sdOut) * 0.5f), 85.0f));

            // 7. TRICEPS — Separated Long Head (inner) & Lateral Head (outer horseshoe)
            float trInTop = female ? 24.0f : 29.8f;
            float trOutTop = female ? 37.8f : 46.2f;
            float trOutBot = female ? 42.2f : 50.6f;
            float trInBot = female ? 33.4f : 38.8f;
            float trSplitTop = (trInTop + trOutTop) * 0.52f;
            float trSplitBot = (trInBot + trOutBot) * 0.52f;

            Path triLong = new Path();
            triLong.moveTo(cx + s * trInTop, 94.5f);
            triLong.cubicTo(cx + s * trSplitTop, 94.0f, cx + s * (trSplitTop + 1.0f), 110.0f, cx + s * trSplitBot, 129.0f);
            triLong.cubicTo(cx + s * trInBot, 128.5f, cx + s * (trInTop + 3.5f), 117.5f, cx + s * trInTop, 94.5f);
            triLong.close();
            zones.add(new MuscleZone(MuscleGroup.TRICEPS, false, triLong, cx + s * ((trInTop + trSplitBot) * 0.5f), 112.0f));

            Path triLat = new Path();
            triLat.moveTo(cx + s * trSplitTop, 94.0f);
            triLat.cubicTo(cx + s * (trOutTop - 2.5f), 94.2f, cx + s * (trOutTop + 1.8f), 99.0f, cx + s * (trOutTop + 2.2f), 109.0f);
            triLat.cubicTo(cx + s * (trOutBot + 0.8f), 119.5f, cx + s * trOutBot, 127.2f, cx + s * trSplitBot, 129.0f);
            triLat.cubicTo(cx + s * (trSplitTop + 1.0f), 110.0f, cx + s * trSplitTop, 94.0f, cx + s * trSplitTop, 94.0f);
            triLat.close();
            zones.add(new MuscleZone(MuscleGroup.TRICEPS, false, triLat, cx + s * ((trSplitTop + trOutBot) * 0.5f), 112.0f));

            // 8. FOREARMS — Extensors
            float faInTop = trInBot;
            float faOutTop = trOutBot;
            float faOutMid = female ? 46.8f : 55.2f;
            float faOutBot = female ? 48.0f : 56.2f;
            float faInBot = female ? 41.8f : 49.0f;
            Path backForearm = new Path();
            backForearm.moveTo(cx + s * faInTop, 129.5f);
            backForearm.cubicTo(cx + s * (faOutTop - 1.5f), 127.5f, cx + s * (faOutTop + 1.8f), 131.5f, cx + s * faOutMid, 144.0f);
            backForearm.cubicTo(cx + s * (faOutMid + 1.0f), 154.5f, cx + s * faOutBot, 163.0f, cx + s * (faOutBot - 1.0f), 167.8f);
            backForearm.cubicTo(cx + s * (faInBot + 2.5f), 168.0f, cx + s * faInBot, 164.5f, cx + s * faInBot, 161.5f);
            backForearm.cubicTo(cx + s * (faInBot - 2.5f), 150.5f, cx + s * (faInTop + 1.5f), 139.0f, cx + s * faInTop, 129.5f);
            backForearm.close();
            zones.add(new MuscleZone(MuscleGroup.FOREARMS, false, backForearm, cx + s * ((faInBot + faOutMid) * 0.5f), 148.0f));

            // 9. GLUTES — Separated Gluteus Medius (upper outer fan) & Gluteus Maximus (lower curve)
            float glOutTop = female ? 25.0f : 22.8f;
            float glOutMax = female ? 28.8f : 25.4f;
            float glOutBot = female ? 25.8f : 22.8f;

            Path gluteMed = new Path();
            gluteMed.moveTo(cx + s * 6.0f, 153.2f);
            gluteMed.cubicTo(cx + s * (glOutTop - 4.5f), 150.8f, cx + s * glOutTop, 152.5f, cx + s * glOutMax, 160.0f);
            gluteMed.cubicTo(cx + s * (glOutMax - 4.5f), 161.5f, cx + s * 13.5f, 159.5f, cx + s * 6.0f, 153.2f);
            gluteMed.close();
            zones.add(new MuscleZone(MuscleGroup.GLUTES, false, gluteMed, cx + s * (glOutMax * 0.72f), 156.5f));

            Path gluteMax = new Path();
            gluteMax.moveTo(cx + s * 1.1f, 156.0f);
            gluteMax.cubicTo(cx + s * 8.5f, 153.5f, cx + s * 16.5f, 156.5f, cx + s * glOutMax, 161.2f);
            gluteMax.cubicTo(cx + s * (glOutMax + 0.5f), 173.0f, cx + s * (glOutMax + 0.2f), 179.0f, cx + s * glOutBot, 185.0f);
            gluteMax.cubicTo(cx + s * 15.8f, 189.8f, cx + s * 5.0f, 188.0f, cx + s * 1.1f, 178.5f);
            gluteMax.close();
            zones.add(new MuscleZone(MuscleGroup.GLUTES, false, gluteMax, cx + s * (female ? 14.8f : 13.2f), 172.0f));

            // 10. HAMSTRINGS — Separated Semitendinosus (inner) & Biceps Femoris (outer)
            float hInTop = female ? 3.5f : 3.8f;
            float hOutTop = female ? 25.4f : 24.2f;
            float hOutBot = female ? 18.8f : 20.0f;
            float hInBot = female ? 6.6f : 7.2f;
            float hSplitTop = (hInTop + hOutTop) * 0.50f;
            float hSplitBot = (hInBot + hOutBot) * 0.50f;

            Path semiHam = new Path();
            semiHam.moveTo(cx + s * hInTop, 184.5f);
            semiHam.cubicTo(cx + s * (hSplitTop * 0.72f), 186.5f, cx + s * hSplitTop, 186.8f, cx + s * hSplitTop, 187.0f);
            semiHam.cubicTo(cx + s * (hSplitBot + 0.4f), 205.0f, cx + s * hSplitBot, 218.0f, cx + s * hSplitBot, 224.8f);
            semiHam.cubicTo(cx + s * (hInBot + 1.5f), 225.2f, cx + s * hInBot, 224.2f, cx + s * hInBot, 222.0f);
            semiHam.cubicTo(cx + s * (hInTop + 1.2f), 209.0f, cx + s * hInTop, 196.5f, cx + s * hInTop, 184.5f);
            semiHam.close();
            zones.add(new MuscleZone(MuscleGroup.HAMSTRINGS, false, semiHam, cx + s * ((hInTop + hSplitBot) * 0.5f), 205.0f));

            Path bicepsFem = new Path();
            bicepsFem.moveTo(cx + s * hSplitTop, 187.0f);
            bicepsFem.cubicTo(cx + s * (hOutTop - 4.0f), 186.5f, cx + s * hOutTop, 184.5f, cx + s * hOutTop, 184.5f);
            bicepsFem.cubicTo(cx + s * (hOutTop + 0.6f), 198.5f, cx + s * (hOutBot + 3.4f), 212.0f, cx + s * hOutBot, 223.0f);
            bicepsFem.cubicTo(cx + s * (hSplitBot + 2.5f), 225.2f, cx + s * hSplitBot, 224.8f, cx + s * hSplitBot, 224.8f);
            bicepsFem.cubicTo(cx + s * (hSplitBot + 0.4f), 205.0f, cx + s * hSplitTop, 187.0f, cx + s * hSplitTop, 187.0f);
            bicepsFem.close();
            zones.add(new MuscleZone(MuscleGroup.HAMSTRINGS, false, bicepsFem, cx + s * ((hSplitTop + hOutBot) * 0.5f), 205.0f));

            // 11. CALVES — Separated Gastrocnemius medial/lateral diamond heads + lower Soleus
            float bcInTop = female ? 6.4f : 6.8f;
            float bcOutTop = female ? 18.0f : 19.6f;
            float bcOutMid = female ? 19.2f : 21.4f;
            float bcOutBot = female ? 13.6f : 15.0f;
            float bcInBot = female ? 8.0f : 8.6f;
            float calfMidX = (bcInTop + bcOutMid) * 0.50f;

            Path gastroMed = new Path();
            gastroMed.moveTo(cx + s * bcInTop, 239.5f);
            gastroMed.cubicTo(cx + s * (calfMidX - 1.5f), 237.5f, cx + s * calfMidX, 238.5f, cx + s * calfMidX, 245.5f);
            gastroMed.cubicTo(cx + s * calfMidX, 257.5f, cx + s * (calfMidX - 0.8f), 266.0f, cx + s * (bcInTop + 1.4f), 270.0f);
            gastroMed.cubicTo(cx + s * (bcInTop - 0.8f), 260.0f, cx + s * (bcInTop - 0.8f), 248.0f, cx + s * bcInTop, 239.5f);
            gastroMed.close();
            zones.add(new MuscleZone(MuscleGroup.CALVES, false, gastroMed, cx + s * ((bcInTop + calfMidX) * 0.5f), 253.0f));

            Path gastroLat = new Path();
            gastroLat.moveTo(cx + s * calfMidX, 240.5f);
            gastroLat.cubicTo(cx + s * (bcOutTop - 1.0f), 237.8f, cx + s * bcOutMid, 240.5f, cx + s * bcOutMid, 249.5f);
            gastroLat.cubicTo(cx + s * (bcOutMid + 0.5f), 258.5f, cx + s * (bcOutMid - 1.6f), 265.5f, cx + s * (calfMidX + 1.6f), 269.5f);
            gastroLat.cubicTo(cx + s * calfMidX, 263.5f, cx + s * calfMidX, 252.0f, cx + s * calfMidX, 240.5f);
            gastroLat.close();
            zones.add(new MuscleZone(MuscleGroup.CALVES, false, gastroLat, cx + s * ((calfMidX + bcOutMid) * 0.5f), 253.0f));

            Path soleus = new Path();
            soleus.moveTo(cx + s * (bcInTop + 1.2f), 270.5f);
            soleus.cubicTo(cx + s * calfMidX, 272.5f, cx + s * (bcOutMid - 1.8f), 266.5f, cx + s * (bcOutMid - 1.4f), 269.5f);
            soleus.cubicTo(cx + s * (bcOutBot + 2.0f), 282.0f, cx + s * bcOutBot, 291.5f, cx + s * bcOutBot, 296.5f);
            soleus.cubicTo(cx + s * ((bcInBot + bcOutBot) * 0.5f), 298.2f, cx + s * bcInBot, 297.5f, cx + s * bcInBot, 295.5f);
            soleus.cubicTo(cx + s * (bcInBot - 0.6f), 285.0f, cx + s * (bcInTop + 0.5f), 276.0f, cx + s * (bcInTop + 1.2f), 270.5f);
            soleus.close();
            zones.add(new MuscleZone(MuscleGroup.CALVES, false, soleus, cx + s * calfMidX, 283.0f));

            // Back anatomical fiber striations (lat sweep & forearm extensors)
            Path backFibers = new Path();
            backFibers.moveTo(cx + s * (latW - 4.0f), 99.0f);
            backFibers.quadTo(cx + s * (waistLatW - 1.0f), 114.0f, cx + s * 6.5f, 127.0f);
            backFibers.moveTo(cx + s * ((faInTop + faOutTop) * 0.5f), 134.0f);
            backFibers.lineTo(cx + s * ((faInBot + faOutBot) * 0.5f), 161.0f);
            fiberBaseLines.add(backFibers);
        }
    }
}
