package com.gymcore.app.ui

import android.Manifest
import android.app.AlertDialog
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.gymcore.app.NutritionViewModel
import com.gymcore.app.R
import com.gymcore.app.data.local.MealGroupEntity
import com.gymcore.app.data.local.MealTag
import com.gymcore.app.data.local.MealType
import com.gymcore.app.nutrition.FoodCatalogItem
import com.gymcore.app.ui.components.DatePickerAccent
import com.gymcore.app.ui.nutrition.FoodMealGroupOption
import com.gymcore.app.ui.nutrition.FoodMealTagOption
import com.gymcore.app.ui.nutrition.FoodScanActions
import com.gymcore.app.ui.nutrition.FoodScanComposeHost
import com.gymcore.app.ui.nutrition.FoodScanViewModel
import com.gymcore.app.ui.nutrition.PortionPreset
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.GymBottomSheetHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UiHelper
import java.io.File
import java.io.IOException
import java.util.Calendar

/**
 * Thin BottomSheet host for the 100% Jetpack Compose nutrition scanner ([FoodScanSheet]).
 * Delegates state, on-device vision analysis, and deterministic Room lookups to [FoodScanViewModel].
 */
class FoodScanBottomSheet : BottomSheetDialogFragment() {

    private lateinit var nutritionViewModel: NutritionViewModel
    private lateinit var scanViewModel: FoodScanViewModel

    private var sheetBehavior: BottomSheetBehavior<View>? = null
    private var isContentAtTop: Boolean = true
    private var dragHandleView: View? = null

    private var pendingCameraUri: Uri? = null
    private lateinit var takePictureLauncher: ActivityResultLauncher<Uri>
    private lateinit var pickImageLauncher: ActivityResultLauncher<String>
    private lateinit var requestCameraPermissionLauncher: ActivityResultLauncher<String>

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val uri = pendingCameraUri
            if (success == true && uri != null && isAdded) {
                scanViewModel.startPhotoAnalysis(requireContext(), uri)
            }
        }
        pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null && isAdded) {
                scanViewModel.startPhotoAnalysis(requireContext(), uri)
            }
        }
        requestCameraPermissionLauncher =
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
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
    ): View {
        val context = requireContext()
        scanViewModel = ViewModelProvider(this)[FoodScanViewModel::class.java]
        scanViewModel.attachRoomCatalog(context)

        nutritionViewModel = if (parentFragment != null) {
            ViewModelProvider(requireParentFragment())[NutritionViewModel::class.java]
        } else {
            ViewModelProvider(requireActivity())[NutritionViewModel::class.java]
        }

        val composeView = FoodScanComposeHost.createComposeView(
            context = context,
            stateFlow = scanViewModel.uiState,
            actions = buildActions(),
            onScrollTopChanged = { atTop ->
                isContentAtTop = atTop
                sheetBehavior?.isDraggable = atTop
            }
        )
        val wrapped = GymBottomSheetHelper.wrapComposeWithDragHandle(context, composeView)
        if (wrapped is ViewGroup && wrapped.childCount > 0) {
            dragHandleView = wrapped.getChildAt(0).also { handle ->
                handle.setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN,
                        android.view.MotionEvent.ACTION_MOVE -> {
                            sheetBehavior?.isDraggable = true
                        }
                        android.view.MotionEvent.ACTION_UP,
                        android.view.MotionEvent.ACTION_CANCEL -> {
                            sheetBehavior?.isDraggable = isContentAtTop
                        }
                    }
                    false
                }
            }
        }
        return wrapped
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val args = arguments
        val rawUri = args?.getString(ARG_IMAGE_URI)
        if (args == null || rawUri.isNullOrBlank()) {
            dismiss()
            return
        }

        val context = requireContext()
        val english = LocaleHelper.isEnglish(context)
        val initialDay = args.getLong(ARG_DATE_EPOCH, System.currentTimeMillis())
        val targetDateEpoch = DateTimeFormatHelper.mergeDayWithCurrentTime(initialDay)
        val defaultGroupKey = defaultMealTypeForCurrentHour().name
        val tagOptions = MealTag.selectableTags().map { tag ->
            FoodMealTagOption(key = tag.storageKey, label = getString(tag.labelRes))
        }

        if (savedInstanceState == null) {
            scanViewModel.initialize(
                photoUri = rawUri,
                targetDateEpoch = targetDateEpoch,
                mealGroups = toMealGroupOptions(nutritionViewModel.mealGroups.value),
                selectedMealGroupKey = defaultGroupKey,
                mealTags = tagOptions,
                english = english
            )
            scanViewModel.startPhotoAnalysis(context, Uri.parse(rawUri))
        }

        nutritionViewModel.mealGroups.observe(viewLifecycleOwner) { groups ->
            scanViewModel.updateMealGroups(toMealGroupOptions(groups))
        }
    }

    override fun onStart() {
        super.onStart()
        GymBottomSheetHelper.configure(dialog, null)
        val bsd = dialog as? BottomSheetDialog
        val sheet = bsd?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        if (sheet != null) {
            sheetBehavior = BottomSheetBehavior.from(sheet).also { behavior ->
                behavior.isDraggable = isContentAtTop
            }
        }
    }

    override fun onResume() {
        super.onResume()
        scanViewModel.setForegroundActive(true)
    }

    override fun onPause() {
        super.onPause()
        scanViewModel.setForegroundActive(false)
    }

    override fun onCancel(dialog: DialogInterface) {
        scanViewModel.cancelActiveAnalysis()
        super.onCancel(dialog)
    }

    override fun onDismiss(dialog: DialogInterface) {
        scanViewModel.cancelActiveAnalysis()
        super.onDismiss(dialog)
    }

    private fun buildActions(): FoodScanActions = object : FoodScanActions {
        override fun onChangePhoto() {
            if (!isAdded) return
            showPhotoSourcePicker()
        }

        override fun onRescan() {
            if (!isAdded) return
            val rawUri = scanViewModel.uiState.value.photoUri ?: return
            scanViewModel.startPhotoAnalysis(requireContext(), Uri.parse(rawUri))
        }

        override fun onSelectFood(item: FoodCatalogItem) {
            scanViewModel.selectFood(item)
        }

        override fun onSearchQueryChanged(query: String) {
            scanViewModel.onSearchQueryChanged(query)
        }

        override fun onSelectPreset(preset: PortionPreset) {
            scanViewModel.selectPreset(preset)
        }

        override fun onGramsSliderChanged(grams: Int) {
            scanViewModel.onGramsSliderChanged(grams)
        }

        override fun onGramsTextChanged(text: String) {
            scanViewModel.onGramsTextChanged(text)
        }

        override fun onPickDate() {
            if (!isAdded) return
            DateTimeFormatHelper.showDatePicker(
                requireContext(),
                scanViewModel.uiState.value.targetDateEpoch,
                DatePickerAccent.NUTRITION
            ) { updatedEpoch ->
                scanViewModel.updateDateTime(updatedEpoch)
            }
        }

        override fun onPickTime() {
            if (!isAdded) return
            DateTimeFormatHelper.showTimePicker(
                requireContext(),
                scanViewModel.uiState.value.targetDateEpoch,
                DatePickerAccent.NUTRITION
            ) { updatedEpoch ->
                scanViewModel.updateDateTime(updatedEpoch)
            }
        }

        override fun onSelectMealGroup(groupKey: String) {
            scanViewModel.selectMealGroup(groupKey)
        }

        override fun onToggleMealTag(tagKey: String) {
            scanViewModel.toggleMealTag(tagKey)
        }

        override fun onConfirmSave() {
            confirmAndSave()
        }
    }

    private fun confirmAndSave() {
        if (!isAdded) return
        val state = scanViewModel.uiState.value
        val selected = state.selectedFood
        if (selected == null || state.grams <= 0) {
            UiHelper.showToast(requireContext(), getString(R.string.food_scan_unmatched_save_warning))
            return
        }

        val loggedName = "${selected.getLocalizedName(state.english)} (${state.grams} g)"
        nutritionViewModel.addMeal(
            state.selectedMealGroupKey,
            loggedName,
            state.macros.calories.toDouble(),
            state.macros.proteinGrams,
            state.macros.carbsGrams,
            state.macros.fatGrams,
            state.targetDateEpoch,
            state.selectedMealTagKey
        )
        nutritionViewModel.setSelectedDate(state.targetDateEpoch)
        scanViewModel.markSelectedFoodUsed()
        UiHelper.showToast(requireContext(), getString(R.string.food_scan_saved_toast, loggedName))
        dismiss()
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
                if (which == 0) {
                    requestCameraOrCapture()
                } else {
                    pickImageLauncher.launch("image/*")
                }
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
    }

    private fun requestCameraOrCapture() {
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
            val file = File.createTempFile("meal_", ".jpg", photosDir)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            UiHelper.showToast(context, getString(R.string.food_scan_camera_unavailable))
        }
    }

    private fun toMealGroupOptions(groups: List<MealGroupEntity>?): List<FoodMealGroupOption> {
        if (!groups.isNullOrEmpty()) {
            return groups.map { FoodMealGroupOption(uuid = it.uuid, name = it.name) }
        }
        return MealType.values().map { FoodMealGroupOption(uuid = it.name, name = it.label) }
    }

    companion object {
        private const val ARG_IMAGE_URI = "arg_image_uri"
        private const val ARG_DATE_EPOCH = "arg_date_epoch"

        @JvmStatic
        fun newInstance(photoUri: Uri, dateEpochMillis: Long): FoodScanBottomSheet =
            FoodScanBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_IMAGE_URI, photoUri.toString())
                    putLong(ARG_DATE_EPOCH, dateEpochMillis)
                }
            }

        private fun defaultMealTypeForCurrentHour(): MealType {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            return when {
                hour < 11 -> MealType.DESAYUNO
                hour < 16 -> MealType.COMIDA
                hour < 19 -> MealType.SNACK
                else -> MealType.CENA
            }
        }
    }
}
