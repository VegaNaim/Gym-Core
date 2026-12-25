package com.gymcore.app

import android.app.AlertDialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import com.gymcore.app.data.local.RoutineCategory
import com.gymcore.app.models.PresetRoutine
import com.gymcore.app.models.RoutineExerciseConfig
import com.gymcore.app.ui.ExerciseGuideBottomSheet
import com.gymcore.app.ui.workout.ExploreCategoryChipUi
import com.gymcore.app.ui.workout.ExploreRoutinesActions
import com.gymcore.app.ui.workout.ExploreRoutinesComposeHost
import com.gymcore.app.ui.workout.ExploreRoutinesUiState
import com.gymcore.app.ui.workout.PresetExercisePreviewUi
import com.gymcore.app.ui.workout.PresetRoutineUi
import com.gymcore.app.util.PresetRoutineLoader
import com.gymcore.app.utils.DialogInsetsHelper
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UiHelper
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class ExploreRoutinesActivity : AppCompatActivity() {

    private lateinit var viewModel: MainViewModel
    private val uiStateLiveData = MutableLiveData(ExploreRoutinesUiState())
    private var catalog: PresetRoutine.Catalog? = null
    private val routinesById = HashMap<String, PresetRoutine>()
    private var selectedCategoryId = CATEGORY_ALL
    private val clonedIds = HashSet<String>()
    private var isEnglish = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        isEnglish = LocaleHelper.isEnglish(this)
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]

        setContentView(
            ExploreRoutinesComposeHost.createComposeView(
                this,
                uiStateLiveData,
                buildActions()
            )
        )

        try {
            val loaded = PresetRoutineLoader.loadFromAssets(this)
            catalog = loaded
            routinesById.clear()
            loaded?.routines?.forEach { r ->
                r.id?.let { routinesById[it] = r }
            }
            publishUiState()
        } catch (_: Exception) {
            UiHelper.showToast(this, getString(R.string.explore_load_error))
        }
    }

    private fun buildActions(): ExploreRoutinesActions = object : ExploreRoutinesActions {
        override fun onBack() {
            UiHelper.vibrateClick(this@ExploreRoutinesActivity)
            finish()
        }

        override fun onSelectCategory(categoryId: String) {
            if (selectedCategoryId != categoryId) {
                UiHelper.vibrateClick(this@ExploreRoutinesActivity)
                selectedCategoryId = categoryId
                publishUiState()
            }
        }

        override fun onPreviewRoutine(routineId: String) {
            val routine = routinesById[routineId] ?: return
            UiHelper.vibrateClick(this@ExploreRoutinesActivity)
            showRoutinePreviewDialog(routine)
        }

        override fun onImportRoutine(routineId: String) {
            val routine = routinesById[routineId] ?: return
            clonePresetRoutine(routine)
        }
    }

    private fun publishUiState() {
        val currentCatalog = catalog ?: return
        val categoryChips = mutableListOf(
            ExploreCategoryChipUi(
                CATEGORY_ALL,
                getString(R.string.explore_category_all),
                CATEGORY_ALL == selectedCategoryId
            )
        )
        for (category in currentCatalog.categories) {
            val catId = category.id ?: ""
            categoryChips.add(
                ExploreCategoryChipUi(
                    catId,
                    category.getLocalizedName(isEnglish) ?: "",
                    catId == selectedCategoryId
                )
            )
        }

        val filtered = mutableListOf<PresetRoutineUi>()
        for (routine in currentCatalog.routines) {
            if (CATEGORY_ALL == selectedCategoryId || selectedCategoryId == routine.categoryId) {
                val previewLimit = min(3, routine.exercises.size)
                val previews = ArrayList<PresetExercisePreviewUi>(previewLimit)
                for (i in 0 until previewLimit) {
                    val ex = routine.exercises[i]
                    previews.add(
                        PresetExercisePreviewUi(
                            ex.getLocalizedName(isEnglish) ?: "",
                            ex.sets ?: ""
                        )
                    )
                }
                val extraCount = max(0, routine.exercises.size - previewLimit)
                val routineId = routine.id ?: ""
                filtered.add(
                    PresetRoutineUi(
                        routineId,
                        routine.getLocalizedName(isEnglish) ?: "",
                        routine.getLocalizedCategory(isEnglish) ?: "",
                        getLocalizedLevel(routine.level),
                        getString(R.string.explore_days_per_week, routine.daysPerWeek),
                        routine.getLocalizedDescription(isEnglish) ?: "",
                        previews,
                        extraCount,
                        clonedIds.contains(routineId)
                    )
                )
            }
        }

        uiStateLiveData.value = ExploreRoutinesUiState(
            getString(R.string.explore_subtitle, filtered.size),
            categoryChips,
            filtered
        )
    }

    @Suppress("DEPRECATION")
    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                OVERRIDE_TRANSITION_CLOSE,
                R.anim.slide_in_left,
                R.anim.slide_out_right
            )
        } else {
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
        }
    }

    private fun showRoutinePreviewDialog(routine: PresetRoutine) {
        val scrollView = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        scrollView.addView(content)

        val tvMeta = TextView(this).apply {
            text = "${routine.getLocalizedCategory(isEnglish)}  •  ${getLocalizedLevel(routine.level)}  •  " +
                "${getString(R.string.explore_days_per_week, routine.daysPerWeek)}  •  " +
                getString(R.string.explore_exercises_count, routine.exercises.size)
            setTextColor(ContextCompat.getColor(this@ExploreRoutinesActivity, R.color.text_muted))
            textSize = 12f
            setPadding(0, 0, 0, dp(8))
        }
        content.addView(tvMeta)

        val tvDesc = TextView(this).apply {
            text = routine.getLocalizedDescription(isEnglish)
            setTextColor(ContextCompat.getColor(this@ExploreRoutinesActivity, R.color.text_secondary))
            textSize = 13.5f
            setPadding(0, 0, 0, dp(14))
        }
        content.addView(tvDesc)

        // Lista agrupada limpia estilo Apple: un solo bloque sutil con divisores finos 0.5dp
        val blockBg = GradientDrawable().apply {
            setColor(ContextCompat.getColor(this@ExploreRoutinesActivity, R.color.surface_elevated))
            cornerRadius = dp(16).toFloat()
        }
        val groupedBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = blockBg
            clipToOutline = true
        }

        val dividerColor = (ContextCompat.getColor(this, R.color.text_primary) and 0x00FFFFFF) or 0x1F000000
        val hairlinePx = max(1, (0.5f * resources.displayMetrics.density).roundToInt())

        for (i in routine.exercises.indices) {
            val ex = routine.exercises[i]
            val exerciseTitle = ex.getLocalizedName(isEnglish)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(12), dp(12), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            }

            val tvExName = TextView(this).apply {
                text = "${i + 1}. $exerciseTitle"
                setTextColor(ContextCompat.getColor(this@ExploreRoutinesActivity, R.color.text_primary))
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
            }

            val tvExMeta = TextView(this).apply {
                text = "${ex.sets}  •  ${getString(R.string.explore_rest_seconds, ex.restSeconds)}"
                setTextColor(ContextCompat.getColor(this@ExploreRoutinesActivity, R.color.text_secondary))
                textSize = 12f
                setPadding(0, dp(2), 0, 0)
            }

            textCol.addView(tvExName)
            textCol.addView(tvExMeta)

            val ivInfo = ImageView(this).apply {
                setImageResource(R.drawable.ic_info)
                contentDescription = getString(R.string.cd_exercise_guide)
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                    setMargins(dp(8), 0, dp(2), 0)
                }
            }

            row.addView(textCol)
            row.addView(ivInfo)
            UiHelper.attachPressAnimation(row)
            row.setOnClickListener {
                UiHelper.vibrateClick(this)
                ExerciseGuideBottomSheet.newInstance(exerciseTitle)
                    .show(supportFragmentManager, "exercise_guide")
            }
            groupedBlock.addView(row)

            if (i < routine.exercises.size - 1) {
                val divider = View(this).apply {
                    setBackgroundColor(dividerColor)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        hairlinePx
                    ).apply {
                        setMargins(dp(14), 0, 0, 0)
                    }
                }
                groupedBlock.addView(divider)
            }
        }
        content.addView(groupedBlock)

        val previewDialog = AlertDialog.Builder(this)
            .setTitle(routine.getLocalizedName(isEnglish))
            .setView(scrollView)
            .setNegativeButton(R.string.common_close) { _, _ -> UiHelper.vibrateClick(this) }
            .setPositiveButton(R.string.explore_save_button) { _, _ -> clonePresetRoutine(routine) }
            .create()
        previewDialog.show()
        previewDialog.window?.setDimAmount(0.72f)
        DialogInsetsHelper.configureCenteredAlertDialog(previewDialog)
    }

    private fun clonePresetRoutine(routine: PresetRoutine) {
        HapticFeedbackHelper.setCompleted(this)
        UiHelper.vibrateSuccess(this)

        val localizedName = routine.getLocalizedName(isEnglish) ?: ""
        val notes = "${routine.getLocalizedCategory(isEnglish)} • ${getLocalizedLevel(routine.level)} • " +
            getString(R.string.explore_days_per_week, routine.daysPerWeek)
        val configs = routine.exercises.map { pe -> parsePresetExerciseConfig(pe, isEnglish) }
        var mappedCategory = RoutineCategory.fromRaw(routine.categoryId)
        if (mappedCategory == RoutineCategory.NONE) {
            mappedCategory = RoutineCategory.fromRaw(routine.getLocalizedCategory(isEnglish))
        }

        viewModel.createRoutineWithConfigs(
            localizedName,
            notes,
            configs,
            mappedCategory.storageValue,
            System.currentTimeMillis()
        ) { id ->
            if (isFinishing) return@createRoutineWithConfigs
            if (id != null && id > 0L) {
                routine.id?.let { clonedIds.add(it) }
                publishUiState()
                UiHelper.showToast(this, getString(R.string.explore_saved_toast, localizedName))
            }
        }
    }

    private fun getLocalizedLevel(levelKey: String?): String = when {
        "beginner".equals(levelKey, ignoreCase = true) -> getString(R.string.explore_level_beginner)
        "advanced".equals(levelKey, ignoreCase = true) -> getString(R.string.explore_level_advanced)
        else -> getString(R.string.explore_level_intermediate)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val CATEGORY_ALL = "all"

        private fun parsePresetExerciseConfig(
            pe: PresetRoutine.PresetExercise,
            english: Boolean
        ): RoutineExerciseConfig {
            val name = pe.getLocalizedName(english) ?: ""
            var sets = RoutineExerciseConfig.DEFAULT_TARGET_SETS
            var reps = RoutineExerciseConfig.DEFAULT_TARGET_REPS
            val rawSets = pe.sets?.trim()
            if (!rawSets.isNullOrEmpty()) {
                val raw = rawSets.replace("×", "x")
                val xIdx = raw.lowercase(Locale.US).indexOf('x')
                if (xIdx > 0) {
                    raw.substring(0, xIdx).trim().toIntOrNull()?.let { sets = it }
                    val right = raw.substring(xIdx + 1).trim()
                    if (right.isNotEmpty()) {
                        reps = right
                    }
                }
            }
            return RoutineExerciseConfig(name, sets, reps, pe.restSeconds)
        }
    }
}
