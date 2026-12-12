package com.gymcore.app.share;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class ShareLinkCodecTest {

    @Test
    public void roundTripsRoutineAcrossWebAndAppLinks() {
        ShareLinkCodec.SharePayload routine = ShareLinkCodec.SharePayload.forRoutine(
                "Empuje Hipertrofia (Pecho y Tríceps)",
                "Descansar 2 min en compuestos",
                Arrays.asList(
                        new ShareLinkCodec.SharedExercise("Press de banca plano", 4, 120),
                        new ShareLinkCodec.SharedExercise("Press inclinado con mancuernas", 3, 90),
                        new ShareLinkCodec.SharedExercise("Fondos en paralelas", 3, 75)
                )
        );

        String webUrl = ShareLinkCodec.buildWebUrl(routine);
        String appUrl = ShareLinkCodec.buildAppUrl(routine);

        assertTrue(webUrl.startsWith(ShareLinkCodec.WEB_LINK_PREFIX));
        assertTrue(appUrl.startsWith(ShareLinkCodec.APP_LINK_PREFIX));

        ShareLinkCodec.SharePayload fromWeb = ShareLinkCodec.decodeFromTextOrUrl(webUrl);
        ShareLinkCodec.SharePayload fromApp = ShareLinkCodec.decodeFromTextOrUrl(appUrl);

        assertEquals(ShareLinkCodec.PayloadType.ROUTINE, fromWeb.type);
        assertEquals("Empuje Hipertrofia (Pecho y Tríceps)", fromWeb.title);
        assertEquals("Descansar 2 min en compuestos", fromWeb.notes);
        assertEquals(3, fromWeb.exercises.size());
        assertEquals("Press de banca plano", fromWeb.exercises.get(0).name);
        assertEquals(4, fromWeb.exercises.get(0).suggestedSets);
        assertEquals(120, fromWeb.exercises.get(0).restSeconds);

        assertEquals(fromWeb.title, fromApp.title);
        assertEquals(fromWeb.exercises.size(), fromApp.exercises.size());
    }

    @Test
    public void roundTripsPersonalRecordPayload() {
        ShareLinkCodec.SharePayload pr = ShareLinkCodec.SharePayload.forPr(
                "Sentadilla libre", 142.5, 5, 166.3, "KG", "12/12/2026");

        String message = ShareLinkCodec.buildReadableShareMessage(pr, false);
        assertTrue(message.contains("Sentadilla libre"));
        assertTrue(message.contains("https://gymcore.app/s?d="));
        assertTrue(message.contains("gymcore://share?d="));

        // Decode directly from the pasted multi-line WhatsApp message
        ShareLinkCodec.SharePayload decoded = ShareLinkCodec.decodeFromTextOrUrl(message);
        assertEquals(ShareLinkCodec.PayloadType.PR, decoded.type);
        assertEquals("Sentadilla libre", decoded.title);
        assertEquals(142.5, decoded.weightKg, 0.05);
        assertEquals(5, decoded.reps);
        assertEquals(166.3, decoded.estimated1RMKg, 0.05);
        assertEquals("12/12/2026", decoded.dateLabel);
    }

    @Test
    public void roundTripsNutritionPlanPayload() {
        ShareLinkCodec.SharePayload nutrition = ShareLinkCodec.SharePayload.forNutrition(
                "Hoy",
                2140.0, 168.5, 224.0, 62.3,
                Arrays.asList(
                        new ShareLinkCodec.SharedMeal("DESAYUNO", "Huevos revueltos con avena", 540, 36.5, 52.0, 19.8),
                        new ShareLinkCodec.SharedMeal("COMIDA", "Pollo con arroz y brócoli", 680, 58.0, 74.0, 14.5)
                )
        );

        String message = ShareLinkCodec.buildReadableShareMessage(nutrition, true);
        assertTrue(message.contains("Gym Core Nutrition Plan"));

        ShareLinkCodec.SharePayload decoded = ShareLinkCodec.decodeFromTextOrUrl(message);
        assertEquals(ShareLinkCodec.PayloadType.NUTRITION, decoded.type);
        assertEquals("Hoy", decoded.dateLabel);
        assertEquals(2140.0, decoded.totalCalories, 0.1);
        assertEquals(168.5, decoded.totalProtein, 0.1);
        assertEquals(2, decoded.meals.size());
        assertEquals("DESAYUNO", decoded.meals.get(0).mealType);
        assertEquals("Pollo con arroz y brócoli", decoded.meals.get(1).foodName);
    }

    @Test
    public void roundTripsAnalyticsSummaryPayload() {
        ShareLinkCodec.SharePayload analytics = ShareLinkCodec.SharePayload.forAnalytics(
                "Semana", 4, 28450.5, "KG",
                Collections.singletonList(
                        new ShareLinkCodec.SharedExerciseSummary(
                                "Peso muerto rumano", 120.0, 144.0, 4, "12/12/2026")
                )
        );

        String token = ShareLinkCodec.encodeToToken(analytics);
        assertNotNull(token);
        ShareLinkCodec.SharePayload decoded = ShareLinkCodec.decodeFromTextOrUrl(token);

        assertEquals(ShareLinkCodec.PayloadType.ANALYTICS, decoded.type);
        assertEquals("Semana", decoded.periodLabel);
        assertEquals(4, decoded.sessionsCompleted);
        assertEquals(28450.5, decoded.totalVolumeKg, 0.1);
        assertEquals(1, decoded.analyticsExercises.size());
        assertEquals("Peso muerto rumano", decoded.analyticsExercises.get(0).exerciseName);
        assertEquals(144.0, decoded.analyticsExercises.get(0).estimated1RMKg, 0.1);
    }

    @Test
    public void rejectsCorruptedOrNonGymCoreLinks() {
        String[] invalidInputs = {
                "",
                "   ",
                "https://example.com/not-gymcore",
                "https://gymcore.app/s?d=NOT_GZIP_VALID_DATA_123456"
        };
        for (String bad : invalidInputs) {
            try {
                ShareLinkCodec.decodeFromTextOrUrl(bad);
                fail("Expected IllegalArgumentException for: " + bad);
            } catch (IllegalArgumentException expected) {
                assertNotNull(expected.getMessage());
            }
        }
    }
}
