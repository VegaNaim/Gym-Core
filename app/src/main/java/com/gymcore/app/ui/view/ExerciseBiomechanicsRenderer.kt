package com.gymcore.app.ui.view

import android.graphics.Canvas
import com.gymcore.app.ui.view.ExerciseVectorMotionView.MovementType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 56 dedicated 1-to-1 anatomical & biomechanical exercise scenes rendered via
 * [ExerciseVectorMotionView] apparatus helpers and verified 2-bone inverse kinematics.
 *
 * Coordinate convention: Android Canvas (X right, Y down), stage 260 x 176.
 * Phase convention across every exercise:
 * - `p = 0.0`: stretched / eccentric starting position
 * - `p = 1.0`: peak concentric contraction
 * - `concentric = true`: moving 0 -> 1 (muscle highlight intensifies)
 */
internal object ExerciseBiomechanicsRenderer {

    @JvmStatic
    fun draw(
        v: ExerciseVectorMotionView,
        c: Canvas,
        type: MovementType,
        p: Float,
        con: Boolean
    ) {
        when (type) {
            // Chest (11)
            MovementType.BENCH_PRESS_FLAT -> drawBenchPressFlat(v, c, p, con)
            MovementType.DUMBBELL_BENCH_PRESS -> drawDumbbellBenchPress(v, c, p, con)
            MovementType.FLOOR_PRESS -> drawFloorPress(v, c, p, con)
            MovementType.MACHINE_CHEST_PRESS -> drawMachineChestPress(v, c, p, con)
            MovementType.DUMBBELL_INCLINE_PRESS -> drawDumbbellInclinePress(v, c, p, con)
            MovementType.BARBELL_INCLINE_PRESS -> drawBarbellInclinePress(v, c, p, con)
            MovementType.DUMBBELL_CHEST_FLY -> drawDumbbellChestFly(v, c, p, con)
            MovementType.CABLE_CROSSOVER_FLY -> drawCableCrossoverFly(v, c, p, con)
            MovementType.PEC_DECK_FLY -> drawPecDeckFly(v, c, p, con)
            MovementType.DIPS -> drawDips(v, c, p, con)
            MovementType.PUSH_UP -> drawPushUp(v, c, p, con)
            // Shoulders (7)
            MovementType.BARBELL_OVERHEAD_PRESS -> drawBarbellOverheadPress(v, c, p, con)
            MovementType.DUMBBELL_OVERHEAD_PRESS -> drawDumbbellOverheadPress(v, c, p, con)
            MovementType.ARNOLD_PRESS -> drawArnoldPress(v, c, p, con)
            MovementType.DUMBBELL_LATERAL_RAISE -> drawDumbbellLateralRaise(v, c, p, con)
            MovementType.CABLE_LATERAL_RAISE -> drawCableLateralRaise(v, c, p, con)
            MovementType.REAR_DELT_FLY -> drawRearDeltFly(v, c, p, con)
            MovementType.FACE_PULL -> drawFacePull(v, c, p, con)
            // Back (9)
            MovementType.PULL_UP -> drawPullUp(v, c, p, con, false)
            MovementType.WEIGHTED_PULL_UP -> drawPullUp(v, c, p, con, true)
            MovementType.LAT_PULLDOWN -> drawLatPulldown(v, c, p, con)
            MovementType.BARBELL_BENT_ROW -> drawBarbellBentRow(v, c, p, con)
            MovementType.DUMBBELL_BENT_ROW -> drawDumbbellBentRow(v, c, p, con)
            MovementType.PENDLAY_ROW -> drawPendlayRow(v, c, p, con)
            MovementType.SEATED_CABLE_ROW -> drawSeatedCableRow(v, c, p, con)
            MovementType.ONE_ARM_DUMBBELL_ROW -> drawOneArmDumbbellRow(v, c, p, con)
            MovementType.CHEST_SUPPORTED_ROW -> drawChestSupportedRow(v, c, p, con)
            // Biceps & Triceps (8)
            MovementType.BARBELL_BICEP_CURL -> drawBarbellBicepCurl(v, c, p, con)
            MovementType.DUMBBELL_BICEP_CURL -> drawDumbbellBicepCurl(v, c, p, con)
            MovementType.INCLINE_DUMBBELL_CURL -> drawInclineDumbbellCurl(v, c, p, con)
            MovementType.HAMMER_CURL -> drawHammerCurl(v, c, p, con)
            MovementType.PREACHER_CURL -> drawPreacherCurl(v, c, p, con)
            MovementType.TRICEP_PUSHDOWN -> drawTricepPushdown(v, c, p, con)
            MovementType.SKULLCRUSHER -> drawSkullcrusher(v, c, p, con)
            MovementType.OVERHEAD_TRICEP_EXTENSION -> drawOverheadTricepExtension(v, c, p, con)
            // Legs, Glutes & Calves (17)
            MovementType.BACK_SQUAT -> drawBackSquat(v, c, p, con)
            MovementType.FRONT_SQUAT -> drawFrontSquat(v, c, p, con)
            MovementType.GOBLET_SQUAT -> drawGobletSquat(v, c, p, con)
            MovementType.LEG_PRESS -> drawLegPress(v, c, p, con)
            MovementType.BULGARIAN_SPLIT_SQUAT -> drawBulgarianSplitSquat(v, c, p, con)
            MovementType.WALKING_LUNGE -> drawWalkingLunge(v, c, p, con)
            MovementType.LEG_EXTENSION -> drawLegExtension(v, c, p, con)
            MovementType.CONVENTIONAL_DEADLIFT -> drawConventionalDeadlift(v, c, p, con)
            MovementType.SUMO_DEADLIFT -> drawSumoDeadlift(v, c, p, con)
            MovementType.ROMANIAN_DEADLIFT -> drawRomanianDeadlift(v, c, p, con, false)
            MovementType.DUMBBELL_ROMANIAN_DEADLIFT -> drawRomanianDeadlift(v, c, p, con, true)
            MovementType.LEG_CURL -> drawLyingLegCurl(v, c, p, con)
            MovementType.SEATED_LEG_CURL -> drawSeatedLegCurl(v, c, p, con)
            MovementType.HIP_THRUST -> drawHipThrust(v, c, p, con)
            MovementType.GLUTE_BRIDGE -> drawGluteBridge(v, c, p, con)
            MovementType.CALF_RAISE -> drawCalfRaise(v, c, p, con)
            MovementType.SEATED_CALF_RAISE -> drawSeatedCalfRaise(v, c, p, con)
            // Core (4)
            MovementType.CORE_PLANK -> drawCorePlank(v, c, p, con)
            MovementType.CABLE_CRUNCH -> drawCableCrunch(v, c, p, con)
            MovementType.HANGING_LEG_RAISE -> drawHangingLegRaise(v, c, p, con)
            MovementType.CRUNCH_LEG_RAISE -> drawCrunchLegRaise(v, c, p, con)
            MovementType.GENERIC_DUMBBELL -> drawGenericDumbbell(v, c, p, con)
        }
    }

    // ==================== 1–11. CHEST ====================

    /** 1. BENCH_PRESS_FLAT: Flat bench with rack + Olympic barbell pressing over mid-chest.
     *  IK bendSign = +1f keeps elbows tucked DOWN & TOWARD RIBS (never backward toward head). */
    private fun drawBenchPressFlat(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 162f)
        v.drawFlatBench(c, 58f, 174f, 122f, 162f, true)

        v.drawMotionLine(c, 118f, 98f, 110f, 46f, p, con)
        v.drawMuscleZone(c, 110f, 112f, 17f, 10f, -6f, p, con)

        v.drawHead(c, 68f, 109f, 9.5f)
        v.drawPolyline(c, 82f, 115f, 152f, 115f, 184f, 136f, 190f, 160f)
        v.drawJoint(c, 152f, 115f)
        v.drawJoint(c, 184f, 136f)

        val shX = 98f
        val shY = 115f
        // Slight natural J-curve: bottom over mid-lower sternum (118,98), lockout over shoulders (110,48)
        val barX = lerp(118f, 110f, p)
        val barY = lerp(98f, 48f, p)
        v.solveTwoBoneIK(shX, shY, barX, barY, 36f, 36f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], barX, barY)
        v.drawFocalJoint(c, shX, shY, p)
        v.drawJoint(c, v.ikOut[0], v.ikOut[1])
        v.drawOlympicBarbell(c, barX, barY, barX, barY, 15f)
    }

    /** 2. DUMBBELL_BENCH_PRESS: Flat bench (no rack) pressing twin dumbbells with +1f elbow tuck. */
    private fun drawDumbbellBenchPress(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 162f)
        v.drawFlatBench(c, 58f, 174f, 122f, 162f, false)

        v.drawMotionLine(c, 118f, 96f, 110f, 44f, p, con)
        v.drawMuscleZone(c, 110f, 112f, 17f, 10f, -6f, p, con)

        v.drawHead(c, 68f, 109f, 9.5f)
        v.drawPolyline(c, 82f, 115f, 152f, 115f, 184f, 136f, 190f, 160f)
        v.drawJoint(c, 152f, 115f)

        val shX = 98f
        val shY = 115f
        val handX = lerp(118f, 110f, p)
        val handY = lerp(96f, 46f, p)

        // Far arm & dumbbell offset slightly for clear dual-dumbbell depth
        val farHandX = handX + 7f
        val farHandY = handY - 5f
        v.solveTwoBoneIK(shX + 4f, shY - 2f, farHandX, farHandY, 36f, 36f, +1f)
        v.drawSecondaryLimb(c, shX + 4f, shY - 2f, v.ikOut[0], v.ikOut[1])
        v.drawSecondaryLimb(c, v.ikOut[0], v.ikOut[1], farHandX, farHandY)
        v.drawDumbbells(c, farHandX, farHandY, 0f, Float.NaN, Float.NaN, 0f)

        // Near arm & dumbbell
        v.solveTwoBoneIK(shX, shY, handX, handY, 36f, 36f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], handX, handY)
        v.drawFocalJoint(c, shX, shY, p)
        v.drawJoint(c, v.ikOut[0], v.ikOut[1])
        v.drawDumbbells(c, handX, handY, 0f, Float.NaN, Float.NaN, 0f)
    }

    /** 3. FLOOR_PRESS: Supine on floor mat with bent knees; triceps stop on mat (truncated ROM). */
    private fun drawFloorPress(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloorMat(c, 40f, 212f, 156f)

        v.drawMotionLine(c, 118f, 114f, 110f, 78f, p, con)
        v.drawMuscleZone(c, 108f, 139f, 17f, 9f, -4f, p, con)

        // Supine on floor mat with knees bent and feet planted flat
        v.drawHead(c, 64f, 141f, 9f)
        v.drawPolyline(c, 78f, 146f, 144f, 146f, 172f, 118f, 194f, 150f)
        v.drawJoint(c, 144f, 146f)
        v.drawJoint(c, 172f, 118f)

        val shX = 94f
        val shY = 145f
        val handX = lerp(118f, 110f, p)
        val handY = lerp(114f, 80f, p)

        // Far arm & dumbbell
        val farHandX = handX + 7f
        val farHandY = handY - 5f
        v.solveTwoBoneIK(shX + 4f, shY - 2f, farHandX, farHandY, 34f, 34f, +1f)
        v.drawSecondaryLimb(c, shX + 4f, shY - 2f, v.ikOut[0], v.ikOut[1])
        v.drawSecondaryLimb(c, v.ikOut[0], v.ikOut[1], farHandX, farHandY)
        v.drawDumbbells(c, farHandX, farHandY, 0f, Float.NaN, Float.NaN, 0f)

        // Near arm: elbow stops right on floor mat (~146) at p=0
        v.solveTwoBoneIK(shX, shY, handX, handY, 34f, 34f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], handX, handY)
        v.drawFocalJoint(c, v.ikOut[0], v.ikOut[1], p)
        v.drawJoint(c, shX, shY)
        v.drawDumbbells(c, handX, handY, 0f, Float.NaN, Float.NaN, 0f)
    }

    /** 4. MACHINE_CHEST_PRESS: Seated horizontal chest press machine with rear weight stack. */
    private fun drawMachineChestPress(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawSeatedPressMachine(c, 58f, 86f, 134f, 122f, 164f)

        v.drawMotionLine(c, 120f, 82f, 164f, 82f, p, con)
        v.drawMuscleZone(c, 108f, 84f, 13f, 12f, 0f, p, con)

        // Seated athlete facing right with back pinned to vertical pad
        v.drawHead(c, 98f, 52f, 9.5f)
        v.drawPolyline(c, 96f, 64f, 98f, 118f, 144f, 120f, 148f, 162f)
        v.drawJoint(c, 98f, 118f)
        v.drawJoint(c, 144f, 120f)

        val shX = 96f
        val shY = 76f
        val handX = lerp(120f, 160f, p)
        val handY = 82f

        // Articulated machine press lever descending from overhead pivot (108, 44) to handle
        c.drawLine(108f, 44f, handX + 4f, handY - 6f, v.equipmentStroke)
        c.drawLine(handX + 4f, handY - 6f, handX, handY + 6f, v.barStroke)
        v.drawPlate(c, handX, handY, 5.5f)

        v.solveTwoBoneIK(shX, shY, handX, handY, 33f, 33f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], handX, handY)
        v.drawFocalJoint(c, shX, shY, p)
        v.drawJoint(c, v.ikOut[0], v.ikOut[1])
    }

    /** 5. DUMBBELL_INCLINE_PRESS: ~32° incline bench pressing TWO dumbbells with +1f elbow tuck. */
    private fun drawDumbbellInclinePress(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 162f)
        v.drawInclineBench(c, 136f, 128f, 32f, 70f, 38f, 162f)

        v.drawMotionLine(c, 126f, 78f, 118f, 28f, p, con)
        v.drawMuscleZone(c, 112f, 94f, 15f, 9f, -32f, p, con)

        v.drawHead(c, 82f, 74f, 9.5f)
        v.drawPolyline(c, 94f, 86f, 146f, 122f, 180f, 124f, 192f, 160f)
        v.drawJoint(c, 146f, 122f)
        v.drawJoint(c, 180f, 124f)

        val shX = 104f
        val shY = 93f
        val handX = lerp(126f, 118f, p)
        val handY = lerp(78f, 30f, p)

        // Far arm & second dumbbell
        val farHandX = handX + 7f
        val farHandY = handY - 4f
        v.solveTwoBoneIK(shX + 4f, shY - 2f, farHandX, farHandY, 34f, 34f, +1f)
        v.drawSecondaryLimb(c, shX + 4f, shY - 2f, v.ikOut[0], v.ikOut[1])
        v.drawSecondaryLimb(c, v.ikOut[0], v.ikOut[1], farHandX, farHandY)
        v.drawDumbbells(c, farHandX, farHandY, 0f, Float.NaN, Float.NaN, 0f)

        // Near arm & dumbbell (elbows tucked cleanly down/toward ribs, forearms vertical at bottom)
        v.solveTwoBoneIK(shX, shY, handX, handY, 34f, 34f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], handX, handY)
        v.drawFocalJoint(c, shX, shY, p)
        v.drawJoint(c, v.ikOut[0], v.ikOut[1])
        v.drawDumbbells(c, handX, handY, 0f, Float.NaN, Float.NaN, 0f)
    }

    /** 6. BARBELL_INCLINE_PRESS: ~32° incline bench WITH rack + Olympic barbell over upper chest. */
    private fun drawBarbellInclinePress(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 162f)
        v.drawInclineBench(c, 136f, 128f, 32f, 70f, 38f, 162f)
        v.drawInclineRack(c, 74f, 26f, 162f)

        v.drawMotionLine(c, 126f, 78f, 116f, 28f, p, con)
        v.drawMuscleZone(c, 112f, 94f, 15f, 9f, -32f, p, con)

        v.drawHead(c, 82f, 74f, 9.5f)
        v.drawPolyline(c, 94f, 86f, 146f, 122f, 180f, 124f, 192f, 160f)
        v.drawJoint(c, 146f, 122f)
        v.drawJoint(c, 180f, 124f)

        val shX = 104f
        val shY = 93f
        val barX = lerp(126f, 116f, p)
        val barY = lerp(78f, 28f, p)
        v.solveTwoBoneIK(shX, shY, barX, barY, 34f, 34f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], barX, barY)
        v.drawFocalJoint(c, shX, shY, p)
        v.drawJoint(c, v.ikOut[0], v.ikOut[1])
        v.drawOlympicBarbell(c, barX, barY, barX, barY, 14.5f)
    }

    /** 7. DUMBBELL_CHEST_FLY: Supine on flat bench (head-on view) sweeping wide semicircular arcs. */
    private fun drawDumbbellChestFly(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val cx = 130f
        v.drawPad(c, cx - 20f, 110f, cx + 20f, 122f, 4f)
        c.drawLine(cx, 122f, cx, 164f, v.equipmentStroke)
        c.drawLine(cx - 24f, 164f, cx + 24f, 164f, v.equipmentStroke)

        val lShX = cx - 18f
        val rShX = cx + 18f
        val shY = 102f
        val arcR = 54f

        v.drawMotionArc(c, lShX, shY, arcR, 174f, -104f, p, con)
        v.drawMotionArc(c, rShX, shY, arcR, 6f, -76f, p, con)
        v.drawMuscleZone(c, cx, 98f, 24f, 12f, 0f, p, con)

        v.drawSecondaryLimb(c, cx - 14f, 118f, cx - 34f, 134f)
        v.drawSecondaryLimb(c, cx - 34f, 134f, cx - 34f, 162f)
        v.drawSecondaryLimb(c, cx + 14f, 118f, cx + 34f, 134f)
        v.drawSecondaryLimb(c, cx + 34f, 134f, cx + 34f, 162f)
        c.drawLine(lShX, shY, rShX, shY, v.bodyStroke)
        v.drawHead(c, cx, 98f, 9f)

        val lDeg = lerp(174f, -104f, p)
        val rDeg = lerp(6f, -76f, p)
        val lRad = Math.toRadians(lDeg.toDouble())
        val rRad = Math.toRadians(rDeg.toDouble())
        val lHandX = lShX + cos(lRad).toFloat() * arcR
        val lHandY = shY + sin(lRad).toFloat() * arcR
        val rHandX = rShX + cos(rRad).toFloat() * arcR
        val rHandY = shY + sin(rRad).toFloat() * arcR

        v.solveTwoBoneIK(lShX, shY, lHandX, lHandY, 30f, 28f, -1f)
        v.drawPolyline(c, lShX, shY, v.ikOut[0], v.ikOut[1], lHandX, lHandY)
        v.solveTwoBoneIK(rShX, shY, rHandX, rHandY, 30f, 28f, +1f)
        v.drawPolyline(c, rShX, shY, v.ikOut[0], v.ikOut[1], rHandX, rHandY)

        v.drawFocalJoint(c, lShX, shY, p)
        v.drawFocalJoint(c, rShX, shY, p)
        v.drawDumbbells(c, lHandX, lHandY, lDeg + 90f, rHandX, rHandY, rDeg + 90f)
    }

    /** 8. CABLE_CROSSOVER_FLY: Dual high-pulley towers + standing athlete sweeping handles to chest.
     *  IK bendSign = +1f (left) / -1f (right) keeps elbows wide outside hands (never crossed). */
    private fun drawCableCrossoverFly(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawDualCableCrossoverRig(c, 34f, 226f, 18f, 164f)

        val cx = 130f
        val shY = 66f
        val lShX = cx - 18f
        val rShX = cx + 18f

        v.drawMotionArc(c, lShX, shY, 44f, 170f, 76f, p, con)
        v.drawMotionArc(c, rShX, shY, 44f, 10f, 104f, p, con)
        v.drawMuscleZone(c, cx, 78f, 22f, 11f, 0f, p, con)

        v.drawHead(c, cx, 42f, 9.5f)
        c.drawLine(lShX, shY, rShX, shY, v.bodyStroke)
        c.drawLine(cx, 54f, cx, 112f, v.bodyStroke)
        v.drawPolyline(c, cx, 112f, cx - 14f, 138f, cx - 18f, 162f)
        v.drawPolyline(c, cx, 112f, cx + 14f, 138f, cx + 16f, 162f)

        val lRad = Math.toRadians(lerp(168f, 76f, p).toDouble())
        val rRad = Math.toRadians(lerp(12f, 104f, p).toDouble())
        val lHandX = lShX + cos(lRad).toFloat() * 44f
        val lHandY = shY + sin(lRad).toFloat() * 44f
        val rHandX = rShX + cos(rRad).toFloat() * 44f
        val rHandY = shY + sin(rRad).toFloat() * 44f

        c.drawLine(42f, 26f, lHandX, lHandY, v.cableStroke)
        c.drawLine(218f, 26f, rHandX, rHandY, v.cableStroke)

        v.solveTwoBoneIK(lShX, shY, lHandX, lHandY, 26f, 24f, +1f)
        v.drawPolyline(c, lShX, shY, v.ikOut[0], v.ikOut[1], lHandX, lHandY)
        v.solveTwoBoneIK(rShX, shY, rHandX, rHandY, 26f, 24f, -1f)
        v.drawPolyline(c, rShX, shY, v.ikOut[0], v.ikOut[1], rHandX, rHandY)

        v.drawFocalJoint(c, lShX, shY, p)
        v.drawFocalJoint(c, rShX, shY, p)
        v.drawPlate(c, lHandX, lHandY, 5.5f)
        v.drawPlate(c, rHandX, rHandY, 5.5f)
    }

    /** 9. PEC_DECK_FLY: Front-view seated Pec Deck machine with pivoted lever pads sweeping inward. */
    private fun drawPecDeckFly(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val cx = 130f
        v.drawPecDeckMachine(c, cx, 22f, 164f)

        val shY = 74f
        val lShX = cx - 18f
        val rShX = cx + 18f

        // Horizontal sweeping motion lines from wide out to sternum center
        v.drawMotionLine(c, 66f, 76f, 114f, 76f, p, con)
        v.drawMotionLine(c, 194f, 76f, 146f, 76f, p, con)
        v.drawMuscleZone(c, cx, 84f, 22f, 11f, 0f, p, con)

        // Seated athlete front view
        v.drawHead(c, cx, 48f, 9.5f)
        c.drawLine(lShX, shY, rShX, shY, v.bodyStroke)
        c.drawLine(cx, 60f, cx, 116f, v.bodyStroke)
        v.drawPolyline(c, cx - 12f, 116f, cx - 22f, 134f, cx - 22f, 162f)
        v.drawPolyline(c, cx + 12f, 116f, cx + 22f, 134f, cx + 22f, 162f)

        val lHandX = lerp(68f, 116f, p)
        val rHandX = lerp(192f, 144f, p)
        val handY = lerp(74f, 78f, p)

        // Pivoted Pec Deck lever arms & cushioned forearm pads descending from overhead cams
        c.drawLine(cx - 44f, 28f, lHandX, handY - 12f, v.equipmentStroke)
        c.drawLine(cx + 44f, 28f, rHandX, handY - 12f, v.equipmentStroke)
        v.drawPad(c, lHandX - 5f, handY - 14f, lHandX + 5f, handY + 14f, 3f)
        v.drawPad(c, rHandX - 5f, handY - 14f, rHandX + 5f, handY + 14f, 3f)

        // Elbows stay wide and bent smoothly against the pads
        val lElX = lerp(84f, 100f, p)
        val rElX = lerp(176f, 160f, p)
        val elY = lerp(88f, 92f, p)
        v.drawPolyline(c, lShX, shY, lElX, elY, lHandX, handY)
        v.drawPolyline(c, rShX, shY, rElX, elY, rHandX, handY)

        v.drawFocalJoint(c, lShX, shY, p)
        v.drawFocalJoint(c, rShX, shY, p)
    }

    /** 10. DIPS: Parallel dip bars + suspended athlete.
     *  IK bendSign = +1f (left) / -1f (right) bends elbows UPWARD above the parallel bars. */
    private fun drawDips(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawParallelBars(c, 78f, 182f, 88f, 164f)

        v.drawMotionLine(c, 130f, 148f, 130f, 114f, p, con)

        val lift = lerp(26f, 0f, p)
        val shY = 58f + lift

        v.drawMuscleZone(c, 130f, shY + 16f, 16f, 10f, 0f, p, con)
        v.drawMuscleZone(c, 98f, shY + 8f, 7f, 12f, 16f, p, con)
        v.drawMuscleZone(c, 162f, shY + 8f, 7f, 12f, -16f, p, con)

        v.drawHead(c, 130f, 34f + lift, 9.5f)
        c.drawLine(108f, shY, 152f, shY, v.bodyStroke)
        c.drawLine(130f, 46f + lift, 130f, 104f + lift, v.bodyStroke)
        v.drawPolyline(c, 130f, 104f + lift, 120f, 132f + lift, 128f, 144f + lift)
        v.drawPolyline(c, 130f, 104f + lift, 140f, 132f + lift, 132f, 144f + lift)

        v.solveTwoBoneIK(108f, shY, 88f, 88f, 24f, 24f, +1f)
        val lElX = v.ikOut[0]
        val lElY = v.ikOut[1]
        v.drawPolyline(c, 108f, shY, lElX, lElY, 88f, 88f)

        v.solveTwoBoneIK(152f, shY, 172f, 88f, 24f, 24f, -1f)
        val rElX = v.ikOut[0]
        val rElY = v.ikOut[1]
        v.drawPolyline(c, 152f, shY, rElX, rElY, 172f, 88f)

        v.drawFocalJoint(c, lElX, lElY, p)
        v.drawFocalJoint(c, rElX, rElY, p)
    }

    /** 11. PUSH_UP: Floor mat + rigid prone plank; elbows tuck ~45° back & up behind torso. */
    private fun drawPushUp(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloorMat(c, 38f, 212f, 154f)
        v.drawMotionLine(c, 166f, 128f, 166f, 84f, p, con)

        val shX = 168f
        val shY = lerp(128f, 88f, p)
        val hipX = 112f
        val hipY = lerp(136f, 114f, p)
        val toeX = 50f
        val toeY = 148f
        val handX = 158f
        val handY = 148f

        v.drawMuscleZone(c, shX - 8f, shY + 10f, 15f, 10f, 15f, p, con)

        v.drawHead(c, shX + 18f, shY - 8f, 9f)
        v.drawPolyline(c, toeX, toeY, hipX, hipY, shX, shY)
        v.solveTwoBoneIK(shX, shY, handX, handY, 31f, 31f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], handX, handY)
        v.drawFocalJoint(c, v.ikOut[0], v.ikOut[1], p)
        v.drawJoint(c, hipX, hipY)
    }

    // ==================== 12–18. SHOULDERS ====================

    /** 12. BARBELL_OVERHEAD_PRESS: Standing upright pressing full Olympic barbell overhead. */
    private fun drawBarbellOverheadPress(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val cx = 130f

        v.drawMotionLine(c, cx - 36f, 70f, cx - 36f, 22f, p, con)
        v.drawMotionLine(c, cx + 36f, 70f, cx + 36f, 22f, p, con)

        v.drawMuscleZone(c, cx - 18f, 76f, 11f, 11f, 0f, p, con)
        v.drawMuscleZone(c, cx + 18f, 76f, 11f, 11f, 0f, p, con)

        v.drawHead(c, cx, 54f, 9.5f)
        c.drawLine(cx - 18f, 76f, cx + 18f, 76f, v.bodyStroke)
        c.drawLine(cx, 66f, cx, 118f, v.bodyStroke)
        v.drawPolyline(c, cx, 118f, cx - 13f, 142f, cx - 15f, 162f)
        v.drawPolyline(c, cx, 118f, cx + 13f, 142f, cx + 15f, 162f)

        val barY = lerp(70f, 24f, p)
        v.solveTwoBoneIK(cx - 18f, 76f, cx - 36f, barY, 30f, 30f, -1f)
        v.drawPolyline(c, cx - 18f, 76f, v.ikOut[0], v.ikOut[1], cx - 36f, barY)
        v.solveTwoBoneIK(cx + 18f, 76f, cx + 36f, barY, 30f, 30f, +1f)
        v.drawPolyline(c, cx + 18f, 76f, v.ikOut[0], v.ikOut[1], cx + 36f, barY)

        v.drawFocalJoint(c, cx - 18f, 76f, p)
        v.drawFocalJoint(c, cx + 18f, 76f, p)
        v.drawOlympicBarbell(c, cx - 64f, barY, cx + 64f, barY, 11f)
    }

    /** 13. DUMBBELL_OVERHEAD_PRESS: Seated vertical bench pressing TWO independent dumbbells in converging arc. */
    private fun drawDumbbellOverheadPress(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val cx = 130f
        v.drawVerticalBenchFront(c, cx, 62f, 118f, 164f)

        // Slightly converging vertical press trajectories
        v.drawMotionLine(c, cx - 44f, 68f, cx - 26f, 22f, p, con)
        v.drawMotionLine(c, cx + 44f, 68f, cx + 26f, 22f, p, con)

        v.drawMuscleZone(c, cx - 18f, 76f, 11f, 11f, 0f, p, con)
        v.drawMuscleZone(c, cx + 18f, 76f, 11f, 11f, 0f, p, con)

        // Seated athlete front view
        v.drawFrontTorso(c, cx, 76f, 118f, 18f)
        v.drawHead(c, cx, 54f, 9.5f)
        v.drawPolyline(c, cx - 12f, 118f, cx - 22f, 136f, cx - 22f, 162f)
        v.drawPolyline(c, cx + 12f, 118f, cx + 22f, 136f, cx + 22f, 162f)

        val lHandX = lerp(cx - 44f, cx - 26f, p)
        val rHandX = lerp(cx + 44f, cx + 26f, p)
        val handY = lerp(68f, 24f, p)

        v.solveTwoBoneIK(cx - 18f, 76f, lHandX, handY, 29f, 29f, -1f)
        v.drawPolyline(c, cx - 18f, 76f, v.ikOut[0], v.ikOut[1], lHandX, handY)
        v.solveTwoBoneIK(cx + 18f, 76f, rHandX, handY, 29f, 29f, +1f)
        v.drawPolyline(c, cx + 18f, 76f, v.ikOut[0], v.ikOut[1], rHandX, handY)

        v.drawFocalJoint(c, cx - 18f, 76f, p)
        v.drawFocalJoint(c, cx + 18f, 76f, p)
        // Two independent dumbbells (ZERO long barbell!)
        v.drawDumbbells(c, lHandX, handY, lerp(-8f, 4f, p), rHandX, handY, lerp(8f, -4f, p))
    }

    /** 14. ARNOLD_PRESS: Seated press rotating twin dumbbells from front-of-chin out & overhead. */
    private fun drawArnoldPress(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val cx = 130f
        v.drawVerticalBenchFront(c, cx, 62f, 118f, 164f)

        // Sweeping outward + upward arcs representing the rotational Arnold press path
        v.drawMotionArc(c, cx - 18f, 54f, 34f, 126f, 246f, p, con)
        v.drawMotionArc(c, cx + 18f, 54f, 34f, 54f, -66f, p, con)

        v.drawMuscleZone(c, cx - 18f, 76f, 12f, 11f, 0f, p, con)
        v.drawMuscleZone(c, cx + 18f, 76f, 12f, 11f, 0f, p, con)

        v.drawFrontTorso(c, cx, 76f, 118f, 18f)
        v.drawHead(c, cx, 54f, 9.5f)
        v.drawPolyline(c, cx - 12f, 118f, cx - 22f, 136f, cx - 22f, 162f)
        v.drawPolyline(c, cx + 12f, 118f, cx + 22f, 136f, cx + 22f, 162f)

        // S-curve: narrow in front of chin (p=0) -> flares out at mid-phase (p=0.45) -> presses overhead (p=1)
        val flare = sin(p * PI).toFloat()
        val lHandX = lerp(cx - 16f, cx - 28f, p) - 24f * flare
        val rHandX = lerp(cx + 16f, cx + 28f, p) + 24f * flare
        val handY = lerp(74f, 24f, p)

        v.solveTwoBoneIK(cx - 18f, 76f, lHandX, handY, 29f, 29f, -1f)
        v.drawPolyline(c, cx - 18f, 76f, v.ikOut[0], v.ikOut[1], lHandX, handY)
        v.solveTwoBoneIK(cx + 18f, 76f, rHandX, handY, 29f, 29f, +1f)
        v.drawPolyline(c, cx + 18f, 76f, v.ikOut[0], v.ikOut[1], rHandX, handY)

        v.drawFocalJoint(c, cx - 18f, 76f, p)
        v.drawFocalJoint(c, cx + 18f, 76f, p)
        v.drawDumbbells(c, lHandX, handY, lerp(90f, 0f, p), rHandX, handY, lerp(-90f, 0f, p))
    }

    /** 15. DUMBBELL_LATERAL_RAISE: Standing upright raising dumbbells laterally to 90° horizontal. */
    private fun drawDumbbellLateralRaise(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val cx = 130f
        val shY = 66f
        val lShX = cx - 18f
        val rShX = cx + 18f
        val armLen = 50f

        v.drawMotionArc(c, lShX, shY, armLen, 104f, 180f, p, con)
        v.drawMotionArc(c, rShX, shY, armLen, 76f, 0f, p, con)

        v.drawMuscleZone(c, lShX - 4f, shY + 2f, 10f, 12f, 15f, p, con)
        v.drawMuscleZone(c, rShX + 4f, shY + 2f, 10f, 12f, -15f, p, con)

        v.drawFrontTorso(c, cx, shY, 114f, 18f)
        v.drawHead(c, cx, 42f, 9.5f)
        v.drawPolyline(c, cx, 114f, cx - 12f, 138f, cx - 15f, 162f)
        v.drawPolyline(c, cx, 114f, cx + 12f, 138f, cx + 15f, 162f)

        val lDeg = lerp(104f, 180f, p)
        val rDeg = lerp(76f, 0f, p)
        val lRad = Math.toRadians(lDeg.toDouble())
        val rRad = Math.toRadians(rDeg.toDouble())
        val lHandX = lShX + cos(lRad).toFloat() * armLen
        val lHandY = shY + sin(lRad).toFloat() * armLen
        val rHandX = rShX + cos(rRad).toFloat() * armLen
        val rHandY = shY + sin(rRad).toFloat() * armLen

        v.solveTwoBoneIK(lShX, shY, lHandX, lHandY, 27f, 26f, +1f)
        v.drawPolyline(c, lShX, shY, v.ikOut[0], v.ikOut[1], lHandX, lHandY)
        v.solveTwoBoneIK(rShX, shY, rHandX, rHandY, 27f, 26f, -1f)
        v.drawPolyline(c, rShX, shY, v.ikOut[0], v.ikOut[1], rHandX, rHandY)

        v.drawFocalJoint(c, lShX, shY, p)
        v.drawFocalJoint(c, rShX, shY, p)
        v.drawDumbbells(c, lHandX, lHandY, lDeg + 90f, rHandX, rHandY, rDeg + 90f)
    }

    /** 16. CABLE_LATERAL_RAISE: Low-pulley tower + standing single-arm lateral raise across body. */
    private fun drawCableLateralRaise(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawLowSinglePulleyTower(c, 52f, 20f, 146f, 164f)

        val cx = 142f
        val shY = 66f
        val lShX = cx - 18f
        val rShX = cx + 18f
        val armLen = 50f

        v.drawMotionArc(c, rShX, shY, armLen, 102f, 0f, p, con)
        v.drawMuscleZone(c, rShX + 4f, shY + 2f, 11f, 13f, -15f, p, con)

        // Standing athlete front view holding tower upright for stability with left hand
        v.drawFrontTorso(c, cx, shY, 114f, 18f)
        v.drawHead(c, cx, 42f, 9.5f)
        v.drawPolyline(c, cx, 114f, cx - 12f, 138f, cx - 15f, 162f)
        v.drawPolyline(c, cx, 114f, cx + 12f, 138f, cx + 15f, 162f)
        // Stabilizing left arm bracing on frame/hip
        v.drawPolyline(c, lShX, shY, lShX - 18f, 88f, lShX - 8f, 110f)

        val rDeg = lerp(102f, 0f, p)
        val rRad = Math.toRadians(rDeg.toDouble())
        val rHandX = rShX + cos(rRad).toFloat() * armLen
        val rHandY = shY + sin(rRad).toFloat() * armLen

        // Tension cable from low pulley across front of thighs to working handle
        c.drawLine(60f, 146f, rHandX, rHandY, v.cableStroke)

        v.solveTwoBoneIK(rShX, shY, rHandX, rHandY, 27f, 26f, -1f)
        v.drawPolyline(c, rShX, shY, v.ikOut[0], v.ikOut[1], rHandX, rHandY)
        v.drawFocalJoint(c, rShX, shY, p)
        v.drawPlate(c, rHandX, rHandY, 5.5f)
    }

    /** 17. REAR_DELT_FLY: Standing hinged at ~45° sweeping dumbbells outward & back (rear delts). */
    private fun drawRearDeltFly(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val shX = 148f
        val shY = 74f
        val armLen = 46f

        v.drawMotionArc(c, shX, shY, armLen, 88f, 172f, p, con)
        v.drawMuscleZone(c, shX - 6f, shY - 2f, 12f, 10f, -20f, p, con)

        v.drawHead(c, 174f, 56f, 9.5f)
        v.drawPolyline(c, 160f, 68f, 100f, 96f, 114f, 130f, 108f, 162f)
        v.drawSecondaryLimb(c, 100f, 96f, 90f, 132f)
        v.drawSecondaryLimb(c, 90f, 132f, 84f, 162f)

        val deg = lerp(88f, 172f, p)
        val rad = Math.toRadians(deg.toDouble())
        val handX = shX + cos(rad).toFloat() * armLen
        val handY = shY + sin(rad).toFloat() * armLen

        // Far arm & dumbbell offset subtly
        v.solveTwoBoneIK(shX + 4f, shY - 2f, handX + 6f, handY - 5f, 25f, 24f, +1f)
        v.drawSecondaryLimb(c, shX + 4f, shY - 2f, v.ikOut[0], v.ikOut[1])
        v.drawSecondaryLimb(c, v.ikOut[0], v.ikOut[1], handX + 6f, handY - 5f)
        v.drawDumbbells(c, handX + 6f, handY - 5f, deg + 90f, Float.NaN, Float.NaN, 0f)

        // Near arm & dumbbell
        v.solveTwoBoneIK(shX, shY, handX, handY, 25f, 24f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], handX, handY)
        v.drawFocalJoint(c, shX, shY, p)
        v.drawDumbbells(c, handX, handY, deg + 90f, Float.NaN, Float.NaN, 0f)
    }

    /** 18. FACE_PULL: High pulley rig pulling rope toward forehead with high elbows & external rotation. */
    private fun drawFacePull(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawHighPulleyRig(c, 218f, 18f, 210f, 50f, 164f, false, 0f)

        v.drawMotionLine(c, 162f, 56f, 114f, 46f, p, con)
        v.drawMuscleZone(c, 92f, 68f, 14f, 11f, -15f, p, con)

        v.drawHead(c, 104f, 46f, 9.5f)
        v.drawPolyline(c, 100f, 58f, 92f, 112f, 108f, 138f, 116f, 162f)
        v.drawSecondaryLimb(c, 92f, 112f, 76f, 138f)
        v.drawSecondaryLimb(c, 76f, 138f, 68f, 162f)

        val shX = 98f
        val shY = 66f
        val handX = lerp(162f, 114f, p)
        val handY = lerp(56f, 46f, p)

        c.drawLine(210f, 50f, handX + 8f, handY + 2f, v.cableStroke)
        c.drawLine(handX + 8f, handY + 2f, handX, handY - 5f, v.weightStroke)
        c.drawLine(handX + 8f, handY + 2f, handX, handY + 6f, v.weightStroke)

        // High-elbow pull using constant-length 2-bone IK (+1f keeps elbow at/below shoulder line -> external rotation)
        v.solveTwoBoneIK(shX, shY, handX, handY, 32f, 32f, +1f)
        val elbowX = lerp(v.ikOut[0], 82f, p * 0.65f)
        val elbowY = lerp(v.ikOut[1], 62f, p * 0.70f)
        v.drawPolyline(c, shX, shY, elbowX, elbowY, handX, handY)
        v.drawFocalJoint(c, shX, shY, p)
        v.drawJoint(c, elbowX, elbowY)
    }

    // ==================== 19–27. BACK ====================

    /** 19 & 20. PULL_UP / WEIGHTED_PULL_UP: Fixed pull-up bar + suspended athlete (optional dip-belt plate). */
    private fun drawPullUp(
        v: ExerciseVectorMotionView,
        c: Canvas,
        p: Float,
        con: Boolean,
        weighted: Boolean
    ) {
        v.drawPullUpBar(c, 48f, 212f, 24f)
        val cx = 130f

        v.drawMotionLine(c, cx, 152f, cx, 112f, p, con)

        val lift = lerp(0f, -38f, p)
        val shY = 88f + lift

        v.drawMuscleZone(c, cx - 15f, 104f + lift, 11f, 16f, -12f, p, con)
        v.drawMuscleZone(c, cx + 15f, 104f + lift, 11f, 16f, 12f, p, con)

        v.drawHead(c, cx, 66f + lift, 9.5f)
        c.drawLine(cx - 18f, shY, cx + 18f, shY, v.bodyStroke)
        c.drawLine(cx, 78f + lift, cx, 128f + lift, v.bodyStroke)
        v.drawPolyline(c, cx, 128f + lift, cx - 10f, 154f + lift, cx - 6f, 166f + lift)
        v.drawPolyline(c, cx, 128f + lift, cx + 10f, 154f + lift, cx + 6f, 166f + lift)

        if (weighted) {
            // Dip belt around waist + chain suspending an Olympic weight plate between thighs
            c.drawLine(cx - 10f, 124f + lift, cx + 10f, 124f + lift, v.weightStroke)
            c.drawLine(cx, 126f + lift, cx, 146f + lift, v.cableStroke)
            v.drawOlympicBarbell(c, cx, 152f + lift, cx, 152f + lift, 11.5f)
        }

        v.solveTwoBoneIK(cx - 18f, shY, cx - 42f, 24f, 36f, 36f, -1f)
        v.drawPolyline(c, cx - 18f, shY, v.ikOut[0], v.ikOut[1], cx - 42f, 24f)
        v.solveTwoBoneIK(cx + 18f, shY, cx + 42f, 24f, 36f, 36f, +1f)
        v.drawPolyline(c, cx + 18f, shY, v.ikOut[0], v.ikOut[1], cx + 42f, 24f)

        v.drawFocalJoint(c, cx - 18f, shY, p)
        v.drawFocalJoint(c, cx + 18f, shY, p)
    }

    /** 21. LAT_PULLDOWN: High pulley rig + seat & thigh pads + seated athlete pulling wide bar down. */
    private fun drawLatPulldown(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawHighPulleyRig(c, 212f, 16f, 130f, 22f, 164f, true, 122f)

        val barY = lerp(34f, 84f, p)
        v.drawMotionLine(c, 166f, 36f, 166f, 84f, p, con)
        v.drawMuscleZone(c, 114f, 94f, 14f, 16f, 10f, p, con)

        c.drawLine(130f, 22f, 130f, barY, v.cableStroke)
        c.drawLine(104f, barY, 156f, barY, v.barStroke)
        v.drawPlate(c, 104f, barY, 4.5f)
        v.drawPlate(c, 156f, barY, 4.5f)

        val shX = lerp(122f, 116f, p)
        val shY = 82f
        v.drawHead(c, shX + 2f, 62f, 9f)
        v.drawPolyline(c, shX, 74f, 122f, 120f, 154f, 120f, 156f, 162f)

        v.solveTwoBoneIK(shX, shY, 130f, barY, 30f, 28f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], 130f, barY)
        v.drawFocalJoint(c, shX, shY, p)
        v.drawJoint(c, v.ikOut[0], v.ikOut[1])
    }

    /** 22. BARBELL_BENT_ROW: Standing hinged 45° pulling Olympic barbell toward lower abdomen. */
    private fun drawBarbellBentRow(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawMotionLine(c, 160f, 134f, 132f, 96f, p, con)
        v.drawMuscleZone(c, 124f, 76f, 18f, 11f, -28f, p, con)

        v.drawHead(c, 174f, 54f, 9.5f)
        v.drawPolyline(c, 160f, 66f, 100f, 96f, 116f, 130f, 108f, 162f)
        v.drawSecondaryLimb(c, 100f, 96f, 90f, 132f)
        v.drawSecondaryLimb(c, 90f, 132f, 84f, 162f)

        val shX = 148f
        val shY = 72f
        val handX = lerp(160f, 132f, p)
        val handY = lerp(134f, 96f, p)
        v.solveTwoBoneIK(shX, shY, handX, handY, 33f, 33f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], handX, handY)
        v.drawFocalJoint(c, v.ikOut[0], v.ikOut[1], p)
        v.drawOlympicBarbell(c, handX, handY, handX, handY, 14f)
    }

    /** 23. DUMBBELL_BENT_ROW: Standing hinged 45° pulling TWO independent dumbbells toward hips. */
    private fun drawDumbbellBentRow(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawMotionLine(c, 160f, 134f, 132f, 96f, p, con)
        v.drawMuscleZone(c, 124f, 76f, 18f, 11f, -28f, p, con)

        v.drawHead(c, 174f, 54f, 9.5f)
        v.drawPolyline(c, 160f, 66f, 100f, 96f, 116f, 130f, 108f, 162f)
        v.drawSecondaryLimb(c, 100f, 96f, 90f, 132f)
        v.drawSecondaryLimb(c, 90f, 132f, 84f, 162f)

        val shX = 148f
        val shY = 72f
        val handX = lerp(160f, 132f, p)
        val handY = lerp(134f, 96f, p)

        // Far arm & dumbbell
        v.solveTwoBoneIK(shX + 4f, shY - 2f, handX + 7f, handY - 5f, 33f, 33f, +1f)
        v.drawSecondaryLimb(c, shX + 4f, shY - 2f, v.ikOut[0], v.ikOut[1])
        v.drawSecondaryLimb(c, v.ikOut[0], v.ikOut[1], handX + 7f, handY - 5f)
        v.drawDumbbells(c, handX + 7f, handY - 5f, 0f, Float.NaN, Float.NaN, 0f)

        // Near arm & dumbbell
        v.solveTwoBoneIK(shX, shY, handX, handY, 33f, 33f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], handX, handY)
        v.drawFocalJoint(c, v.ikOut[0], v.ikOut[1], p)
        v.drawDumbbells(c, handX, handY, 0f, Float.NaN, Float.NaN, 0f)
    }

    /** 24. PENDLAY_ROW: Torso nearly parallel to floor (~85°), barbell starts dead on floor. */
    private fun drawPendlayRow(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawMotionLine(c, 154f, 148f, 140f, 96f, p, con)
        v.drawMuscleZone(c, 130f, 82f, 20f, 10f, -4f, p, con)

        // Horizontal back parallel to floor (classic Pendlay strict posture)
        v.drawHead(c, 180f, 76f, 9.5f)
        v.drawPolyline(c, 166f, 82f, 98f, 86f, 114f, 126f, 108f, 162f)
        v.drawSecondaryLimb(c, 98f, 86f, 88f, 126f)
        v.drawSecondaryLimb(c, 88f, 126f, 84f, 162f)

        val shX = 158f
        val shY = 82f
        val barX = lerp(154f, 140f, p)
        val barY = lerp(148f, 96f, p)
        v.solveTwoBoneIK(shX, shY, barX, barY, 34f, 34f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], barX, barY)
        v.drawFocalJoint(c, v.ikOut[0], v.ikOut[1], p)
        v.drawOlympicBarbell(c, barX, barY, barX, barY, 15.5f)
    }

    /** 25. SEATED_CABLE_ROW: Low pulley rig + footrest + seated athlete rowing horizontally. */
    private fun drawSeatedCableRow(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawLowPulleyRig(c, 222f, 102f, 46f, 132f, 164f)

        v.drawMotionLine(c, 162f, 102f, 108f, 102f, p, con)
        v.drawMuscleZone(c, 84f, 86f, 13f, 16f, 8f, p, con)

        val leanX = lerp(94f, 80f, p)
        v.drawHead(c, leanX + 4f, 50f, 9.5f)
        v.drawPolyline(c, leanX, 62f, 86f, 118f, 142f, 114f, 186f, 136f)
        v.drawJoint(c, 86f, 118f)
        v.drawJoint(c, 142f, 114f)

        val shX = leanX - 2f
        val shY = 74f
        val handX = lerp(162f, 108f, p)
        val handY = 102f
        c.drawLine(214f, 102f, handX, handY, v.cableStroke)

        v.solveTwoBoneIK(shX, shY, handX, handY, 36f, 36f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], handX, handY)
        v.drawFocalJoint(c, v.ikOut[0], v.ikOut[1], p)
        v.drawPlate(c, handX, handY, 6f)
    }

    /** 26. ONE_ARM_DUMBBELL_ROW: One knee & hand braced on flat bench, other foot on floor rowing DB. */
    private fun drawOneArmDumbbellRow(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawFlatBench(c, 58f, 182f, 116f, 164f, false)

        v.drawMotionLine(c, 156f, 146f, 130f, 98f, p, con)
        v.drawMuscleZone(c, 128f, 78f, 19f, 10f, -6f, p, con)

        v.drawSecondaryLimb(c, 96f, 84f, 98f, 114f)
        v.drawSecondaryLimb(c, 98f, 114f, 72f, 114f)
        v.drawSecondaryLimb(c, 152f, 80f, 164f, 116f)

        v.drawHead(c, 174f, 70f, 9f)
        v.drawPolyline(c, 158f, 78f, 96f, 84f, 82f, 124f, 74f, 162f)

        val shX = 152f
        val shY = 80f
        val handX = lerp(156f, 130f, p)
        val handY = lerp(146f, 98f, p)
        v.solveTwoBoneIK(shX, shY, handX, handY, 34f, 34f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], handX, handY)
        v.drawFocalJoint(c, v.ikOut[0], v.ikOut[1], p)
        v.drawDumbbells(c, handX, handY, 0f, Float.NaN, Float.NaN, 0f)
    }

    /** 27. CHEST_SUPPORTED_ROW: Prone chest-down on 35° incline bench rowing twin dumbbells back. */
    private fun drawChestSupportedRow(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawInclineBench(c, 118f, 120f, 145f, 70f, -32f, 164f)

        v.drawMotionLine(c, 160f, 136f, 136f, 96f, p, con)
        v.drawMuscleZone(c, 138f, 78f, 17f, 10f, -35f, p, con)

        v.drawHead(c, 174f, 52f, 9f)
        v.drawPolyline(c, 160f, 66f, 106f, 106f, 82f, 132f, 68f, 162f)

        val shX = 154f
        val shY = 72f
        val handX = lerp(160f, 136f, p)
        val handY = lerp(136f, 96f, p)

        // Far arm & dumbbell
        v.solveTwoBoneIK(shX + 4f, shY - 2f, handX + 7f, handY - 5f, 34f, 34f, +1f)
        v.drawSecondaryLimb(c, shX + 4f, shY - 2f, v.ikOut[0], v.ikOut[1])
        v.drawSecondaryLimb(c, v.ikOut[0], v.ikOut[1], handX + 7f, handY - 5f)
        v.drawDumbbells(c, handX + 7f, handY - 5f, 0f, Float.NaN, Float.NaN, 0f)

        // Near arm & dumbbell
        v.solveTwoBoneIK(shX, shY, handX, handY, 34f, 34f, +1f)
        v.drawPolyline(c, shX, shY, v.ikOut[0], v.ikOut[1], handX, handY)
        v.drawFocalJoint(c, v.ikOut[0], v.ikOut[1], p)
        v.drawDumbbells(c, handX, handY, 0f, Float.NaN, Float.NaN, 0f)
    }

    // ==================== 28–35. ARMS (BICEPS & TRICEPS) ====================

    /** 28. BARBELL_BICEP_CURL: Standing upright with fixed elbows curling EZ/straight barbell. */
    private fun drawBarbellBicepCurl(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val shX = 114f
        val shY = 66f
        val elbowX = 118f
        val elbowY = 104f
        val forearmLen = 40f

        v.drawMotionArc(c, elbowX, elbowY, forearmLen, 78f, -62f, p, con)
        v.drawMuscleZone(c, 124f, 84f, 9f, 15f, -6f, p, con)

        v.drawHead(c, 114f, 40f, 9.5f)
        v.drawPolyline(c, 114f, 52f, 112f, 116f, 106f, 162f)
        v.drawSecondaryLimb(c, 112f, 116f, 122f, 162f)

        val deg = lerp(78f, -62f, p)
        val rad = Math.toRadians(deg.toDouble())
        val handX = elbowX + cos(rad).toFloat() * forearmLen
        val handY = elbowY + sin(rad).toFloat() * forearmLen

        v.drawPolyline(c, shX, shY, elbowX, elbowY, handX, handY)
        v.drawFocalJoint(c, elbowX, elbowY, p)
        v.drawOlympicBarbell(c, handX, handY, handX, handY, 10.5f)
    }

    /** 29. DUMBBELL_BICEP_CURL: Standing front view curling TWO independent dumbbells simultaneously. */
    private fun drawDumbbellBicepCurl(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val cx = 130f
        val shY = 66f
        val lShX = cx - 20f
        val rShX = cx + 20f
        val lElX = cx - 24f
        val rElX = cx + 24f
        val elY = 102f

        v.drawMotionLine(c, lElX - 24f, 136f, lElX - 24f, 68f, p, con)
        v.drawMotionLine(c, rElX + 24f, 136f, rElX + 24f, 68f, p, con)

        // Bilateral biceps brachii highlights
        v.drawMuscleZone(c, lShX - 4f, 84f, 8.5f, 14f, 6f, p, con)
        v.drawMuscleZone(c, rShX + 4f, 84f, 8.5f, 14f, -6f, p, con)

        v.drawHead(c, cx, 42f, 9.5f)
        c.drawLine(lShX, shY, rShX, shY, v.bodyStroke)
        c.drawLine(cx, 54f, cx, 116f, v.bodyStroke)
        v.drawPolyline(c, cx, 116f, cx - 12f, 140f, cx - 14f, 162f)
        v.drawPolyline(c, cx, 116f, cx + 12f, 140f, cx + 14f, 162f)

        val handY = lerp(136f, 68f, p)
        val lHandX = lElX - 6f - 4f * sin(p * PI).toFloat()
        val rHandX = rElX + 6f + 4f * sin(p * PI).toFloat()

        v.drawPolyline(c, lShX, shY, lElX, elY, lHandX, handY)
        v.drawPolyline(c, rShX, shY, rElX, elY, rHandX, handY)
        v.drawFocalJoint(c, lElX, elY, p)
        v.drawFocalJoint(c, rElX, elY, p)
        // Two independent supinated dumbbells (ZERO barbell!)
        v.drawDumbbells(c, lHandX, handY, 0f, rHandX, handY, 0f)
    }

    /** 30. INCLINE_DUMBBELL_CURL: Reclined ~52° incline bench with upper arm hanging behind torso. */
    private fun drawInclineDumbbellCurl(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawInclineBench(c, 126f, 122f, 54f, 70f, 38f, 164f)

        val shX = 102f
        val shY = 76f
        // Upper arm hangs vertically straight DOWN behind torso (shoulder hyperextension -> long head stretch!)
        val elbowX = 100f
        val elbowY = 114f
        val forearmLen = 38f

        v.drawMotionArc(c, elbowX, elbowY, forearmLen, 84f, -44f, p, con)
        v.drawMuscleZone(c, 108f, 94f, 8.5f, 15f, -4f, p, con)

        v.drawHead(c, 88f, 56f, 9f)
        v.drawPolyline(c, 98f, 68f, 134f, 118f, 170f, 120f, 178f, 162f)
        v.drawJoint(c, 134f, 118f)

        val deg = lerp(84f, -44f, p)
        val rad = Math.toRadians(deg.toDouble())
        val handX = elbowX + cos(rad).toFloat() * forearmLen
        val handY = elbowY + sin(rad).toFloat() * forearmLen

        v.drawPolyline(c, shX, shY, elbowX, elbowY, handX, handY)
        v.drawFocalJoint(c, elbowX, elbowY, p)
        v.drawDumbbells(c, handX, handY, 0f, Float.NaN, Float.NaN, 0f)
    }

    /** 31. HAMMER_CURL: Standing upright neutral-grip hammer curl with vertical dumbbells. */
    private fun drawHammerCurl(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val shX = 114f
        val shY = 66f
        val elbowX = 118f
        val elbowY = 104f
        val forearmLen = 40f

        v.drawMotionArc(c, elbowX, elbowY, forearmLen, 80f, -54f, p, con)
        v.drawMuscleZone(c, 124f, 92f, 9f, 14f, 12f, p, con)

        v.drawHead(c, 114f, 40f, 9.5f)
        v.drawPolyline(c, 114f, 52f, 112f, 116f, 106f, 162f)
        v.drawSecondaryLimb(c, 112f, 116f, 122f, 162f)

        val deg = lerp(80f, -54f, p)
        val rad = Math.toRadians(deg.toDouble())
        val handX = elbowX + cos(rad).toFloat() * forearmLen
        val handY = elbowY + sin(rad).toFloat() * forearmLen

        v.drawPolyline(c, shX, shY, elbowX, elbowY, handX, handY)
        v.drawFocalJoint(c, elbowX, elbowY, p)
        v.drawDumbbells(c, handX, handY, deg + 90f, Float.NaN, Float.NaN, 0f)
    }

    /** 32. PREACHER_CURL: Angled Scott/preacher bench curling EZ-bar along angled arm pad. */
    private fun drawPreacherCurl(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawPreacherBench(c, 58f, 144f, 94f, 164f)

        val shX = 114f
        val shY = 76f
        val elbowX = 148f
        val elbowY = 104f
        val forearmLen = 38f

        v.drawMotionArc(c, elbowX, elbowY, forearmLen, 36f, -78f, p, con)
        v.drawMuscleZone(c, 136f, 84f, 14f, 9f, 38f, p, con)

        v.drawHead(c, 108f, 52f, 9.5f)
        v.drawPolyline(c, 110f, 64f, 84f, 120f, 118f, 124f, 118f, 162f)

        val deg = lerp(36f, -78f, p)
        val rad = Math.toRadians(deg.toDouble())
        val handX = elbowX + cos(rad).toFloat() * forearmLen
        val handY = elbowY + sin(rad).toFloat() * forearmLen

        v.drawPolyline(c, shX, shY, elbowX, elbowY, handX, handY)
        v.drawFocalJoint(c, elbowX, elbowY, p)
        v.drawOlympicBarbell(c, handX, handY, handX, handY, 9.5f)
    }

    /** 33. TRICEP_PUSHDOWN: High pulley rig + standing athlete extending forearms DOWNWARD. */
    private fun drawTricepPushdown(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawHighPulleyRig(c, 206f, 16f, 174f, 22f, 164f, false, 0f)

        val shX = 114f
        val shY = 66f
        val elbowX = 122f
        val elbowY = 100f
        val forearmLen = 40f

        v.drawMotionArc(c, elbowX, elbowY, forearmLen, -14f, 78f, p, con)
        v.drawMuscleZone(c, 109f, 84f, 9f, 15f, -10f, p, con)

        v.drawHead(c, 120f, 40f, 9.5f)
        v.drawPolyline(c, 114f, 52f, 106f, 114f, 116f, 162f)
        v.drawSecondaryLimb(c, 106f, 114f, 94f, 162f)

        val deg = lerp(-14f, 78f, p)
        val rad = Math.toRadians(deg.toDouble())
        val handX = elbowX + cos(rad).toFloat() * forearmLen
        val handY = elbowY + sin(rad).toFloat() * forearmLen

        c.drawLine(174f, 22f, handX, handY, v.cableStroke)
        v.drawPolyline(c, shX, shY, elbowX, elbowY, handX, handY)
        v.drawFocalJoint(c, elbowX, elbowY, p)
        v.drawPlate(c, handX, handY, 6f)
    }

    /** 34. SKULLCRUSHER: Flat bench + supine athlete flexing elbows to forehead & extending up. */
    private fun drawSkullcrusher(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawFlatBench(c, 56f, 174f, 122f, 164f, false)

        val shX = 98f
        val shY = 114f
        val elbowX = 88f
        val elbowY = 76f
        val forearmLen = 38f

        v.drawMotionArc(c, elbowX, elbowY, forearmLen, -162f, -82f, p, con)
        v.drawMuscleZone(c, 85f, 96f, 9f, 16f, -15f, p, con)

        v.drawHead(c, 68f, 108f, 9.5f)
        v.drawPolyline(c, 82f, 114f, 152f, 114f, 184f, 136f, 190f, 162f)

        val deg = lerp(-162f, -82f, p)
        val rad = Math.toRadians(deg.toDouble())
        val handX = elbowX + cos(rad).toFloat() * forearmLen
        val handY = elbowY + sin(rad).toFloat() * forearmLen

        v.drawPolyline(c, shX, shY, elbowX, elbowY, handX, handY)
        v.drawFocalJoint(c, elbowX, elbowY, p)
        v.drawOlympicBarbell(c, handX, handY, handX, handY, 9.5f)
    }

    /** 35. OVERHEAD_TRICEP_EXTENSION: Standing holding dumbbell behind head extending upward. */
    private fun drawOverheadTricepExtension(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val shX = 124f
        val shY = 82f
        val elbowX = 128f
        val elbowY = 48f
        val forearmLen = 34f

        v.drawMotionArc(c, elbowX, elbowY, forearmLen, 168f, 270f, p, con)
        v.drawMuscleZone(c, 120f, 65f, 8.5f, 16f, 8f, p, con)

        v.drawHead(c, 132f, 58f, 9f)
        v.drawPolyline(c, 124f, 70f, 122f, 120f, 116f, 162f)
        v.drawSecondaryLimb(c, 122f, 120f, 132f, 162f)

        val deg = lerp(168f, 270f, p)
        val rad = Math.toRadians(deg.toDouble())
        val handX = elbowX + cos(rad).toFloat() * forearmLen
        val handY = elbowY + sin(rad).toFloat() * forearmLen

        v.drawPolyline(c, shX, shY, elbowX, elbowY, handX, handY)
        v.drawFocalJoint(c, elbowX, elbowY, p)
        v.drawDumbbells(c, handX, handY, deg + 90f, Float.NaN, Float.NaN, 0f)
    }

    // ==================== 36–52. LEGS, GLUTES & CALVES ====================

    /** 36. BACK_SQUAT: Squat rack + Olympic barbell across upper traps squatting below parallel. */
    private fun drawBackSquat(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawSquatRack(c, 74f, 24f, 164f)
        v.drawMotionLine(c, 132f, 96f, 132f, 44f, p, con)

        val shX = lerp(138f, 130f, p)
        val shY = lerp(94f, 56f, p)
        val hipX = lerp(96f, 128f, p)
        val hipY = lerp(124f, 102f, p)
        val ankleX = 128f
        val ankleY = 162f

        v.solveTwoBoneIK(hipX, hipY, ankleX, ankleY, 34f, 34f, -1f)
        val kneeX = v.ikOut[0]
        val kneeY = v.ikOut[1]

        v.drawMuscleZone(
            c, (hipX + kneeX) * 0.5f, (hipY + kneeY) * 0.5f - 2f, 17f, 10f,
            lerp(4f, 84f, p), p, con
        )
        v.drawMuscleZone(c, hipX - 6f, hipY + 4f, 11f, 10f, 0f, p, con)

        v.drawHead(c, lerp(148f, 132f, p), lerp(76f, 36f, p), 9.5f)
        v.drawPolyline(c, shX, shY, hipX, hipY, kneeX, kneeY, ankleX, ankleY)
        v.drawFocalJoint(c, kneeX, kneeY, p)
        v.drawFocalJoint(c, hipX, hipY, p)
        v.drawOlympicBarbell(c, shX, shY, shX, shY, 15f)
    }

    /** 37. FRONT_SQUAT: Squat rack + upright torso with Olympic barbell racked on anterior delts & high elbows. */
    private fun drawFrontSquat(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawSquatRack(c, 74f, 24f, 164f)
        v.drawMotionLine(c, 152f, 94f, 152f, 46f, p, con)

        // Upright front-squat torso per NSCA/ExRx
        val shX = lerp(130f, 128f, p)
        val shY = lerp(88f, 54f, p)
        val hipX = lerp(108f, 126f, p)
        val hipY = lerp(124f, 102f, p)
        val ankleX = 126f
        val ankleY = 162f

        v.solveTwoBoneIK(hipX, hipY, ankleX, ankleY, 34f, 34f, -1f)
        val kneeX = v.ikOut[0]
        val kneeY = v.ikOut[1]

        v.drawMuscleZone(
            c, (hipX + kneeX) * 0.5f + 2f, (hipY + kneeY) * 0.5f - 2f, 18f, 10f,
            lerp(12f, 84f, p), p, con
        )

        v.drawHead(c, shX + 2f, shY - 18f, 9.5f)
        v.drawPolyline(c, shX, shY, hipX, hipY, kneeX, kneeY, ankleX, ankleY)

        // Front rack: Olympic bar on front delts/clavicles with elbows held high & forward
        val barX = shX + 10f
        val barY = shY + 2f
        v.drawPolyline(c, shX, shY, shX + 28f, shY + 6f, barX, barY)
        v.drawFocalJoint(c, kneeX, kneeY, p)
        v.drawOlympicBarbell(c, barX, barY, barX, barY, 14.5f)
    }

    /** 38. GOBLET_SQUAT: Upright torso cupping a vertical dumbbell at chest (no rack, no barbell). */
    private fun drawGobletSquat(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawMotionLine(c, 152f, 96f, 152f, 52f, p, con)

        val shX = lerp(130f, 128f, p)
        val shY = lerp(88f, 54f, p)
        val hipX = lerp(108f, 126f, p)
        val hipY = lerp(124f, 102f, p)
        val ankleX = 126f
        val ankleY = 162f

        v.solveTwoBoneIK(hipX, hipY, ankleX, ankleY, 34f, 34f, -1f)
        val kneeX = v.ikOut[0]
        val kneeY = v.ikOut[1]

        v.drawMuscleZone(
            c, (hipX + kneeX) * 0.5f + 2f, (hipY + kneeY) * 0.5f - 2f, 18f, 10f,
            lerp(12f, 84f, p), p, con
        )

        v.drawHead(c, shX + 2f, shY - 18f, 9.5f)
        v.drawPolyline(c, shX, shY, hipX, hipY, kneeX, kneeY, ankleX, ankleY)

        val weightX = shX + 18f
        val weightY = shY + 8f
        v.drawPolyline(c, shX, shY, shX + 12f, shY + 22f, weightX, weightY)
        v.drawFocalJoint(c, kneeX, kneeY, p)
        v.drawDumbbells(c, weightX, weightY, 90f, Float.NaN, Float.NaN, 0f)
    }

    /** 39. LEG_PRESS: 45° leg press machine pushing weighted sled diagonally with IK legs. */
    private fun drawLegPress(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawLegPressMachine(c, 106f, 152f, 214f, 44f, 94f, 138f, 164f)

        v.drawMotionLine(c, 150f, 98f, 192f, 56f, p, con)

        val hipX = 104f
        val hipY = 140f
        val footX = lerp(148f, 190f, p)
        val footY = lerp(96f, 54f, p)
        v.solveTwoBoneIK(hipX, hipY, footX, footY, 64f, 62f, -1f)
        val kneeX = v.ikOut[0]
        val kneeY = v.ikOut[1]

        v.drawMuscleZone(
            c, (hipX + kneeX) * 0.5f + 4f, (hipY + kneeY) * 0.5f - 4f, 18f, 10f,
            lerp(-78f, -44f, p), p, con
        )

        v.drawHead(c, 60f, 98f, 9.5f)
        v.drawPolyline(c, 70f, 108f, hipX, hipY, kneeX, kneeY, footX, footY)
        v.drawFocalJoint(c, kneeX, kneeY, p)
        v.drawJoint(c, hipX, hipY)

        c.drawLine(footX - 10f, footY - 12f, footX + 12f, footY + 10f, v.barStroke)
        v.drawOlympicBarbell(c, footX + 14f, footY - 6f, footX + 14f, footY - 6f, 12f)
    }

    /** 40. BULGARIAN_SPLIT_SQUAT: Low rear bench supporting rear foot, single-leg vertical squat. */
    private fun drawBulgarianSplitSquat(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawFlatBench(c, 44f, 94f, 124f, 164f, false)

        v.drawMotionLine(c, 130f, 124f, 130f, 84f, p, con)

        val shX = lerp(142f, 134f, p)
        val shY = lerp(78f, 50f, p)
        val hipX = 130f
        val hipY = lerp(122f, 94f, p)
        val frontFootX = 172f
        val frontFootY = 162f

        v.solveTwoBoneIK(hipX, hipY, frontFootX, frontFootY, 44f, 44f, -1f)
        val frontKneeX = v.ikOut[0]
        val frontKneeY = v.ikOut[1]

        v.solveTwoBoneIK(hipX, hipY, 82f, 124f, 36f, 36f, -1f)
        val rearKneeX = v.ikOut[0]
        val rearKneeY = v.ikOut[1]

        v.drawMuscleZone(
            c, (hipX + frontKneeX) * 0.5f, (hipY + frontKneeY) * 0.5f, 16f, 10f,
            lerp(4f, 54f, p), p, con
        )
        v.drawMuscleZone(c, hipX - 4f, hipY, 11f, 9f, 0f, p, con)

        v.drawSecondaryLimb(c, hipX, hipY, rearKneeX, rearKneeY)
        v.drawSecondaryLimb(c, rearKneeX, rearKneeY, 82f, 124f)

        v.drawHead(c, shX + 2f, shY - 18f, 9.5f)
        v.drawPolyline(c, shX, shY, hipX, hipY, frontKneeX, frontKneeY, frontFootX, frontFootY)
        v.drawLimb(c, shX, shY, shX + 2f, shY + 42f)
        v.drawDumbbells(c, shX + 2f, shY + 46f, 0f, Float.NaN, Float.NaN, 0f)
        v.drawFocalJoint(c, frontKneeX, frontKneeY, p)
    }

    /** 41. WALKING_LUNGE: Wide floor stride dropping rear knee close to floor holding dumbbells. */
    private fun drawWalkingLunge(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawMotionLine(c, 128f, 122f, 128f, 84f, p, con)

        val shX = lerp(132f, 130f, p)
        val shY = lerp(78f, 50f, p)
        val hipX = 128f
        val hipY = lerp(122f, 94f, p)
        val frontFootX = 172f
        val frontFootY = 162f
        val rearToeX = 76f
        val rearToeY = 162f

        v.solveTwoBoneIK(hipX, hipY, frontFootX, frontFootY, 44f, 44f, -1f)
        val frontKneeX = v.ikOut[0]
        val frontKneeY = v.ikOut[1]

        v.solveTwoBoneIK(hipX, hipY, rearToeX, rearToeY, 38f, 38f, -1f)
        val rearKneeX = v.ikOut[0]
        val rearKneeY = v.ikOut[1]

        v.drawMuscleZone(
            c, (hipX + frontKneeX) * 0.5f, (hipY + frontKneeY) * 0.5f, 16f, 10f,
            lerp(4f, 52f, p), p, con
        )
        v.drawMuscleZone(c, hipX - 4f, hipY + 2f, 11f, 9f, 0f, p, con)

        v.drawSecondaryLimb(c, hipX, hipY, rearKneeX, rearKneeY)
        v.drawSecondaryLimb(c, rearKneeX, rearKneeY, rearToeX, rearToeY)

        v.drawHead(c, shX + 2f, shY - 18f, 9.5f)
        v.drawPolyline(c, shX, shY, hipX, hipY, frontKneeX, frontKneeY, frontFootX, frontFootY)
        v.drawLimb(c, shX, shY, shX + 2f, shY + 42f)
        v.drawDumbbells(c, shX + 2f, shY + 46f, 0f, Float.NaN, Float.NaN, 0f)
        v.drawFocalJoint(c, frontKneeX, frontKneeY, p)
    }

    /** 42. LEG_EXTENSION: Seated leg extension machine extending knees to horizontal. */
    private fun drawLegExtension(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val kneeX = 144f
        val kneeY = 108f
        v.drawLegExtensionCurlMachine(c, true, kneeX, kneeY, 164f)

        val hipX = 96f
        val hipY = 108f
        val shinLen = 44f

        v.drawMotionArc(c, kneeX, kneeY, shinLen, 90f, 6f, p, con)
        v.drawMuscleZone(c, 122f, 100f, 19f, 9f, 0f, p, con)

        v.drawHead(c, 92f, 44f, 9.5f)
        v.drawPolyline(c, 92f, 56f, hipX, hipY, kneeX, kneeY)
        v.drawLimb(c, 94f, 70f, 114f, 114f)

        val deg = lerp(90f, 6f, p)
        val rad = Math.toRadians(deg.toDouble())
        val ankleX = kneeX + cos(rad).toFloat() * shinLen
        val ankleY = kneeY + sin(rad).toFloat() * shinLen

        c.drawLine(kneeX, kneeY, ankleX, ankleY, v.equipmentStroke)
        v.drawLimb(c, kneeX, kneeY, ankleX, ankleY)
        v.drawFocalJoint(c, kneeX, kneeY, p)
        v.drawPlate(c, ankleX + 4f, ankleY - 4f, 7.5f)
    }

    /** 43. CONVENTIONAL_DEADLIFT: Heavy Olympic barbell from floor extending knees & hips together. */
    private fun drawConventionalDeadlift(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawMotionLine(c, 146f, 146f, 146f, 96f, p, con)

        val hipX = lerp(92f, 128f, p)
        val hipY = lerp(116f, 100f, p)
        val shX = lerp(144f, 130f, p)
        val shY = lerp(84f, 54f, p)
        val ankleX = 124f
        val ankleY = 162f
        val barX = 146f
        val barY = lerp(146f, 96f, p)

        v.solveTwoBoneIK(hipX, hipY, ankleX, ankleY, 34f, 34f, -1f)
        val kneeX = v.ikOut[0]
        val kneeY = v.ikOut[1]

        v.drawMuscleZone(
            c, (shX + hipX) * 0.5f - 4f, (shY + hipY) * 0.5f - 2f, 16f, 9f,
            lerp(-32f, -85f, p), p, con
        )
        v.drawMuscleZone(c, hipX - 4f, hipY + 8f, 13f, 14f, 0f, p, con)

        v.drawHead(c, lerp(158f, 132f, p), lerp(72f, 34f, p), 9.5f)
        v.drawPolyline(c, shX, shY, hipX, hipY, kneeX, kneeY, ankleX, ankleY)
        v.drawLimb(c, shX, shY, barX, barY)
        v.drawFocalJoint(c, hipX, hipY, p)
        v.drawJoint(c, kneeX, kneeY)
        v.drawOlympicBarbell(c, barX, barY, barX, barY, 17f)
    }

    /** 44. SUMO_DEADLIFT: Front-view wide sumo stance with narrow grip inside wide-tracking knees. */
    private fun drawSumoDeadlift(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val cx = 130f

        val barY = lerp(144f, 102f, p)
        val hipY = lerp(124f, 100f, p)
        val shY = lerp(82f, 56f, p)

        v.drawMotionLine(c, cx, 146f, cx, 98f, p, con)
        // Adductors, quads & glutes highlights
        v.drawMuscleZone(c, cx - 22f, hipY + 14f, 14f, 10f, -26f, p, con)
        v.drawMuscleZone(c, cx + 22f, hipY + 14f, 14f, 10f, 26f, p, con)

        // Wide sumo stance legs with knees tracking outward over toes
        val lHipX = cx - 12f
        val rHipX = cx + 12f
        val lFootX = cx - 50f
        val rFootX = cx + 50f
        val footY = 162f

        v.solveTwoBoneIK(lHipX, hipY, lFootX, footY, 36f, 36f, +1f)
        val lKneeX = v.ikOut[0]
        val lKneeY = v.ikOut[1]
        v.solveTwoBoneIK(rHipX, hipY, rFootX, footY, 36f, 36f, -1f)
        val rKneeX = v.ikOut[0]
        val rKneeY = v.ikOut[1]

        v.drawHead(c, cx, shY - 20f, 9.5f)
        c.drawLine(cx - 18f, shY, cx + 18f, shY, v.bodyStroke)
        c.drawLine(cx, shY - 10f, cx, hipY, v.bodyStroke)
        c.drawLine(lHipX, hipY, rHipX, hipY, v.bodyStroke)
        v.drawPolyline(c, lHipX, hipY, lKneeX, lKneeY, lFootX, footY)
        v.drawPolyline(c, rHipX, hipY, rKneeX, rKneeY, rFootX, footY)

        // Straight arms gripping barbell narrow INSIDE the knees
        v.drawLimb(c, cx - 16f, shY, cx - 16f, barY)
        v.drawLimb(c, cx + 16f, shY, cx + 16f, barY)
        v.drawFocalJoint(c, cx, hipY, p)
        v.drawOlympicBarbell(c, cx - 68f, barY, cx + 68f, barY, 15f)
    }

    /** 45 & 46. ROMANIAN_DEADLIFT / DUMBBELL_ROMANIAN_DEADLIFT: Hip hinge with barbell or twin dumbbells. */
    private fun drawRomanianDeadlift(
        v: ExerciseVectorMotionView,
        c: Canvas,
        p: Float,
        con: Boolean,
        dumbbells: Boolean
    ) {
        v.drawFloor(c, 164f)
        v.drawMotionLine(c, 94f, 106f, 128f, 104f, p, con)
        v.drawMotionLine(c, 148f, 134f, 140f, 96f, p, con)

        val hipX = lerp(94f, 128f, p)
        val hipY = lerp(106f, 102f, p)
        val shX = lerp(152f, 130f, p)
        val shY = lerp(84f, 56f, p)
        val kneeX = lerp(122f, 128f, p)
        val kneeY = 132f
        val ankleX = 124f
        val ankleY = 162f
        val handX = lerp(148f, 140f, p)
        val handY = lerp(134f, 96f, p)

        v.drawMuscleZone(
            c, (hipX + kneeX) * 0.5f - 6f, (hipY + kneeY) * 0.5f + 4f, 10f, 18f,
            lerp(-35f, -4f, p), p, con
        )
        v.drawMuscleZone(c, hipX - 4f, hipY + 2f, 12f, 10f, 0f, p, con)

        v.drawHead(c, lerp(168f, 132f, p), lerp(74f, 36f, p), 9.5f)
        v.drawPolyline(c, shX, shY, hipX, hipY, kneeX, kneeY, ankleX, ankleY)

        if (dumbbells) {
            v.drawSecondaryLimb(c, shX + 4f, shY - 2f, handX + 7f, handY - 5f)
            v.drawDumbbells(c, handX + 7f, handY - 5f, 0f, Float.NaN, Float.NaN, 0f)
            v.drawLimb(c, shX, shY, handX, handY)
            v.drawFocalJoint(c, hipX, hipY, p)
            v.drawJoint(c, kneeX, kneeY)
            v.drawDumbbells(c, handX, handY, 0f, Float.NaN, Float.NaN, 0f)
        } else {
            v.drawLimb(c, shX, shY, handX, handY)
            v.drawFocalJoint(c, hipX, hipY, p)
            v.drawJoint(c, kneeX, kneeY)
            v.drawOlympicBarbell(c, handX, handY, handX, handY, 13.5f)
        }
    }

    /** 47. LEG_CURL: Prone leg curl bench machine curling heels toward glutes. */
    private fun drawLyingLegCurl(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val kneeX = 154f
        val kneeY = 114f
        v.drawLegExtensionCurlMachine(c, false, kneeX, kneeY, 164f)

        val hipX = 114f
        val hipY = 114f
        val shinLen = 44f

        v.drawMotionArc(c, kneeX, kneeY, shinLen, 2f, -112f, p, con)
        v.drawMuscleZone(c, 134f, 106f, 19f, 9f, 0f, p, con)

        v.drawHead(c, 58f, 108f, 9.5f)
        v.drawPolyline(c, 70f, 114f, hipX, hipY, kneeX, kneeY)
        v.drawLimb(c, 74f, 114f, 62f, 132f)

        val deg = lerp(2f, -112f, p)
        val rad = Math.toRadians(deg.toDouble())
        val ankleX = kneeX + cos(rad).toFloat() * shinLen
        val ankleY = kneeY + sin(rad).toFloat() * shinLen

        c.drawLine(kneeX, kneeY, ankleX, ankleY, v.equipmentStroke)
        v.drawLimb(c, kneeX, kneeY, ankleX, ankleY)
        v.drawFocalJoint(c, kneeX, kneeY, p)
        v.drawPlate(c, ankleX + 4f, ankleY - 4f, 7.5f)
    }

    /** 48. SEATED_LEG_CURL: Seated leg curl machine with thigh lock curling heels under seat. */
    private fun drawSeatedLegCurl(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        val kneeX = 144f
        val kneeY = 108f
        v.drawLegExtensionCurlMachine(c, true, kneeX, kneeY, 164f)
        v.drawPad(c, 118f, 94f, 138f, 102f, 4f)

        val hipX = 96f
        val hipY = 108f
        val shinLen = 44f

        v.drawMotionArc(c, kneeX, kneeY, shinLen, 8f, 108f, p, con)
        v.drawMuscleZone(c, 122f, 115f, 19f, 9f, 0f, p, con)

        v.drawHead(c, 92f, 44f, 9.5f)
        v.drawPolyline(c, 92f, 56f, hipX, hipY, kneeX, kneeY)
        v.drawLimb(c, 94f, 70f, 124f, 98f)

        val deg = lerp(8f, 108f, p)
        val rad = Math.toRadians(deg.toDouble())
        val ankleX = kneeX + cos(rad).toFloat() * shinLen
        val ankleY = kneeY + sin(rad).toFloat() * shinLen

        c.drawLine(kneeX, kneeY, ankleX, ankleY, v.equipmentStroke)
        v.drawLimb(c, kneeX, kneeY, ankleX, ankleY)
        v.drawFocalJoint(c, kneeX, kneeY, p)
        v.drawPlate(c, ankleX - 4f, ankleY + 4f, 7.5f)
    }

    /** 49. HIP_THRUST: Flat bench supporting upper back + Olympic barbell thrusting hips to bridge. */
    private fun drawHipThrust(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloor(c, 164f)
        v.drawFlatBench(c, 34f, 84f, 104f, 164f, false)

        val backX = 88f
        val backY = 104f
        val hipX = lerp(128f, 132f, p)
        val hipY = lerp(142f, 104f, p)
        val kneeX = 182f
        val kneeY = lerp(112f, 104f, p)
        val footX = 184f
        val footY = 162f

        v.drawMotionLine(c, 130f, 146f, 130f, 94f, p, con)
        v.drawMuscleZone(c, hipX, hipY + 6f, 18f, 12f, 0f, p, con)

        v.drawHead(c, lerp(78f, 68f, p), lerp(88f, 96f, p), 9.5f)
        v.drawPolyline(c, backX, backY, hipX, hipY, kneeX, kneeY, footX, footY)
        v.drawFocalJoint(c, hipX, hipY, p)
        v.drawJoint(c, kneeX, kneeY)
        v.drawOlympicBarbell(c, hipX, hipY - 4f, hipX, hipY - 4f, 15f)
    }

    /** 50. GLUTE_BRIDGE: Supine on floor mat (no bench) driving hips into full diagonal glute bridge. */
    private fun drawGluteBridge(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloorMat(c, 34f, 218f, 156f)

        val shX = 80f
        val shY = 148f
        val hipX = lerp(128f, 132f, p)
        val hipY = lerp(148f, 114f, p)
        val kneeX = 176f
        val kneeY = lerp(110f, 104f, p)
        val footX = 188f
        val footY = 150f

        v.drawMotionLine(c, 130f, 146f, 130f, 102f, p, con)
        v.drawMuscleZone(c, hipX, hipY + 5f, 18f, 11f, lerp(0f, -24f, p), p, con)

        v.drawHead(c, 58f, 142f, 9.5f)
        v.drawPolyline(c, shX, shY, hipX, hipY, kneeX, kneeY, footX, footY)
        // Arms anchored flat on mat beside torso for stability
        v.drawSecondaryLimb(c, shX + 4f, shY, 136f, 150f)
        v.drawFocalJoint(c, hipX, hipY, p)
        v.drawJoint(c, kneeX, kneeY)
    }

    /** 51. CALF_RAISE: Standing on elevated calf block rising onto balls of feet. */
    private fun drawCalfRaise(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawCalfBlock(c, 118f, 162f, 144f, 164f)

        val rise = lerp(0f, -20f, p)
        val toeX = 132f
        val toeY = 144f
        val heelX = 112f
        val heelY = lerp(158f, 128f, p)
        val ankleX = 122f
        val ankleY = lerp(146f, 124f, p)
        val kneeX = 124f
        val kneeY = 106f + rise
        val hipX = 122f
        val hipY = 76f + rise
        val shX = 122f
        val shY = 44f + rise

        v.drawMotionLine(c, 92f, 158f, 92f, 126f, p, con)
        v.drawMotionLine(c, 164f, 64f, 164f, 38f, p, con)
        v.drawMuscleZone(c, ankleX - 7f, (kneeY + ankleY) * 0.5f, 9f, 16f, 4f, p, con)

        v.drawHead(c, shX + 2f, shY - 16f, 9f)
        v.drawPolyline(c, shX, shY, hipX, hipY, kneeX, kneeY, ankleX, ankleY, toeX, toeY)
        c.drawLine(ankleX, ankleY, heelX, heelY, v.bodyStroke)
        v.drawLimb(c, shX, shY, shX + 2f, hipY + 8f)
        v.drawDumbbells(c, shX + 2f, hipY + 14f, 0f, Float.NaN, Float.NaN, 0f)
        v.drawFocalJoint(c, ankleX, ankleY, p)
    }

    /** 52. SEATED_CALF_RAISE: Seated calf machine with knee pad lifting heels on foot block. */
    private fun drawSeatedCalfRaise(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawCalfBlock(c, 140f, 180f, 148f, 164f)
        v.drawPad(c, 68f, 114f, 112f, 124f, 4f)
        c.drawLine(90f, 124f, 90f, 164f, v.equipmentStroke)

        val rise = lerp(0f, -14f, p)
        val hipX = 92f
        val hipY = 108f
        val kneeX = 148f
        val kneeY = 108f + rise
        val ankleX = 146f
        val ankleY = lerp(152f, 134f, p)
        val toeX = 160f
        val toeY = 148f
        val heelX = 134f
        val heelY = lerp(160f, 136f, p)

        c.drawLine(90f, 102f, kneeX + 18f, kneeY - 10f, v.equipmentStroke)
        v.drawPad(c, kneeX - 10f, kneeY - 14f, kneeX + 8f, kneeY - 4f, 4f)
        v.drawOlympicBarbell(c, kneeX + 24f, kneeY - 10f, kneeX + 24f, kneeY - 10f, 11f)

        v.drawMotionLine(c, 122f, 160f, 122f, 134f, p, con)
        v.drawMuscleZone(c, ankleX - 6f, (kneeY + ankleY) * 0.5f, 9f, 15f, 2f, p, con)

        v.drawHead(c, 92f, 46f, 9.5f)
        v.drawPolyline(c, 92f, 58f, hipX, hipY, kneeX, kneeY, ankleX, ankleY, toeX, toeY)
        c.drawLine(ankleX, ankleY, heelX, heelY, v.bodyStroke)
        v.drawLimb(c, 92f, 70f, kneeX - 4f, kneeY - 10f)
        v.drawFocalJoint(c, ankleX, ankleY, p)
    }

    // ==================== 53–56. CORE ====================

    /** 53. CORE_PLANK: Floor mat + horizontal forearm plank with isometric core bracing wave. */
    private fun drawCorePlank(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloorMat(c, 34f, 224f, 150f)
        v.drawMotionLine(c, 96f, 88f, 160f, 88f, p, con)

        val brace = lerp(0f, -3f, p)
        val shX = 182f
        val shY = 110f + brace
        val hipX = 122f
        val hipY = 113f + brace
        val toeX = 48f
        val toeY = 144f
        val elbowX = 180f
        val elbowY = 144f
        val handX = 198f
        val handY = 144f

        v.drawMuscleZone(c, 142f, 116f + brace, 24f, 11f, 3f, p, con)

        v.drawHead(c, 202f, 100f + brace, 9.5f)
        v.drawPolyline(c, handX, handY, elbowX, elbowY, shX, shY, hipX, hipY, toeX, toeY)
        v.drawFocalJoint(c, hipX, hipY, p)
        v.drawJoint(c, shX, shY)
        v.drawJoint(c, elbowX, elbowY)
    }

    /** 54. CABLE_CRUNCH: High pulley tower + kneeling athlete flexing spine downward with rope. */
    private fun drawCableCrunch(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloorMat(c, 64f, 180f, 164f)
        v.drawHighPulleyRig(c, 212f, 16f, 184f, 22f, 164f, false, 0f)

        val hipX = 104f
        val hipY = 116f
        val kneeX = 124f
        val kneeY = 158f
        val footX = 82f
        val footY = 158f

        v.drawMotionArc(c, hipX, hipY, 46f, -78f, -14f, p, con)

        val torsoDeg = lerp(-78f, -14f, p)
        val torsoRad = Math.toRadians(torsoDeg.toDouble())
        val shX = hipX + cos(torsoRad).toFloat() * 44f
        val shY = hipY + sin(torsoRad).toFloat() * 44f
        val headX = hipX + cos(torsoRad).toFloat() * 58f
        val headY = hipY + sin(torsoRad).toFloat() * 58f
        val handX = shX + 12f
        val handY = shY - 6f

        v.drawMuscleZone(
            c, (hipX + shX) * 0.5f + 6f, (hipY + shY) * 0.5f + 8f, 16f, 10f,
            torsoDeg, p, con
        )

        c.drawLine(184f, 22f, handX, handY, v.cableStroke)
        v.drawHead(c, headX, headY, 9f)
        v.drawPolyline(c, footX, footY, kneeX, kneeY, hipX, hipY, shX, shY)
        v.drawPolyline(c, shX, shY, shX + 14f, shY + 10f, handX, handY)
        v.drawFocalJoint(c, hipX, hipY, p)
        v.drawPlate(c, handX, handY, 5f)
    }

    /** 55. HANGING_LEG_RAISE: Fixed overhead pull-up bar + hanging athlete curling legs upward. */
    private fun drawHangingLegRaise(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawPullUpBar(c, 58f, 202f, 20f)
        val shX = 114f
        val shY = 58f
        val hipX = 114f
        val hipY = 104f
        val legLen = 52f

        v.drawMotionArc(c, hipX, hipY, legLen, 88f, -8f, p, con)
        v.drawMuscleZone(c, hipX + 6f, hipY - 12f, 12f, 16f, 0f, p, con)

        v.drawHead(c, shX + 2f, shY - 16f, 9f)
        v.drawLimb(c, shX, shY, shX, 20f)
        v.drawLimb(c, shX, shY, hipX, hipY)

        val legDeg = lerp(88f, -8f, p)
        val legRad = Math.toRadians(legDeg.toDouble())
        val kneeX = hipX + cos(legRad).toFloat() * 28f
        val kneeY = hipY + sin(legRad).toFloat() * 28f
        val footX = hipX + cos(legRad + 0.08).toFloat() * legLen
        val footY = hipY + sin(legRad + 0.08).toFloat() * legLen

        v.drawPolyline(c, hipX, hipY, kneeX, kneeY, footX, footY)
        v.drawFocalJoint(c, hipX, hipY, p)
    }

    /** 56. CRUNCH_LEG_RAISE: Floor mat + supine athlete curling torso & legs together. */
    private fun drawCrunchLegRaise(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        v.drawFloorMat(c, 34f, 224f, 152f)
        val hipX = 126f
        val hipY = 140f

        v.drawMotionArc(c, hipX, hipY, 48f, -172f, -124f, p, con)
        v.drawMotionArc(c, hipX, hipY, 52f, -14f, -64f, p, con)
        v.drawMuscleZone(c, hipX - 4f, 128f, 18f, 12f, 0f, p, con)

        val torsoDeg = lerp(-172f, -124f, p)
        val torsoRad = Math.toRadians(torsoDeg.toDouble())
        val shX = hipX + cos(torsoRad).toFloat() * 46f
        val shY = hipY + sin(torsoRad).toFloat() * 46f
        val headX = hipX + cos(torsoRad).toFloat() * 62f
        val headY = hipY + sin(torsoRad).toFloat() * 62f

        val legDeg = lerp(-14f, -64f, p)
        val legRad = Math.toRadians(legDeg.toDouble())
        val kneeX = hipX + cos(legRad).toFloat() * 34f
        val kneeY = hipY + sin(legRad).toFloat() * 34f
        val footX = kneeX + cos(legRad + 0.35).toFloat() * 30f
        val footY = kneeY + sin(legRad + 0.35).toFloat() * 30f

        v.drawHead(c, headX, headY, 9.5f)
        v.drawPolyline(c, shX, shY, hipX, hipY, kneeX, kneeY, footX, footY)
        v.drawLimb(c, shX, shY, headX + 4f, headY - 6f)
        v.drawFocalJoint(c, hipX, hipY, p)
    }

    /** Fallback only for unrecognized user-entered custom exercises. */
    private fun drawGenericDumbbell(v: ExerciseVectorMotionView, c: Canvas, p: Float, con: Boolean) {
        val cx = 130f
        val y = lerp(108f, 70f, p)
        v.drawMotionLine(c, cx, 114f, cx, 64f, p, con)
        v.drawMuscleZone(c, cx, y, 26f, 18f, 0f, p, con)
        c.drawLine(cx - 38f, y, cx + 38f, y, v.barStroke)
        v.drawPad(c, cx - 50f, y - 20f, cx - 38f, y + 20f, 5f)
        v.drawPad(c, cx + 38f, y - 20f, cx + 50f, y + 20f, 5f)
        v.drawFocalJoint(c, cx, y, p)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
