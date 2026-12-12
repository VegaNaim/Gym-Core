package com.gymcore.app;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.button.MaterialButton;
import com.gymcore.app.data.local.MealLogEntity;
import com.gymcore.app.data.local.MealType;
import com.gymcore.app.models.NutritionGoals;
import com.gymcore.app.util.NutritionCalculator;
import com.gymcore.app.utils.UiHelper;
import com.gymcore.app.utils.BottomNavigationHelper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class NutritionActivity extends AppCompatActivity {
    private NutritionViewModel viewModel;
    private TextView selectedDateView;
    private TextView caloriesProgressView;
    private TextView proteinProgressView;
    private TextView carbsProgressView;
    private TextView fatProgressView;
    private ProgressBar caloriesProgress;
    private ProgressBar proteinProgress;
    private ProgressBar carbsProgress;
    private ProgressBar fatProgress;
    private LinearLayout mealsContainer;
    private long selectedDate = System.currentTimeMillis();
    private List<MealLogEntity> meals = new ArrayList<>();
    private NutritionGoals goals;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_nutrition);
        UiHelper.applyNotchSafePadding(this, findViewById(R.id.rootNutrition));

        selectedDateView = findViewById(R.id.tvSelectedDate);
        caloriesProgressView = findViewById(R.id.tvCaloriesProgress);
        proteinProgressView = findViewById(R.id.tvProteinProgress);
        carbsProgressView = findViewById(R.id.tvCarbsProgress);
        fatProgressView = findViewById(R.id.tvFatProgress);
        caloriesProgress = findViewById(R.id.progressCalories);
        proteinProgress = findViewById(R.id.progressProtein);
        carbsProgress = findViewById(R.id.progressCarbs);
        fatProgress = findViewById(R.id.progressFat);
        mealsContainer = findViewById(R.id.layoutMeals);

        viewModel = new ViewModelProvider(this).get(NutritionViewModel.class);
        viewModel.getSelectedDate().observe(this, date -> {
            if (date != null) {
                selectedDate = date;
                renderSelectedDate();
            }
        });
        viewModel.getMeals().observe(this, dayMeals -> {
            meals = dayMeals == null ? new ArrayList<>() : dayMeals;
            renderMeals();
            renderProgress();
        });
        viewModel.getGoals().observe(this, value -> {
            goals = value;
            renderProgress();
        });

        BottomNavigationHelper.setup(this, R.id.nav_nutrition);
        findViewById(R.id.btnPreviousDay).setOnClickListener(v -> changeSelectedDate(-1));
        findViewById(R.id.btnNextDay).setOnClickListener(v -> changeSelectedDate(1));
        findViewById(R.id.btnToday).setOnClickListener(v -> selectRelativeDay(0));
        findViewById(R.id.btnYesterday).setOnClickListener(v -> selectRelativeDay(-1));
        selectedDateView.setOnClickListener(v -> showDatePicker());
        findViewById(R.id.btnEditGoals).setOnClickListener(v -> showGoalsDialog());
    }

    private void changeSelectedDate(int days) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(selectedDate);
        calendar.add(Calendar.DAY_OF_MONTH, days);
        viewModel.setSelectedDate(calendar.getTimeInMillis());
    }

    private void selectRelativeDay(int daysAgo) {
        Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.DAY_OF_MONTH, daysAgo);
        viewModel.setSelectedDate(calendar.getTimeInMillis());
    }

    private void showDatePicker() {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(selectedDate);
        new DatePickerDialog(this, (picker, year, month, dayOfMonth) -> {
            Calendar picked = Calendar.getInstance();
            picked.set(year, month, dayOfMonth, 12, 0, 0);
            picked.set(Calendar.MILLISECOND, 0);
            viewModel.setSelectedDate(picked.getTimeInMillis());
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void renderSelectedDate() {
        Calendar selected = Calendar.getInstance();
        selected.setTimeInMillis(selectedDate);
        Calendar today = Calendar.getInstance();
        Calendar yesterday = (Calendar) today.clone();
        yesterday.add(Calendar.DAY_OF_MONTH, -1);
        if (sameDay(selected, today)) {
            selectedDateView.setText("Hoy");
        } else if (sameDay(selected, yesterday)) {
            selectedDateView.setText("Ayer");
        } else {
            selectedDateView.setText(new SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault())
                    .format(selected.getTime()));
        }
    }

    private static boolean sameDay(Calendar left, Calendar right) {
        return left.get(Calendar.YEAR) == right.get(Calendar.YEAR)
                && left.get(Calendar.DAY_OF_YEAR) == right.get(Calendar.DAY_OF_YEAR);
    }

    private void renderProgress() {
        if (goals == null) {
            return;
        }
        NutritionCalculator.Totals totals = NutritionCalculator.calculateDailyTotals(meals);
        updateProgress(caloriesProgressView, caloriesProgress, "Calorías", totals.calories,
                goals.calories, "");
        updateProgress(proteinProgressView, proteinProgress, "Proteínas", totals.proteinGrams,
                goals.proteinGrams, " g");
        updateProgress(carbsProgressView, carbsProgress, "Carbohidratos", totals.carbsGrams,
                goals.carbsGrams, " g");
        updateProgress(fatProgressView, fatProgress, "Grasas", totals.fatGrams,
                goals.fatGrams, " g");
    }

    private void updateProgress(TextView label, ProgressBar bar, String title, double consumed,
                                double goal, String unit) {
        int percentage = NutritionCalculator.percentage(consumed, goal);
        bar.setProgress(Math.min(100, percentage));
        label.setText(String.format(Locale.getDefault(), "%s: %s / %s%s (%d%%)", title,
                formatNumber(consumed), formatNumber(goal), unit, percentage));
    }

    private static String formatNumber(double value) {
        return String.format(Locale.getDefault(), "%.1f", value);
    }

    private void renderMeals() {
        mealsContainer.removeAllViews();
        for (MealType type : MealType.values()) {
            LinearLayout section = new LinearLayout(this);
            section.setOrientation(LinearLayout.VERTICAL);
            section.setPadding(16, 12, 16, 12);
            section.setBackground(ContextCompat.getDrawable(this, R.drawable.bg_card_rounded));
            LinearLayout.LayoutParams sectionParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sectionParams.setMargins(0, 0, 0, 12);
            section.setLayoutParams(sectionParams);

            LinearLayout heading = new LinearLayout(this);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(this);
            title.setText(type.getLabel());
            title.setTextColor(ContextCompat.getColor(this, R.color.pastel_blue));
            title.setTextSize(15);
            title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
            heading.addView(title, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            MaterialButton addButton = new MaterialButton(this);
            addButton.setText("+ Agregar");
            addButton.setTextSize(11);
            addButton.setBackgroundTintList(ContextCompat.getColorStateList(this, R.color.navy_primary));
            addButton.setTextColor(Color.WHITE);
            addButton.setOnClickListener(v -> showMealDialog(type, null));
            heading.addView(addButton);
            section.addView(heading);

            int visibleCount = 0;
            for (MealLogEntity meal : meals) {
                if (!type.name().equals(meal.mealType)) {
                    continue;
                }
                section.addView(createMealRow(meal));
                visibleCount++;
            }
            if (visibleCount == 0) {
                TextView empty = new TextView(this);
                empty.setText("Sin alimentos registrados");
                empty.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
                empty.setTextSize(12);
                empty.setPadding(0, 8, 0, 4);
                section.addView(empty);
            }
            mealsContainer.addView(section);
        }
    }

    private View createMealRow(MealLogEntity meal) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, 12, 0, 8);

        TextView name = new TextView(this);
        name.setText(meal.foodName);
        name.setTextColor(ContextCompat.getColor(this, R.color.text_white));
        name.setTextSize(14);
        name.setTypeface(name.getTypeface(), android.graphics.Typeface.BOLD);

        TextView details = new TextView(this);
        details.setText(String.format(Locale.getDefault(),
                "%.0f kcal  •  P %.1fg  C %.1fg  G %.1fg",
                meal.calories, meal.proteinGrams, meal.carbsGrams, meal.fatGrams));
        details.setTextColor(ContextCompat.getColor(this, R.color.pastel_gray));
        details.setTextSize(12);

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.END);
        MaterialButton edit = new MaterialButton(this);
        edit.setText("Editar");
        edit.setTextSize(11);
        edit.setOnClickListener(v -> showMealDialog(MealType.valueOf(meal.mealType), meal));
        MaterialButton delete = new MaterialButton(this);
        delete.setText("Eliminar");
        delete.setTextSize(11);
        delete.setTextColor(ContextCompat.getColor(this, R.color.negative_drop));
        delete.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Eliminar alimento")
                .setMessage("¿Eliminar " + meal.foodName + "?")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Eliminar", (dialog, which) -> viewModel.deleteMeal(meal.id))
                .show());
        actions.addView(edit);
        actions.addView(delete);

        row.addView(name);
        row.addView(details);
        row.addView(actions);
        return row;
    }

    private void showMealDialog(MealType mealType, MealLogEntity meal) {
        LinearLayout fields = createDialogFields();
        EditText name = addField(fields, "Alimento", meal == null ? "" : meal.foodName,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText calories = addField(fields, "Calorías", meal == null ? "" : value(meal.calories),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText protein = addField(fields, "Proteínas (g)", meal == null ? "" : value(meal.proteinGrams),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText carbs = addField(fields, "Carbohidratos (g)", meal == null ? "" : value(meal.carbsGrams),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText fat = addField(fields, "Grasas (g)", meal == null ? "" : value(meal.fatGrams),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle((meal == null ? "Agregar a " : "Editar ") + mealType.getLabel())
                .setView(fields)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    try {
                        String foodName = requiredName(name.getText().toString());
                        double cal = readNonNegative(calories, "Calorías");
                        double pro = readNonNegative(protein, "Proteínas");
                        double carb = readNonNegative(carbs, "Carbohidratos");
                        double fats = readNonNegative(fat, "Grasas");
                        if (meal == null) {
                            viewModel.addMeal(mealType.name(), foodName, cal, pro, carb, fats,
                                    selectedDate);
                        } else {
                            viewModel.updateMeal(meal.id, foodName, cal, pro, carb, fats);
                        }
                        dialog.dismiss();
                    } catch (IllegalArgumentException exception) {
                        Toast.makeText(this, exception.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                }));
        dialog.show();
    }

    private void showGoalsDialog() {
        if (goals == null) {
            return;
        }
        LinearLayout fields = createDialogFields();
        EditText calories = addField(fields, "Calorías", value(goals.calories),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText protein = addField(fields, "Proteínas (g)", value(goals.proteinGrams),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText carbs = addField(fields, "Carbohidratos (g)", value(goals.carbsGrams),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText fat = addField(fields, "Grasas (g)", value(goals.fatGrams),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Metas diarias")
                .setView(fields)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    try {
                        NutritionGoals updated = new NutritionGoals(
                                readPositive(calories, "Calorías"),
                                readPositive(protein, "Proteínas"),
                                readPositive(carbs, "Carbohidratos"),
                                readPositive(fat, "Grasas"));
                        viewModel.saveGoals(updated);
                        dialog.dismiss();
                    } catch (IllegalArgumentException | IllegalStateException exception) {
                        Toast.makeText(this, exception.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                }));
        dialog.show();
    }

    private LinearLayout createDialogFields() {
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(32, 8, 32, 0);
        return fields;
    }

    private EditText addField(LinearLayout fields, String hint, String initialValue, int inputType) {
        EditText editText = new EditText(this);
        editText.setHint(hint);
        editText.setText(initialValue);
        editText.setInputType(inputType);
        editText.setTextColor(ContextCompat.getColor(this, R.color.text_white));
        editText.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        fields.addView(editText);
        return editText;
    }

    private static String requiredName(String input) {
        String clean = input.trim();
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("Escribe el nombre del alimento.");
        }
        return clean;
    }

    private static double readNonNegative(EditText field, String label) {
        double value = parseNumber(field, label);
        if (value < 0) {
            throw new IllegalArgumentException(label + " no puede ser negativo.");
        }
        return value;
    }

    private static double readPositive(EditText field, String label) {
        double value = parseNumber(field, label);
        if (value <= 0) {
            throw new IllegalArgumentException(label + " debe ser mayor que cero.");
        }
        return value;
    }

    private static double parseNumber(EditText field, String label) {
        String raw = field.getText().toString().trim().replace(',', '.');
        try {
            double value = Double.parseDouble(raw);
            if (!Double.isFinite(value)) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Ingresa un valor válido para " + label + ".");
        }
    }

    private static String value(double value) {
        return String.format(Locale.US, "%.2f", value);
    }
}
