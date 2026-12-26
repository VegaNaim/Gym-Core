package com.gymcore.app.nutrition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths

class NutritionCatalogSeederTest {

    companion object {
        private lateinit var rawCatalogJson: String

        @JvmStatic
        @BeforeClass
        fun loadRawJson() {
            var assets = Paths.get("src", "main", "assets")
            if (!Files.exists(assets)) {
                assets = Paths.get("app", "src", "main", "assets")
            }
            rawCatalogJson = String(
                Files.readAllBytes(assets.resolve(OfflineFoodMatcher.CATALOG_ASSET_PATH)),
                StandardCharsets.UTF_8
            )
        }
    }

    @Test
    fun parsesAll390AssetFoodsWithValidSchemaAndMexicanDishFlags() {
        val parsed = NutritionCatalogSeeder.parseCatalogEntities(rawCatalogJson)
        assertTrue("Catalog version must be >= 2", parsed.catalogVersion >= 2)
        assertEquals(390, parsed.entities.size)

        val byId = parsed.entities.associateBy { it.foodId }
        assertEquals(390, byId.size)

        val pastor = byId["tacos_al_pastor"]
        assertNotNull(pastor)
        assertTrue(pastor!!.isMexicanDish)
        assertTrue(pastor.servingGrams > 0)
        assertTrue(pastor.caloriesPerServing > 0.0)
        assertTrue(pastor.normalizedName.contains("tacos al pastor"))

        val chilaquiles = byId["chilaquiles_verdes_pollo"]
        assertNotNull(chilaquiles)
        assertTrue(chilaquiles!!.isMexicanDish)

        val mexicanCount = parsed.entities.count { it.isMexicanDish }
        assertTrue("Expected at least 70 Mexican dishes flagged, found $mexicanCount", mexicanCount >= 70)

        for (e in parsed.entities) {
            assertTrue("servingGrams must be > 0 for ${e.foodId}", e.servingGrams > 0)
            assertFalse("normalizedName must not be empty for ${e.foodId}", e.normalizedName.isBlank())
            assertEquals(parsed.catalogVersion, e.catalogVersion)
            assertEquals(0L, e.lastUsedAt)
        }
    }

    @Test
    fun mergePreservingLastUsedRetainsUserRecentsAcrossCatalogUpdates() {
        val parsed = NutritionCatalogSeeder.parseCatalogEntities(rawCatalogJson)
        val recents = mapOf(
            "tacos_al_pastor" to 1_760_000_123_000L,
            "chicken_breast_grilled" to 1_760_000_999_000L
        )

        val merged = NutritionCatalogSeeder.mergePreservingLastUsed(parsed.entities, recents)
        val byId = merged.associateBy { it.foodId }

        assertEquals(1_760_000_123_000L, byId["tacos_al_pastor"]!!.lastUsedAt)
        assertEquals(1_760_000_999_000L, byId["chicken_breast_grilled"]!!.lastUsedAt)
        assertEquals(0L, byId["molletes"]!!.lastUsedAt)
    }

    @Test
    fun convertsEntitiesToFoodCatalogItemsAndSupportsAccentInsensitiveSearch() {
        val parsed = NutritionCatalogSeeder.parseCatalogEntities(rawCatalogJson)
        val catalogItems = parsed.entities.map { it.toFoodCatalogItem() }

        val chilaquilesMatches = OfflineFoodMatcher.searchByText(catalogItems, "chilaquiles", false, 5)
        assertTrue(chilaquilesMatches.isNotEmpty())
        assertTrue(chilaquilesMatches.any { it.id.contains("chilaquiles") })

        val pastorMatches = OfflineFoodMatcher.searchByText(catalogItems, "tacos al pastor", false, 5)
        assertTrue(pastorMatches.isNotEmpty())
        assertEquals("tacos_al_pastor", pastorMatches[0].id)

        val accentedQuery = OfflineFoodMatcher.searchByText(catalogItems, "pechúga de póllo", false, 5)
        assertTrue(accentedQuery.isNotEmpty())
        assertTrue(accentedQuery.any { it.id == "chicken_breast_grilled" })
    }
}
