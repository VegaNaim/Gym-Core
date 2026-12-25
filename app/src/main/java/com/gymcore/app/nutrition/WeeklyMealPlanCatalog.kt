package com.gymcore.app.nutrition

import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.MealTag
import com.gymcore.app.data.local.MealType
import com.gymcore.app.util.DateTimeFormatHelper
import java.util.Calendar
import java.util.Collections

/**
 * Curated 7-day nutrition plans (Cutting / Maintenance / Lean Bulk) ready to apply
 * to any single calendar date or full week in one tap.
 */
object WeeklyMealPlanCatalog {
    const val PLAN_CUT = "CUT"
    const val PLAN_MAINTAIN = "MAINTAIN"
    const val PLAN_BULK = "BULK"

    class PlanMeal(
        @JvmField val mealType: String,
        @JvmField val nameEs: String,
        @JvmField val nameEn: String,
        @JvmField val calories: Double,
        @JvmField val proteinGrams: Double,
        @JvmField val carbsGrams: Double,
        @JvmField val fatGrams: Double,
        mealTag: String?,
        @JvmField val hourOfDay: Int,
        @JvmField val minute: Int
    ) {
        @JvmField
        val mealTag: String = mealTag ?: ""

        fun getLocalizedName(english: Boolean): String = if (english) nameEn else nameEs
    }

    class PlanDay(
        @JvmField val dayIndex: Int, // 0 = Mon .. 6 = Sun
        @JvmField val labelEs: String,
        @JvmField val labelEn: String,
        meals: List<PlanMeal>
    ) {
        @JvmField
        val meals: List<PlanMeal> = Collections.unmodifiableList(ArrayList(meals))

        fun totalCalories(): Double = meals.sumOf { it.calories }

        fun totalProtein(): Double = meals.sumOf { it.proteinGrams }

        fun totalCarbs(): Double = meals.sumOf { it.carbsGrams }

        fun totalFat(): Double = meals.sumOf { it.fatGrams }
    }

    class WeeklyPlan(
        @JvmField val id: String,
        @JvmField val nameEs: String,
        @JvmField val nameEn: String,
        @JvmField val descEs: String,
        @JvmField val descEn: String,
        days: List<PlanDay>
    ) {
        @JvmField
        val days: List<PlanDay> = Collections.unmodifiableList(ArrayList(days))

        fun getLocalizedName(english: Boolean): String = if (english) nameEn else nameEs

        fun getLocalizedDesc(english: Boolean): String = if (english) descEn else descEs
    }

    @JvmStatic
    fun getPresetPlans(): List<WeeklyPlan> = listOf(
        buildCutPlan(),
        buildMaintainPlan(),
        buildBulkPlan()
    )

    @JvmStatic
    fun buildEntitiesForDay(
        planMeals: List<PlanMeal>,
        targetDayEpoch: Long,
        english: Boolean
    ): List<MealLogEntity> {
        val result = ArrayList<MealLogEntity>(planMeals.size)
        for (meal in planMeals) {
            val entity = MealLogEntity()
            entity.mealType = meal.mealType
            entity.foodName = meal.getLocalizedName(english)
            entity.calories = meal.calories
            entity.proteinGrams = meal.proteinGrams
            entity.carbsGrams = meal.carbsGrams
            entity.fatGrams = meal.fatGrams
            entity.mealTag = meal.mealTag
            entity.dateEpochMillis = DateTimeFormatHelper.combineDayWithHourMinute(
                targetDayEpoch,
                meal.hourOfDay,
                meal.minute
            )
            result.add(entity)
        }
        return result
    }

    @JvmStatic
    fun buildEntitiesForWeek(
        plan: WeeklyPlan,
        startDayEpoch: Long,
        english: Boolean
    ): List<MealLogEntity> {
        val all = ArrayList<MealLogEntity>()
        val cursor = Calendar.getInstance()
        cursor.timeInMillis = startDayEpoch
        for (i in plan.days.indices) {
            val dayMillis = cursor.timeInMillis
            all.addAll(buildEntitiesForDay(plan.days[i].meals, dayMillis, english))
            cursor.add(Calendar.DAY_OF_MONTH, 1)
        }
        return all
    }

    private fun buildCutPlan(): WeeklyPlan {
        val d = MealType.DESAYUNO.name
        val c = MealType.COMIDA.name
        val n = MealType.CENA.name
        val s = MealType.SNACK.name
        val hp = MealTag.HIGH_PROTEIN.storageKey
        val pre = MealTag.PRE_WORKOUT.storageKey
        val post = MealTag.POST_WORKOUT.storageKey
        val light = MealTag.LIGHT.storageKey

        val days = listOf(
            PlanDay(
                0, "Lun", "Mon", listOf(
                    PlanMeal(d, "Omelette de claras y espinaca + 1 tortilla", "Egg white & spinach omelette + 1 tortilla", 310.0, 31.0, 22.0, 9.0, hp, 8, 30),
                    PlanMeal(c, "Pechuga a la plancha con arroz y brócoli", "Grilled chicken breast with rice & broccoli", 540.0, 52.0, 48.0, 12.0, post, 14, 0),
                    PlanMeal(s, "Yogur griego natural con frutos rojos", "Plain Greek yogurt with berries", 220.0, 20.0, 22.0, 4.0, pre, 17, 30),
                    PlanMeal(n, "Ensalada de atún con aguacate y tostadas horneadas", "Tuna & avocado salad with baked tostadas", 460.0, 40.0, 32.0, 18.0, light, 20, 30)
                )
            ),
            PlanDay(
                1, "Mar", "Tue", listOf(
                    PlanMeal(d, "Avena cocida con proteína Whey y fresa", "Protein oatmeal with strawberries", 390.0, 34.0, 46.0, 7.0, pre, 8, 30),
                    PlanMeal(c, "Tacos de bistec en tortilla de maíz (3 pzas) + nopales", "Beef steak corn tacos (3 pcs) + grilled nopales", 520.0, 42.0, 42.0, 18.0, post, 14, 0),
                    PlanMeal(s, "Queso cottage con manzana picada", "Cottage cheese with diced apple", 210.0, 21.0, 22.0, 4.0, light, 17, 30),
                    PlanMeal(n, "Filete de pescado empapelado con verduras", "Foil-baked fish fillet with veggies", 380.0, 42.0, 18.0, 13.0, hp, 20, 30)
                )
            ),
            PlanDay(
                2, "Mié", "Wed", listOf(
                    PlanMeal(d, "Huevos revueltos con nopales y queso panela", "Scrambled eggs with nopales & panela", 360.0, 30.0, 14.0, 19.0, hp, 8, 30),
                    PlanMeal(c, "Chilaquiles horneados ligeros con pollo", "Light baked green chilaquiles with chicken", 480.0, 40.0, 44.0, 14.0, post, 14, 0),
                    PlanMeal(s, "Proteína Whey en agua + 1 plátano pequeño", "Whey protein in water + small banana", 230.0, 26.0, 26.0, 2.0, pre, 17, 30),
                    PlanMeal(n, "Pechuga a la plancha con ensalada y aguacate", "Grilled chicken breast with salad & avocado", 440.0, 48.0, 12.0, 20.0, light, 20, 30)
                )
            ),
            PlanDay(
                3, "Jue", "Thu", listOf(
                    PlanMeal(d, "Tostada de pan integral con aguacate y 2 huevos", "Whole-wheat avocado toast with 2 eggs", 400.0, 22.0, 32.0, 20.0, hp, 8, 30),
                    PlanMeal(c, "Pollo en salsa verde con calabacitas y arroz", "Chicken in green salsa with zucchini & rice", 510.0, 46.0, 46.0, 13.0, post, 14, 0),
                    PlanMeal(s, "Yogur griego natural con 15 g de almendras", "Plain Greek yogurt with 15 g almonds", 240.0, 19.0, 12.0, 12.0, light, 17, 30),
                    PlanMeal(n, "Tostadas de atún fresco con aguacate (2 pzas)", "Fresh tuna & avocado tostadas (2 pcs)", 380.0, 35.0, 30.0, 13.0, hp, 20, 30)
                )
            ),
            PlanDay(
                4, "Vie", "Fri", listOf(
                    PlanMeal(d, "Hot cakes de avena y proteína (2 pzas)", "Protein oat pancakes (2 pcs)", 360.0, 30.0, 40.0, 8.0, pre, 8, 30),
                    PlanMeal(c, "Fajitas de pollo con pimientos y 2 tortillas", "Chicken fajitas with peppers & 2 tortillas", 510.0, 48.0, 42.0, 15.0, post, 14, 0),
                    PlanMeal(s, "Jícama y pepino con limón + barra de proteína", "Jicama & cucumber + protein bar", 270.0, 21.0, 32.0, 7.0, light, 17, 30),
                    PlanMeal(n, "Salmón a la plancha con espárragos y ensalada", "Grilled salmon with asparagus & salad", 450.0, 40.0, 10.0, 27.0, hp, 20, 30)
                )
            ),
            PlanDay(
                5, "Sáb", "Sat", listOf(
                    PlanMeal(d, "Huevos a la mexicana con frijoles refritos ligeros", "Mexican scrambled eggs with light beans", 410.0, 27.0, 34.0, 17.0, hp, 9, 0),
                    PlanMeal(c, "Ceviche de pescado con 2 tostadas horneadas", "Fish ceviche with 2 baked tostadas", 460.0, 42.0, 42.0, 12.0, light, 14, 30),
                    PlanMeal(s, "Licuado verde con espinaca y proteína Whey", "Green spinach whey smoothie", 240.0, 27.0, 24.0, 3.0, post, 17, 30),
                    PlanMeal(n, "Nopales asados con queso panela y pechuga", "Grilled nopales with panela & chicken breast", 420.0, 46.0, 14.0, 18.0, hp, 20, 30)
                )
            ),
            PlanDay(
                6, "Dom", "Sun", listOf(
                    PlanMeal(d, "Bowl de yogur griego con fruta y granola ligera", "Greek yogurt bowl with fruit & light granola", 340.0, 24.0, 42.0, 7.0, light, 9, 30),
                    PlanMeal(c, "Caldo tlalpeño con pollo, garbanzo y aguacate", "Tlalpeño chicken, chickpea & avocado soup", 480.0, 40.0, 38.0, 17.0, hp, 14, 30),
                    PlanMeal(s, "Palomitas naturales + queso panela (60 g)", "Air-popped popcorn + panela cheese (60 g)", 250.0, 15.0, 24.0, 10.0, light, 17, 30),
                    PlanMeal(n, "Wrap integral de atún y verduras", "Whole-wheat tuna & veggie wrap", 410.0, 36.0, 36.0, 12.0, hp, 20, 30)
                )
            )
        )

        return WeeklyPlan(
            PLAN_CUT,
            "Déficit / Definición",
            "Cutting / Fat loss",
            "~1,550–1,650 kcal · Alto en proteína (~145 g) para proteger masa muscular",
            "~1,550–1,650 kcal · High protein (~145 g) to preserve lean muscle",
            days
        )
    }

    private fun buildMaintainPlan(): WeeklyPlan {
        val d = MealType.DESAYUNO.name
        val c = MealType.COMIDA.name
        val n = MealType.CENA.name
        val s = MealType.SNACK.name
        val hp = MealTag.HIGH_PROTEIN.storageKey
        val pre = MealTag.PRE_WORKOUT.storageKey
        val post = MealTag.POST_WORKOUT.storageKey
        val light = MealTag.LIGHT.storageKey

        val days = listOf(
            PlanDay(
                0, "Lun", "Mon", listOf(
                    PlanMeal(d, "Huevos revueltos con jamón de pavo + 2 tortillas + fruta", "Scrambled eggs with turkey ham + 2 tortillas + fruit", 490.0, 34.0, 46.0, 18.0, hp, 8, 30),
                    PlanMeal(c, "Enchiladas verdes de pollo (3 pzas) con queso panela", "Green chicken enchiladas (3 pcs) with panela", 610.0, 42.0, 54.0, 22.0, post, 14, 0),
                    PlanMeal(s, "Yogur griego con miel, plátano y nueces", "Greek yogurt with honey, banana & walnuts", 390.0, 22.0, 46.0, 14.0, pre, 17, 30),
                    PlanMeal(n, "Salmón con arroz blanco y aguacate", "Salmon with white rice & avocado", 660.0, 44.0, 58.0, 26.0, hp, 20, 30)
                )
            ),
            PlanDay(
                1, "Mar", "Tue", listOf(
                    PlanMeal(d, "Avena cocida con proteína Whey, plátano y crema de cacahuate", "Protein oatmeal with banana & peanut butter", 540.0, 36.0, 66.0, 14.0, pre, 8, 30),
                    PlanMeal(c, "Plato de carne asada, arroz rojo y frijoles", "Grilled steak, Mexican red rice & beans", 710.0, 48.0, 68.0, 24.0, post, 14, 0),
                    PlanMeal(s, "Sándwich integral de jamón de pavo y panela", "Whole-wheat turkey ham & panela sandwich", 360.0, 26.0, 38.0, 11.0, light, 17, 30),
                    PlanMeal(n, "Ensalada César con pollo a la plancha", "Grilled chicken Caesar salad", 520.0, 46.0, 26.0, 24.0, hp, 20, 30)
                )
            ),
            PlanDay(
                2, "Mié", "Wed", listOf(
                    PlanMeal(d, "Chilaquiles rojos con huevo y frijoles", "Red chilaquiles with egg & beans", 590.0, 29.0, 62.0, 24.0, pre, 8, 30),
                    PlanMeal(c, "Pechuga de pollo con pasta y verduras salteadas", "Chicken breast with pasta & sautéed veggies", 680.0, 52.0, 74.0, 17.0, post, 14, 0),
                    PlanMeal(s, "Licuado de fresa con proteína y avena", "Strawberry whey & oat smoothie", 360.0, 30.0, 44.0, 6.0, pre, 17, 30),
                    PlanMeal(n, "Quesadillas de pollo y queso (2 pzas) + pico de gallo", "Chicken & cheese quesadillas (2 pcs) + pico de gallo", 520.0, 38.0, 44.0, 20.0, hp, 20, 30)
                )
            ),
            PlanDay(
                3, "Jue", "Thu", listOf(
                    PlanMeal(d, "Molletes con frijoles, queso y pico de gallo (2 pzas)", "Bean & cheese molletes with pico (2 pcs)", 520.0, 24.0, 64.0, 18.0, pre, 8, 30),
                    PlanMeal(c, "Bowl de pollo estilo burrito con arroz y guacamole", "Chicken burrito bowl with rice & guacamole", 690.0, 48.0, 68.0, 24.0, post, 14, 0),
                    PlanMeal(s, "Manzana + 30 g almendras + 1 scoop Whey", "Apple + 30 g almonds + 1 scoop Whey", 380.0, 31.0, 28.0, 16.0, hp, 17, 30),
                    PlanMeal(n, "Filete de pescado a la veracruzana con arroz", "Veracruz-style fish fillet with rice", 560.0, 42.0, 54.0, 17.0, light, 20, 30)
                )
            ),
            PlanDay(
                4, "Vie", "Fri", listOf(
                    PlanMeal(d, "Hot cakes de avena y proteína (3 pzas) + fruta", "Protein oat pancakes (3 pcs) + fruit", 510.0, 36.0, 62.0, 12.0, pre, 8, 30),
                    PlanMeal(c, "Tacos al pastor (3 pzas) + frijoles charros", "Tacos al pastor (3 pcs) + charro beans", 720.0, 42.0, 68.0, 29.0, post, 14, 0),
                    PlanMeal(s, "Yogur griego con granola crujiente", "Greek yogurt with crunchy granola", 340.0, 20.0, 42.0, 9.0, light, 17, 30),
                    PlanMeal(n, "Bowl de atún con arroz blanco y aguacate", "Tuna, white rice & avocado bowl", 560.0, 40.0, 58.0, 17.0, hp, 20, 30)
                )
            ),
            PlanDay(
                5, "Sáb", "Sat", listOf(
                    PlanMeal(d, "Huevos rancheros con 2 tortillas y aguacate", "Huevos rancheros with 2 tortillas & avocado", 540.0, 26.0, 48.0, 26.0, hp, 9, 0),
                    PlanMeal(c, "Pozole rojo con pollo y 2 tostadas", "Red chicken pozole with 2 tostadas", 650.0, 44.0, 72.0, 18.0, post, 14, 30),
                    PlanMeal(s, "Barra de proteína + 1 mango fresco", "Protein bar + fresh mango", 370.0, 22.0, 52.0, 8.0, pre, 17, 30),
                    PlanMeal(n, "Sincronizada de jamón y queso + ensalada verde", "Ham & cheese sincronizada + green salad", 510.0, 32.0, 44.0, 22.0, light, 20, 30)
                )
            ),
            PlanDay(
                6, "Dom", "Sun", listOf(
                    PlanMeal(d, "Pan tostado con crema de cacahuate, plátano y claras", "Peanut butter banana toast + egg whites", 520.0, 32.0, 58.0, 17.0, pre, 9, 30),
                    PlanMeal(c, "Arroz con pollo latino y ensalada de aguacate", "Latin chicken & rice with avocado salad", 690.0, 48.0, 72.0, 22.0, hp, 14, 30),
                    PlanMeal(s, "Licuado de chocolate con proteína", "Chocolate protein shake", 360.0, 34.0, 42.0, 6.0, post, 17, 30),
                    PlanMeal(n, "Alambre de pollo con verduras y 2 tortillas", "Chicken alambre with veggies & 2 tortillas", 560.0, 46.0, 44.0, 21.0, hp, 20, 30)
                )
            )
        )

        return WeeklyPlan(
            PLAN_MAINTAIN,
            "Mantenimiento",
            "Maintenance",
            "~2,150–2,250 kcal · Balance ideal de proteínas (~150 g), carbos y grasas",
            "~2,150–2,250 kcal · Balanced protein (~150 g), carbs & healthy fats",
            days
        )
    }

    private fun buildBulkPlan(): WeeklyPlan {
        val d = MealType.DESAYUNO.name
        val c = MealType.COMIDA.name
        val n = MealType.CENA.name
        val s = MealType.SNACK.name
        val hp = MealTag.HIGH_PROTEIN.storageKey
        val pre = MealTag.PRE_WORKOUT.storageKey
        val post = MealTag.POST_WORKOUT.storageKey

        val days = listOf(
            PlanDay(
                0, "Lun", "Mon", listOf(
                    PlanMeal(d, "Huevos con chorizo + frijoles + 3 tortillas + fruta", "Eggs with chorizo + beans + 3 tortillas + fruit", 760.0, 40.0, 74.0, 32.0, hp, 8, 0),
                    PlanMeal(c, "Pollo a la plancha (200 g) con arroz, aguacate y frijoles", "Grilled chicken (200 g) with rice, avocado & beans", 840.0, 66.0, 92.0, 22.0, post, 13, 30),
                    PlanMeal(s, "Licuado de proteína con plátano, avena y crema de cacahuate", "Whey, banana, oat & peanut butter mass shake", 620.0, 42.0, 78.0, 16.0, pre, 17, 0),
                    PlanMeal(n, "Pasta boloñesa con carne molida magra y parmesano", "Lean beef spaghetti Bolognese with Parmesan", 740.0, 48.0, 84.0, 22.0, hp, 20, 30)
                )
            ),
            PlanDay(
                1, "Mar", "Tue", listOf(
                    PlanMeal(d, "Hot cakes de avena y proteína (4 pzas) con plátano y miel", "Protein oat pancakes (4 pcs) with banana & honey", 720.0, 42.0, 102.0, 16.0, pre, 8, 0),
                    PlanMeal(c, "Enchiladas rojas de pollo (4 pzas) con arroz y frijoles", "Red chicken enchiladas (4 pcs) with rice & beans", 860.0, 50.0, 96.0, 29.0, post, 13, 30),
                    PlanMeal(s, "Yogur griego + granola + 30 g nueces + fruta", "Greek yogurt + granola + walnuts + fruit", 560.0, 28.0, 66.0, 21.0, pre, 17, 0),
                    PlanMeal(n, "Filete de res (200 g) con papa al horno y aguacate", "Grilled steak (200 g) with baked potato & avocado", 780.0, 56.0, 68.0, 30.0, hp, 20, 30)
                )
            ),
            PlanDay(
                2, "Mié", "Wed", listOf(
                    PlanMeal(d, "Chilaquiles verdes con pollo, 2 huevos y frijoles", "Green chilaquiles with chicken, 2 eggs & beans", 790.0, 46.0, 82.0, 29.0, pre, 8, 0),
                    PlanMeal(c, "Bowl de carne molida magra con arroz doble y aguacate", "Lean beef bowl with double rice & avocado", 870.0, 56.0, 96.0, 27.0, post, 13, 30),
                    PlanMeal(s, "2 sándwiches de crema de cacahuate y plátano + leche", "2 PB & banana sandwiches + milk", 610.0, 26.0, 84.0, 20.0, pre, 17, 0),
                    PlanMeal(n, "Salmón (180 g) con arroz jazmín y brócoli", "Grilled salmon (180 g) with jasmine rice & broccoli", 720.0, 48.0, 72.0, 26.0, hp, 20, 30)
                )
            ),
            PlanDay(
                3, "Jue", "Thu", listOf(
                    PlanMeal(d, "Avena cocida doble con proteína Whey, plátano y nuez", "Double protein oatmeal with banana & walnuts", 740.0, 44.0, 96.0, 19.0, pre, 8, 0),
                    PlanMeal(c, "Burrito grande de carne asada con arroz, frijol y queso", "Large carne asada burrito with rice, beans & cheese", 890.0, 54.0, 96.0, 31.0, post, 13, 30),
                    PlanMeal(s, "Licuado de chocolate con proteína, avena y leche", "Chocolate whey oat milk shake", 540.0, 42.0, 68.0, 11.0, post, 17, 0),
                    PlanMeal(n, "Pechuga de pollo con pasta Alfredo ligera y verduras", "Chicken breast with light Alfredo pasta & veggies", 780.0, 56.0, 82.0, 24.0, hp, 20, 30)
                )
            ),
            PlanDay(
                4, "Vie", "Fri", listOf(
                    PlanMeal(d, "Molletes con frijoles, queso y 3 huevos revueltos", "Bean & cheese molletes with 3 scrambled eggs", 760.0, 42.0, 74.0, 32.0, hp, 8, 0),
                    PlanMeal(c, "Tacos de carne asada (4 pzas) + arroz rojo + aguacate", "Carne asada tacos (4 pcs) + red rice + avocado", 880.0, 56.0, 88.0, 32.0, post, 13, 30),
                    PlanMeal(s, "Bowl de açaí con granola, plátano y proteína Whey", "Açaí bowl with granola, banana & whey", 580.0, 34.0, 86.0, 12.0, pre, 17, 0),
                    PlanMeal(n, "Pollo teriyaki con arroz blanco y edamames", "Teriyaki chicken with white rice & edamame", 760.0, 54.0, 94.0, 17.0, hp, 20, 30)
                )
            ),
            PlanDay(
                5, "Sáb", "Sat", listOf(
                    PlanMeal(d, "Huevos divorciados con frijoles refritos y 3 tortillas", "Huevos divorciados with refried beans & 3 tortillas", 720.0, 34.0, 78.0, 29.0, hp, 9, 0),
                    PlanMeal(c, "Lomo saltado peruano con arroz y papa", "Peruvian lomo saltado with rice & potatoes", 860.0, 52.0, 92.0, 30.0, post, 14, 0),
                    PlanMeal(s, "Licuado de proteína con plátano, avena y almendras", "Whey banana oat & almond shake", 600.0, 40.0, 74.0, 16.0, pre, 17, 30),
                    PlanMeal(n, "Alambre de res con queso y 4 tortillas de maíz", "Beef alambre with cheese & 4 corn tortillas", 780.0, 54.0, 68.0, 32.0, hp, 20, 30)
                )
            ),
            PlanDay(
                6, "Dom", "Sun", listOf(
                    PlanMeal(d, "Pan francés (3 rebanadas) + claras de huevo + fruta", "French toast (3 slices) + egg whites + fruit", 710.0, 40.0, 94.0, 18.0, pre, 9, 0),
                    PlanMeal(c, "Pozole rojo con doble pollo, 3 tostadas y aguacate", "Red pozole with double chicken, 3 tostadas & avocado", 860.0, 62.0, 96.0, 24.0, post, 14, 0),
                    PlanMeal(s, "Barra de proteína + mix de frutos secos (50 g) + plátano", "Protein bar + trail mix (50 g) + banana", 610.0, 32.0, 68.0, 24.0, pre, 17, 30),
                    PlanMeal(n, "Pechuga empanizada horneada con puré de papa y verduras", "Baked chicken cutlet with mashed potatoes & veggies", 770.0, 54.0, 82.0, 24.0, hp, 20, 30)
                )
            )
        )

        return WeeklyPlan(
            PLAN_BULK,
            "Volumen Limpio",
            "Lean bulk",
            "~2,900–3,000 kcal · Superávit limpio con ~190 g de proteína diaria",
            "~2,900–3,000 kcal · Clean surplus with ~190 g daily protein",
            days
        )
    }
}
