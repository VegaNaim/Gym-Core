package com.gymcore.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.PresetRoutine;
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
import java.util.Set;

public class ExerciseCatalogMatcherTest {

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
    public void catalogCovers100PercentWithDedicatedNonGenericMotionTypesAndValidAssets() throws Exception {
        assertTrue("Catalog must contain at least 50 exercises, found " + catalog.size(),
                catalog.size() >= 50);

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

            MovementType parsedMotion = MovementType.fromMotionType(guide.motionType);
            assertNotNull("Invalid motionType '" + guide.motionType + "' on " + guide.id, parsedMotion);
            assertTrue("Exercise must not use GENERIC_DUMBBELL fallback: " + guide.id,
                    parsedMotion.isSpecific());
            seenMotionTypes.add(parsedMotion);

            Path animPath = assetsRoot.resolve(guide.animationAsset);
            assertTrue("Missing Lottie asset: " + guide.animationAsset, Files.exists(animPath));
            JSONObject lottie = new JSONObject(new String(Files.readAllBytes(animPath), StandardCharsets.UTF_8));
            assertEquals("5.7.4", lottie.getString("v"));
            assertTrue(lottie.getJSONArray("layers").length() >= 1);
        }

        assertEquals("Every specific MovementType engine (40) must be represented in exercises_catalog.json",
                MovementType.values().length - 1, seenMotionTypes.size());
    }

    @Test
    public void mapsEveryKeyExerciseOneToOneToItsExactApparatusAndBiomechanics() {
        // Chest
        assertMotion("Press Banca", MovementType.BENCH_PRESS_FLAT);
        assertMotion("Flat Barbell Bench Press", MovementType.BENCH_PRESS_FLAT);
        assertMotion("Press de banca con mancuernas", MovementType.DUMBBELL_BENCH_PRESS);
        assertMotion("Press inclinado con mancuerna", MovementType.BENCH_PRESS_INCLINE);
        assertMotion("Aperturas con mancuernas en banco", MovementType.DUMBBELL_CHEST_FLY);
        assertMotion("Cruces en polea alta", MovementType.CABLE_CROSSOVER_FLY);
        assertMotion("Cable Chest Fly", MovementType.CABLE_CROSSOVER_FLY);
        assertNotEquals(MovementType.BENCH_PRESS_FLAT, motionOf("Cruces en polea alta"));
        assertNotEquals(MovementType.CABLE_CROSSOVER_FLY, motionOf("Aperturas con mancuernas en banco"));
        assertMotion("Fondos en paralelas", MovementType.DIPS);
        assertMotion("Flexiones de pecho", MovementType.PUSH_UP);

        // Shoulders
        assertMotion("Press militar de pie", MovementType.OVERHEAD_PRESS);
        assertMotion("OHP con barra", MovementType.OVERHEAD_PRESS);
        assertMotion("Elevaciones laterales", MovementType.DUMBBELL_LATERAL_RAISE);
        assertMotion("Dumbbell Lateral Raises", MovementType.DUMBBELL_LATERAL_RAISE);
        assertNotEquals(MovementType.OVERHEAD_PRESS, motionOf("Elevaciones laterales"));
        assertMotion("Pájaros posteriores", MovementType.REAR_DELT_FLY);
        assertMotion("Face pull en polea", MovementType.FACE_PULL);
        assertNotEquals(MovementType.FACE_PULL, motionOf("Pájaros posteriores"));

        // Back (separate Pull-Up vs Seated Lat Pulldown, Barbell vs Seated Cable vs One-Arm vs Chest-Supported)
        assertMotion("Dominadas pronas", MovementType.PULL_UP);
        assertMotion("Jalón al pecho", MovementType.LAT_PULLDOWN);
        assertNotEquals(MovementType.PULL_UP, motionOf("Jalón al pecho"));
        assertMotion("Remo con barra", MovementType.BARBELL_BENT_ROW);
        assertMotion("Remo sentado en polea neutra", MovementType.SEATED_CABLE_ROW);
        assertMotion("Remo con mancuerna a un brazo", MovementType.ONE_ARM_DUMBBELL_ROW);
        assertMotion("Remo apoyo en pecho con mancuernas", MovementType.CHEST_SUPPORTED_ROW);

        // Biceps & Triceps
        assertMotion("Curl de bíceps", MovementType.BICEP_CURL);
        assertMotion("Curl martillo con mancuernas", MovementType.HAMMER_CURL);
        assertMotion("Curl predicador en banco Scott", MovementType.PREACHER_CURL);
        assertMotion("Extensión de tríceps en polea", MovementType.TRICEP_PUSHDOWN);
        assertMotion("Rope Tricep Pushdown", MovementType.TRICEP_PUSHDOWN);
        assertNotEquals(MovementType.BICEP_CURL, motionOf("Extensión de tríceps en polea"));
        assertMotion("Press francés", MovementType.SKULLCRUSHER);
        assertMotion("Extensión de tríceps tras nuca con mancuerna", MovementType.OVERHEAD_TRICEP_EXTENSION);

        // Legs, Glutes & Calves
        assertMotion("Sentadilla trasera con barra", MovementType.BACK_SQUAT);
        assertMotion("Sentadilla goblet con mancuerna", MovementType.FRONT_GOBLET_SQUAT);
        assertMotion("Prensa inclinada", MovementType.LEG_PRESS);
        assertMotion("Zancada búlgara con mancuernas", MovementType.BULGARIAN_SPLIT_SQUAT);
        assertMotion("Zancadas alternas con mancuernas", MovementType.WALKING_LUNGE);
        assertMotion("Extensión de cuádriceps", MovementType.LEG_EXTENSION);
        assertMotion("Peso Muerto Convencional", MovementType.CONVENTIONAL_DEADLIFT);
        assertMotion("RDL con mancuernas", MovementType.ROMANIAN_DEADLIFT);
        assertMotion("Curl femoral tumbado", MovementType.LEG_CURL);
        assertMotion("Curl femoral sentado", MovementType.SEATED_LEG_CURL);
        assertMotion("Hip thrust con barra", MovementType.HIP_THRUST);
        assertMotion("Elevación de gemelos de pie", MovementType.CALF_RAISE);
        assertMotion("Elevación de gemelos sentado", MovementType.SEATED_CALF_RAISE);

        // Core
        assertMotion("Plancha abdominal", MovementType.CORE_PLANK);
        assertMotion("Crunch en polea alta", MovementType.CABLE_CRUNCH);
        assertMotion("Elevaciones de piernas colgado", MovementType.HANGING_LEG_RAISE);
        assertMotion("Crunch abdominal", MovementType.CRUNCH_LEG_RAISE);
    }

    @Test
    public void matchesEveryExerciseFromPresetRoutinesWithValidSpecificMotionTypeInBothLanguages() throws Exception {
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
            }
        }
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
