package com.gymcore.app.nutrition;

import androidx.annotation.NonNull;

import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.MealTag;
import com.gymcore.app.data.local.MealType;
import com.gymcore.app.util.DateTimeFormatHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * Curated 7-day nutrition plans (Cutting / Maintenance / Lean Bulk) ready to apply
 * to any single calendar date or full week in one tap.
 */
public final class WeeklyMealPlanCatalog {
    public static final String PLAN_CUT = "CUT";
    public static final String PLAN_MAINTAIN = "MAINTAIN";
    public static final String PLAN_BULK = "BULK";

    private WeeklyMealPlanCatalog() {
    }

    public static final class PlanMeal {
        public final String mealType;
        public final String nameEs;
        public final String nameEn;
        public final double calories;
        public final double proteinGrams;
        public final double carbsGrams;
        public final double fatGrams;
        public final String mealTag;
        public final int hourOfDay;
        public final int minute;

        public PlanMeal(String mealType, String nameEs, String nameEn,
                        double calories, double proteinGrams, double carbsGrams, double fatGrams,
                        String mealTag, int hourOfDay, int minute) {
            this.mealType = mealType;
            this.nameEs = nameEs;
            this.nameEn = nameEn;
            this.calories = calories;
            this.proteinGrams = proteinGrams;
            this.carbsGrams = carbsGrams;
            this.fatGrams = fatGrams;
            this.mealTag = mealTag == null ? "" : mealTag;
            this.hourOfDay = hourOfDay;
            this.minute = minute;
        }

        @NonNull
        public String getLocalizedName(boolean english) {
            return english ? nameEn : nameEs;
        }
    }

    public static final class PlanDay {
        public final int dayIndex; // 0 = Mon .. 6 = Sun
        public final String labelEs;
        public final String labelEn;
        public final List<PlanMeal> meals;

        public PlanDay(int dayIndex, String labelEs, String labelEn, List<PlanMeal> meals) {
            this.dayIndex = dayIndex;
            this.labelEs = labelEs;
            this.labelEn = labelEn;
            this.meals = Collections.unmodifiableList(new ArrayList<>(meals));
        }

        public double totalCalories() {
            double total = 0;
            for (PlanMeal m : meals) total += m.calories;
            return total;
        }

        public double totalProtein() {
            double total = 0;
            for (PlanMeal m : meals) total += m.proteinGrams;
            return total;
        }

        public double totalCarbs() {
            double total = 0;
            for (PlanMeal m : meals) total += m.carbsGrams;
            return total;
        }

        public double totalFat() {
            double total = 0;
            for (PlanMeal m : meals) total += m.fatGrams;
            return total;
        }
    }

    public static final class WeeklyPlan {
        public final String id;
        public final String nameEs;
        public final String nameEn;
        public final String descEs;
        public final String descEn;
        public final List<PlanDay> days;

        public WeeklyPlan(String id, String nameEs, String nameEn,
                          String descEs, String descEn, List<PlanDay> days) {
            this.id = id;
            this.nameEs = nameEs;
            this.nameEn = nameEn;
            this.descEs = descEs;
            this.descEn = descEn;
            this.days = Collections.unmodifiableList(new ArrayList<>(days));
        }

        @NonNull
        public String getLocalizedName(boolean english) {
            return english ? nameEn : nameEs;
        }

        @NonNull
        public String getLocalizedDesc(boolean english) {
            return english ? descEn : descEs;
        }
    }

    @NonNull
    public static List<WeeklyPlan> getPresetPlans() {
        return Arrays.asList(buildCutPlan(), buildMaintainPlan(), buildBulkPlan());
    }

    @NonNull
    public static List<MealLogEntity> buildEntitiesForDay(
            @NonNull List<PlanMeal> planMeals,
            long targetDayEpoch,
            boolean english
    ) {
        List<MealLogEntity> result = new ArrayList<>(planMeals.size());
        for (PlanMeal meal : planMeals) {
            MealLogEntity entity = new MealLogEntity();
            entity.mealType = meal.mealType;
            entity.foodName = meal.getLocalizedName(english);
            entity.calories = meal.calories;
            entity.proteinGrams = meal.proteinGrams;
            entity.carbsGrams = meal.carbsGrams;
            entity.fatGrams = meal.fatGrams;
            entity.mealTag = meal.mealTag;
            entity.dateEpochMillis = DateTimeFormatHelper.combineDayWithHourMinute(
                    targetDayEpoch, meal.hourOfDay, meal.minute);
            result.add(entity);
        }
        return result;
    }

    @NonNull
    public static List<MealLogEntity> buildEntitiesForWeek(
            @NonNull WeeklyPlan plan,
            long startDayEpoch,
            boolean english
    ) {
        List<MealLogEntity> all = new ArrayList<>();
        Calendar cursor = Calendar.getInstance();
        cursor.setTimeInMillis(startDayEpoch);
        for (int i = 0; i < plan.days.size(); i++) {
            long dayMillis = cursor.getTimeInMillis();
            all.addAll(buildEntitiesForDay(plan.days.get(i).meals, dayMillis, english));
            cursor.add(Calendar.DAY_OF_MONTH, 1);
        }
        return all;
    }

    private static WeeklyPlan buildCutPlan() {
        String d = MealType.DESAYUNO.name();
        String c = MealType.COMIDA.name();
        String n = MealType.CENA.name();
        String s = MealType.SNACK.name();
        String hp = MealTag.HIGH_PROTEIN.getStorageKey();
        String pre = MealTag.PRE_WORKOUT.getStorageKey();
        String post = MealTag.POST_WORKOUT.getStorageKey();
        String light = MealTag.LIGHT.getStorageKey();

        List<PlanDay> days = Arrays.asList(
                new PlanDay(0, "Lun", "Mon", Arrays.asList(
                        new PlanMeal(d, "Omelette de claras y espinaca + 1 tortilla", "Egg white & spinach omelette + 1 tortilla", 310, 31, 22, 9, hp, 8, 30),
                        new PlanMeal(c, "Pechuga a la plancha con arroz y brócoli", "Grilled chicken breast with rice & broccoli", 540, 52, 48, 12, post, 14, 0),
                        new PlanMeal(s, "Yogur griego natural con frutos rojos", "Plain Greek yogurt with berries", 220, 20, 22, 4, pre, 17, 30),
                        new PlanMeal(n, "Ensalada de atún con aguacate y tostadas horneadas", "Tuna & avocado salad with baked tostadas", 460, 40, 32, 18, light, 20, 30)
                )),
                new PlanDay(1, "Mar", "Tue", Arrays.asList(
                        new PlanMeal(d, "Avena cocida con proteína Whey y fresa", "Protein oatmeal with strawberries", 390, 34, 46, 7, pre, 8, 30),
                        new PlanMeal(c, "Tacos de bistec en tortilla de maíz (3 pzas) + nopales", "Beef steak corn tacos (3 pcs) + grilled nopales", 520, 42, 42, 18, post, 14, 0),
                        new PlanMeal(s, "Queso cottage con manzana picada", "Cottage cheese with diced apple", 210, 21, 22, 4, light, 17, 30),
                        new PlanMeal(n, "Filete de pescado empapelado con verduras", "Foil-baked fish fillet with veggies", 380, 42, 18, 13, hp, 20, 30)
                )),
                new PlanDay(2, "Mié", "Wed", Arrays.asList(
                        new PlanMeal(d, "Huevos revueltos con nopales y queso panela", "Scrambled eggs with nopales & panela", 360, 30, 14, 19, hp, 8, 30),
                        new PlanMeal(c, "Chilaquiles horneados ligeros con pollo", "Light baked green chilaquiles with chicken", 480, 40, 44, 14, post, 14, 0),
                        new PlanMeal(s, "Proteína Whey en agua + 1 plátano pequeño", "Whey protein in water + small banana", 230, 26, 26, 2, pre, 17, 30),
                        new PlanMeal(n, "Pechuga a la plancha con ensalada y aguacate", "Grilled chicken breast with salad & avocado", 440, 48, 12, 20, light, 20, 30)
                )),
                new PlanDay(3, "Jue", "Thu", Arrays.asList(
                        new PlanMeal(d, "Tostada de pan integral con aguacate y 2 huevos", "Whole-wheat avocado toast with 2 eggs", 400, 22, 32, 20, hp, 8, 30),
                        new PlanMeal(c, "Pollo en salsa verde con calabacitas y arroz", "Chicken in green salsa with zucchini & rice", 510, 46, 46, 13, post, 14, 0),
                        new PlanMeal(s, "Yogur griego natural con 15 g de almendras", "Plain Greek yogurt with 15 g almonds", 240, 19, 12, 12, light, 17, 30),
                        new PlanMeal(n, "Tostadas de atún fresco con aguacate (2 pzas)", "Fresh tuna & avocado tostadas (2 pcs)", 380, 35, 30, 13, hp, 20, 30)
                )),
                new PlanDay(4, "Vie", "Fri", Arrays.asList(
                        new PlanMeal(d, "Hot cakes de avena y proteína (2 pzas)", "Protein oat pancakes (2 pcs)", 360, 30, 40, 8, pre, 8, 30),
                        new PlanMeal(c, "Fajitas de pollo con pimientos y 2 tortillas", "Chicken fajitas with peppers & 2 tortillas", 510, 48, 42, 15, post, 14, 0),
                        new PlanMeal(s, "Jícama y pepino con limón + barra de proteína", "Jicama & cucumber + protein bar", 270, 21, 32, 7, light, 17, 30),
                        new PlanMeal(n, "Salmón a la plancha con espárragos y ensalada", "Grilled salmon with asparagus & salad", 450, 40, 10, 27, hp, 20, 30)
                )),
                new PlanDay(5, "Sáb", "Sat", Arrays.asList(
                        new PlanMeal(d, "Huevos a la mexicana con frijoles refritos ligeros", "Mexican scrambled eggs with light beans", 410, 27, 34, 17, hp, 9, 0),
                        new PlanMeal(c, "Ceviche de pescado con 2 tostadas horneadas", "Fish ceviche with 2 baked tostadas", 460, 42, 42, 12, light, 14, 30),
                        new PlanMeal(s, "Licuado verde con espinaca y proteína Whey", "Green spinach whey smoothie", 240, 27, 24, 3, post, 17, 30),
                        new PlanMeal(n, "Nopales asados con queso panela y pechuga", "Grilled nopales with panela & chicken breast", 420, 46, 14, 18, hp, 20, 30)
                )),
                new PlanDay(6, "Dom", "Sun", Arrays.asList(
                        new PlanMeal(d, "Bowl de yogur griego con fruta y granola ligera", "Greek yogurt bowl with fruit & light granola", 340, 24, 42, 7, light, 9, 30),
                        new PlanMeal(c, "Caldo tlalpeño con pollo, garbanzo y aguacate", "Tlalpeño chicken, chickpea & avocado soup", 480, 40, 38, 17, hp, 14, 30),
                        new PlanMeal(s, "Palomitas naturales + queso panela (60 g)", "Air-popped popcorn + panela cheese (60 g)", 250, 15, 24, 10, light, 17, 30),
                        new PlanMeal(n, "Wrap integral de atún y verduras", "Whole-wheat tuna & veggie wrap", 410, 36, 36, 12, hp, 20, 30)
                ))
        );

        return new WeeklyPlan(
                PLAN_CUT,
                "Déficit / Definición",
                "Cutting / Fat loss",
                "~1,550–1,650 kcal · Alto en proteína (~145 g) para proteger masa muscular",
                "~1,550–1,650 kcal · High protein (~145 g) to preserve lean muscle",
                days
        );
    }

    private static WeeklyPlan buildMaintainPlan() {
        String d = MealType.DESAYUNO.name();
        String c = MealType.COMIDA.name();
        String n = MealType.CENA.name();
        String s = MealType.SNACK.name();
        String hp = MealTag.HIGH_PROTEIN.getStorageKey();
        String pre = MealTag.PRE_WORKOUT.getStorageKey();
        String post = MealTag.POST_WORKOUT.getStorageKey();
        String light = MealTag.LIGHT.getStorageKey();

        List<PlanDay> days = Arrays.asList(
                new PlanDay(0, "Lun", "Mon", Arrays.asList(
                        new PlanMeal(d, "Huevos revueltos con jamón de pavo + 2 tortillas + fruta", "Scrambled eggs with turkey ham + 2 tortillas + fruit", 490, 34, 46, 18, hp, 8, 30),
                        new PlanMeal(c, "Enchiladas verdes de pollo (3 pzas) con queso panela", "Green chicken enchiladas (3 pcs) with panela", 610, 42, 54, 22, post, 14, 0),
                        new PlanMeal(s, "Yogur griego con miel, plátano y nueces", "Greek yogurt with honey, banana & walnuts", 390, 22, 46, 14, pre, 17, 30),
                        new PlanMeal(n, "Salmón con arroz blanco y aguacate", "Salmon with white rice & avocado", 660, 44, 58, 26, hp, 20, 30)
                )),
                new PlanDay(1, "Mar", "Tue", Arrays.asList(
                        new PlanMeal(d, "Avena cocida con proteína Whey, plátano y crema de cacahuate", "Protein oatmeal with banana & peanut butter", 540, 36, 66, 14, pre, 8, 30),
                        new PlanMeal(c, "Plato de carne asada, arroz rojo y frijoles", "Grilled steak, Mexican red rice & beans", 710, 48, 68, 24, post, 14, 0),
                        new PlanMeal(s, "Sándwich integral de jamón de pavo y panela", "Whole-wheat turkey ham & panela sandwich", 360, 26, 38, 11, light, 17, 30),
                        new PlanMeal(n, "Ensalada César con pollo a la plancha", "Grilled chicken Caesar salad", 520, 46, 26, 24, hp, 20, 30)
                )),
                new PlanDay(2, "Mié", "Wed", Arrays.asList(
                        new PlanMeal(d, "Chilaquiles rojos con huevo y frijoles", "Red chilaquiles with egg & beans", 590, 29, 62, 24, pre, 8, 30),
                        new PlanMeal(c, "Pechuga de pollo con pasta y verduras salteadas", "Chicken breast with pasta & sautéed veggies", 680, 52, 74, 17, post, 14, 0),
                        new PlanMeal(s, "Licuado de fresa con proteína y avena", "Strawberry whey & oat smoothie", 360, 30, 44, 6, pre, 17, 30),
                        new PlanMeal(n, "Quesadillas de pollo y queso (2 pzas) + pico de gallo", "Chicken & cheese quesadillas (2 pcs) + pico de gallo", 520, 38, 44, 20, hp, 20, 30)
                )),
                new PlanDay(3, "Jue", "Thu", Arrays.asList(
                        new PlanMeal(d, "Molletes con frijoles, queso y pico de gallo (2 pzas)", "Bean & cheese molletes with pico (2 pcs)", 520, 24, 64, 18, pre, 8, 30),
                        new PlanMeal(c, "Bowl de pollo estilo burrito con arroz y guacamole", "Chicken burrito bowl with rice & guacamole", 690, 48, 68, 24, post, 14, 0),
                        new PlanMeal(s, "Manzana + 30 g almendras + 1 scoop Whey", "Apple + 30 g almonds + 1 scoop Whey", 380, 31, 28, 16, hp, 17, 30),
                        new PlanMeal(n, "Filete de pescado a la veracruzana con arroz", "Veracruz-style fish fillet with rice", 560, 42, 54, 17, light, 20, 30)
                )),
                new PlanDay(4, "Vie", "Fri", Arrays.asList(
                        new PlanMeal(d, "Hot cakes de avena y proteína (3 pzas) + fruta", "Protein oat pancakes (3 pcs) + fruit", 510, 36, 62, 12, pre, 8, 30),
                        new PlanMeal(c, "Tacos al pastor (3 pzas) + frijoles charros", "Tacos al pastor (3 pcs) + charro beans", 720, 42, 68, 29, post, 14, 0),
                        new PlanMeal(s, "Yogur griego con granola crujiente", "Greek yogurt with crunchy granola", 340, 20, 42, 9, light, 17, 30),
                        new PlanMeal(n, "Bowl de atún con arroz blanco y aguacate", "Tuna, white rice & avocado bowl", 560, 40, 58, 17, hp, 20, 30)
                )),
                new PlanDay(5, "Sáb", "Sat", Arrays.asList(
                        new PlanMeal(d, "Huevos rancheros con 2 tortillas y aguacate", "Huevos rancheros with 2 tortillas & avocado", 540, 26, 48, 26, hp, 9, 0),
                        new PlanMeal(c, "Pozole rojo con pollo y 2 tostadas", "Red chicken pozole with 2 tostadas", 650, 44, 72, 18, post, 14, 30),
                        new PlanMeal(s, "Barra de proteína + 1 mango fresco", "Protein bar + fresh mango", 370, 22, 52, 8, pre, 17, 30),
                        new PlanMeal(n, "Sincronizada de jamón y queso + ensalada verde", "Ham & cheese sincronizada + green salad", 510, 32, 44, 22, light, 20, 30)
                )),
                new PlanDay(6, "Dom", "Sun", Arrays.asList(
                        new PlanMeal(d, "Pan tostado con crema de cacahuate, plátano y claras", "Peanut butter banana toast + egg whites", 520, 32, 58, 17, pre, 9, 30),
                        new PlanMeal(c, "Arroz con pollo latino y ensalada de aguacate", "Latin chicken & rice with avocado salad", 690, 48, 72, 22, hp, 14, 30),
                        new PlanMeal(s, "Licuado de chocolate con proteína", "Chocolate protein shake", 360, 34, 42, 6, post, 17, 30),
                        new PlanMeal(n, "Alambre de pollo con verduras y 2 tortillas", "Chicken alambre with veggies & 2 tortillas", 560, 46, 44, 21, hp, 20, 30)
                ))
        );

        return new WeeklyPlan(
                PLAN_MAINTAIN,
                "Mantenimiento",
                "Maintenance",
                "~2,150–2,250 kcal · Balance ideal de proteínas (~150 g), carbos y grasas",
                "~2,150–2,250 kcal · Balanced protein (~150 g), carbs & healthy fats",
                days
        );
    }

    private static WeeklyPlan buildBulkPlan() {
        String d = MealType.DESAYUNO.name();
        String c = MealType.COMIDA.name();
        String n = MealType.CENA.name();
        String s = MealType.SNACK.name();
        String hp = MealTag.HIGH_PROTEIN.getStorageKey();
        String pre = MealTag.PRE_WORKOUT.getStorageKey();
        String post = MealTag.POST_WORKOUT.getStorageKey();

        List<PlanDay> days = Arrays.asList(
                new PlanDay(0, "Lun", "Mon", Arrays.asList(
                        new PlanMeal(d, "Huevos con chorizo + frijoles + 3 tortillas + fruta", "Eggs with chorizo + beans + 3 tortillas + fruit", 760, 40, 74, 32, hp, 8, 0),
                        new PlanMeal(c, "Pollo a la plancha (200 g) con arroz, aguacate y frijoles", "Grilled chicken (200 g) with rice, avocado & beans", 840, 66, 92, 22, post, 13, 30),
                        new PlanMeal(s, "Licuado de proteína con plátano, avena y crema de cacahuate", "Whey, banana, oat & peanut butter mass shake", 620, 42, 78, 16, pre, 17, 0),
                        new PlanMeal(n, "Pasta boloñesa con carne molida magra y parmesano", "Lean beef spaghetti Bolognese with Parmesan", 740, 48, 84, 22, hp, 20, 30)
                )),
                new PlanDay(1, "Mar", "Tue", Arrays.asList(
                        new PlanMeal(d, "Hot cakes de avena y proteína (4 pzas) con plátano y miel", "Protein oat pancakes (4 pcs) with banana & honey", 720, 42, 102, 16, pre, 8, 0),
                        new PlanMeal(c, "Enchiladas rojas de pollo (4 pzas) con arroz y frijoles", "Red chicken enchiladas (4 pcs) with rice & beans", 860, 50, 96, 29, post, 13, 30),
                        new PlanMeal(s, "Yogur griego + granola + 30 g nueces + fruta", "Greek yogurt + granola + walnuts + fruit", 560, 28, 66, 21, pre, 17, 0),
                        new PlanMeal(n, "Filete de res (200 g) con papa al horno y aguacate", "Grilled steak (200 g) with baked potato & avocado", 780, 56, 68, 30, hp, 20, 30)
                )),
                new PlanDay(2, "Mié", "Wed", Arrays.asList(
                        new PlanMeal(d, "Chilaquiles verdes con pollo, 2 huevos y frijoles", "Green chilaquiles with chicken, 2 eggs & beans", 790, 46, 82, 29, pre, 8, 0),
                        new PlanMeal(c, "Bowl de carne molida magra con arroz doble y aguacate", "Lean beef bowl with double rice & avocado", 870, 56, 96, 27, post, 13, 30),
                        new PlanMeal(s, "2 sándwiches de crema de cacahuate y plátano + leche", "2 PB & banana sandwiches + milk", 610, 26, 84, 20, pre, 17, 0),
                        new PlanMeal(n, "Salmón (180 g) con arroz jazmín y brócoli", "Grilled salmon (180 g) with jasmine rice & broccoli", 720, 48, 72, 26, hp, 20, 30)
                )),
                new PlanDay(3, "Jue", "Thu", Arrays.asList(
                        new PlanMeal(d, "Avena cocida doble con proteína Whey, plátano y nuez", "Double protein oatmeal with banana & walnuts", 740, 44, 96, 19, pre, 8, 0),
                        new PlanMeal(c, "Burrito grande de carne asada con arroz, frijol y queso", "Large carne asada burrito with rice, beans & cheese", 890, 54, 96, 31, post, 13, 30),
                        new PlanMeal(s, "Licuado de chocolate con proteína, avena y leche", "Chocolate whey oat milk shake", 540, 42, 68, 11, post, 17, 0),
                        new PlanMeal(n, "Pechuga de pollo con pasta Alfredo ligera y verduras", "Chicken breast with light Alfredo pasta & veggies", 780, 56, 82, 24, hp, 20, 30)
                )),
                new PlanDay(4, "Vie", "Fri", Arrays.asList(
                        new PlanMeal(d, "Molletes con frijoles, queso y 3 huevos revueltos", "Bean & cheese molletes with 3 scrambled eggs", 760, 42, 74, 32, hp, 8, 0),
                        new PlanMeal(c, "Tacos de carne asada (4 pzas) + arroz rojo + aguacate", "Carne asada tacos (4 pcs) + red rice + avocado", 880, 56, 88, 32, post, 13, 30),
                        new PlanMeal(s, "Bowl de açaí con granola, plátano y proteína Whey", "Açaí bowl with granola, banana & whey", 580, 34, 86, 12, pre, 17, 0),
                        new PlanMeal(n, "Pollo teriyaki con arroz blanco y edamames", "Teriyaki chicken with white rice & edamame", 760, 54, 94, 17, hp, 20, 30)
                )),
                new PlanDay(5, "Sáb", "Sat", Arrays.asList(
                        new PlanMeal(d, "Huevos divorciados con frijoles refritos y 3 tortillas", "Huevos divorciados with refried beans & 3 tortillas", 720, 34, 78, 29, hp, 9, 0),
                        new PlanMeal(c, "Lomo saltado peruano con arroz y papa", "Peruvian lomo saltado with rice & potatoes", 860, 52, 92, 30, post, 14, 0),
                        new PlanMeal(s, "Licuado de proteína con plátano, avena y almendras", "Whey banana oat & almond shake", 600, 40, 74, 16, pre, 17, 30),
                        new PlanMeal(n, "Alambre de res con queso y 4 tortillas de maíz", "Beef alambre with cheese & 4 corn tortillas", 780, 54, 68, 32, hp, 20, 30)
                )),
                new PlanDay(6, "Dom", "Sun", Arrays.asList(
                        new PlanMeal(d, "Pan francés (3 rebanadas) + claras de huevo + fruta", "French toast (3 slices) + egg whites + fruit", 710, 40, 94, 18, pre, 9, 0),
                        new PlanMeal(c, "Pozole rojo con doble pollo, 3 tostadas y aguacate", "Red pozole with double chicken, 3 tostadas & avocado", 860, 62, 96, 24, post, 14, 0),
                        new PlanMeal(s, "Barra de proteína + mix de frutos secos (50 g) + plátano", "Protein bar + trail mix (50 g) + banana", 610, 32, 68, 24, pre, 17, 30),
                        new PlanMeal(n, "Pechuga empanizada horneada con puré de papa y verduras", "Baked chicken cutlet with mashed potatoes & veggies", 770, 54, 82, 24, hp, 20, 30)
                ))
        );

        return new WeeklyPlan(
                PLAN_BULK,
                "Volumen Limpio",
                "Lean bulk",
                "~2,900–3,000 kcal · Superávit limpio con ~190 g de proteína diaria",
                "~2,900–3,000 kcal · Clean surplus with ~190 g daily protein",
                days
        );
    }
}
