package com.gymcore.app.ui

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.button.MaterialButton
import com.gymcore.app.NutritionViewModel
import com.gymcore.app.R
import com.gymcore.app.data.local.MealGroupEntity
import com.gymcore.app.data.local.MealLogEntity
import com.gymcore.app.data.local.MealTag
import com.gymcore.app.data.local.MealType
import com.gymcore.app.models.NutritionGoals
import com.gymcore.app.nutrition.OnDeviceModelManager
import com.gymcore.app.share.ShareLinkCodec
import com.gymcore.app.ui.components.DatePickerAccent
import com.gymcore.app.ui.components.GymDatePickerDialog
import com.gymcore.app.ui.nutrition.MealEntryUi
import com.gymcore.app.ui.nutrition.MealGroupUi
import com.gymcore.app.ui.nutrition.NutritionActions
import com.gymcore.app.ui.nutrition.NutritionComposeHost
import com.gymcore.app.ui.nutrition.NutritionUiState
import com.gymcore.app.ui.nutrition.TagFilterUi
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.util.NutritionCalculator
import com.gymcore.app.utils.DialogInsetsHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UiHelper
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class NutritionFragment : Fragment() {

    private lateinit var viewModel: NutritionViewModel
    private val uiStateLiveData = MutableLiveData<NutritionUiState>()
    private var selectedDate = System.currentTimeMillis()
    private var meals: List<MealLogEntity> = emptyList()
    private var mealGroups: List<MealGroupEntity> = emptyList()
    private var activeTagFilter = MealTag.NONE
    private var goals: NutritionGoals? = null
    private var pendingCameraUri: Uri? = null

    private lateinit var takePictureLauncher: ActivityResultLauncher<Uri>
    private lateinit var pickImageLauncher: ActivityResultLauncher<String>
    private lateinit var requestCameraPermissionLauncher: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val uri = pendingCameraUri
            if (success == true && uri != null && isAdded) {
                openFoodScanSheet(uri)
            }
        }
        pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null && isAdded) {
                openFoodScanSheet(uri)
            }
        }
        requestCameraPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted == true && isAdded) {
                launchCameraCapture()
            } else if (isAdded) {
                UiHelper.showToast(
                    requireContext(),
                    getString(R.string.food_scan_camera_permission_denied)
                )
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = NutritionComposeHost.createComposeView(requireContext(), uiStateLiveData, buildActions())

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewModel = ViewModelProvider(this)[NutritionViewModel::class.java]
        viewModel.selectedDate.observe(viewLifecycleOwner) { date ->
            if (date != null) {
                selectedDate = date
                publishUiState()
            }
        }
        viewModel.meals.observe(viewLifecycleOwner) { dayMeals ->
            meals = dayMeals ?: emptyList()
            publishUiState()
        }
        viewModel.mealGroups.observe(viewLifecycleOwner) { groups ->
            mealGroups = groups ?: emptyList()
            publishUiState()
        }
        viewModel.goals.observe(viewLifecycleOwner) { value ->
            goals = value
            publishUiState()
        }

        publishUiState()
    }

    override fun onResume() {
        super.onResume()
        if (isAdded && ::viewModel.isInitialized) {
            publishUiState()
        }
    }

    private fun buildActions(): NutritionActions = object : NutritionActions {
        override fun onPreviousDay() = changeSelectedDate(-1)
        override fun onNextDay() = changeSelectedDate(1)
        override fun onPickDate() {
            UiHelper.vibrateClick(requireContext())
            showDatePicker()
        }
        override fun onToday() = selectRelativeDay(0)
        override fun onYesterday() = selectRelativeDay(-1)
        override fun onEditGoals() {
            UiHelper.vibrateClick(requireContext())
            showGoalsDialog()
        }
        override fun onOpenWeeklyPlan() {
            UiHelper.vibrateClick(requireContext())
            WeeklyMealPlanBottomSheet.newInstance(selectedDate)
                .show(childFragmentManager, "weekly_meal_plan_sheet")
        }
        override fun onShareDay() {
            UiHelper.vibrateClick(requireContext())
            openShareNutritionSheet()
        }
        override fun onQuickAddMeal() {
            UiHelper.vibrateClick(requireContext())
            val groups = getEffectiveGroups()
            if (groups.isNotEmpty()) {
                showMealDialog(groups[0], null)
            }
        }
        override fun onScanMeal() {
            UiHelper.vibrateClick(requireContext())
            showPhotoSourcePicker()
        }
        override fun onQuickTextAiMeal() {
            QuickTextMealBottomSheet.newInstance(selectedDate)
                .show(childFragmentManager, "quick_text_meal_sheet")
        }
        override fun onCreateGroup() {
            UiHelper.vibrateClick(requireContext())
            showCreateMealGroupDialog()
        }
        override fun onSelectTagFilter(tagKey: String) {
            UiHelper.vibrateClick(requireContext())
            activeTagFilter = MealTag.fromRaw(tagKey)
            publishUiState()
        }
        override fun onAddMealToGroup(groupUuid: String) {
            UiHelper.vibrateClick(requireContext())
            findGroupByUuid(groupUuid)?.let { showMealDialog(it, null) }
        }
        override fun onRenameGroup(groupUuid: String) {
            UiHelper.vibrateClick(requireContext())
            findGroupByUuid(groupUuid)?.let { showRenameMealGroupDialog(it) }
        }
        override fun onDeleteGroup(groupUuid: String) {
            UiHelper.vibrateClick(requireContext())
            findGroupByUuid(groupUuid)?.let { confirmDeleteMealGroup(it) }
        }
        override fun onEditMeal(mealId: Long, groupUuid: String) {
            UiHelper.vibrateClick(requireContext())
            val group = findGroupByUuid(groupUuid)
            val meal = findMealById(mealId)
            if (group != null && meal != null) {
                showMealDialog(group, meal)
            }
        }
        override fun onDeleteMeal(mealId: Long) {
            UiHelper.vibrateClick(requireContext())
            val meal = findMealById(mealId) ?: return
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.nutrition_delete_food_title)
                .setMessage(getString(R.string.nutrition_delete_food_message, meal.foodName))
                .setNegativeButton(R.string.common_cancel, null)
                .setPositiveButton(R.string.common_delete) { _, _ -> viewModel.deleteMeal(meal.id) }
                .show()
        }
    }

    private fun findGroupByUuid(uuid: String): MealGroupEntity? =
        getEffectiveGroups().firstOrNull { uuid == it.uuid }

    private fun findMealById(id: Long): MealLogEntity? = meals.firstOrNull { it.id == id }

    private fun publishUiState() {
        if (!isAdded) return
        val context = requireContext()
        val dateLabel = formatSelectedDateLabel()
        val totals = NutritionCalculator.calculateDailyTotals(meals)
        val calGoal = goals?.calories ?: 2200.0
        val proGoal = goals?.proteinGrams ?: 160.0
        val carbGoal = goals?.carbsGrams ?: 240.0
        val fatGoal = goals?.fatGrams ?: 65.0

        val calPct = NutritionCalculator.percentage(totals.calories, calGoal)
        val proPct = NutritionCalculator.percentage(totals.proteinGrams, proGoal)
        val carbPct = NutritionCalculator.percentage(totals.carbsGrams, carbGoal)
        val fatPct = NutritionCalculator.percentage(totals.fatGrams, fatGoal)

        val calHeadline = String.format(Locale.getDefault(), "%.0f kcal", totals.calories)
        val calGoalCaption = String.format(Locale.getDefault(), "/ %.0f kcal (%d%%)", calGoal, calPct)
        val proLabel = formatMacroProgress(getString(R.string.nutrition_protein), totals.proteinGrams, proGoal, proPct)
        val carbLabel = formatMacroProgress(getString(R.string.nutrition_carbs), totals.carbsGrams, carbGoal, carbPct)
        val fatLabel = formatMacroProgress(getString(R.string.nutrition_fat), totals.fatGrams, fatGoal, fatPct)

        val tagFilters = mutableListOf(
            TagFilterUi(
                MealTag.NONE.name,
                getString(R.string.meal_tag_filter_all),
                activeTagFilter == MealTag.NONE
            )
        )
        for (tag in MealTag.selectableTags()) {
            tagFilters.add(TagFilterUi(tag.name, getString(tag.labelRes), activeTagFilter == tag))
        }

        val filteredMeals = meals.filter { meal ->
            activeTagFilter == MealTag.NONE || activeTagFilter == MealTag.fromRaw(meal.mealTag)
        }

        val activeGroups = getEffectiveGroups()
        val knownUuids = activeGroups.map { it.uuid }.toSet()

        val groupUis = activeGroups.mapIndexed { gIdx, g ->
            val isFirst = gIdx == 0
            val entries = filteredMeals.mapNotNull { meal ->
                val matches = g.uuid == meal.mealType || (isFirst && !knownUuids.contains(meal.mealType))
                if (!matches) return@mapNotNull null
                val tag = MealTag.fromRaw(meal.mealTag)
                val tagLbl = if (tag != MealTag.NONE) getString(tag.labelRes) else ""
                MealEntryUi(
                    meal.id,
                    g.uuid,
                    meal.foodName,
                    DateTimeFormatHelper.formatDateTime(meal.dateEpochMillis),
                    tagLbl,
                    getString(
                        R.string.nutrition_meal_details,
                        meal.calories, meal.proteinGrams, meal.carbsGrams, meal.fatGrams
                    )
                )
            }
            MealGroupUi(g.uuid, g.id, g.getLocalizedDisplayName(context), g.id > 0, entries)
        }

        val showQuickTextAi = try {
            val mgr = OnDeviceModelManager.getInstance(
                context.applicationContext,
                LocaleHelper.isEnglish(context)
            )
            mgr.isModelReadyOnDisk() && mgr.getCapability().supported
        } catch (_: Exception) {
            false
        }

        uiStateLiveData.value = NutritionUiState(
            dateLabel,
            calHeadline,
            calGoalCaption,
            min(1f, calPct / 100f),
            proLabel,
            min(1f, proPct / 100f),
            carbLabel,
            min(1f, carbPct / 100f),
            fatLabel,
            min(1f, fatPct / 100f),
            meals.isEmpty(),
            activeTagFilter != MealTag.NONE,
            tagFilters,
            groupUis,
            showQuickTextAi
        )
    }

    private fun formatMacroProgress(title: String, consumed: Double, goal: Double, pct: Int): String =
        String.format(
            Locale.getDefault(),
            "%s: %s / %s g (%d%%)",
            title,
            formatNumber(consumed),
            formatNumber(goal),
            pct
        )

    private fun formatSelectedDateLabel(): String {
        val selected = Calendar.getInstance().apply { timeInMillis = selectedDate }
        val today = Calendar.getInstance()
        val yesterday = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -1) }
        return when {
            sameDay(selected, today) -> getString(R.string.nutrition_today)
            sameDay(selected, yesterday) -> getString(R.string.nutrition_yesterday)
            else -> DateTimeFormatHelper.formatFullDateWithWeekday(selectedDate, Locale.getDefault())
        }
    }

    private fun openShareNutritionSheet() {
        val totals = NutritionCalculator.calculateDailyTotals(meals)
        val sharedMeals = meals.map { m ->
            ShareLinkCodec.SharedMeal(
                resolveGroupName(m.mealType), m.foodName, m.calories,
                m.proteinGrams, m.carbsGrams, m.fatGrams
            )
        }
        val dateLabel = formatSelectedDateLabel()
        val payload = ShareLinkCodec.SharePayload.forNutrition(
            dateLabel, totals.calories, totals.proteinGrams,
            totals.carbsGrams, totals.fatGrams, sharedMeals
        )
        val subtitle = getString(
            R.string.share_subtitle_nutrition,
            dateLabel, totals.calories.roundToLong(), sharedMeals.size
        )
        ShareActionBottomSheet.newInstanceForNutrition(payload, subtitle, goals, selectedDate)
            .show(childFragmentManager, "share_nutrition_sheet")
    }

    private fun resolveGroupName(mealTypeKey: String): String {
        if (!isAdded) return mealTypeKey
        val context = requireContext()
        mealGroups.firstOrNull { it.uuid == mealTypeKey }?.let {
            return it.getLocalizedDisplayName(context)
        }
        return try {
            getString(MealType.valueOf(mealTypeKey).labelRes)
        } catch (_: Exception) {
            mealTypeKey
        }
    }

    private fun showPhotoSourcePicker() {
        val context = requireContext()
        val options = arrayOf(
            getString(R.string.food_scan_option_camera),
            getString(R.string.food_scan_option_gallery)
        )
        AlertDialog.Builder(context)
            .setTitle(R.string.food_scan_source_dialog_title)
            .setItems(options) { _, which ->
                UiHelper.vibrateClick(context)
                if (which == 0) {
                    requestCameraAndCapture()
                } else {
                    pickImageLauncher.launch("image/*")
                }
            }
            .setNegativeButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(context) }
            .show()
    }

    private fun requestCameraAndCapture() {
        val context = requireContext()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            launchCameraCapture()
        } else {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchCameraCapture() {
        val context = requireContext()
        try {
            val photosDir = File(context.cacheDir, "meal_photos")
            if (!photosDir.exists() && !photosDir.mkdirs()) {
                throw IOException("Could not create meal_photos cache directory.")
            }
            val photoFile = File.createTempFile("meal_", ".jpg", photosDir)
            val uri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", photoFile
            )
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            UiHelper.showToast(context, getString(R.string.food_scan_camera_unavailable))
        }
    }

    private fun openFoodScanSheet(photoUri: Uri) {
        FoodScanBottomSheet.newInstance(photoUri, selectedDate)
            .show(childFragmentManager, "food_scan_sheet")
    }

    private fun changeSelectedDate(days: Int) {
        UiHelper.vibrateClick(requireContext())
        val calendar = Calendar.getInstance().apply {
            timeInMillis = selectedDate
            add(Calendar.DAY_OF_MONTH, days)
        }
        viewModel.setSelectedDate(calendar.timeInMillis)
    }

    private fun selectRelativeDay(daysAgo: Int) {
        UiHelper.vibrateClick(requireContext())
        val calendar = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, daysAgo) }
        viewModel.setSelectedDate(calendar.timeInMillis)
    }

    private fun showDatePicker() {
        GymDatePickerDialog.show(
            context = requireContext(),
            initialEpochMillis = selectedDate,
            accent = DatePickerAccent.NUTRITION
        ) { year, month, dayOfMonth ->
            val picked = Calendar.getInstance().apply {
                set(year, month, dayOfMonth, 12, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }
            viewModel.setSelectedDate(picked.timeInMillis)
        }
    }

    private fun getEffectiveGroups(): List<MealGroupEntity> {
        if (mealGroups.isNotEmpty()) return mealGroups
        return MealType.values().mapIndexed { i, type ->
            MealGroupEntity().apply {
                uuid = type.name
                name = type.label
                sortOrder = i
            }
        }
    }

    // ==================== CRUD DE GRUPOS DE COMIDAS ====================

    private fun showCreateMealGroupDialog() {
        val context = requireContext()
        val container = createDialogFields()

        val etName = addField(
            container,
            getString(R.string.meal_group_name_hint),
            "",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        )

        val sugScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val sugRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val suggestions = arrayOf(
            getString(R.string.meal_tag_pre_workout),
            getString(R.string.meal_tag_post_workout),
            getString(R.string.meal_group_suggestion_snack2)
        )
        for (suggestion in suggestions) {
            val chip = MaterialButton(context).apply {
                isAllCaps = false
                text = suggestion
                textSize = 11.5f
                insetTop = 0
                insetBottom = 0
                minWidth = 0
                setPadding(dp(10), 0, dp(10), 0)
                cornerRadius = dp(10)
                styleNutritionPill(this, false)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)
                ).apply {
                    setMargins(0, 0, dp(6), dp(6))
                }
                setOnClickListener {
                    etName.setText(suggestion)
                    etName.setSelection(etName.length())
                }
            }
            sugRow.addView(chip)
        }
        sugScroll.addView(sugRow)
        container.addView(sugScroll)

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.meal_group_new_title)
            .setView(container)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = etName.text.toString().trim()
                if (name.isEmpty()) {
                    etName.error = getString(R.string.error_enter_name)
                    return@setOnClickListener
                }
                viewModel.createMealGroup(name) {
                    if (isAdded) {
                        UiHelper.vibrateSuccess(requireContext())
                        UiHelper.showToast(requireContext(), getString(R.string.meal_group_created_toast, name))
                    }
                }
                dialog.dismiss()
            }
        }
        dialog.show()
        DialogInsetsHelper.configureCenteredAlertDialog(dialog)
    }

    private fun showRenameMealGroupDialog(group: MealGroupEntity) {
        val context = requireContext()
        val container = createDialogFields()
        val etName = addField(
            container,
            getString(R.string.meal_group_name_hint),
            group.getLocalizedDisplayName(context),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        )
        etName.setSelection(etName.length())

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.meal_group_edit_title)
            .setView(container)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val updated = etName.text.toString().trim()
                if (updated.isEmpty()) {
                    etName.error = getString(R.string.error_enter_name)
                    return@setOnClickListener
                }
                viewModel.renameMealGroup(group.id, updated)
                UiHelper.vibrateSuccess(context)
                UiHelper.showToast(context, getString(R.string.meal_group_updated_toast))
                dialog.dismiss()
            }
        }
        dialog.show()
        DialogInsetsHelper.configureCenteredAlertDialog(dialog)
    }

    private fun confirmDeleteMealGroup(group: MealGroupEntity) {
        val context = requireContext()
        val others = getEffectiveGroups().filter { it.uuid != group.uuid }
        if (others.isEmpty()) {
            UiHelper.showToast(context, getString(R.string.meal_group_delete_last_error))
            return
        }
        val targetGroup = others[0]
        val groupDisplayName = group.getLocalizedDisplayName(context)
        val targetDisplayName = targetGroup.getLocalizedDisplayName(context)

        viewModel.countMealsInGroup(group.uuid) { count ->
            if (!isAdded) return@countMealsInGroup
            if (count != null && count > 0) {
                AlertDialog.Builder(requireContext())
                    .setTitle(R.string.meal_group_delete_title)
                    .setMessage(
                        getString(
                            R.string.meal_group_delete_with_meals_msg,
                            groupDisplayName, count, targetDisplayName
                        )
                    )
                    .setPositiveButton(getString(R.string.meal_group_move_and_delete, targetDisplayName)) { _, _ ->
                        viewModel.deleteMealGroupAndMoveMeals(group.id, group.uuid, targetGroup.uuid)
                        UiHelper.vibrateSuccess(requireContext())
                        UiHelper.showToast(requireContext(), getString(R.string.meal_group_deleted_toast))
                    }
                    .setNeutralButton(R.string.meal_group_delete_with_meals_btn) { _, _ ->
                        viewModel.deleteMealGroupAndMeals(group.id, group.uuid)
                        UiHelper.vibrateSuccess(requireContext())
                        UiHelper.showToast(requireContext(), getString(R.string.meal_group_deleted_toast))
                    }
                    .setNegativeButton(R.string.common_cancel, null)
                    .show()
            } else {
                AlertDialog.Builder(requireContext())
                    .setTitle(R.string.meal_group_delete_title)
                    .setMessage(getString(R.string.meal_group_delete_empty_msg, groupDisplayName))
                    .setNegativeButton(R.string.common_cancel, null)
                    .setPositiveButton(R.string.common_delete) { _, _ ->
                        viewModel.deleteMealGroup(group.id)
                        UiHelper.vibrateSuccess(requireContext())
                        UiHelper.showToast(requireContext(), getString(R.string.meal_group_deleted_toast))
                    }
                    .show()
            }
        }
    }

    // ==================== DIÁLOGO DE COMIDA (CON FECHA, HORA Y CLASIFICACIÓN) ====================

    private fun showMealDialog(initialGroup: MealGroupEntity, meal: MealLogEntity?) {
        val context = requireContext()
        val scroll = ScrollView(context)
        val fields = createDialogFields()
        scroll.addView(fields)

        var pickedEpoch = if (meal != null && meal.dateEpochMillis > 0) {
            meal.dateEpochMillis
        } else {
            DateTimeFormatHelper.mergeDayWithCurrentTime(selectedDate)
        }
        var selectedGroupUuid = meal?.mealType ?: initialGroup.uuid
        var selectedTag = if (meal != null) MealTag.fromRaw(meal.mealTag) else MealTag.NONE

        val lblDateTime = TextView(context).apply {
            setText(R.string.datetime_label)
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 12f
            setPadding(0, 0, 0, dp(6))
        }
        fields.addView(lblDateTime)

        val dateTimeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(10)) }
        }

        val btnDate = MaterialButton(context).apply {
            isAllCaps = false
            text = DateTimeFormatHelper.formatDateOnly(pickedEpoch)
            textSize = 12.5f
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(10)
            styleNutritionPill(this, false)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1.3f).apply {
                setMargins(0, 0, dp(6), 0)
            }
        }

        val btnTime = MaterialButton(context).apply {
            isAllCaps = false
            text = DateTimeFormatHelper.formatTimeOnly(pickedEpoch)
            textSize = 12.5f
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(10)
            styleNutritionPill(this, false)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 0.8f)
        }

        btnDate.setOnClickListener {
            DateTimeFormatHelper.showDatePicker(
                context, pickedEpoch, DatePickerAccent.NUTRITION
            ) { updated ->
                pickedEpoch = updated
                btnDate.text = DateTimeFormatHelper.formatDateOnly(updated)
            }
        }
        btnTime.setOnClickListener {
            DateTimeFormatHelper.showTimePicker(
                context, pickedEpoch, DatePickerAccent.NUTRITION
            ) { updated ->
                pickedEpoch = updated
                btnTime.text = DateTimeFormatHelper.formatTimeOnly(updated)
            }
        }

        dateTimeRow.addView(btnDate)
        dateTimeRow.addView(btnTime)
        fields.addView(dateTimeRow)

        val groups = getEffectiveGroups()
        val lblGroup = TextView(context).apply {
            setText(R.string.food_scan_meal_type_label)
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 12f
            setPadding(0, 0, 0, dp(6))
        }
        fields.addView(lblGroup)

        val groupScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(10)) }
        }
        val groupPills = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        groupScroll.addView(groupPills)
        fields.addView(groupScroll)

        fun renderDialogGroupPills() {
            groupPills.removeAllViews()
            for (g in groups) {
                val pill = MaterialButton(context).apply {
                    isAllCaps = false
                    text = g.getLocalizedDisplayName(context)
                    textSize = 12f
                    isSingleLine = true
                    insetTop = 0
                    insetBottom = 0
                    minWidth = 0
                    setPadding(dp(10), 0, dp(10), 0)
                    cornerRadius = dp(10)
                    styleNutritionPill(this, g.uuid == selectedGroupUuid)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)
                    ).apply { setMargins(0, 0, dp(6), 0) }
                    setOnClickListener {
                        selectedGroupUuid = g.uuid
                        renderDialogGroupPills()
                    }
                }
                groupPills.addView(pill)
            }
        }
        renderDialogGroupPills()

        val lblTag = TextView(context).apply {
            setText(R.string.meal_tag_selector_label)
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 12f
            setPadding(0, 0, 0, dp(6))
        }
        fields.addView(lblTag)

        val tagScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(10)) }
        }
        val tagPills = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        tagScroll.addView(tagPills)
        fields.addView(tagScroll)

        fun renderDialogTagPills() {
            tagPills.removeAllViews()
            for (tag in MealTag.selectableTags()) {
                val pill = MaterialButton(context).apply {
                    isAllCaps = false
                    setText(tag.labelRes)
                    textSize = 12f
                    isSingleLine = true
                    insetTop = 0
                    insetBottom = 0
                    minWidth = 0
                    setPadding(dp(10), 0, dp(10), 0)
                    cornerRadius = dp(10)
                    styleNutritionPill(this, selectedTag == tag)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)
                    ).apply { setMargins(0, 0, dp(6), 0) }
                    setOnClickListener {
                        selectedTag = if (selectedTag == tag) MealTag.NONE else tag
                        renderDialogTagPills()
                    }
                }
                tagPills.addView(pill)
            }
        }
        renderDialogTagPills()

        val name = addField(
            fields, getString(R.string.nutrition_hint_food),
            meal?.foodName ?: "",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        )
        val calories = addField(
            fields, getString(R.string.nutrition_calories),
            meal?.let { formatDecimal(it.calories) } ?: "",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val protein = addField(
            fields, getString(R.string.nutrition_hint_protein),
            meal?.let { formatDecimal(it.proteinGrams) } ?: "",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val carbs = addField(
            fields, getString(R.string.nutrition_hint_carbs),
            meal?.let { formatDecimal(it.carbsGrams) } ?: "",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val fat = addField(
            fields, getString(R.string.nutrition_hint_fat),
            meal?.let { formatDecimal(it.fatGrams) } ?: "",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )

        val mealLabel = initialGroup.getLocalizedDisplayName(context)
        val dialogTitle = if (meal == null) {
            getString(R.string.nutrition_add_meal_quick)
        } else {
            getString(R.string.nutrition_edit_meal_title, mealLabel)
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle(dialogTitle)
            .setView(scroll)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                try {
                    val foodName = requiredName(name.text.toString())
                    val cal = readNonNegative(calories, getString(R.string.nutrition_calories))
                    val pro = readNonNegative(protein, getString(R.string.nutrition_protein))
                    val carb = readNonNegative(carbs, getString(R.string.nutrition_carbs))
                    val fats = readNonNegative(fat, getString(R.string.nutrition_fat))
                    if (meal == null) {
                        viewModel.addMeal(
                            selectedGroupUuid, foodName, cal, pro, carb, fats,
                            pickedEpoch, selectedTag.storageKey
                        )
                    } else {
                        viewModel.updateMeal(
                            meal.id, selectedGroupUuid, foodName, cal, pro, carb, fats,
                            pickedEpoch, selectedTag.storageKey
                        )
                    }
                    viewModel.setSelectedDate(pickedEpoch)
                    dialog.dismiss()
                } catch (exception: IllegalArgumentException) {
                    UiHelper.showToast(context, exception.message ?: "")
                }
            }
        }
        dialog.show()
        DialogInsetsHelper.configureCenteredAlertDialog(dialog)
    }

    private fun showGoalsDialog() {
        val currentGoals = goals ?: return
        val context = requireContext()
        val fields = createDialogFields()
        val calories = addField(
            fields, getString(R.string.nutrition_calories), formatDecimal(currentGoals.calories),
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val protein = addField(
            fields, getString(R.string.nutrition_hint_protein), formatDecimal(currentGoals.proteinGrams),
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val carbs = addField(
            fields, getString(R.string.nutrition_hint_carbs), formatDecimal(currentGoals.carbsGrams),
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        val fat = addField(
            fields, getString(R.string.nutrition_hint_fat), formatDecimal(currentGoals.fatGrams),
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )

        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.nutrition_daily_goals_title)
            .setView(fields)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.common_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                try {
                    val updated = NutritionGoals(
                        readPositive(calories, getString(R.string.nutrition_calories)),
                        readPositive(protein, getString(R.string.nutrition_protein)),
                        readPositive(carbs, getString(R.string.nutrition_carbs)),
                        readPositive(fat, getString(R.string.nutrition_fat))
                    )
                    viewModel.saveGoals(updated)
                    dialog.dismiss()
                } catch (exception: Exception) {
                    if (exception is IllegalArgumentException || exception is IllegalStateException) {
                        UiHelper.showToast(context, exception.message ?: "")
                    } else {
                        throw exception
                    }
                }
            }
        }
        dialog.show()
        DialogInsetsHelper.configureCenteredAlertDialog(dialog)
    }

    private fun styleNutritionPill(btn: MaterialButton, active: Boolean) {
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

    private fun createDialogFields(): LinearLayout = LinearLayout(requireContext()).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(10), dp(20), dp(6))
    }

    private fun addField(
        fields: LinearLayout,
        hint: String,
        initialValue: String,
        inputType: Int
    ): EditText {
        val context = requireContext()
        val themedCtx = androidx.appcompat.view.ContextThemeWrapper(
            context, R.style.ThemeOverlay_GymCore_NutritionInputs
        )
        val editText = EditText(themedCtx).apply {
            this.hint = hint
            setText(initialValue)
            this.inputType = inputType
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_muted))
            background = ContextCompat.getDrawable(context, R.drawable.bg_input_rounded)
            UiHelper.applyModuleEditTextTint(this, R.color.accent_nutrition, R.drawable.cursor_nutrition)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(10)) }
        }
        fields.addView(editText)
        return editText
    }

    private fun requiredName(input: String): String {
        val clean = input.trim()
        if (clean.isEmpty()) {
            throw IllegalArgumentException(getString(R.string.nutrition_error_food_required))
        }
        return clean
    }

    private fun readNonNegative(field: EditText, label: String): Double {
        val v = parseNumber(field, label)
        if (v < 0) {
            throw IllegalArgumentException(getString(R.string.nutrition_error_non_negative, label))
        }
        return v
    }

    private fun readPositive(field: EditText, label: String): Double {
        val v = parseNumber(field, label)
        if (v <= 0) {
            throw IllegalArgumentException(getString(R.string.nutrition_error_positive, label))
        }
        return v
    }

    private fun parseNumber(field: EditText, label: String): Double {
        val raw = field.text.toString().trim().replace(',', '.')
        val v = raw.toDoubleOrNull()
        if (v == null || !v.isFinite()) {
            throw IllegalArgumentException(getString(R.string.nutrition_error_invalid_number, label))
        }
        return v
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private fun sameDay(left: Calendar, right: Calendar): Boolean =
            left.get(Calendar.YEAR) == right.get(Calendar.YEAR) &&
                left.get(Calendar.DAY_OF_YEAR) == right.get(Calendar.DAY_OF_YEAR)

        private fun formatNumber(value: Double): String = String.format(Locale.getDefault(), "%.1f", value)

        private fun formatDecimal(value: Double): String = String.format(Locale.US, "%.2f", value)
    }
}
