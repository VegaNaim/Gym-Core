package com.gymcore.app.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ShareLinkCodecTest {

    @Test
    fun roundTripsRoutineAcrossWebAndAppLinks() {
        val routine = ShareLinkCodec.SharePayload.forRoutine(
            "Empuje Hipertrofia (Pecho y Tríceps)",
            "Descansar 2 min en compuestos",
            listOf(
                ShareLinkCodec.SharedExercise("Press de banca plano", 4, 120),
                ShareLinkCodec.SharedExercise("Press inclinado con mancuernas", 3, 90),
                ShareLinkCodec.SharedExercise("Fondos en paralelas", 3, 75)
            )
        )

        val webUrl = ShareLinkCodec.buildWebUrl(routine)
        val appUrl = ShareLinkCodec.buildAppUrl(routine)
        val primaryUrl = ShareLinkCodec.buildPrimaryShareLink(routine)
        val legacyWebUrl = "https://gymcore.app/s?d=" + ShareLinkCodec.encodeToToken(routine)

        assertEquals("https://gymcore-links.gymcore-app.workers.dev/s?d=", ShareLinkCodec.WEB_LINK_PREFIX)
        assertTrue(webUrl.startsWith(ShareLinkCodec.WEB_LINK_PREFIX))
        assertEquals(webUrl, primaryUrl)
        assertTrue(appUrl.startsWith(ShareLinkCodec.APP_LINK_PREFIX))

        val fromWeb = ShareLinkCodec.decodeFromTextOrUrl(webUrl)
        val fromApp = ShareLinkCodec.decodeFromTextOrUrl(appUrl)
        val fromLegacy = ShareLinkCodec.decodeFromTextOrUrl(legacyWebUrl)

        assertEquals(ShareLinkCodec.PayloadType.ROUTINE, fromWeb.type)
        assertEquals("Empuje Hipertrofia (Pecho y Tríceps)", fromWeb.title)
        assertEquals("Descansar 2 min en compuestos", fromWeb.notes)
        assertEquals(3, fromWeb.exercises.size)
        assertEquals("Press de banca plano", fromWeb.exercises[0].name)
        assertEquals(4, fromWeb.exercises[0].suggestedSets)
        assertEquals(120, fromWeb.exercises[0].restSeconds)

        assertEquals(fromWeb.title, fromApp.title)
        assertEquals(fromWeb.exercises.size, fromApp.exercises.size)
        assertEquals(fromWeb.title, fromLegacy.title)
    }

    @Test
    fun roundTripsPersonalRecordPayload() {
        val pr = ShareLinkCodec.SharePayload.forPr(
            "Sentadilla libre", 142.5, 5, 166.3, "KG", "12/12/2026"
        )

        val message = ShareLinkCodec.buildReadableShareMessage(pr, false)
        assertTrue(message.startsWith(ShareLinkCodec.WEB_LINK_PREFIX))
        assertTrue(!message.contains("\n"))

        val decoded = ShareLinkCodec.decodeFromTextOrUrl(message)
        assertEquals(ShareLinkCodec.PayloadType.PR, decoded.type)
        assertEquals("Sentadilla libre", decoded.title)
        assertEquals(142.5, decoded.weightKg, 0.05)
        assertEquals(5, decoded.reps)
        assertEquals(166.3, decoded.estimated1RMKg, 0.05)
        assertEquals("12/12/2026", decoded.dateLabel)
    }

    @Test
    fun roundTripsNutritionPlanPayload() {
        val nutrition = ShareLinkCodec.SharePayload.forNutrition(
            "Hoy", 2140.0, 168.5, 224.0, 62.3,
            listOf(
                ShareLinkCodec.SharedMeal("DESAYUNO", "Huevos revueltos con avena", 540.0, 36.5, 52.0, 19.8),
                ShareLinkCodec.SharedMeal("COMIDA", "Pollo con arroz y brócoli", 680.0, 58.0, 74.0, 14.5)
            )
        )

        val message = ShareLinkCodec.buildReadableShareMessage(nutrition, true)
        assertTrue(message.startsWith(ShareLinkCodec.WEB_LINK_PREFIX))
        assertTrue(!message.contains("\n"))

        val decoded = ShareLinkCodec.decodeFromTextOrUrl(message)
        assertEquals(ShareLinkCodec.PayloadType.NUTRITION, decoded.type)
        assertEquals("Hoy", decoded.dateLabel)
        assertEquals(2140.0, decoded.totalCalories, 0.1)
        assertEquals(168.5, decoded.totalProtein, 0.1)
        assertEquals(2, decoded.meals.size)
        assertEquals("DESAYUNO", decoded.meals[0].mealType)
        assertEquals("Pollo con arroz y brócoli", decoded.meals[1].foodName)
    }

    @Test
    fun roundTripsAnalyticsSummaryPayload() {
        val analytics = ShareLinkCodec.SharePayload.forAnalytics(
            "Semana", 4, 28450.5, "KG",
            listOf(
                ShareLinkCodec.SharedExerciseSummary("Peso muerto rumano", 120.0, 144.0, 4, "12/12/2026")
            )
        )

        val token = ShareLinkCodec.encodeToToken(analytics)
        assertNotNull(token)
        val decoded = ShareLinkCodec.decodeFromTextOrUrl(token)

        assertEquals(ShareLinkCodec.PayloadType.ANALYTICS, decoded.type)
        assertEquals("Semana", decoded.periodLabel)
        assertEquals(4, decoded.sessionsCompleted)
        assertEquals(28450.5, decoded.totalVolumeKg, 0.1)
        assertEquals(1, decoded.analyticsExercises.size)
        assertEquals("Peso muerto rumano", decoded.analyticsExercises[0].exerciseName)
        assertEquals(144.0, decoded.analyticsExercises[0].estimated1RMKg, 0.1)
    }

    @Test
    fun roundTripsExecutedSessionAndConvertsToRoutineTemplatePreservingOrder() {
        val sessionPayload = ShareLinkCodec.SharePayload.forSession(
            sessionName = "Torso Fuerza Realizado",
            category = "Fuerza",
            dateLabel = "25/12/2026 18:30",
            durationSeconds = 3240L,
            unit = "KG",
            sessionExercises = listOf(
                ShareLinkCodec.SharedExecutedExercise(
                    "Remo con barra",
                    listOf(
                        ShareLinkCodec.SharedExecutedSet(1, "WARMUP", 40.0, 12, false, ""),
                        ShareLinkCodec.SharedExecutedSet(2, "NORMAL", 80.0, 8, false, ""),
                        ShareLinkCodec.SharedExecutedSet(3, "NORMAL", 85.0, 6, true, "PR limpio")
                    )
                ),
                ShareLinkCodec.SharedExecutedExercise(
                    "Press de banca plano",
                    listOf(
                        ShareLinkCodec.SharedExecutedSet(1, "NORMAL", 90.0, 5, false, ""),
                        ShareLinkCodec.SharedExecutedSet(2, "NORMAL", 90.0, 5, false, "")
                    )
                )
            )
        )

        val webUrl = ShareLinkCodec.buildPrimaryShareLink(sessionPayload)
        val appUrl = ShareLinkCodec.buildAppUrl(sessionPayload)
        assertTrue(webUrl.startsWith(ShareLinkCodec.WEB_LINK_PREFIX))
        assertTrue(!webUrl.contains("\n"))
        assertTrue(appUrl.startsWith(ShareLinkCodec.APP_LINK_PREFIX))

        val fromWeb = ShareLinkCodec.decodeFromTextOrUrl(webUrl)
        val fromApp = ShareLinkCodec.decodeFromTextOrUrl(appUrl)

        assertEquals(ShareLinkCodec.PayloadType.SESSION, fromWeb.type)
        assertEquals("Torso Fuerza Realizado", fromWeb.title)
        assertEquals("Fuerza", fromWeb.category)
        assertEquals("25/12/2026 18:30", fromWeb.dateLabel)
        assertEquals(3240L, fromWeb.durationSeconds)
        assertEquals(2, fromWeb.sessionExercises.size)
        assertEquals("Remo con barra", fromWeb.sessionExercises[0].name)
        assertEquals("Press de banca plano", fromWeb.sessionExercises[1].name)
        assertEquals(3, fromWeb.sessionExercises[0].sets.size)
        assertTrue(fromWeb.sessionExercises[0].sets[2].isPr)
        assertEquals("PR limpio", fromWeb.sessionExercises[0].sets[2].notes)
        assertEquals(fromWeb.title, fromApp.title)

        // Verify conversion to RoutineExerciseConfig preserves execution order & excludes warmups from working set count
        val configs = fromWeb.toRoutineExerciseConfigs()
        assertEquals(2, configs.size)
        assertEquals("Remo con barra", configs[0].name)
        assertEquals(2, configs[0].targetSets)
        assertEquals("6-8", configs[0].targetReps)
        assertEquals(85.0, configs[0].targetWeightKg, 0.05)

        assertEquals("Press de banca plano", configs[1].name)
        assertEquals(2, configs[1].targetSets)
        assertEquals("5", configs[1].targetReps)
        assertEquals(90.0, configs[1].targetWeightKg, 0.05)
    }

    @Test
    fun rejectsCorruptedOrNonGymCoreLinks() {
        val invalidInputs = arrayOf(
            "",
            "   ",
            "https://example.com/not-gymcore",
            "https://gymcore-links.gymcore-app.workers.dev/s?d=NOT_GZIP_VALID_DATA_123456",
            "https://gymcore.app/s?d=NOT_GZIP_VALID_DATA_123456"
        )
        for (bad in invalidInputs) {
            try {
                ShareLinkCodec.decodeFromTextOrUrl(bad)
                fail("Expected IllegalArgumentException for: $bad")
            } catch (expected: IllegalArgumentException) {
                assertNotNull(expected.message)
            }
        }
    }
}
