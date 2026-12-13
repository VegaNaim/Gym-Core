package com.gymcore.app.ui.view;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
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

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Custom hardware-accelerated anatomical vector map (Front &amp; Back silhouettes side-by-side)
 * shaded proportionally by effective working sets for all 15 canonical {@link MuscleGroup}s.
 *
 * Designed in Gym Core's clean monochromatic identity with semantic accent heat shading,
 * supporting both Light and Dark themes and direct tap hit-testing per muscle region.
 */
public class BodyMuscleMapView extends View {

    public interface OnMuscleSelectedListener {
        void onMuscleSelected(@NonNull MuscleGroup muscleGroup);
    }

    private static final float SCENE_WIDTH = 360f;
    private static final float SCENE_HEIGHT = 276f;
    private static final float FRONT_CX = 95f;
    private static final float BACK_CX = 265f;

    private static final class MuscleZone {
        final MuscleGroup group;
        final Path basePath;
        final Path transformedPath = new Path();
        final Region hitRegion = new Region();
        final float baseCenterX;
        final float baseCenterY;

        MuscleZone(@NonNull MuscleGroup group, @NonNull Path basePath, float cx, float cy) {
            this.group = group;
            this.basePath = basePath;
            this.baseCenterX = cx;
            this.baseCenterY = cy;
        }
    }

    private final List<MuscleZone> zones = new ArrayList<>();
    private final List<Path> silhouetteBasePaths = new ArrayList<>();
    private final List<Path> silhouetteTransformedPaths = new ArrayList<>();
    private final List<Path> detailBaseLines = new ArrayList<>();
    private final List<Path> detailTransformedLines = new ArrayList<>();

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
        silhouetteFillPaint.setColor(ColorUtils.blendARGB(colorSurfaceElevated, colorBorderSubtle, 0.35f));

        silhouetteStrokePaint.setStyle(Paint.Style.STROKE);
        silhouetteStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        silhouetteStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        silhouetteStrokePaint.setColor(ColorUtils.blendARGB(colorBorderSubtle, colorTextMuted, 0.45f));

        zoneFillPaint.setStyle(Paint.Style.FILL);

        zoneStrokePaint.setStyle(Paint.Style.STROKE);
        zoneStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        zoneStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        zoneStrokePaint.setColor(ColorUtils.setAlphaComponent(colorTextMuted, 110));

        selectedStrokePaint.setStyle(Paint.Style.STROKE);
        selectedStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        selectedStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        selectedStrokePaint.setColor(colorTextPrimary);

        detailLinePaint.setStyle(Paint.Style.STROKE);
        detailLinePaint.setStrokeCap(Paint.Cap.ROUND);
        detailLinePaint.setColor(ColorUtils.setAlphaComponent(colorTextPrimary, 45));

        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setColor(colorTextMuted);
        labelPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        legendPaint.setTextAlign(Paint.Align.LEFT);
        legendPaint.setColor(colorTextMuted);

        swatchPaint.setStyle(Paint.Style.FILL);

        buildGeometry();
        setClickable(true);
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

        silhouetteStrokePaint.setStrokeWidth(Math.max(1.2f, 1.35f * scale));
        zoneStrokePaint.setStrokeWidth(Math.max(0.9f, 0.95f * scale));
        selectedStrokePaint.setStrokeWidth(Math.max(2.0f, 2.2f * scale));
        detailLinePaint.setStrokeWidth(Math.max(0.8f, 0.85f * scale));
        labelPaint.setTextSize(10.5f * scale);
        legendPaint.setTextSize(9.5f * scale);

        Region clip = new Region(0, 0, w, h);
        silhouetteTransformedPaths.clear();
        for (Path base : silhouetteBasePaths) {
            Path p = new Path();
            base.transform(sceneMatrix, p);
            silhouetteTransformedPaths.add(p);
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

        // Front & Back titles
        drawSceneText(canvas, getContext().getString(R.string.muscle_map_front), FRONT_CX, 15f, labelPaint);
        drawSceneText(canvas, getContext().getString(R.string.muscle_map_back), BACK_CX, 15f, labelPaint);

        // 1. Base anatomical body silhouettes (head, neck, joints, torso shell, hands, feet)
        for (Path p : silhouetteTransformedPaths) {
            canvas.drawPath(p, silhouetteFillPaint);
            canvas.drawPath(p, silhouetteStrokePaint);
        }

        // 2. Heat-colored muscle zones
        for (MuscleZone zone : zones) {
            double sets = getEffectiveSets(zone.group);
            zoneFillPaint.setColor(computeFillColor(sets));
            canvas.drawPath(zone.transformedPath, zoneFillPaint);
            canvas.drawPath(zone.transformedPath, zoneStrokePaint);
        }

        // 3. Subtle anatomical detail lines (abs midline / ribs / spine line)
        for (Path line : detailTransformedLines) {
            canvas.drawPath(line, detailLinePaint);
        }

        // 4. Crisp highlight outline on selected muscle group
        if (selectedMuscle != null) {
            for (MuscleZone zone : zones) {
                if (zone.group == selectedMuscle) {
                    canvas.drawPath(zone.transformedPath, selectedStrokePaint);
                }
            }
        }

        // 5. Compact bottom intensity legend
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
        float yTop = 258f;
        float boxSize = 9f;
        float startX = 62f;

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
            float rad = r.height() * 0.3f;
            canvas.drawRoundRect(r, rad, rad, swatchPaint);
            canvas.drawRoundRect(r, rad, rad, zoneStrokePaint);
            x += boxSize + 10f;
        }

        legendPaint.setTextAlign(Paint.Align.LEFT);
        drawSceneText(canvas, highLabel, x + 2f, yTop + 8f, legendPaint);

        // Tap prompt on right side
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
            return ColorUtils.blendARGB(colorSurfaceElevated, colorBorderSubtle, 0.18f);
        }
        if (ratio < 0.65f) {
            float t = ratio / 0.65f;
            int low = ColorUtils.blendARGB(colorSurfaceElevated, colorAccentHeat, 0.30f);
            int mid = ColorUtils.blendARGB(colorSurfaceElevated, colorAccentHeat, 0.82f);
            return ColorUtils.blendARGB(low, mid, t);
        } else {
            float t = (ratio - 0.65f) / 0.35f;
            int mid = ColorUtils.blendARGB(colorSurfaceElevated, colorAccentHeat, 0.82f);
            int high = ColorUtils.blendARGB(colorAccentHeat, colorAccentHigh, 0.45f);
            return ColorUtils.blendARGB(mid, high, t);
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
        // Check direct hit in reverse draw order so smaller front zones (e.g. adductors/delts) win cleanly
        for (int i = zones.size() - 1; i >= 0; i--) {
            MuscleZone zone = zones.get(i);
            if (zone.hitRegion.contains(ix, iy)) {
                return zone.group;
            }
        }
        // Fallback: nearest centroid within 22dp so narrow muscles remain effortless to tap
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

    // ======================== ANATOMICAL VECTOR GEOMETRY ========================

    private void buildGeometry() {
        zones.clear();
        silhouetteBasePaths.clear();
        detailBaseLines.clear();

        addBaseSilhouette(FRONT_CX);
        addBaseSilhouette(BACK_CX);

        buildFrontZones(FRONT_CX);
        buildBackZones(BACK_CX);
    }

    private void addBaseSilhouette(float cx) {
        // Head
        Path head = new Path();
        head.addOval(cx - 11.5f, 24f, cx + 11.5f, 50f, Path.Direction.CW);
        silhouetteBasePaths.add(head);

        // Neck & upper collar
        Path neck = poly(
                cx - 6f, 49f,
                cx + 6f, 49f,
                cx + 11f, 62f,
                cx - 11f, 62f
        );
        silhouetteBasePaths.add(neck);

        // Full torso base shell (fills tiny seams cleanly)
        Path torso = poly(
                cx - 25f, 62f,
                cx + 25f, 62f,
                cx + 21f, 102f,
                cx + 18f, 132f,
                cx + 22f, 146f,
                cx - 22f, 146f,
                cx - 18f, 132f,
                cx - 21f, 102f
        );
        silhouetteBasePaths.add(torso);

        // Symmetric arms/hands/knees/feet base silhouette
        for (int s : new int[]{-1, 1}) {
            // Hand
            Path hand = poly(
                    cx + s * 44f, 140f,
                    cx + s * 51f, 142f,
                    cx + s * 53f, 155f,
                    cx + s * 46f, 156f,
                    cx + s * 43f, 148f
            );
            silhouetteBasePaths.add(hand);

            // Knee cap / joint bridge
            Path knee = poly(
                    cx + s * 6f, 184f,
                    cx + s * 17.5f, 184f,
                    cx + s * 16.5f, 194f,
                    cx + s * 6.5f, 194f
            );
            silhouetteBasePaths.add(knee);

            // Ankle & foot
            Path foot = poly(
                    cx + s * 7.5f, 227f,
                    cx + s * 15f, 227f,
                    cx + s * 18.5f, 240f,
                    cx + s * 17f, 243f,
                    cx + s * 6f, 243f,
                    cx + s * 6.5f, 236f
            );
            silhouetteBasePaths.add(foot);
        }
    }

    private void buildFrontZones(float cx) {
        // ABS / CORE (center abdomen + obliques)
        Path abs = poly(
                cx - 15.5f, 90f,
                cx + 15.5f, 90f,
                cx + 17f, 114f,
                cx + 13.5f, 135f,
                cx, 142f,
                cx - 13.5f, 135f,
                cx - 17f, 114f
        );
        zones.add(new MuscleZone(MuscleGroup.ABS_CORE, abs, cx, 114f));

        // Subtle abs midline & horizontal divisions
        Path midline = new Path();
        midline.moveTo(cx, 91f);
        midline.lineTo(cx, 135f);
        midline.moveTo(cx - 10f, 102f);
        midline.lineTo(cx + 10f, 102f);
        midline.moveTo(cx - 9.5f, 114f);
        midline.lineTo(cx + 9.5f, 114f);
        midline.moveTo(cx - 8f, 125f);
        midline.lineTo(cx + 8f, 125f);
        detailBaseLines.add(midline);

        for (int s : new int[]{-1, 1}) {
            // CHEST (pectoralis major)
            Path pec = poly(
                    cx + s * 1.5f, 65f,
                    cx + s * 22.5f, 65f,
                    cx + s * 25f, 77f,
                    cx + s * 20f, 89f,
                    cx + s * 2f, 88f
            );
            zones.add(new MuscleZone(MuscleGroup.CHEST, pec, cx + s * 13f, 77f));

            // FRONT DELTS (anterior deltoid)
            Path frontDelt = poly(
                    cx + s * 21.5f, 61.5f,
                    cx + s * 31.5f, 64f,
                    cx + s * 32.5f, 77f,
                    cx + s * 24.5f, 82f,
                    cx + s * 21.5f, 71f
            );
            zones.add(new MuscleZone(MuscleGroup.FRONT_DELTS, frontDelt, cx + s * 26.5f, 72f));

            // SIDE DELTS (outer deltoid cap)
            Path sideDelt = poly(
                    cx + s * 31f, 64f,
                    cx + s * 37.5f, 70f,
                    cx + s * 39f, 82f,
                    cx + s * 32.5f, 85f,
                    cx + s * 31f, 76f
            );
            zones.add(new MuscleZone(MuscleGroup.SIDE_DELTS, sideDelt, cx + s * 35f, 75f));

            // BICEPS (front upper arm)
            Path bicep = poly(
                    cx + s * 27f, 83f,
                    cx + s * 38.5f, 83.5f,
                    cx + s * 43f, 108f,
                    cx + s * 35f, 112f,
                    cx + s * 29.5f, 99f
            );
            zones.add(new MuscleZone(MuscleGroup.BICEPS, bicep, cx + s * 35f, 97f));

            // FOREARMS (front forearm)
            Path forearm = poly(
                    cx + s * 35.5f, 112f,
                    cx + s * 43.5f, 109.5f,
                    cx + s * 50.5f, 140f,
                    cx + s * 43.5f, 141.5f,
                    cx + s * 36.5f, 125f
            );
            zones.add(new MuscleZone(MuscleGroup.FOREARMS, forearm, cx + s * 42.5f, 126f));

            // QUADS (anterior thigh sweep)
            Path quad = poly(
                    cx + s * 10f, 141f,
                    cx + s * 22.5f, 143f,
                    cx + s * 23.5f, 165f,
                    cx + s * 18.5f, 185f,
                    cx + s * 6.5f, 185f,
                    cx + s * 9.5f, 166f
            );
            zones.add(new MuscleZone(MuscleGroup.QUADS, quad, cx + s * 15.5f, 164f));

            // ADDUCTORS (inner thigh)
            Path adductor = poly(
                    cx + s * 1.8f, 143f,
                    cx + s * 10.5f, 141.5f,
                    cx + s * 9.2f, 168f,
                    cx + s * 6.5f, 181f,
                    cx + s * 2.5f, 173f
            );
            zones.add(new MuscleZone(MuscleGroup.ADDUCTORS, adductor, cx + s * 6.2f, 159f));

            // CALVES (front lower leg contour)
            Path calf = poly(
                    cx + s * 6.8f, 193f,
                    cx + s * 16.8f, 193f,
                    cx + s * 18.5f, 209f,
                    cx + s * 15f, 228f,
                    cx + s * 7.5f, 228f,
                    cx + s * 6f, 211f
            );
            zones.add(new MuscleZone(MuscleGroup.CALVES, calf, cx + s * 12f, 210f));
        }
    }

    private void buildBackZones(float cx) {
        // UPPER BACK & LATS (trapezius + rhomboids + latissimus dorsi V-taper)
        Path upperBackLats = poly(
                cx - 10f, 59f,
                cx + 10f, 59f,
                cx + 22f, 65f,
                cx + 25f, 83f,
                cx + 19.5f, 108f,
                cx + 13.5f, 113f,
                cx, 110f,
                cx - 13.5f, 113f,
                cx - 19.5f, 108f,
                cx - 25f, 83f,
                cx - 22f, 65f
        );
        zones.add(new MuscleZone(MuscleGroup.UPPER_BACK_LATS, upperBackLats, cx, 84f));

        // Spine & scapular contour detail
        Path spine = new Path();
        spine.moveTo(cx, 61f);
        spine.lineTo(cx, 130f);
        detailBaseLines.add(spine);

        // LOWER BACK (erector spinae / lumbar region)
        Path lowerBack = poly(
                cx - 13.5f, 112f,
                cx, 110f,
                cx + 13.5f, 112f,
                cx + 15.5f, 131f,
                cx, 133f,
                cx - 15.5f, 131f
        );
        zones.add(new MuscleZone(MuscleGroup.LOWER_BACK, lowerBack, cx, 122f));

        for (int s : new int[]{-1, 1}) {
            // REAR DELTS (posterior deltoid)
            Path rearDelt = poly(
                    cx + s * 20.5f, 62f,
                    cx + s * 31.5f, 64f,
                    cx + s * 32.5f, 78f,
                    cx + s * 24.5f, 82f,
                    cx + s * 20.5f, 73f
            );
            zones.add(new MuscleZone(MuscleGroup.REAR_DELTS, rearDelt, cx + s * 26.5f, 72f));

            // SIDE DELTS (outer deltoid edge visible from back)
            Path sideDelt = poly(
                    cx + s * 31f, 64f,
                    cx + s * 37.5f, 70f,
                    cx + s * 39f, 82f,
                    cx + s * 32.5f, 85f,
                    cx + s * 31f, 76f
            );
            zones.add(new MuscleZone(MuscleGroup.SIDE_DELTS, sideDelt, cx + s * 35f, 75f));

            // TRICEPS (posterior upper arm)
            Path tricep = poly(
                    cx + s * 26.5f, 83f,
                    cx + s * 38.5f, 83.5f,
                    cx + s * 43f, 108.5f,
                    cx + s * 34.5f, 112f,
                    cx + s * 28.5f, 99f
            );
            zones.add(new MuscleZone(MuscleGroup.TRICEPS, tricep, cx + s * 34.5f, 97f));

            // FOREARMS (posterior forearm)
            Path forearm = poly(
                    cx + s * 35.5f, 112f,
                    cx + s * 43.5f, 109.5f,
                    cx + s * 50.5f, 140f,
                    cx + s * 43.5f, 141.5f,
                    cx + s * 36.5f, 125f
            );
            zones.add(new MuscleZone(MuscleGroup.FOREARMS, forearm, cx + s * 42.5f, 126f));

            // GLUTES (gluteus maximus)
            Path glute = poly(
                    cx + s * 1.2f, 132f,
                    cx + s * 18.5f, 131.5f,
                    cx + s * 23f, 144f,
                    cx + s * 21f, 156f,
                    cx + s * 8f, 157f,
                    cx + s * 1.2f, 152f
            );
            zones.add(new MuscleZone(MuscleGroup.GLUTES, glute, cx + s * 12f, 144f));

            // HAMSTRINGS (posterior thigh)
            Path ham = poly(
                    cx + s * 4f, 156.5f,
                    cx + s * 21.5f, 156f,
                    cx + s * 21f, 173f,
                    cx + s * 17.5f, 185.5f,
                    cx + s * 6f, 185.5f,
                    cx + s * 4.5f, 171f
            );
            zones.add(new MuscleZone(MuscleGroup.HAMSTRINGS, ham, cx + s * 12.5f, 171f));

            // CALVES (gastrocnemius & soleus)
            Path calf = poly(
                    cx + s * 6.5f, 192.5f,
                    cx + s * 17f, 192.5f,
                    cx + s * 19.5f, 207f,
                    cx + s * 15f, 228f,
                    cx + s * 7.5f, 228f,
                    cx + s * 5.5f, 207f
            );
            zones.add(new MuscleZone(MuscleGroup.CALVES, calf, cx + s * 12f, 209f));
        }
    }

    private static Path poly(float... coords) {
        Path p = new Path();
        if (coords.length >= 2) {
            p.moveTo(coords[0], coords[1]);
            for (int i = 2; i < coords.length - 1; i += 2) {
                p.lineTo(coords[i], coords[i + 1]);
            }
            p.close();
        }
        return p;
    }
}
