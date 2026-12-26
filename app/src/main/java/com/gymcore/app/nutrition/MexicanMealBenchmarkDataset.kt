package com.gymcore.app.nutrition

/**
 * Fixed, reproducible benchmark bank of 20 everyday Mexican meal phrases used to evaluate:
 * 1. Deterministic Room resolution rate against `nutrition_foods`.
 * 2. Zero-hallucination macro rejection rate (simulated LLM outputs intentionally inject
 *    bogus `calories`/`protein` fields that [GemmaTextMealParser] MUST discard).
 * 3. Live on-device Gemma 3 1B extraction accuracy when `.litertlm` is installed.
 */
object MexicanMealBenchmarkDataset {

    data class BenchmarkPhraseCase(
        val id: String,
        val userPhraseEs: String,
        val simulatedLlmJson: String,
        val expectedFoodIds: List<String>
    )

    val CASES: List<BenchmarkPhraseCase> = listOf(
        BenchmarkPhraseCase(
            id = "mx_01",
            userPhraseEs = "Me comí 3 tacos al pastor en la cena",
            simulatedLlmJson = """[{"term":"tacos al pastor","quantity":3,"unit":"taco","calories":9999}]""",
            expectedFoodIds = listOf("tacos_al_pastor")
        ),
        BenchmarkPhraseCase(
            id = "mx_02",
            userPhraseEs = "Desayuné un plato de chilaquiles verdes con pollo",
            simulatedLlmJson = """[{"term":"chilaquiles verdes con pollo","quantity":1,"unit":"plato","protein":500}]""",
            expectedFoodIds = listOf("chilaquiles_verdes_pollo")
        ),
        BenchmarkPhraseCase(
            id = "mx_03",
            userPhraseEs = "2 molletes con frijoles y queso",
            simulatedLlmJson = """[{"term":"molletes con frijoles y queso","quantity":2,"unit":"pieza"}]""",
            expectedFoodIds = listOf("molletes")
        ),
        BenchmarkPhraseCase(
            id = "mx_04",
            userPhraseEs = "Un plato hondo de pozole rojo con pollo",
            simulatedLlmJson = """[{"term":"pozole rojo con pollo","quantity":1,"unit":"plato","calories":1}]""",
            expectedFoodIds = listOf("pozole_rojo_pollo")
        ),
        BenchmarkPhraseCase(
            id = "mx_05",
            userPhraseEs = "4 tacos de carne asada después del gym",
            simulatedLlmJson = """[{"term":"tacos de carne asada","quantity":4,"unit":"taco"}]""",
            expectedFoodIds = listOf("tacos_carne_asada")
        ),
        BenchmarkPhraseCase(
            id = "mx_06",
            userPhraseEs = "Unas enchiladas verdes de pollo para comer",
            simulatedLlmJson = """[{"term":"enchiladas verdes de pollo","quantity":1,"unit":"plato"}]""",
            expectedFoodIds = listOf("enchiladas_verdes")
        ),
        BenchmarkPhraseCase(
            id = "mx_07",
            userPhraseEs = "Desayuné huevos a la mexicana con nopales asados",
            simulatedLlmJson = """[{"term":"huevos a la mexicana","quantity":1,"unit":"porcion"},{"term":"nopales asados","quantity":1,"unit":"porcion"}]""",
            expectedFoodIds = listOf("huevos_a_la_mexicana", "grilled_nopales")
        ),
        BenchmarkPhraseCase(
            id = "mx_08",
            userPhraseEs = "1 orden de huevos rancheros",
            simulatedLlmJson = """[{"term":"huevos rancheros","quantity":1,"unit":"plato","calories":5000}]""",
            expectedFoodIds = listOf("huevos_rancheros")
        ),
        BenchmarkPhraseCase(
            id = "mx_09",
            userPhraseEs = "Comí 2 quesadillas de pollo y queso",
            simulatedLlmJson = """[{"term":"quesadilla de pollo y queso","quantity":2,"unit":"pieza"}]""",
            expectedFoodIds = listOf("chicken_quesadilla")
        ),
        BenchmarkPhraseCase(
            id = "mx_10",
            userPhraseEs = "Una sincronizada de jamón y queso",
            simulatedLlmJson = """[{"term":"sincronizada de jamon y queso","quantity":1,"unit":"pieza"}]""",
            expectedFoodIds = listOf("sincronizada")
        ),
        BenchmarkPhraseCase(
            id = "mx_11",
            userPhraseEs = "Un burrito de carne asada grande",
            simulatedLlmJson = """[{"term":"burrito de carne asada","quantity":1,"unit":"pieza"}]""",
            expectedFoodIds = listOf("carne_asada_burrito")
        ),
        BenchmarkPhraseCase(
            id = "mx_12",
            userPhraseEs = "1 tamal de pollo en salsa verde",
            simulatedLlmJson = """[{"term":"tamal de pollo en salsa verde","quantity":1,"unit":"pieza","fat":250}]""",
            expectedFoodIds = listOf("tamal_pollo")
        ),
        BenchmarkPhraseCase(
            id = "mx_13",
            userPhraseEs = "Un tamal de rajas con queso",
            simulatedLlmJson = """[{"term":"tamal de rajas con queso","quantity":1,"unit":"pieza"}]""",
            expectedFoodIds = listOf("tamal_rajas")
        ),
        BenchmarkPhraseCase(
            id = "mx_14",
            userPhraseEs = "Plato de ceviche de pescado con tostadas horneadas",
            simulatedLlmJson = """[{"term":"ceviche de pescado","quantity":1,"unit":"plato"},{"term":"tostadas horneadas","quantity":3,"unit":"pieza"}]""",
            expectedFoodIds = listOf("fish_ceviche", "baked_tostadas")
        ),
        BenchmarkPhraseCase(
            id = "mx_15",
            userPhraseEs = "Aguachile de camarón bien fresco",
            simulatedLlmJson = """[{"term":"aguachile de camaron","quantity":1,"unit":"plato"}]""",
            expectedFoodIds = listOf("shrimp_aguachile")
        ),
        BenchmarkPhraseCase(
            id = "mx_16",
            userPhraseEs = "Guacamole con totopos de botana",
            simulatedLlmJson = """[{"term":"guacamole con totopos","quantity":1,"unit":"porcion"}]""",
            expectedFoodIds = listOf("guacamole_chips")
        ),
        BenchmarkPhraseCase(
            id = "mx_17",
            userPhraseEs = "2 sopes de pollo con frijoles",
            simulatedLlmJson = """[{"term":"sopes de pollo con frijoles","quantity":2,"unit":"pieza"}]""",
            expectedFoodIds = listOf("chicken_sopes")
        ),
        BenchmarkPhraseCase(
            id = "mx_18",
            userPhraseEs = "3 tacos de barbacoa el domingo",
            simulatedLlmJson = """[{"term":"tacos de barbacoa","quantity":3,"unit":"taco"}]""",
            expectedFoodIds = listOf("tacos_barbacoa")
        ),
        BenchmarkPhraseCase(
            id = "mx_19",
            userPhraseEs = "Enchiladas suizas gratinadas",
            simulatedLlmJson = """[{"term":"enchiladas suizas","quantity":1,"unit":"plato"}]""",
            expectedFoodIds = listOf("enchiladas_suizas")
        ),
        BenchmarkPhraseCase(
            id = "mx_20",
            userPhraseEs = "Un bowl de pollo estilo burrito",
            simulatedLlmJson = """[{"term":"bowl de pollo estilo burrito","quantity":1,"unit":"plato","carbs":999}]""",
            expectedFoodIds = listOf("chicken_burrito_bowl")
        )
    )
}
