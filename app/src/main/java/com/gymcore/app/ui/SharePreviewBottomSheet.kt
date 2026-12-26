package com.gymcore.app.ui

import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.gymcore.app.MainActivity
import com.gymcore.app.R
import com.gymcore.app.data.local.MealType
import com.gymcore.app.data.local.SetType
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.share.ShareLinkCodec
import com.gymcore.app.ui.view.MacroRingView
import com.gymcore.app.utils.DialogInsetsHelper
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import java.util.Locale
import kotlin.math.roundToInt

class SharePreviewBottomSheet : BottomSheetDialogFragment() {

    private lateinit var payload: ShareLinkCodec.SharePayload

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.bottom_sheet_share_preview, container, false)

    override fun onStart() {
        super.onStart()
        val inner = view?.findViewById<View>(R.id.layoutSharePreviewInner)
        DialogInsetsHelper.configureBottomSheet(dialog, inner)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val context = requireContext()
        HapticFeedbackHelper.enableGlobalTouchHaptics(view)

        val raw = arguments?.getString(ARG_RAW_LINK)
        try {
            payload = ShareLinkCodec.decodeFromTextOrUrl(raw)
        } catch (_: IllegalArgumentException) {
            UiHelper.showToast(context, getString(R.string.share_import_invalid_link))
            dismiss()
            return
        }

        val tvBadge = view.findViewById<TextView>(R.id.tvPreviewBadge)
        val tvTitle = view.findViewById<TextView>(R.id.tvPreviewTitle)
        val tvSubtitle = view.findViewById<TextView>(R.id.tvPreviewSubtitle)
        val cardMacroRing = view.findViewById<View>(R.id.cardPreviewMacroRing)
        val macroRing = view.findViewById<MacroRingView>(R.id.macroRingPreview)
        val tvProteinLegend = view.findViewById<TextView>(R.id.tvPreviewProteinLegend)
        val tvCarbsLegend = view.findViewById<TextView>(R.id.tvPreviewCarbsLegend)
        val tvFatLegend = view.findViewById<TextView>(R.id.tvPreviewFatLegend)
        val layoutContent = view.findViewById<LinearLayout>(R.id.layoutPreviewContent)
        val btnClose = view.findViewById<Button>(R.id.btnPreviewClose)
        val btnSave = view.findViewById<Button>(R.id.btnPreviewSaveAccount)

        UiHelper.attachPressAnimation(btnClose, btnSave)
        btnClose.setOnClickListener { dismiss() }

        val preferredUnit = UnitConverter.getPreferredUnit(context)
        val unitSuffix = if (UnitConverter.UNIT_KG == preferredUnit) "kg" else "lb"

        when (payload.type) {
            ShareLinkCodec.PayloadType.ROUTINE -> {
                tvBadge.setText(R.string.share_preview_badge_routine)
                tvBadge.setTextColor(ContextCompat.getColor(context, R.color.accent_workout))
                tvTitle.text = payload.title
                tvSubtitle.text = getString(R.string.share_preview_routine_sub, payload.exercises.size)
                renderRoutinePreview(layoutContent)
                btnSave.visibility = View.VISIBLE
                btnSave.setText(R.string.share_preview_save_cta)
                btnSave.setOnClickListener { saveSharedRoutine() }
            }

            ShareLinkCodec.PayloadType.NUTRITION -> {
                tvBadge.setText(R.string.share_preview_badge_nutrition)
                tvBadge.setTextColor(ContextCompat.getColor(context, R.color.accent_nutrition))
                tvTitle.setText(R.string.share_preview_nutrition_title)
                tvSubtitle.text = if (payload.dateLabel.isEmpty()) {
                    getString(R.string.share_preview_nutrition_meals_count, payload.meals.size)
                } else {
                    "${payload.dateLabel} · ${getString(R.string.share_preview_nutrition_meals_count, payload.meals.size)}"
                }

                cardMacroRing.visibility = View.VISIBLE
                macroRing.setMacros(
                    payload.totalProtein,
                    payload.totalCarbs,
                    payload.totalFat,
                    payload.totalCalories,
                    true
                )
                val pct = MacroRingView.computePercentages(
                    payload.totalProtein, payload.totalCarbs, payload.totalFat
                )
                tvProteinLegend.text = getString(
                    R.string.macro_ring_legend_format,
                    getString(R.string.nutrition_protein),
                    pct.proteinPercent,
                    String.format(Locale.US, "%.1f", payload.totalProtein)
                )
                tvCarbsLegend.text = getString(
                    R.string.macro_ring_legend_format,
                    getString(R.string.nutrition_carbs),
                    pct.carbsPercent,
                    String.format(Locale.US, "%.1f", payload.totalCarbs)
                )
                tvFatLegend.text = getString(
                    R.string.macro_ring_legend_format,
                    getString(R.string.nutrition_fat),
                    pct.fatPercent,
                    String.format(Locale.US, "%.1f", payload.totalFat)
                )

                renderNutritionPreview(layoutContent)
                btnSave.visibility = if (payload.meals.isEmpty()) View.GONE else View.VISIBLE
                btnSave.setText(R.string.share_preview_save_cta)
                btnSave.setOnClickListener { saveSharedMeals() }
            }

            ShareLinkCodec.PayloadType.PR -> {
                tvBadge.setText(R.string.share_preview_badge_pr)
                tvBadge.setTextColor(ContextCompat.getColor(context, R.color.accent_pro))
                tvTitle.text = "🏆 ${payload.title}"
                val displayW = UnitConverter.fromStorageKg(payload.weightKg, preferredUnit)
                val display1RM = UnitConverter.fromStorageKg(payload.estimated1RMKg, preferredUnit)
                tvSubtitle.text = payload.dateLabel.ifEmpty {
                    getString(R.string.share_preview_pr_sub)
                }

                addPreviewLine(
                    layoutContent,
                    String.format(Locale.US, "%.1f %s × %d reps", displayW, unitSuffix, payload.reps),
                    getString(R.string.share_preview_pr_1rm, display1RM, unitSuffix),
                    R.color.accent_pro
                )

                btnSave.visibility = View.VISIBLE
                btnSave.setText(R.string.share_preview_save_as_routine)
                btnSave.setOnClickListener { savePrAsQuickRoutine() }
            }

            ShareLinkCodec.PayloadType.ANALYTICS -> {
                tvBadge.setText(R.string.share_preview_badge_analytics)
                tvBadge.setTextColor(ContextCompat.getColor(context, R.color.accent_analytics))
                tvTitle.text = getString(R.string.share_preview_analytics_title, payload.periodLabel)
                val displayVol = UnitConverter.fromStorageKg(payload.totalVolumeKg, preferredUnit)
                tvSubtitle.text = getString(
                    R.string.share_preview_analytics_sub,
                    payload.sessionsCompleted,
                    displayVol,
                    unitSuffix
                )

                if (payload.analyticsExercises.isEmpty()) {
                    addPreviewLine(
                        layoutContent,
                        getString(R.string.analytics_empty_exercises),
                        "",
                        R.color.text_muted
                    )
                } else {
                    for (ex in payload.analyticsExercises) {
                        val maxW = UnitConverter.fromStorageKg(ex.maxWeightKg, preferredUnit)
                        val est1RM = UnitConverter.fromStorageKg(ex.estimated1RMKg, preferredUnit)
                        addPreviewLine(
                            layoutContent,
                            "• ${ex.exerciseName}",
                            String.format(
                                Locale.US,
                                "%.1f %s · 1RM %.1f %s",
                                maxW, unitSuffix, est1RM, unitSuffix
                            ),
                            R.color.text_primary
                        )
                    }
                }
                btnSave.visibility = View.GONE
            }

            ShareLinkCodec.PayloadType.SESSION -> {
                tvBadge.setText(R.string.share_preview_badge_session)
                tvBadge.setTextColor(ContextCompat.getColor(context, R.color.accent_workout))
                tvTitle.text = payload.title
                val totalSets = payload.sessionExercises.sumOf { it.sets.size }
                val durText = if (payload.durationSeconds > 0L) {
                    UnitConverter.formatDuration(payload.durationSeconds)
                } else {
                    ""
                }
                val countSummary = getString(
                    R.string.share_session_subtitle_format,
                    payload.dateLabel.ifEmpty { durText },
                    payload.sessionExercises.size,
                    totalSets
                )
                tvSubtitle.text = if (payload.dateLabel.isNotEmpty() && durText.isNotEmpty()) {
                    "$countSummary · $durText"
                } else {
                    countSummary
                }
                renderExecutedSessionPreview(layoutContent, preferredUnit, unitSuffix)
                btnSave.visibility = if (payload.sessionExercises.isEmpty()) View.GONE else View.VISIBLE
                btnSave.setText(R.string.share_preview_save_as_routine)
                btnSave.setOnClickListener { saveSharedSessionAsRoutine() }
            }
        }
    }

    private fun renderExecutedSessionPreview(
        container: LinearLayout,
        preferredUnit: String,
        unitSuffix: String
    ) {
        if (payload.sessionExercises.isEmpty()) {
            addPreviewLine(
                container,
                getString(R.string.workout_no_exercises_configured),
                "",
                R.color.text_muted
            )
            return
        }
        for (i in payload.sessionExercises.indices) {
            val ex = payload.sessionExercises[i]
            val setsSummary = ex.sets.joinToString("\n") { s ->
                val setType = SetType.fromValue(s.setType)
                val dispW = UnitConverter.fromStorageKg(s.weightKg, preferredUnit)
                val prBadge = if (s.isPr) " · PR" else ""
                String.format(
                    Locale.US,
                    "%d. %s · %.1f %s × %d%s",
                    s.setNumber,
                    getString(setType.labelRes),
                    dispW,
                    unitSuffix,
                    s.reps,
                    prBadge
                )
            }
            addPreviewLine(
                container,
                "${i + 1}. ${ex.name}",
                setsSummary,
                R.color.text_primary
            )
        }
    }

    private fun renderRoutinePreview(container: LinearLayout) {
        if (payload.exercises.isEmpty()) {
            addPreviewLine(
                container,
                getString(R.string.workout_no_exercises_configured),
                "",
                R.color.text_muted
            )
            return
        }
        for (i in payload.exercises.indices) {
            val ex = payload.exercises[i]
            addPreviewLine(
                container,
                "${i + 1}. ${ex.name}",
                "${ex.suggestedSets} × ${ex.targetReps} · " +
                    WorkoutTimerController.formatRestSecondsMmSs(ex.restSeconds),
                R.color.text_primary
            )
        }
    }

    private fun renderNutritionPreview(container: LinearLayout) {
        if (payload.meals.isEmpty()) {
            addPreviewLine(container, getString(R.string.nutrition_no_meals), "", R.color.text_muted)
            return
        }
        for (meal in payload.meals) {
            addPreviewLine(
                container,
                "• ${meal.foodName}",
                getString(
                    R.string.nutrition_meal_details,
                    meal.calories, meal.proteinGrams, meal.carbsGrams, meal.fatGrams
                ),
                R.color.text_primary
            )
        }
    }

    private fun addPreviewLine(
        container: LinearLayout,
        primary: String,
        secondary: String?,
        colorRes: Int
    ) {
        val context = requireContext()
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(6))
        }

        val tvPrimary = TextView(context).apply {
            text = primary
            setTextColor(ContextCompat.getColor(context, colorRes))
            textSize = 13.5f
            setTypeface(typeface, Typeface.BOLD)
        }
        row.addView(tvPrimary)

        if (!secondary.isNullOrEmpty()) {
            val tvSecondary = TextView(context).apply {
                text = secondary
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                textSize = 12f
            }
            row.addView(tvSecondary)
        }
        container.addView(row)
    }

    private fun saveSharedRoutine() {
        val context = requireContext()
        try {
            val repository = GymRepository(requireActivity().application)
            val configs = payload.exercises
                .filter { it.name.isNotEmpty() }
                .map { RoutineExerciseConfig(it.name, it.suggestedSets, it.targetReps, it.restSeconds) }
            repository.createRoutineWithConfigs(payload.title, payload.notes, configs, "", 0L) {
                if (!isAdded) return@createRoutineWithConfigs
                HapticFeedbackHelper.setCompleted(requireContext())
                UiHelper.vibrateSuccess(requireContext())
                UiHelper.showToast(
                    requireContext(),
                    getString(R.string.share_import_routine_saved, payload.title)
                )
                (activity as? MainActivity)?.navigateToTab(0)
                dismiss()
            }
        } catch (_: Exception) {
            UiHelper.showToast(context, getString(R.string.share_import_error_save))
        }
    }

    private fun saveSharedMeals() {
        val context = requireContext()
        try {
            val repository = GymRepository(requireActivity().application)
            val today = System.currentTimeMillis()
            for (meal in payload.meals) {
                val safeMealType = normalizeMealType(meal.mealType)
                repository.addMeal(
                    safeMealType, meal.foodName,
                    meal.calories, meal.proteinGrams, meal.carbsGrams, meal.fatGrams, today
                )
            }
            HapticFeedbackHelper.setCompleted(context)
            UiHelper.vibrateSuccess(context)
            UiHelper.showToast(
                context,
                getString(R.string.share_import_meals_saved, payload.meals.size)
            )
            (activity as? MainActivity)?.navigateToTab(1)
            dismiss()
        } catch (_: Exception) {
            UiHelper.showToast(context, getString(R.string.share_import_error_save))
        }
    }

    private fun saveSharedSessionAsRoutine() {
        val context = requireContext()
        try {
            val repository = GymRepository(requireActivity().application)
            val configs = payload.toRoutineExerciseConfigs()
            repository.createRoutineWithConfigs(payload.title, "", configs, payload.category, 0L) {
                if (!isAdded) return@createRoutineWithConfigs
                HapticFeedbackHelper.setCompleted(requireContext())
                UiHelper.vibrateSuccess(requireContext())
                UiHelper.showToast(
                    requireContext(),
                    getString(R.string.share_import_routine_saved, payload.title)
                )
                (activity as? MainActivity)?.navigateToTab(0)
                dismiss()
            }
        } catch (_: Exception) {
            UiHelper.showToast(context, getString(R.string.share_import_error_save))
        }
    }

    private fun savePrAsQuickRoutine() {
        val context = requireContext()
        try {
            val repository = GymRepository(requireActivity().application)
            val routineName = getString(R.string.share_pr_routine_prefix, payload.title)
            repository.createRoutine(routineName, "", listOf(payload.title)) {
                if (!isAdded) return@createRoutine
                HapticFeedbackHelper.setCompleted(requireContext())
                UiHelper.vibrateSuccess(requireContext())
                UiHelper.showToast(
                    requireContext(),
                    getString(R.string.share_import_routine_saved, routineName)
                )
                (activity as? MainActivity)?.navigateToTab(0)
                dismiss()
            }
        } catch (_: Exception) {
            UiHelper.showToast(context, getString(R.string.share_import_error_save))
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val ARG_RAW_LINK = "arg_raw_link"

        @JvmStatic
        fun newInstance(rawLinkOrToken: String): SharePreviewBottomSheet =
            SharePreviewBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_RAW_LINK, rawLinkOrToken)
                }
            }

        private fun normalizeMealType(raw: String): String = try {
            MealType.valueOf(raw.uppercase(Locale.US)).name
        } catch (_: Exception) {
            MealType.COMIDA.name
        }
    }
}
