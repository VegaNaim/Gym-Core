package com.gymcore.app.nutrition

import com.gymcore.app.ui.nutrition.DeterministicMacros
import com.gymcore.app.ui.nutrition.FoodScanCatalogSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths

class GemmaTextMealParserTest {

    companion object {
        private lateinit var realCatalog: List<FoodCatalogItem>
        private lateinit var fakeRoomSource: FoodScanCatalogSource

        @JvmStatic
        @BeforeClass
        fun loadCatalog() {
            var path = Paths.get("src", "main", "assets", "foods_nutrition_db.json")
            if (!Files.exists(path)) {
                path = Paths.get("app", "src", "main", "assets", "foods_nutrition_db.json")
            }
            val json = String(Files.readAllBytes(path), StandardCharsets.UTF_8)
            realCatalog = OfflineFoodMatcher.parseCatalog(json)
            assertTrue(realCatalog.size >= 350)

            fakeRoomSource = object : FoodScanCatalogSource {
                override fun search(normalizedQuery: String, limit: Int): List<FoodCatalogItem> =
                    realCatalog.filter { item ->
                        OfflineFoodMatcher.normalize(item.nameEs).contains(normalizedQuery) ||
                            OfflineFoodMatcher.normalize(item.nameEn).contains(normalizedQuery) ||
                            item.labels.any { OfflineFoodMatcher.normalize(it).contains(normalizedQuery) }
                    }.take(limit)

                override fun getRecent(limit: Int): List<FoodCatalogItem> = emptyList()
                override fun markUsed(foodId: String, timestamp: Long) = Unit
            }
        }
    }

    @Test
    fun parsesCleanJsonAndMarkdownFencedJson() {
        val clean = """[{"term":"molletes","quantity":2,"unit":"pieza"},{"term":"tacos al pastor","quantity":3,"unit":"taco"}]"""
        val parsedClean = GemmaTextMealParser.parseRawJson(clean)
        assertEquals(2, parsedClean.size)
        assertEquals("molletes", parsedClean[0].term)
        assertEquals(2.0, parsedClean[0].quantity, 0.001)
        assertEquals("pieza", parsedClean[0].unit)
        assertEquals("tacos al pastor", parsedClean[1].term)
        assertEquals(3.0, parsedClean[1].quantity, 0.001)
        assertEquals("taco", parsedClean[1].unit)

        val fenced = "Aquí tienes los alimentos:\n```json\n$clean\n```"
        val parsedFenced = GemmaTextMealParser.parseRawJson(fenced)
        assertEquals(2, parsedFenced.size)
        assertEquals("molletes", parsedFenced[0].term)
    }

    @Test
    fun discardsHallucinatedMacrosAndResolvesStrictlyFromRoomCatalog() {
        // LLM tries to hallucinate calories=9999 and protein=500 -> MUST be ignored!
        val hallucinated = """
            [
              {
                "term": "tacos al pastor",
                "quantity": 180,
                "unit": "g",
                "calories": 9999,
                "protein": 500,
                "carbs": 500,
                "fat": 500
              },
              {
                "term": "platillo alienigena inexistente xyz",
                "quantity": 1,
                "unit": "plato",
                "calories": 850
              }
            ]
        """.trimIndent()

        val extracted = GemmaTextMealParser.parseRawJson(hallucinated)
        assertEquals(2, extracted.size)

        val resolved = GemmaTextMealParser.resolveDishes(extracted, fakeRoomSource)
        assertEquals(2, resolved.size)

        val matched = resolved[0]
        assertTrue(matched.isMatched)
        assertNotNull(matched.catalogItem)
        assertEquals(180, matched.grams)
        assertTrue("Hallucinated 9999 kcal must never leak through", matched.macros.calories < 1500)
        assertTrue(matched.macros.calories > 0)

        val unmatched = resolved[1]
        assertFalse(unmatched.isMatched)
        assertNull(unmatched.catalogItem)
        assertEquals(0, unmatched.grams)
        assertEquals(DeterministicMacros.ZERO, unmatched.macros)
    }

    @Test
    fun enforcesMaxItemsLimitAndHandlesCorruptOrEmptyOutput() {
        assertTrue(GemmaTextMealParser.parseRawJson("").isEmpty())
        assertTrue(GemmaTextMealParser.parseRawJson("[{\"bad\":true}]").isEmpty())

        val tenItems = (1..10).joinToString(prefix = "[", postfix = "]") { idx ->
            """{"term":"arroz $idx","quantity":1,"unit":"taza"}"""
        }
        val parsed = GemmaTextMealParser.parseRawJson(tenItems)
        assertEquals(GemmaTextMealParser.MAX_ITEMS, parsed.size)
    }

    @Test
    fun parsesSingleObjectAliasesExtraProseAndBackticks() {
        val singleObj = """Claro, aquí está el resultado: ```json {"platillo":"pizza","cantidad":2,"unidad":"rebanada"} ``` espero te sirva."""
        val parsedObj = GemmaTextMealParser.parseRawJson(singleObj)
        assertEquals(1, parsedObj.size)
        assertEquals("pizza", parsedObj[0].term)
        assertEquals(2.0, parsedObj[0].quantity, 0.001)
        assertEquals("rebanada", parsedObj[0].unit)

        val spanishAliases = """[{"alimento":"tacos al pastor","gramos":180}]"""
        val parsedGrams = GemmaTextMealParser.parseRawJson(spanishAliases)
        assertEquals(1, parsedGrams.size)
        assertEquals("tacos al pastor", parsedGrams[0].term)
        assertEquals(180.0, parsedGrams[0].quantity, 0.001)
        assertEquals("g", parsedGrams[0].unit)
    }

    @Test
    fun fallsBackToLocalCatalogForTacoPizzaAndEnchiladas() {
        for (input in listOf("taco", "pizza", "enchiladas verdes")) {
            val fallbackDishes = GemmaTextMealParser.extractFallbackDishesFromUserText(input, fakeRoomSource)
            assertTrue("Expected fallback dish for '$input'", fallbackDishes.isNotEmpty())
            val resolved = GemmaTextMealParser.resolveDishes(fallbackDishes, fakeRoomSource)
            assertTrue("Expected matched Room item for '$input'", resolved.any { it.isMatched && it.macros.calories > 0 })
        }
    }

    @Test
    fun convertsCommonUnitsToGramsDeterministically() {
        assertEquals(150, GemmaTextMealParser.estimateGrams(200, 150.0, "gramos"))
        assertEquals(240, GemmaTextMealParser.estimateGrams(200, 1.0, "taza"))
        assertEquals(30, GemmaTextMealParser.estimateGrams(200, 2.0, "cucharadas"))
        assertEquals(180, GemmaTextMealParser.estimateGrams(180, 3.0, "tacos"))
        assertEquals(120, GemmaTextMealParser.estimateGrams(180, 2.0, "tacos"))
    }
}
