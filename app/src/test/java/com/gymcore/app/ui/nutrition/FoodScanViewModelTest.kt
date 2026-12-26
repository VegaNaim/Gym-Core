package com.gymcore.app.ui.nutrition

import com.gymcore.app.nutrition.FoodAnalysisResult
import com.gymcore.app.nutrition.FoodCatalogItem
import com.gymcore.app.nutrition.FoodCategory
import com.gymcore.app.nutrition.FoodColorProfile
import com.gymcore.app.nutrition.FoodVisionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executor

class FoodScanViewModelTest {

    private val directExecutor = Executor { runnable -> runnable.run() }

    private val tacosPastor = FoodCatalogItem(
        id = "tacos_al_pastor",
        nameEs = "Tacos al pastor",
        nameEn = "Al pastor tacos",
        category = FoodCategory.MEAL,
        colorProfile = FoodColorProfile.NEUTRAL,
        servingGrams = 180,
        servingEs = "3 tacos",
        servingEn = "3 tacos",
        calories = 420,
        proteinGrams = 24.0,
        carbsGrams = 36.0,
        fatGrams = 19.0,
        labels = listOf("tacos al pastor")
    )

    private val chilaquiles = FoodCatalogItem(
        id = "chilaquiles_verdes_pollo",
        nameEs = "Chilaquiles verdes con pollo",
        nameEn = "Green chilaquiles with chicken",
        category = FoodCategory.MEAL,
        colorProfile = FoodColorProfile.NEUTRAL,
        servingGrams = 260,
        servingEs = "1 plato",
        servingEn = "1 plate",
        calories = 460,
        proteinGrams = 28.0,
        carbsGrams = 42.0,
        fatGrams = 19.0,
        labels = listOf("chilaquiles verdes")
    )

    private val pozole = FoodCatalogItem(
        id = "pozole_rojo_pollo",
        nameEs = "Pozole rojo con pollo",
        nameEn = "Red chicken pozole",
        category = FoodCategory.MEAL,
        colorProfile = FoodColorProfile.NEUTRAL,
        servingGrams = 350,
        servingEs = "1 plato hondo",
        servingEn = "1 bowl",
        calories = 340,
        proteinGrams = 26.0,
        carbsGrams = 38.0,
        fatGrams = 9.0,
        labels = listOf("pozole rojo")
    )

    private class FakeCatalogSource(
        private val items: List<FoodCatalogItem>
    ) : FoodScanCatalogSource {
        val markedUsedIds = ArrayList<String>()

        override fun search(normalizedQuery: String, limit: Int): List<FoodCatalogItem> =
            items.filter {
                it.nameEs.lowercase().contains(normalizedQuery) ||
                    it.id.contains(normalizedQuery)
            }.take(limit)

        override fun getRecent(limit: Int): List<FoodCatalogItem> = items.take(limit)

        override fun markUsed(foodId: String, timestamp: Long) {
            markedUsedIds.add(foodId)
        }
    }

    @Test
    fun scalesMacrosDeterministicallyForPresetsAndExactGrams() {
        val fakeSource = FakeCatalogSource(listOf(tacosPastor, chilaquiles, pozole))
        val vm = FoodScanViewModel(catalogSource = fakeSource, ioExecutor = directExecutor)
        vm.initialize(
            photoUri = "content://meal/1",
            targetDateEpoch = 1_700_000_000_000L,
            mealGroups = listOf(FoodMealGroupOption("COMIDA", "Comida")),
            selectedMealGroupKey = "COMIDA",
            mealTags = emptyList(),
            english = false
        )

        vm.selectFood(tacosPastor)
        assertEquals(180, vm.uiState.value.grams)
        assertEquals(PortionPreset.NORMAL, vm.uiState.value.activePreset)
        assertEquals(420, vm.uiState.value.macros.calories)
        assertEquals(24.0, vm.uiState.value.macros.proteinGrams, 0.01)
        assertEquals(36.0, vm.uiState.value.macros.carbsGrams, 0.01)
        assertEquals(19.0, vm.uiState.value.macros.fatGrams, 0.01)
        assertTrue(vm.uiState.value.canConfirmSave)

        // Small 0.7x -> 126 g
        vm.selectPreset(PortionPreset.SMALL)
        assertEquals(126, vm.uiState.value.grams)
        assertEquals(PortionPreset.SMALL, vm.uiState.value.activePreset)
        assertEquals(294, vm.uiState.value.macros.calories)
        assertEquals(16.8, vm.uiState.value.macros.proteinGrams, 0.01)
        assertEquals(25.2, vm.uiState.value.macros.carbsGrams, 0.01)
        assertEquals(13.3, vm.uiState.value.macros.fatGrams, 0.01)

        // Large 1.4x -> 252 g
        vm.selectPreset(PortionPreset.LARGE)
        assertEquals(252, vm.uiState.value.grams)
        assertEquals(PortionPreset.LARGE, vm.uiState.value.activePreset)
        assertEquals(588, vm.uiState.value.macros.calories)
        assertEquals(33.6, vm.uiState.value.macros.proteinGrams, 0.01)
        assertEquals(50.4, vm.uiState.value.macros.carbsGrams, 0.01)
        assertEquals(26.6, vm.uiState.value.macros.fatGrams, 0.01)

        // Custom exact grams = 90 g (0.5x)
        vm.onGramsTextChanged("90")
        assertEquals(90, vm.uiState.value.grams)
        assertNull(vm.uiState.value.activePreset)
        assertEquals(210, vm.uiState.value.macros.calories)
        assertEquals(12.0, vm.uiState.value.macros.proteinGrams, 0.01)
        assertTrue(vm.uiState.value.canConfirmSave)

        // Clearing grams disables save and zeros macros
        vm.onGramsTextChanged("")
        assertEquals(0, vm.uiState.value.grams)
        assertEquals(DeterministicMacros.ZERO, vm.uiState.value.macros)
        assertFalse(vm.uiState.value.canConfirmSave)
    }

    @Test
    fun uncertainStateKeepsZeroMacrosAndDisablesSaveUntilRealDishSelected() {
        val fakeSource = FakeCatalogSource(listOf(tacosPastor, chilaquiles, pozole))
        val vm = FoodScanViewModel(catalogSource = fakeSource, ioExecutor = directExecutor)
        vm.initialize(
            photoUri = "content://meal/2",
            targetDateEpoch = 1_700_000_000_000L,
            mealGroups = listOf(FoodMealGroupOption("COMIDA", "Comida")),
            selectedMealGroupKey = "COMIDA",
            mealTags = emptyList(),
            english = false
        )

        val uncertainResult = FoodAnalysisResult(
            isFood = true,
            foodName = "",
            portionDescription = "",
            calories = 0,
            proteinGrams = 0.0,
            carbsGrams = 0.0,
            fatGrams = 0.0,
            detectedItems = emptyList(),
            category = FoodCategory.MEAL,
            baseServingGrams = 180,
            cloudEnriched = false,
            topMatches = listOf(tacosPastor, chilaquiles, pozole),
            visualLabels = listOf(
                "Tacos al pastor (44%)",
                "Chilaquiles verdes con pollo (26%)",
                "Pozole rojo con pollo (15%)"
            ),
            isUncertain = true,
            engineType = FoodVisionEngine.EngineType.LITERT_MEXICAN,
            nanoAvailability = FoodVisionEngine.Availability.AVAILABLE,
            fallbackReason = null,
            resolvedItems = emptyList()
        )

        vm.onAnalysisSuccess(uncertainResult)
        val uncertainState = vm.uiState.value
        assertEquals(FoodScanPhase.UNCERTAIN, uncertainState.phase)
        assertEquals("LiteRT (IA local)", uncertainState.engineBadgeLabel)
        assertNull(uncertainState.selectedFood)
        assertEquals(DeterministicMacros.ZERO, uncertainState.macros)
        assertFalse("Save must be disabled until user selects a real Room dish", uncertainState.canConfirmSave)
        assertEquals(3, uncertainState.candidates.size)
        assertEquals(44, uncertainState.candidates[0].confidencePercent)

        // User searches and selects a real dish
        vm.onSearchQueryChanged("pozole")
        assertEquals(1, vm.uiState.value.searchResults.size)
        assertEquals("pozole_rojo_pollo", vm.uiState.value.searchResults[0].id)

        vm.selectFood(vm.uiState.value.searchResults[0])
        val confirmedState = vm.uiState.value
        assertEquals(FoodScanPhase.RESULT, confirmedState.phase)
        assertNotNull(confirmedState.selectedFood)
        assertEquals(340, confirmedState.macros.calories)
        assertTrue(confirmedState.canConfirmSave)

        vm.markSelectedFoodUsed()
        assertEquals(listOf("pozole_rojo_pollo"), fakeSource.markedUsedIds)
    }

    @Test
    fun confidentLiteRtResultPreselectsPrimaryDishAndExposesTop3WithConfidence() {
        val fakeSource = FakeCatalogSource(listOf(tacosPastor, chilaquiles, pozole))
        val vm = FoodScanViewModel(catalogSource = fakeSource, ioExecutor = directExecutor)
        vm.initialize(
            photoUri = "content://meal/3",
            targetDateEpoch = 1_700_000_000_000L,
            mealGroups = listOf(FoodMealGroupOption("COMIDA", "Comida")),
            selectedMealGroupKey = "COMIDA",
            mealTags = emptyList(),
            english = false
        )

        val resolvedPrimary = FoodAnalysisResult.ResolvedFoodItem(
            detectedName = tacosPastor.nameEs,
            catalogItem = tacosPastor,
            estimatedGrams = 180,
            confidence = 0.84,
            matchScore = 84.0,
            alternatives = listOf(chilaquiles, pozole)
        )
        val confidentResult = FoodAnalysisResult(
            isFood = true,
            foodName = tacosPastor.nameEs,
            portionDescription = tacosPastor.servingEs,
            calories = tacosPastor.calories,
            proteinGrams = tacosPastor.proteinGrams,
            carbsGrams = tacosPastor.carbsGrams,
            fatGrams = tacosPastor.fatGrams,
            detectedItems = emptyList(),
            category = FoodCategory.MEAL,
            baseServingGrams = 180,
            cloudEnriched = false,
            topMatches = listOf(tacosPastor, chilaquiles, pozole),
            visualLabels = listOf(
                "Tacos al pastor (84%)",
                "Chilaquiles verdes con pollo (10%)",
                "Pozole rojo con pollo (4%)"
            ),
            isUncertain = false,
            engineType = FoodVisionEngine.EngineType.LITERT_MEXICAN,
            nanoAvailability = FoodVisionEngine.Availability.AVAILABLE,
            fallbackReason = null,
            resolvedItems = listOf(resolvedPrimary)
        )

        vm.onAnalysisSuccess(confidentResult)
        val state = vm.uiState.value
        assertEquals(FoodScanPhase.RESULT, state.phase)
        assertEquals("tacos_al_pastor", state.selectedFood?.id)
        assertEquals(420, state.macros.calories)
        assertEquals(84, state.candidates[0].confidencePercent)
        assertEquals("Tabla nutricional local · Room", state.sourceBadgeLabel)
        assertTrue(state.canConfirmSave)
    }
}
