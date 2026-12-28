package com.gymcore.app.ui

import android.app.AlertDialog
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.gymcore.app.NutritionViewModel
import com.gymcore.app.R
import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.nutrition.WeeklyMealPlanCatalog
import com.gymcore.app.nutrition.WeeklyMealPlanStore
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.DialogInsetsHelper
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UiHelper
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class WeeklyMealPlanBottomSheet : BottomSheetDialogFragment() {

    private lateinit var nutritionViewModel: NutritionViewModel
    private var sourceSelectedDate = 0L
    private var targetApplyDate = 0L
    private var isEnglish = false
    private var showingTemplatesTab = false

    private var presetPlans: List<WeeklyMealPlanCatalog.WeeklyPlan> = emptyList()
    private var selectedPlanIndex = 0
    private var selectedDayIndex = 0
    private var currentDayMeals: List<MealLogEntity> = emptyList()

    private lateinit var btnWeeklyPickDate: MaterialButton
    private lateinit var btnTabPresetPlans: MaterialButton
    private lateinit var btnTabMyTemplates: MaterialButton
    private lateinit var layoutPresetsSection: View
    private lateinit var layoutTemplatesSection: View
    private lateinit var layoutPresetPlanPills: LinearLayout
    private lateinit var tvSelectedPlanDesc: TextView
    private lateinit var layoutPlanDayChips: LinearLayout
    private lateinit var tvDayTotalsSummary: TextView
    private lateinit var layoutPlanDayPreview: LinearLayout
    private lateinit var btnApplySingleDay: MaterialButton
    private lateinit var btnApplyFullWeek: MaterialButton
    private lateinit var btnSaveCurrentDayTemplate: MaterialButton
    private lateinit var layoutSavedTemplatesList: LinearLayout

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.bottom_sheet_weekly_meal_plan, container, false)

    override fun onStart() {
        super.onStart()
        val inner = view?.findViewById<View>(R.id.layoutWeeklyPlanInner)
        DialogInsetsHelper.configureBottomSheet(dialog, inner)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val context = requireContext()
        HapticFeedbackHelper.enableGlobalTouchHaptics(view)
        isEnglish = LocaleHelper.isEnglish(context)

        sourceSelectedDate = arguments?.getLong(ARG_SELECTED_DATE, System.currentTimeMillis())
            ?: System.currentTimeMillis()
        targetApplyDate = sourceSelectedDate

        nutritionViewModel = if (parentFragment != null) {
            ViewModelProvider(requireParentFragment())[NutritionViewModel::class.java]
        } else {
            ViewModelProvider(requireActivity())[NutritionViewModel::class.java]
        }

        presetPlans = WeeklyMealPlanCatalog.getPresetPlans()

        btnWeeklyPickDate = view.findViewById(R.id.btnWeeklyPickDate)
        btnTabPresetPlans = view.findViewById(R.id.btnTabPresetPlans)
        btnTabMyTemplates = view.findViewById(R.id.btnTabMyTemplates)
        layoutPresetsSection = view.findViewById(R.id.layoutPresetsSection)
        layoutTemplatesSection = view.findViewById(R.id.layoutTemplatesSection)
        layoutPresetPlanPills = view.findViewById(R.id.layoutPresetPlanPills)
        tvSelectedPlanDesc = view.findViewById(R.id.tvSelectedPlanDesc)
        layoutPlanDayChips = view.findViewById(R.id.layoutPlanDayChips)
        tvDayTotalsSummary = view.findViewById(R.id.tvDayTotalsSummary)
        layoutPlanDayPreview = view.findViewById(R.id.layoutPlanDayPreview)
        btnApplySingleDay = view.findViewById(R.id.btnApplySingleDay)
        btnApplyFullWeek = view.findViewById(R.id.btnApplyFullWeek)
        btnSaveCurrentDayTemplate = view.findViewById(R.id.btnSaveCurrentDayTemplate)
        layoutSavedTemplatesList = view.findViewById(R.id.layoutSavedTemplatesList)

        UiHelper.attachPressAnimation(
            btnWeeklyPickDate, btnTabPresetPlans, btnTabMyTemplates,
            btnApplySingleDay, btnApplyFullWeek, btnSaveCurrentDayTemplate
        )

        nutritionViewModel.meals.observe(viewLifecycleOwner) { meals ->
            currentDayMeals = meals ?: emptyList()
        }

        btnWeeklyPickDate.setOnClickListener {
            DateTimeFormatHelper.showDatePicker(
                context, targetApplyDate, com.gymcore.app.ui.components.DatePickerAccent.NUTRITION
            ) { picked ->
                targetApplyDate = picked
                renderTargetDateButton()
                renderPresets()
                renderSavedTemplates()
            }
        }

        btnTabPresetPlans.setOnClickListener {
            showingTemplatesTab = false
            updateTabVisibility()
        }
        btnTabMyTemplates.setOnClickListener {
            showingTemplatesTab = true
            updateTabVisibility()
            renderSavedTemplates()
        }

        btnApplySingleDay.setOnClickListener { applySelectedPresetDay() }
        btnApplyFullWeek.setOnClickListener { applySelectedPresetFullWeek() }
        btnSaveCurrentDayTemplate.setOnClickListener { promptSaveCurrentDayAsTemplate() }

        renderTargetDateButton()
        updateTabVisibility()
        renderPresets()
        renderSavedTemplates()
    }

    private fun renderTargetDateButton() {
        if (!isAdded) return
        val dateText = DateTimeFormatHelper.formatDateOnly(targetApplyDate)
        btnWeeklyPickDate.text = dateText
        btnApplySingleDay.text = getString(R.string.weekly_plan_apply_day_to_date, dateText)
        btnApplyFullWeek.text = getString(R.string.weekly_plan_apply_week_from_date, dateText)
        btnSaveCurrentDayTemplate.text = getString(
            R.string.weekly_plan_save_day_template_btn,
            DateTimeFormatHelper.formatDateOnly(sourceSelectedDate)
        )
    }

    private fun updateTabVisibility() {
        layoutPresetsSection.visibility = if (showingTemplatesTab) View.GONE else View.VISIBLE
        layoutTemplatesSection.visibility = if (showingTemplatesTab) View.VISIBLE else View.GONE
        stylePill(btnTabPresetPlans, !showingTemplatesTab)
        stylePill(btnTabMyTemplates, showingTemplatesTab)
    }

    private fun renderPresets() {
        if (!isAdded || presetPlans.isEmpty()) return
        val context = requireContext()
        layoutPresetPlanPills.removeAllViews()

        for (i in presetPlans.indices) {
            val plan = presetPlans[i]
            val pill = createChipButton(plan.getLocalizedName(isEnglish), i == selectedPlanIndex)
            pill.setOnClickListener {
                selectedPlanIndex = i
                selectedDayIndex = 0
                renderPresets()
            }
            layoutPresetPlanPills.addView(pill)
        }

        val currentPlan = presetPlans[selectedPlanIndex]
        tvSelectedPlanDesc.text = currentPlan.getLocalizedDesc(isEnglish)

        layoutPlanDayChips.removeAllViews()
        for (i in currentPlan.days.indices) {
            val day = currentPlan.days[i]
            val dayChip = createChipButton(
                if (isEnglish) day.labelEn else day.labelEs,
                i == selectedDayIndex
            )
            dayChip.setOnClickListener {
                selectedDayIndex = i
                renderPresets()
            }
            layoutPlanDayChips.addView(dayChip)
        }

        val activeDay = currentPlan.days[selectedDayIndex]
        tvDayTotalsSummary.text = getString(
            R.string.nutrition_meal_details,
            activeDay.totalCalories(), activeDay.totalProtein(),
            activeDay.totalCarbs(), activeDay.totalFat()
        )

        layoutPlanDayPreview.removeAllViews()
        for (meal in activeDay.meals) {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(6))
                }
            }

            val timeStr = String.format(Locale.US, "%02d:%02d", meal.hourOfDay, meal.minute)
            val tvTitle = TextView(context).apply {
                text = "$timeStr · ${meal.getLocalizedName(isEnglish)}"
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
            }

            val tvMacros = TextView(context).apply {
                text = getString(
                    R.string.nutrition_meal_details,
                    meal.calories, meal.proteinGrams, meal.carbsGrams, meal.fatGrams
                )
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                textSize = 11.5f
            }

            card.addView(tvTitle)
            card.addView(tvMacros)
            layoutPlanDayPreview.addView(card)
        }
    }

    private fun applySelectedPresetDay() {
        val plan = presetPlans[selectedPlanIndex]
        val day = plan.days[selectedDayIndex]
        val toInsert = WeeklyMealPlanCatalog.buildEntitiesForDay(day.meals, targetApplyDate, isEnglish)
        nutritionViewModel.addMealsBatch(toInsert) {
            if (!isAdded) return@addMealsBatch
            nutritionViewModel.setSelectedDate(targetApplyDate)
            HapticFeedbackHelper.setCompleted(requireContext())
            UiHelper.vibrateSuccess(requireContext())
            UiHelper.showToast(
                requireContext(),
                getString(
                    R.string.weekly_plan_applied_day_toast,
                    toInsert.size,
                    DateTimeFormatHelper.formatDateOnly(targetApplyDate)
                )
            )
            dismiss()
        }
    }

    private fun applySelectedPresetFullWeek() {
        val context = requireContext()
        val plan = presetPlans[selectedPlanIndex]
        val startLabel = DateTimeFormatHelper.formatDateOnly(targetApplyDate)
        AlertDialog.Builder(context)
            .setTitle(R.string.weekly_plan_confirm_week_title)
            .setMessage(
                getString(
                    R.string.weekly_plan_confirm_week_message,
                    plan.getLocalizedName(isEnglish),
                    startLabel
                )
            )
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.weekly_plan_apply_confirm) { _, _ ->
                val weekMeals = WeeklyMealPlanCatalog.buildEntitiesForWeek(
                    plan, targetApplyDate, isEnglish
                )
                nutritionViewModel.addMealsBatch(weekMeals) {
                    if (!isAdded) return@addMealsBatch
                    nutritionViewModel.setSelectedDate(targetApplyDate)
                    HapticFeedbackHelper.setCompleted(requireContext())
                    UiHelper.vibrateSuccess(requireContext())
                    UiHelper.showToast(
                        requireContext(),
                        getString(R.string.weekly_plan_applied_week_toast, weekMeals.size, startLabel)
                    )
                    dismiss()
                }
            }
            .show()
    }

    private fun promptSaveCurrentDayAsTemplate() {
        val context = requireContext()
        if (currentDayMeals.isEmpty()) {
            UiHelper.showToast(context, getString(R.string.weekly_plan_no_meals_to_save))
            return
        }
        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            context, R.style.ThemeOverlay_GymCore_NutritionInputs
        )
        val input = EditText(themedCtx).apply {
            setHint(R.string.weekly_plan_template_name_hint)
            isSingleLine = true
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_muted))
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            UiHelper.applyModuleEditTextTint(this, R.color.accent_nutrition, R.drawable.cursor_nutrition)
        }

        val container = LinearLayout(context).apply {
            setPadding(dp(20), dp(10), dp(20), dp(4))
            addView(
                input,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.weekly_plan_save_template_title)
            .setView(container)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = input.text.toString().trim()
                if (name.isEmpty()) {
                    input.error = getString(R.string.error_enter_name)
                    return@setOnClickListener
                }
                val template = WeeklyMealPlanStore.fromMealLogs(name, currentDayMeals)
                WeeklyMealPlanStore.saveTemplate(context, template)
                UiHelper.vibrateSuccess(context)
                UiHelper.showToast(context, getString(R.string.weekly_plan_template_saved_toast, name))
                renderSavedTemplates()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun renderSavedTemplates() {
        if (!isAdded || !::layoutSavedTemplatesList.isInitialized) return
        val context = requireContext()
        layoutSavedTemplatesList.removeAllViews()

        val templates = WeeklyMealPlanStore.loadTemplates(context)
        if (templates.isEmpty()) {
            val empty = TextView(context).apply {
                setText(R.string.weekly_plan_templates_empty)
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(context, R.color.text_muted))
                textSize = 13f
                setPadding(dp(12), dp(20), dp(12), dp(20))
            }
            layoutSavedTemplatesList.addView(empty)
            return
        }

        val dateLabel = DateTimeFormatHelper.formatDateOnly(targetApplyDate)
        for (tpl in templates) {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(8))
                }
            }

            val tvName = TextView(context).apply {
                text = tpl.name
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
            }

            val tvSub = TextView(context).apply {
                text = getString(
                    R.string.weekly_plan_template_meta,
                    tpl.meals.size,
                    tpl.totalCalories().roundToLong(),
                    tpl.totalProtein()
                )
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                textSize = 12f
                setPadding(0, dp(2), 0, dp(8))
            }

            val actions = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            val btnApply = MaterialButton(context).apply {
                isAllCaps = false
                text = getString(R.string.weekly_plan_apply_template_to_date, dateLabel)
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
                insetTop = 0
                insetBottom = 0
                cornerRadius = dp(10)
                backgroundTintList = ContextCompat.getColorStateList(context, R.color.accent_nutrition)
                setTextColor(ContextCompat.getColor(context, R.color.on_accent_nutrition))
                layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                    setMargins(0, 0, dp(8), 0)
                }
                setOnClickListener {
                    val items = WeeklyMealPlanStore.toMealEntities(tpl, targetApplyDate)
                    nutritionViewModel.addMealsBatch(items) {
                        if (!isAdded) return@addMealsBatch
                        nutritionViewModel.setSelectedDate(targetApplyDate)
                        HapticFeedbackHelper.setCompleted(requireContext())
                        UiHelper.vibrateSuccess(requireContext())
                        UiHelper.showToast(
                            requireContext(),
                            getString(R.string.weekly_plan_applied_day_toast, items.size, dateLabel)
                        )
                        dismiss()
                    }
                }
            }

            val btnDelete = MaterialButton(context).apply {
                isAllCaps = false
                setText(R.string.common_delete)
                textSize = 12f
                insetTop = 0
                insetBottom = 0
                minWidth = 0
                setPadding(dp(12), 0, dp(12), 0)
                cornerRadius = dp(10)
                backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
                setTextColor(ContextCompat.getColor(context, R.color.negative_drop))
                setStrokeColorResource(R.color.btn_secondary_stroke)
                strokeWidth = dp(1)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(36)
                )
                setOnClickListener {
                    WeeklyMealPlanStore.deleteTemplate(context, tpl.id)
                    renderSavedTemplates()
                }
            }

            UiHelper.attachPressAnimation(btnApply, btnDelete)
            actions.addView(btnApply)
            actions.addView(btnDelete)

            card.addView(tvName)
            card.addView(tvSub)
            card.addView(actions)
            layoutSavedTemplatesList.addView(card)
        }
    }

    private fun createChipButton(label: String, active: Boolean): MaterialButton {
        val context = requireContext()
        return MaterialButton(context).apply {
            isAllCaps = false
            text = label
            textSize = 12f
            isSingleLine = true
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            setPadding(dp(12), 0, dp(12), 0)
            cornerRadius = dp(10)
            stylePill(this, active)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(34)
            ).apply {
                setMargins(0, 0, dp(6), 0)
            }
            UiHelper.attachPressAnimation(this)
        }
    }

    private fun stylePill(btn: MaterialButton, active: Boolean) {
        val context = requireContext()
        if (active) {
            btn.setTypeface(btn.typeface, Typeface.BOLD)
            btn.backgroundTintList = ContextCompat.getColorStateList(context, R.color.accent_nutrition)
            btn.setTextColor(ContextCompat.getColor(context, R.color.on_accent_nutrition))
            btn.strokeWidth = 0
        } else {
            btn.setTypeface(Typeface.DEFAULT, Typeface.NORMAL)
            btn.backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
            btn.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text))
            btn.setStrokeColorResource(R.color.btn_secondary_stroke)
            btn.strokeWidth = dp(1)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val ARG_SELECTED_DATE = "arg_selected_date"

        @JvmStatic
        fun newInstance(selectedDateEpochMillis: Long): WeeklyMealPlanBottomSheet =
            WeeklyMealPlanBottomSheet().apply {
                arguments = Bundle().apply {
                    putLong(ARG_SELECTED_DATE, selectedDateEpochMillis)
                }
            }
    }
}
