package com.gymcore.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.PresetRoutine;
import com.gymcore.app.ui.view.ExerciseVectorMotionView;
import com.gymcore.app.ui.view.ExerciseVectorMotionView.MovementType;

import org.json.JSONObject;
import org.junit.BeforeClass;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class ExerciseCatalogMatcherTest {

    private static final EnumSet<MovementType> BARBELL_ONLY_MOTIONS = EnumSet.of(
            MovementType.BENCH_PRESS_FLAT,
            MovementType.BARBELL_INCLINE_PRESS,
            MovementType.BARBELL_OVERHEAD_PRESS,
            MovementType.BARBELL_BENT_ROW,
            MovementType.PENDLAY_ROW,
            MovementType.BARBELL_BICEP_CURL,
            MovementType.BACK_SQUAT,
            MovementType.FRONT_SQUAT,
            MovementType.CONVENTIONAL_DEADLIFT,
            MovementType.SUMO_DEADLIFT,
            MovementType.ROMANIAN_DEADLIFT,
            MovementType.HIP_THRUST
    );

    private static final EnumSet<MovementType> DUMBBELL_ONLY_MOTIONS = EnumSet.of(
            MovementType.DUMBBELL_BENCH_PRESS,
            MovementType.FLOOR_PRESS,
            MovementType.DUMBBELL_INCLINE_PRESS,
            MovementType.DUMBBELL_CHEST_FLY,
            MovementType.DUMBBELL_OVERHEAD_PRESS,
            MovementType.ARNOLD_PRESS,
            MovementType.DUMBBELL_LATERAL_RAISE,
            MovementType.DUMBBELL_BENT_ROW,
            MovementType.ONE_ARM_DUMBBELL_ROW,
            MovementType.CHEST_SUPPORTED_ROW,
            MovementType.DUMBBELL_BICEP_CURL,
            MovementType.INCLINE_DUMBBELL_CURL,
            MovementType.HAMMER_CURL,
            MovementType.GOBLET_SQUAT,
            MovementType.BULGARIAN_SPLIT_SQUAT,
            MovementType.DUMBBELL_ROMANIAN_DEADLIFT
    );

    private static Path assetsRoot;
    private static List<ExerciseGuide> catalog;

    @BeforeClass
    public static void loadCatalog() throws Exception {
        assetsRoot = Paths.get("src", "main", "assets");
        if (!Files.exists(assetsRoot)) {
            assetsRoot = Paths.get("app", "src", "main", "assets");
        }
        String raw = new String(
                Files.readAllBytes(assetsRoot.resolve(ExerciseCatalogMatcher.ASSET_FILE_NAME)),
                StandardCharsets.UTF_8);
        catalog = ExerciseCatalogMatcher.parseJson(raw);
    }

    @Test
    public void catalogCovers100PercentOneToOneWithDedicatedNonGenericMotionTypesAndValidAssets() throws Exception {
        assertTrue("Catalog must contain at least 56 exercises, found " + catalog.size(),
                catalog.size() >= 56);

        Set<String> seenIds = new HashSet<>();
        EnumSet<MovementType> seenMotionTypes = EnumSet.noneOf(MovementType.class);

        for (ExerciseGuide guide : catalog) {
            assertTrue("Duplicate exercise id: " + guide.id, seenIds.add(guide.id));
            assertFalse(guide.getLocalizedName(false).isEmpty());
            assertFalse(guide.getLocalizedName(true).isEmpty());
            assertFalse(guide.getLocalizedPrimaryMuscle(false).isEmpty());
            assertFalse(guide.getLocalizedPrimaryMuscle(true).isEmpty());
            assertFalse(guide.getLocalizedSecondaryMuscles(false).isEmpty());
            assertFalse(guide.getLocalizedSecondaryMuscles(true).isEmpty());
            assertFalse(guide.getLocalizedEquipment(false).isEmpty());
            assertFalse(guide.getLocalizedEquipment(true).isEmpty());
            assertTrue("Spanish steps must have >= 3 steps: " + guide.id,
                    guide.getLocalizedSteps(false).size() >= 3);
            assertTrue("English steps must have >= 3 steps: " + guide.id,
                    guide.getLocalizedSteps(true).size() >= 3);
            assertFalse(guide.getLocalizedTip(false).isEmpty());
            assertFalse(guide.getLocalizedTip(true).isEmpty());

            // v5 normalized canonical muscle group verification
            assertNotNull("Missing normalized primaryMuscleGroup on " + guide.id,
                    guide.primaryMuscleGroup);
            assertNotNull("secondaryMuscleGroups must not be null on " + guide.id,
                    guide.secondaryMuscleGroups);
            assertFalse("secondaryMuscleGroups must not duplicate primary on " + guide.id,
                    guide.secondaryMuscleGroups.contains(guide.primaryMuscleGroup));

            MovementType parsedMotion = MovementType.fromMotionType(guide.motionType);
            assertNotNull("Invalid motionType '" + guide.motionType + "' on " + guide.id, parsedMotion);
            assertTrue("Exercise must not use GENERIC_DUMBBELL fallback: " + guide.id,
                    parsedMotion.isSpecific());
            assertTrue("Duplicate shared motionType '" + parsedMotion + "' on " + guide.id
                    + " — every catalog exercise must have a 1-to-1 dedicated animation",
                    seenMotionTypes.add(parsedMotion));

            // Strict equipment coherence audit for each catalog entry
            String equipLower = (guide.getLocalizedEquipment(false) + " " + guide.getLocalizedEquipment(true))
                    .toLowerCase(Locale.US);
            String nameLower = (guide.getLocalizedName(false) + " " + guide.getLocalizedName(true))
                    .toLowerCase(Locale.US);
            if ((nameLower.contains("mancuerna") || nameLower.contains("dumbbell"))
                    && !nameLower.contains("barra") && !nameLower.contains("barbell")) {
                assertFalse("Dumbbell exercise must never draw a barbell animation: " + guide.id,
                        BARBELL_ONLY_MOTIONS.contains(parsedMotion));
            }
            if ((nameLower.contains("con barra") || nameLower.contains("barbell"))
                    && !nameLower.contains("mancuerna") && !nameLower.contains("dumbbell")) {
                assertFalse("Barbell exercise must never draw a dumbbell animation: " + guide.id,
                        DUMBBELL_ONLY_MOTIONS.contains(parsedMotion));
            }
            if (equipLower.contains("polea") || equipLower.contains("cable")) {
                assertFalse("Cable exercise must not reuse dumbbell-only motion: " + guide.id,
                        DUMBBELL_ONLY_MOTIONS.contains(parsedMotion));
            }

            Path animPath = assetsRoot.resolve(guide.animationAsset);
            assertTrue("Missing Lottie asset: " + guide.animationAsset, Files.exists(animPath));
            JSONObject lottie = new JSONObject(new String(Files.readAllBytes(animPath), StandardCharsets.UTF_8));
            assertEquals("5.7.4", lottie.getString("v"));
            assertTrue(lottie.getJSONArray("layers").length() >= 1);
        }

        assertEquals("Every specific MovementType engine (56) must map 1-to-1 to exercises_catalog.json",
                MovementType.values().length - 1, seenMotionTypes.size());
    }

    @Test
    public void mapsEveryKeyExerciseOneToOneToItsExactApparatusAndBiomechanics() {
        // Chest: strict separation between barbell, dumbbell, floor, machine, cable & bodyweight
        assertMotion("Press Banca", MovementType.BENCH_PRESS_FLAT);
        assertMotion("Flat Barbell Bench Press", MovementType.BENCH_PRESS_FLAT);
        assertMotion("Press de banca con mancuernas", MovementType.DUMBBELL_BENCH_PRESS);
        assertMotion("Floor press con mancuernas", MovementType.FLOOR_PRESS);
        assertMotion("Press de pecho en máquina", MovementType.MACHINE_CHEST_PRESS);
        assertMotion("Press inclinado con mancuernas", MovementType.DUMBBELL_INCLINE_PRESS);
        assertMotion("Press inclinado con barra", MovementType.BARBELL_INCLINE_PRESS);
        assertNotEquals(motionOf("Press inclinado con mancuernas"), motionOf("Press inclinado con barra"));
        assertMotion("Aperturas con mancuernas en banco", MovementType.DUMBBELL_CHEST_FLY);
        assertMotion("Cruces en polea alta", MovementType.CABLE_CROSSOVER_FLY);
        assertMotion("Aperturas en máquina (Pec Deck)", MovementType.PEC_DECK_FLY);
        assertNotEquals(MovementType.CABLE_CROSSOVER_FLY, motionOf("Aperturas en máquina (Pec Deck)"));
        assertMotion("Fondos en paralelas", MovementType.DIPS);
        assertMotion("Flexiones de pecho", MovementType.PUSH_UP);

        // Shoulders: strict barbell vs dumbbell vs Arnold vs cable lateral vs rear delt vs face pull
        assertMotion("Press militar de pie", MovementType.BARBELL_OVERHEAD_PRESS);
        assertMotion("Press militar con barra", MovementType.BARBELL_OVERHEAD_PRESS);
        assertMotion("Press militar con mancuernas", MovementType.DUMBBELL_OVERHEAD_PRESS);
        assertMotion("Seated Dumbbell Shoulder Press", MovementType.DUMBBELL_OVERHEAD_PRESS);
        assertMotion("Press de hombro con mancuernas", MovementType.DUMBBELL_OVERHEAD_PRESS);
        assertNotEquals(MovementType.BARBELL_OVERHEAD_PRESS, motionOf("Press militar con mancuernas"));
        assertMotion("Press Arnold con mancuernas", MovementType.ARNOLD_PRESS);
        assertMotion("Elevaciones laterales con mancuernas", MovementType.DUMBBELL_LATERAL_RAISE);
        assertMotion("Elevaciones laterales en polea", MovementType.CABLE_LATERAL_RAISE);
        assertNotEquals(MovementType.DUMBBELL_LATERAL_RAISE, motionOf("Elevaciones laterales en polea"));
        assertMotion("Pájaros posteriores", MovementType.REAR_DELT_FLY);
        assertMotion("Face pull en polea", MovementType.FACE_PULL);

        // Back: pull-up vs weighted pull-up vs lat pulldown, barbell vs dumbbell vs Pendlay vs cable vs one-arm vs chest-supported
        assertMotion("Dominadas pronas", MovementType.PULL_UP);
        assertMotion("Dominadas lastradas", MovementType.WEIGHTED_PULL_UP);
        assertMotion("Jalón al pecho", MovementType.LAT_PULLDOWN);
        assertMotion("Remo con barra", MovementType.BARBELL_BENT_ROW);
        assertMotion("Remo inclinado con mancuernas", MovementType.DUMBBELL_BENT_ROW);
        assertMotion("Bent-Over Dumbbell Row", MovementType.DUMBBELL_BENT_ROW);
        assertNotEquals(MovementType.BARBELL_BENT_ROW, motionOf("Remo inclinado con mancuernas"));
        assertMotion("Remo con barra Pendlay", MovementType.PENDLAY_ROW);
        assertMotion("Remo sentado en polea neutra", MovementType.SEATED_CABLE_ROW);
        assertMotion("Remo con mancuerna a un brazo", MovementType.ONE_ARM_DUMBBELL_ROW);
        assertMotion("Remo apoyo en pecho con mancuernas", MovementType.CHEST_SUPPORTED_ROW);

        // Arms: barbell curl vs dumbbell curl vs incline curl vs hammer vs preacher; pushdown vs skullcrusher vs overhead
        assertMotion("Curl de bíceps con barra Z", MovementType.BARBELL_BICEP_CURL);
        assertMotion("Curl de bíceps con mancuernas", MovementType.DUMBBELL_BICEP_CURL);
        assertMotion("Curl de bíceps alterno", MovementType.DUMBBELL_BICEP_CURL);
        assertMotion("Curl inclinado con mancuernas", MovementType.INCLINE_DUMBBELL_CURL);
        assertNotEquals(MovementType.BARBELL_BICEP_CURL, motionOf("Curl de bíceps con mancuernas"));
        assertMotion("Curl martillo con mancuernas", MovementType.HAMMER_CURL);
        assertMotion("Curl predicador en banco Scott", MovementType.PREACHER_CURL);
        assertMotion("Extensión de tríceps en polea", MovementType.TRICEP_PUSHDOWN);
        assertMotion("Press francés", MovementType.SKULLCRUSHER);
        assertMotion("Extensión de tríceps tras nuca con mancuerna", MovementType.OVERHEAD_TRICEP_EXTENSION);

        // Legs, Glutes & Calves: back vs front vs goblet squat; conventional vs sumo vs barbell RDL vs dumbbell RDL; hip thrust vs glute bridge
        assertMotion("Sentadilla trasera con barra", MovementType.BACK_SQUAT);
        assertMotion("Sentadilla frontal o hack squat", MovementType.FRONT_SQUAT);
        assertMotion("Sentadilla goblet con mancuerna", MovementType.GOBLET_SQUAT);
        assertNotEquals(MovementType.FRONT_SQUAT, motionOf("Sentadilla goblet con mancuerna"));
        assertMotion("Prensa inclinada", MovementType.LEG_PRESS);
        assertMotion("Zancada búlgara con mancuernas", MovementType.BULGARIAN_SPLIT_SQUAT);
        assertMotion("Zancadas alternas con mancuernas", MovementType.WALKING_LUNGE);
        assertMotion("Extensión de cuádriceps", MovementType.LEG_EXTENSION);
        assertMotion("Peso Muerto Convencional", MovementType.CONVENTIONAL_DEADLIFT);
        assertMotion("Peso muerto sumo", MovementType.SUMO_DEADLIFT);
        assertMotion("Peso muerto rumano con barra", MovementType.ROMANIAN_DEADLIFT);
        assertMotion("Peso muerto rumano con mancuernas", MovementType.DUMBBELL_ROMANIAN_DEADLIFT);
        assertMotion("Dumbbell Romanian Deadlift", MovementType.DUMBBELL_ROMANIAN_DEADLIFT);
        assertNotEquals(MovementType.ROMANIAN_DEADLIFT, motionOf("Peso muerto rumano con mancuernas"));
        assertMotion("Curl femoral tumbado", MovementType.LEG_CURL);
        assertMotion("Curl femoral sentado", MovementType.SEATED_LEG_CURL);
        assertMotion("Hip thrust con barra", MovementType.HIP_THRUST);
        assertMotion("Puente de glúteo", MovementType.GLUTE_BRIDGE);
        assertNotEquals(MovementType.HIP_THRUST, motionOf("Puente de glúteo"));
        assertMotion("Elevación de gemelos de pie", MovementType.CALF_RAISE);
        assertMotion("Elevación de gemelos sentado", MovementType.SEATED_CALF_RAISE);

        // Core
        assertMotion("Plancha abdominal", MovementType.CORE_PLANK);
        assertMotion("Crunch en polea alta", MovementType.CABLE_CRUNCH);
        assertMotion("Elevaciones de piernas colgado", MovementType.HANGING_LEG_RAISE);
        assertMotion("Crunch abdominal", MovementType.CRUNCH_LEG_RAISE);
    }

    @Test
    public void matchesEveryExerciseFromPresetRoutinesWithCoherentEquipmentAndMotionTypeInBothLanguages()
            throws Exception {
        String presetRaw = new String(
                Files.readAllBytes(assetsRoot.resolve(PresetRoutineLoader.ASSET_FILE_NAME)),
                StandardCharsets.UTF_8);
        PresetRoutine.Catalog presetCatalog = PresetRoutineLoader.parseJson(presetRaw);

        for (PresetRoutine routine : presetCatalog.routines) {
            for (PresetRoutine.PresetExercise ex : routine.exercises) {
                ExerciseGuide esGuide = ExerciseCatalogMatcher.findBestMatch(ex.nameEs, catalog);
                ExerciseGuide enGuide = ExerciseCatalogMatcher.findBestMatch(ex.nameEn, catalog);
                assertNotNull("Expected ES catalog match for preset exercise: " + ex.nameEs, esGuide);
                assertNotNull("Expected EN catalog match for preset exercise: " + ex.nameEn, enGuide);

                MovementType esMotion = MovementType.fromMotionType(esGuide.motionType);
                MovementType enMotion = MovementType.fromMotionType(enGuide.motionType);
                assertNotNull("Invalid ES motionType for " + ex.nameEs, esMotion);
                assertNotNull("Invalid EN motionType for " + ex.nameEn, enMotion);
                assertTrue("ES preset must use specific motionType: " + ex.nameEs, esMotion.isSpecific());
                assertTrue("EN preset must use specific motionType: " + ex.nameEn, enMotion.isSpecific());
                assertEquals("ES/EN motionType mismatch for " + ex.nameEs + " / " + ex.nameEn,
                        esMotion, enMotion);

                // Equipment coherence check directly on preset routine titles
                String lowerEs = ex.nameEs.toLowerCase(Locale.US);
                String lowerEn = ex.nameEn.toLowerCase(Locale.US);
                if (lowerEs.contains("mancuerna") || lowerEn.contains("dumbbell")) {
                    assertFalse("Preset dumbbell exercise mapped to barbell motion: " + ex.nameEs
                            + " -> " + esMotion, BARBELL_ONLY_MOTIONS.contains(esMotion));
                }
                if (lowerEs.contains("con barra") || lowerEn.contains("barbell")) {
                    assertFalse("Preset barbell exercise mapped to dumbbell motion: " + ex.nameEs
                            + " -> " + esMotion, DUMBBELL_ONLY_MOTIONS.contains(esMotion));
                }
            }
        }
    }

    @Test
    public void verifiesAnatomicalInverseKinematicsBendDirectionsHaveNoInvertedJoints() {
        float[] joint = new float[2];

        // 1. Flat Bench Press & Dumbbell Bench Press (+1f): head is LEFT (x=68), ribs RIGHT;
        //    at bottom (bar=(118,98), sh=(98,115)), elbow MUST tuck RIGHT/DOWN toward ribs (> shX)
        ExerciseVectorMotionView.solveTwoBoneIK(98f, 115f, 118f, 98f, 36f, 36f, +1f, joint);
        assertTrue("Bench press elbow must bend toward torso/ribs (>98), got X=" + joint[0],
                joint[0] > 115f);
        assertTrue("Bench press elbow must drop below bar (Y>115), got Y=" + joint[1],
                joint[1] > 115f);
        assertEquals(36f, Math.hypot(joint[0] - 98f, joint[1] - 115f), 0.5f);
        assertEquals(36f, Math.hypot(118f - joint[0], 98f - joint[1]), 0.5f);

        // 2. Incline Press (+1f): head is UP-LEFT (82,74), sh=(104,93), hand=(126,78);
        //    elbow MUST tuck DOWN/RIGHT toward ribs (> shX and > shY), NEVER backward toward head
        ExerciseVectorMotionView.solveTwoBoneIK(104f, 93f, 126f, 78f, 34f, 34f, +1f, joint);
        assertTrue("Incline press elbow must tuck toward ribs (>115), got X=" + joint[0],
                joint[0] > 115f);
        assertTrue("Incline press elbow must stay below shoulder (>98), got Y=" + joint[1],
                joint[1] > 98f);

        // 3. Floor Press (+1f): sh=(94,145), hand=(118,114) -> elbow stops near mat (Y~146, X>115)
        ExerciseVectorMotionView.solveTwoBoneIK(94f, 145f, 118f, 114f, 34f, 34f, +1f, joint);
        assertTrue("Floor press elbow must tuck toward torso (>115), got X=" + joint[0],
                joint[0] > 115f);
        assertTrue("Floor press elbow must not sink far below floor mat (<=152), got Y=" + joint[1],
                joint[1] <= 152f);

        // 4. Parallel Bar Dips (lBend=+1f, rBend=-1f): at bottom (shY=84, barY=88),
        //    elbows MUST flex UPWARD above the parallel bars (elbowY < 80), NEVER below the bars
        ExerciseVectorMotionView.solveTwoBoneIK(108f, 84f, 88f, 88f, 24f, 24f, +1f, joint);
        assertTrue("Dips left elbow must rise ABOVE parallel bar (<80), got Y=" + joint[1],
                joint[1] < 80f);
        ExerciseVectorMotionView.solveTwoBoneIK(152f, 84f, 172f, 88f, 24f, 24f, -1f, joint);
        assertTrue("Dips right elbow must rise ABOVE parallel bar (<80), got Y=" + joint[1],
                joint[1] < 80f);

        // 5. Cable Crossover Fly (lBend=+1f, rBend=-1f): at peak contraction, elbows stay WIDE outside hands
        float lHandX = 112f + (float) Math.cos(Math.toRadians(76f)) * 44f;
        float lHandY = 66f + (float) Math.sin(Math.toRadians(76f)) * 44f;
        ExerciseVectorMotionView.solveTwoBoneIK(112f, 66f, lHandX, lHandY, 26f, 24f, +1f, joint);
        assertTrue("Cable crossover left elbow must stay wide outside hand (<lHandX), got X=" + joint[0],
                joint[0] < lHandX - 8f);
        float rHandX = 148f + (float) Math.cos(Math.toRadians(104f)) * 44f;
        float rHandY = 66f + (float) Math.sin(Math.toRadians(104f)) * 44f;
        ExerciseVectorMotionView.solveTwoBoneIK(148f, 66f, rHandX, rHandY, 26f, 24f, -1f, joint);
        assertTrue("Cable crossover right elbow must stay wide outside hand (>rHandX), got X=" + joint[0],
                joint[0] > rHandX + 8f);

        // 6. Push-Up (+1f): facing right, elbow MUST tuck back behind shoulder (< shX) & above floor
        ExerciseVectorMotionView.solveTwoBoneIK(168f, 128f, 158f, 148f, 31f, 31f, +1f, joint);
        assertTrue("Push-up elbow must bend backward behind shoulder (<150), got X=" + joint[0],
                joint[0] < 150f);
        assertTrue("Push-up elbow must stay above floor (<136), got Y=" + joint[1],
                joint[1] < 136f);

        // 7. Back/Front Squat & Deadlift (-1f): facing right, knee MUST track forward (> hipX)
        ExerciseVectorMotionView.solveTwoBoneIK(96f, 124f, 128f, 162f, 34f, 34f, -1f, joint);
        assertTrue("Squat knee must track forward (>118), got X=" + joint[0], joint[0] > 118f);

        // 8. Sumo Deadlift front view (lBend=+1f, rBend=-1f): knees track WIDE outward over toes
        ExerciseVectorMotionView.solveTwoBoneIK(118f, 124f, 80f, 162f, 36f, 36f, +1f, joint);
        assertTrue("Sumo left knee must track wide left (<100), got X=" + joint[0], joint[0] < 100f);
        ExerciseVectorMotionView.solveTwoBoneIK(142f, 124f, 180f, 162f, 36f, 36f, -1f, joint);
        assertTrue("Sumo right knee must track wide right (>160), got X=" + joint[0], joint[0] > 160f);

        // 9. Rows (+1f): facing right, elbow MUST drive BACK behind shoulder at peak contraction
        ExerciseVectorMotionView.solveTwoBoneIK(148f, 72f, 132f, 96f, 33f, 33f, +1f, joint);
        assertTrue("Row elbow must drive backward behind shoulder (<130), got X=" + joint[0],
                joint[0] < 130f);
    }

    @Test
    public void returnsNullForBlankOrUnknownCustomExercise() {
        assertNull(ExerciseCatalogMatcher.findBestMatch("", catalog));
        assertNull(ExerciseCatalogMatcher.findBestMatch("   ", catalog));
        assertNull(ExerciseCatalogMatcher.findBestMatch(null, catalog));
        assertNull(ExerciseCatalogMatcher.findBestMatch("Ejercicio Inventado XYZ 9000", catalog));
    }

    private static MovementType motionOf(String query) {
        ExerciseGuide guide = ExerciseCatalogMatcher.findBestMatch(query, catalog);
        assertNotNull("Expected catalog match for: " + query, guide);
        MovementType motion = MovementType.fromMotionType(guide.motionType);
        assertNotNull("Expected valid motionType for: " + query, motion);
        return motion;
    }

    private static void assertMotion(String query, MovementType expected) {
        assertEquals("Wrong motionType for '" + query + "'", expected, motionOf(query));
    }
}
