package com.gymcore.app.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.gymcore.app.models.ExerciseGuide;
import com.gymcore.app.models.PresetRoutine;

import org.json.JSONObject;
import org.junit.BeforeClass;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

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
    public void catalogEntriesHaveCompleteBilingualMetadataAndValidLottieAssets() throws Exception {
        assertTrue("Catalog should contain at least 15 exercises", catalog.size() >= 15);
        for (ExerciseGuide guide : catalog) {
            assertFalse(guide.getLocalizedName(false).isEmpty());
            assertFalse(guide.getLocalizedName(true).isEmpty());
            assertFalse(guide.getLocalizedPrimaryMuscle(false).isEmpty());
            assertFalse(guide.getLocalizedPrimaryMuscle(true).isEmpty());
            assertFalse(guide.getLocalizedSecondaryMuscles(false).isEmpty());
            assertFalse(guide.getLocalizedSecondaryMuscles(true).isEmpty());
            assertFalse(guide.getLocalizedEquipment(false).isEmpty());
            assertFalse(guide.getLocalizedEquipment(true).isEmpty());
            assertTrue("Spanish steps must have 3-4 steps: " + guide.id,
                    guide.getLocalizedSteps(false).size() >= 3);
            assertTrue("English steps must have 3-4 steps: " + guide.id,
                    guide.getLocalizedSteps(true).size() >= 3);
            assertFalse(guide.getLocalizedTip(false).isEmpty());
            assertFalse(guide.getLocalizedTip(true).isEmpty());

            Path animPath = assetsRoot.resolve(guide.animationAsset);
            assertTrue("Missing Lottie asset: " + guide.animationAsset, Files.exists(animPath));
            JSONObject lottie = new JSONObject(new String(Files.readAllBytes(animPath), StandardCharsets.UTF_8));
            assertEquals("5.7.4", lottie.getString("v"));
            assertTrue(lottie.getJSONArray("layers").length() >= 1);
        }
    }

    @Test
    public void matchesSpanishEnglishAccentedAndUserTypedVariants() {
        assertEquals("bench_press", ExerciseCatalogMatcher.findBestMatch("Press Banca", catalog).id);
        assertEquals("bench_press", ExerciseCatalogMatcher.findBestMatch("Flat Barbell Bench Press", catalog).id);
        assertEquals("incline_press", ExerciseCatalogMatcher.findBestMatch("Press inclinado con mancuerna", catalog).id);
        assertEquals("back_squat", ExerciseCatalogMatcher.findBestMatch("Sentadilla trasera con barra", catalog).id);
        assertEquals("deadlift", ExerciseCatalogMatcher.findBestMatch("Peso Muerto Convencional", catalog).id);
        assertEquals("romanian_deadlift", ExerciseCatalogMatcher.findBestMatch("RDL con mancuernas", catalog).id);
        assertEquals("overhead_press", ExerciseCatalogMatcher.findBestMatch("Press militar de pie", catalog).id);
        assertEquals("overhead_press", ExerciseCatalogMatcher.findBestMatch("OHP con barra", catalog).id);
        assertEquals("pull_up_lat_pulldown", ExerciseCatalogMatcher.findBestMatch("Jalón al pecho", catalog).id);
        assertEquals("barbell_row", ExerciseCatalogMatcher.findBestMatch("Remo con barra", catalog).id);
        assertEquals("bicep_curl", ExerciseCatalogMatcher.findBestMatch("Curl de bíceps", catalog).id);
        assertEquals("tricep_pushdown", ExerciseCatalogMatcher.findBestMatch("Extensión de tríceps en polea", catalog).id);
        assertEquals("lateral_raise", ExerciseCatalogMatcher.findBestMatch("Elevaciones laterales", catalog).id);
        assertEquals("leg_press", ExerciseCatalogMatcher.findBestMatch("Prensa inclinada", catalog).id);
        assertEquals("lunges_bulgarian", ExerciseCatalogMatcher.findBestMatch("Zancada búlgara con mancuernas", catalog).id);
        assertEquals("core_plank", ExerciseCatalogMatcher.findBestMatch("Plancha abdominal", catalog).id);
    }

    @Test
    public void matchesEveryExerciseFromPresetRoutinesInBothLanguages() throws Exception {
        String presetRaw = new String(
                Files.readAllBytes(assetsRoot.resolve(PresetRoutineLoader.ASSET_FILE_NAME)),
                StandardCharsets.UTF_8);
        PresetRoutine.Catalog presetCatalog = PresetRoutineLoader.parseJson(presetRaw);

        for (PresetRoutine routine : presetCatalog.routines) {
            for (PresetRoutine.PresetExercise ex : routine.exercises) {
                assertNotNull("Expected ES catalog match for preset exercise: " + ex.nameEs,
                        ExerciseCatalogMatcher.findBestMatch(ex.nameEs, catalog));
                assertNotNull("Expected EN catalog match for preset exercise: " + ex.nameEn,
                        ExerciseCatalogMatcher.findBestMatch(ex.nameEn, catalog));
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
}
