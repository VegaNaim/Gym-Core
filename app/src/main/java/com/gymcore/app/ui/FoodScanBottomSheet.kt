package com.gymcore.app.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Animatable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.DrawableCompat
import androidx.lifecycle.ViewModelProvider
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.slider.Slider
import com.gymcore.app.NutritionViewModel
import com.gymcore.app.R
import com.gymcore.app.data.local.MealGroupEntity
import com.gymcore.app.data.local.MealTag
import com.gymcore.app.data.local.MealType
import com.gymcore.app.nutrition.FoodAnalysisResult
import com.gymcore.app.nutrition.FoodCatalogItem
import com.gymcore.app.nutrition.FoodCatalogResolver
import com.gymcore.app.nutrition.FoodCategory
import com.gymcore.app.nutrition.FoodPhotoAnalyzer
import com.gymcore.app.nutrition.FoodVisionEngine
import com.gymcore.app.nutrition.FoodVisionJsonValidator
import com.gymcore.app.nutrition.OfflineFoodMatcher
import com.gymcore.app.ui.view.MacroRingView
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.UiHelper
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class FoodScanBottomSheet : BottomSheetDialogFragment() {

    private var imageUri: Uri? = null
    private var targetDateEpoch: Long = 0L
    private var selectedMealGroupKey: String = defaultMealTypeForCurrentHour().name
    private var selectedMealTag: MealTag = MealTag.NONE
    private var mealGroups: List<MealGroupEntity> = ArrayList()

    private val analyzer = FoodPhotoAnalyzer()
    private lateinit var nutritionViewModel: NutritionViewModel
    private var fullCatalog: List<FoodCatalogItem> = ArrayList()
    private var currentTopMatches: List<FoodCatalogItem> = ArrayList()
    private val editableItems: MutableList<FoodAnalysisResult.ResolvedFoodItem> = ArrayList()

    private var lastEngineType: FoodVisionEngine.EngineType = FoodVisionEngine.EngineType.LABELING_HSV
    private var activeCategory: FoodCategory = FoodCategory.MEAL
    private var baseServingGrams: Int = 200
    private var baseCalories: Double = 0.0
    private var baseProtein: Double = 0.0
    private var baseCarbs: Double = 0.0
    private var baseFat: Double = 0.0
    private var baseFoodName: String = ""
    private var currentMultiplier: Float = 1.0f
    private var selectedTopMatchId: String? = null
    private var replacingItemIndex: Int = -1
    private var userManuallyEditedSummary: Boolean = false
    private var updatingFieldsProgrammatically: Boolean = false
    private var hasCompletedResult: Boolean = false
    private var cancelledWhileLoading: Boolean = false
    private var nanoDownloadInProgress: Boolean = false
    private var nanoDownloadTotalBytes: Long = 0L

    private var layoutLoading: View? = null
    private var layoutError: View? = null
    private var layoutResult: View? = null
    private var ivScanReticleOverlay: ImageView? = null
    private var tvScanModeBadge: TextView? = null
    private var tvErrorMessage: TextView? = null
    private var cardNanoDownloadBanner: View? = null
    private var tvNanoBannerTitle: TextView? = null
    private var tvNanoBannerDesc: TextView? = null
    private var pbNanoDownload: ProgressBar? = null
    private var tvNanoDownloadProgress: TextView? = null
    private var btnNanoBannerAction: MaterialButton? = null
    private var macroRingScan: MacroRingView? = null
    private var ivScanCategoryIcon: ImageView? = null
    private var tvScanCategoryLabel: TextView? = null
    private var tvScanProteinLegend: TextView? = null
    private var tvScanCarbsLegend: TextView? = null
    private var tvScanFatLegend: TextView? = null
    private var tvTopMatchesHeader: TextView? = null
    private var chipGroupTopMatches: ChipGroup? = null
    private var etFoodCatalogSearch: EditText? = null
    private var tvUncertainBanner: TextView? = null
    private var layoutSearchResults: LinearLayout? = null
    private var cardPortionSlider: View? = null
    private var tvPortionDescription: TextView? = null
    private var btnPortionSmall: MaterialButton? = null
    private var btnPortionNormal: MaterialButton? = null
    private var btnPortionLarge: MaterialButton? = null
    private var sliderPortion: Slider? = null
    private var cardDetectedItems: View? = null
    private var tvDetectedItemsHeader: TextView? = null
    private var layoutDetectedItems: LinearLayout? = null
    private var btnScanPickDate: MaterialButton? = null
    private var btnScanPickTime: MaterialButton? = null
    private var layoutMealTypePills: LinearLayout? = null
    private var layoutScanMealTags: LinearLayout? = null
    private var etFoodName: EditText? = null
    private var etCalories: EditText? = null
    private var etProtein: EditText? = null
    private var etCarbs: EditText? = null
    private var etFat: EditText? = null

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.bottom_sheet_food_scan, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val context = requireContext()
        HapticFeedbackHelper.enableGlobalTouchHaptics(view)

        val args = arguments
        val rawUri = args?.getString(ARG_IMAGE_URI)
        if (args == null || rawUri == null) {
            dismiss()
            return
        }
        imageUri = Uri.parse(rawUri)
        val initialDay = args.getLong(ARG_DATE_EPOCH, System.currentTimeMillis())
        targetDateEpoch = DateTimeFormatHelper.mergeDayWithCurrentTime(initialDay)

        nutritionViewModel = if (parentFragment != null) {
            ViewModelProvider(requireParentFragment())[NutritionViewModel::class.java]
        } else {
            ViewModelProvider(requireActivity())[NutritionViewModel::class.java]
        }

        fullCatalog = OfflineFoodMatcher.loadCatalog(context)

        val ivPreview = view.findViewById<ImageView>(R.id.ivFoodPhotoPreview)
        ivScanReticleOverlay = view.findViewById(R.id.ivScanReticleOverlay)
        tvScanModeBadge = view.findViewById(R.id.tvScanModeBadge)
        layoutLoading = view.findViewById(R.id.layoutScanLoading)
        layoutError = view.findViewById(R.id.layoutScanError)
        layoutResult = view.findViewById(R.id.layoutScanResult)
        tvErrorMessage = view.findViewById(R.id.tvScanErrorMessage)
        val btnRetry = view.findViewById<Button>(R.id.btnRetryScan)
        cardNanoDownloadBanner = view.findViewById(R.id.cardNanoDownloadBanner)
        tvNanoBannerTitle = view.findViewById(R.id.tvNanoBannerTitle)
        tvNanoBannerDesc = view.findViewById(R.id.tvNanoBannerDesc)
        pbNanoDownload = view.findViewById(R.id.pbNanoDownload)
        tvNanoDownloadProgress = view.findViewById(R.id.tvNanoDownloadProgress)
        btnNanoBannerAction = view.findViewById(R.id.btnNanoBannerAction)
        macroRingScan = view.findViewById(R.id.macroRingScan)
        ivScanCategoryIcon = view.findViewById(R.id.ivScanCategoryIcon)
        tvScanCategoryLabel = view.findViewById(R.id.tvScanCategoryLabel)
        tvScanProteinLegend = view.findViewById(R.id.tvScanProteinLegend)
        tvScanCarbsLegend = view.findViewById(R.id.tvScanCarbsLegend)
        tvScanFatLegend = view.findViewById(R.id.tvScanFatLegend)
        tvTopMatchesHeader = view.findViewById(R.id.tvTopMatchesHeader)
        chipGroupTopMatches = view.findViewById(R.id.chipGroupTopMatches)
        etFoodCatalogSearch = view.findViewById(R.id.etFoodCatalogSearch)
        tvUncertainBanner = view.findViewById(R.id.tvUncertainBanner)
        layoutSearchResults = view.findViewById(R.id.layoutSearchResults)
        cardPortionSlider = view.findViewById(R.id.cardPortionSlider)
        tvPortionDescription = view.findViewById(R.id.tvPortionDescription)
        btnPortionSmall = view.findViewById(R.id.btnPortionSmall)
        btnPortionNormal = view.findViewById(R.id.btnPortionNormal)
        btnPortionLarge = view.findViewById(R.id.btnPortionLarge)
        sliderPortion = view.findViewById(R.id.sliderPortion)
        cardDetectedItems = view.findViewById(R.id.cardDetectedItems)
        tvDetectedItemsHeader = view.findViewById(R.id.tvDetectedItemsHeader)
        layoutDetectedItems = view.findViewById(R.id.layoutDetectedItems)
        btnScanPickDate = view.findViewById(R.id.btnScanPickDate)
        btnScanPickTime = view.findViewById(R.id.btnScanPickTime)
        layoutMealTypePills = view.findViewById(R.id.layoutMealTypePills)
        layoutScanMealTags = view.findViewById(R.id.layoutScanMealTags)
        etFoodName = view.findViewById(R.id.etScanFoodName)
        etCalories = view.findViewById(R.id.etScanCalories)
        etProtein = view.findViewById(R.id.etScanProtein)
        etCarbs = view.findViewById(R.id.etScanCarbs)
        etFat = view.findViewById(R.id.etScanFat)
        val btnSaveMeal = view.findViewById<Button>(R.id.btnSaveScannedMeal)

        Glide.with(this)
            .load(imageUri)
            .transform(CenterCrop(), RoundedCorners(dp(12)))
            .into(ivPreview)

        UiHelper.attachPressAnimation(
            btnRetry,
            btnSaveMeal,
            btnNanoBannerAction,
            btnPortionSmall,
            btnPortionNormal,
            btnPortionLarge,
            btnScanPickDate,
            btnScanPickTime
        )

        btnRetry.setOnClickListener {
            if (!analyzer.isBusy()) {
                startAnalysis()
            }
        }
        btnSaveMeal.setOnClickListener { saveMeal() }

        btnScanPickDate?.setOnClickListener {
            DateTimeFormatHelper.showDatePicker(context, targetDateEpoch) { updated ->
                targetDateEpoch = updated
                renderDateTimeButtons()
            }
        }
        btnScanPickTime?.setOnClickListener {
            DateTimeFormatHelper.showTimePicker(context, targetDateEpoch) { updated ->
                targetDateEpoch = updated
                renderDateTimeButtons()
            }
        }

        nutritionViewModel.mealGroups.observe(viewLifecycleOwner) { groups ->
            mealGroups = groups ?: ArrayList()
            ensureValidSelectedMealGroup()
            renderMealTypePills()
        }

        setupPortionControls()
        setupOfflineCatalogSearch()
        setupManualMacroWatchers()
        renderDateTimeButtons()
        renderMealTypePills()
        renderMealTagPills()
        startAnalysis()
    }

    override fun onStart() {
        super.onStart()
        analyzer.setForegroundActive(true)
        if (cancelledWhileLoading && !hasCompletedResult && isViewAlive()) {
            cancelledWhileLoading = false
            startAnalysis()
        }
    }

    override fun onStop() {
        super.onStop()
        analyzer.setForegroundActive(false)
        if (analyzer.isBusy()) {
            cancelledWhileLoading = true
            analyzer.cancelActiveAnalysis()
        }
    }

    override fun onDestroyView() {
        analyzer.cancelActiveAnalysis()
        layoutLoading = null
        layoutError = null
        layoutResult = null
        ivScanReticleOverlay = null
        tvScanModeBadge = null
        tvErrorMessage = null
        cardNanoDownloadBanner = null
        tvNanoBannerTitle = null
        tvNanoBannerDesc = null
        pbNanoDownload = null
        tvNanoDownloadProgress = null
        btnNanoBannerAction = null
        macroRingScan = null
        ivScanCategoryIcon = null
        tvScanCategoryLabel = null
        tvScanProteinLegend = null
        tvScanCarbsLegend = null
        tvScanFatLegend = null
        tvTopMatchesHeader = null
        chipGroupTopMatches = null
        etFoodCatalogSearch = null
        tvUncertainBanner = null
        layoutSearchResults = null
        cardPortionSlider = null
        tvPortionDescription = null
        btnPortionSmall = null
        btnPortionNormal = null
        btnPortionLarge = null
        sliderPortion = null
        cardDetectedItems = null
        tvDetectedItemsHeader = null
        layoutDetectedItems = null
        btnScanPickDate = null
        btnScanPickTime = null
        layoutMealTypePills = null
        layoutScanMealTags = null
        etFoodName = null
        etCalories = null
        etProtein = null
        etCarbs = null
        etFat = null
        super.onDestroyView()
    }

    override fun onDestroy() {
        analyzer.close()
        super.onDestroy()
    }

    private fun isViewAlive(): Boolean = isAdded && view != null && layoutResult != null

    private fun ensureValidSelectedMealGroup() {
        if (mealGroups.isEmpty()) {
            return
        }
        for (group in mealGroups) {
            if (group.uuid == selectedMealGroupKey) {
                return
            }
        }
        selectedMealGroupKey = mealGroups[0].uuid
    }

    private fun renderDateTimeButtons() {
        if (!isViewAlive()) return
        btnScanPickDate?.text = DateTimeFormatHelper.formatDateOnly(targetDateEpoch)
        btnScanPickTime?.text = DateTimeFormatHelper.formatTimeOnly(targetDateEpoch)
    }

    private fun setupPortionControls() {
        btnPortionSmall?.setOnClickListener { applyPortionMultiplier(0.5f, true) }
        btnPortionNormal?.setOnClickListener { applyPortionMultiplier(1.0f, true) }
        btnPortionLarge?.setOnClickListener { applyPortionMultiplier(1.5f, true) }

        sliderPortion?.apply {
            setLabelFormatter { value -> String.format(Locale.US, "%.1fx", value) }
            addOnChangeListener { _, value, fromUser ->
                if (fromUser) {
                    HapticFeedbackHelper.timerAdjusted(requireContext())
                    applyPortionMultiplier(value, false)
                }
            }
        }
        updatePortionChipStyles()
    }

    private fun setupOfflineCatalogSearch() {
        etFoodCatalogSearch?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderSearchResults(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun setupManualMacroWatchers() {
        val liveRingWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(s: Editable?) {
                if (updatingFieldsProgrammatically || !isViewAlive()) {
                    return
                }
                userManuallyEditedSummary = true
                val cal = parseDoubleSafe(etCalories?.text?.toString(), 0.0)
                val pro = parseDoubleSafe(etProtein?.text?.toString(), 0.0)
                val carb = parseDoubleSafe(etCarbs?.text?.toString(), 0.0)
                val fat = parseDoubleSafe(etFat?.text?.toString(), 0.0)
                updateMacroRingVisual(pro, carb, fat, cal, false)
            }
        }
        etFoodName?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(s: Editable?) {
                if (!updatingFieldsProgrammatically) {
                    userManuallyEditedSummary = true
                }
            }
        })
        etCalories?.addTextChangedListener(liveRingWatcher)
        etProtein?.addTextChangedListener(liveRingWatcher)
        etCarbs?.addTextChangedListener(liveRingWatcher)
        etFat?.addTextChangedListener(liveRingWatcher)
    }

    private fun startAnalysis() {
        if (!isViewAlive() || analyzer.isBusy()) {
            return
        }
        val uri = imageUri ?: return
        val context = requireContext()
        hasCompletedResult = false
        cancelledWhileLoading = false
        userManuallyEditedSummary = false
        replacingItemIndex = -1
        etFoodCatalogSearch?.setHint(R.string.food_scan_search_hint)

        layoutLoading?.visibility = View.VISIBLE
        layoutError?.visibility = View.GONE
        layoutResult?.visibility = View.GONE
        tvScanModeBadge?.setText(R.string.food_scan_engine_checking)
        startReticleAnimation()

        val english = LocaleHelper.isEnglish(context)
        analyzer.analyzePhoto(context, uri, english, object : FoodPhotoAnalyzer.Callback {
            override fun onSuccess(result: FoodAnalysisResult) {
                if (!isViewAlive()) {
                    return
                }
                hasCompletedResult = true
                stopReticleAnimation()
                bindResult(result)
            }

            override fun onError(error: FoodAnalysisResult.FoodAnalysisException) {
                if (!isViewAlive()) {
                    return
                }
                hasCompletedResult = true
                stopReticleAnimation()
                bindError(error)
            }
        })
    }

    private fun startReticleAnimation() {
        val overlay = ivScanReticleOverlay ?: return
        overlay.visibility = View.VISIBLE
        overlay.alpha = 1f
        val drawable = overlay.drawable
        if (drawable is Animatable) {
            drawable.start()
        }
    }

    private fun stopReticleAnimation() {
        val overlay = ivScanReticleOverlay ?: return
        val drawable = overlay.drawable
        if (drawable is Animatable) {
            drawable.stop()
        }
        overlay.animate()
            .alpha(0f)
            .setDuration(240L)
            .withEndAction {
                ivScanReticleOverlay?.visibility = View.GONE
            }
            .start()
    }

    private fun bindResult(result: FoodAnalysisResult) {
        layoutLoading?.visibility = View.GONE
        layoutError?.visibility = View.GONE
        layoutResult?.visibility = View.VISIBLE

        lastEngineType = result.engineType
        renderEngineBadge(result.engineType)
        renderNanoAvailabilityBanner(result.nanoAvailability)

        currentTopMatches = ArrayList(result.topMatches)
        editableItems.clear()
        if (!result.isUncertain && result.resolvedItems.isNotEmpty()) {
            val cap = min(FoodVisionJsonValidator.MAX_ITEMS, result.resolvedItems.size)
            for (i in 0 until cap) {
                editableItems.add(result.resolvedItems[i])
            }
        }

        if (result.isUncertain) {
            selectedTopMatchId = null
            baseFoodName = ""
            activeCategory = FoodCategory.MEAL
            baseServingGrams = 100
            baseCalories = 0.0
            baseProtein = 0.0
            baseCarbs = 0.0
            baseFat = 0.0
            currentMultiplier = 1.0f

            cardDetectedItems?.visibility = View.GONE
            cardPortionSlider?.visibility = View.GONE
            renderCategoryHeader()
            renderTopMatchChips()
            writeSummaryFields("", 0, 0.0, 0.0, 0.0, true)
            showUncertainState(true)
            return
        }

        showUncertainState(false)
        syncUiFromEditableItems(true)
    }

    private fun renderEngineBadge(engineType: FoodVisionEngine.EngineType) {
        if (!isViewAlive()) {
            return
        }
        if (engineType == FoodVisionEngine.EngineType.GEMINI_NANO) {
            tvScanModeBadge?.setText(R.string.food_scan_engine_nano)
        } else {
            tvScanModeBadge?.setText(R.string.food_scan_engine_labeling)
        }
    }

    private fun renderNanoAvailabilityBanner(availability: FoodVisionEngine.Availability) {
        val banner = cardNanoDownloadBanner
        if (!isViewAlive() || banner == null) {
            return
        }
        if (nanoDownloadInProgress) {
            banner.visibility = View.VISIBLE
            return
        }
        when (availability) {
            FoodVisionEngine.Availability.DOWNLOADABLE -> {
                banner.visibility = View.VISIBLE
                tvNanoBannerTitle?.setText(R.string.food_scan_nano_downloadable_title)
                tvNanoBannerDesc?.setText(R.string.food_scan_nano_downloadable_desc)
                pbNanoDownload?.visibility = View.GONE
                tvNanoDownloadProgress?.visibility = View.GONE
                btnNanoBannerAction?.apply {
                    visibility = View.VISIBLE
                    isEnabled = true
                    setText(R.string.food_scan_nano_download_btn)
                    setOnClickListener { confirmAndDownloadNano() }
                }
            }

            FoodVisionEngine.Availability.DOWNLOADING -> {
                banner.visibility = View.VISIBLE
                tvNanoBannerTitle?.setText(R.string.food_scan_nano_downloadable_title)
                tvNanoBannerDesc?.setText(R.string.food_scan_nano_downloading_status)
                pbNanoDownload?.apply {
                    visibility = View.VISIBLE
                    isIndeterminate = true
                }
                tvNanoDownloadProgress?.visibility = View.GONE
                btnNanoBannerAction?.visibility = View.GONE
            }

            else -> {
                banner.visibility = View.GONE
            }
        }
    }

    private fun confirmAndDownloadNano() {
        if (!isViewAlive() || nanoDownloadInProgress) {
            return
        }
        val context = requireContext()
        AlertDialog.Builder(context)
            .setTitle(R.string.food_scan_nano_confirm_title)
            .setMessage(R.string.food_scan_nano_confirm_msg)
            .setNegativeButton(R.string.common_cancel, null)
            .setPositiveButton(R.string.food_scan_nano_download_btn) { _, _ -> startNanoDownload() }
            .show()
    }

    private fun startNanoDownload() {
        if (!isViewAlive() || nanoDownloadInProgress) {
            return
        }
        nanoDownloadInProgress = true
        nanoDownloadTotalBytes = 0L
        cardNanoDownloadBanner?.visibility = View.VISIBLE
        pbNanoDownload?.apply {
            visibility = View.VISIBLE
            isIndeterminate = true
        }
        tvNanoDownloadProgress?.apply {
            visibility = View.VISIBLE
            setText(R.string.food_scan_nano_downloading_status)
        }
        btnNanoBannerAction?.isEnabled = false

        analyzer.downloadNanoModel(requireContext(), object : FoodVisionEngine.DownloadListener {
            override fun onStarted(totalBytes: Long) {
                if (!isViewAlive()) return
                nanoDownloadTotalBytes = max(0L, totalBytes)
                if (nanoDownloadTotalBytes > 0L) {
                    pbNanoDownload?.apply {
                        isIndeterminate = false
                        progress = 0
                    }
                }
            }

            override fun onProgress(downloadedBytes: Long) {
                if (!isViewAlive()) return
                val mb = downloadedBytes / (1024.0 * 1024.0)
                if (nanoDownloadTotalBytes > 0L) {
                    val pct = min(
                        100L,
                        ((downloadedBytes * 100.0) / nanoDownloadTotalBytes).roundToLong()
                    ).toInt()
                    pbNanoDownload?.apply {
                        isIndeterminate = false
                        progress = pct
                    }
                    tvNanoDownloadProgress?.text = getString(
                        R.string.food_scan_nano_download_progress,
                        pct,
                        mb
                    )
                } else {
                    pbNanoDownload?.isIndeterminate = true
                    tvNanoDownloadProgress?.text = getString(
                        R.string.food_scan_nano_download_progress_bytes,
                        mb
                    )
                }
            }

            override fun onCompleted() {
                nanoDownloadInProgress = false
                if (!isViewAlive()) return
                pbNanoDownload?.visibility = View.GONE
                tvNanoDownloadProgress?.apply {
                    visibility = View.VISIBLE
                    setText(R.string.food_scan_nano_download_ready)
                }
                btnNanoBannerAction?.apply {
                    visibility = View.VISIBLE
                    isEnabled = true
                    setText(R.string.food_scan_nano_reanalyze_btn)
                    setOnClickListener {
                        if (!analyzer.isBusy()) {
                            startAnalysis()
                        }
                    }
                }
            }

            override fun onFailed(reason: String) {
                nanoDownloadInProgress = false
                if (!isViewAlive()) return
                pbNanoDownload?.visibility = View.GONE
                tvNanoDownloadProgress?.apply {
                    visibility = View.VISIBLE
                    text = getString(R.string.food_scan_nano_download_failed, reason)
                }
                btnNanoBannerAction?.apply {
                    visibility = View.VISIBLE
                    isEnabled = true
                    setText(R.string.food_scan_nano_download_btn)
                }
            }
        })
    }

    private fun syncUiFromEditableItems(rebuildItemCards: Boolean) {
        if (!isViewAlive()) {
            return
        }
        val english = LocaleHelper.isEnglish(requireContext())
        val singleMatchedItem = editableItems.size == 1 && editableItems[0].matched
        val showTopMatchChips = singleMatchedItem &&
            lastEngineType == FoodVisionEngine.EngineType.LABELING_HSV &&
            currentTopMatches.isNotEmpty()

        if (singleMatchedItem) {
            val only = editableItems[0]
            val catalogItem = only.catalogItem
            selectedTopMatchId = catalogItem?.id
            activeCategory = catalogItem?.category ?: FoodCategory.MEAL
            baseFoodName = only.getDisplayName(english)
            baseServingGrams = if (catalogItem != null) max(1, catalogItem.servingGrams) else only.estimatedGrams
            baseCalories = catalogItem?.calories?.toDouble() ?: 0.0
            baseProtein = catalogItem?.proteinGrams ?: 0.0
            baseCarbs = catalogItem?.carbsGrams ?: 0.0
            baseFat = catalogItem?.fatGrams ?: 0.0
            cardPortionSlider?.visibility = View.VISIBLE
            val ratio = only.estimatedGrams.toFloat() / max(1, baseServingGrams).toFloat()
            val sliderVal = max(0.5f, min(3.0f, (ratio * 2f).roundToInt() / 2f))
            currentMultiplier = sliderVal
            sliderPortion?.value = sliderVal
            updatePortionChipStyles()
            tvPortionDescription?.text = getString(
                R.string.food_scan_portion_multiplier_format,
                String.format(Locale.US, "%.1fx", ratio),
                only.estimatedGrams
            )
        } else {
            selectedTopMatchId = null
            activeCategory = FoodCategory.MEAL
            for (item in editableItems) {
                if (item.catalogItem != null) {
                    activeCategory = item.catalogItem.category
                    break
                }
            }
            cardPortionSlider?.visibility = View.GONE
        }

        if (showTopMatchChips) {
            renderTopMatchChips()
        } else {
            tvTopMatchesHeader?.visibility = View.GONE
            chipGroupTopMatches?.visibility = View.GONE
        }

        renderCategoryHeader()
        if (rebuildItemCards) {
            renderInteractiveDetectedItems()
        }
        recomputeTotalsFromEditableItems(true)
    }

    private fun recomputeTotalsFromEditableItems(animateRing: Boolean) {
        if (!isViewAlive()) {
            return
        }
        val english = LocaleHelper.isEnglish(requireContext())
        var totalCalories = 0
        var totalProtein = 0.0
        var totalCarbs = 0.0
        var totalFat = 0.0
        var totalGrams = 0

        for (item in editableItems) {
            totalCalories += item.getCalories()
            totalProtein += item.getProteinGrams()
            totalCarbs += item.getCarbsGrams()
            totalFat += item.getFatGrams()
            totalGrams += item.estimatedGrams
        }

        totalProtein = roundOneDecimal(totalProtein)
        totalCarbs = roundOneDecimal(totalCarbs)
        totalFat = roundOneDecimal(totalFat)

        val summaryName = FoodCatalogResolver.buildSummaryName(editableItems, english)
        userManuallyEditedSummary = false
        writeSummaryFields(summaryName, totalCalories, totalProtein, totalCarbs, totalFat, animateRing)

        if (editableItems.size == 1 && editableItems[0].matched) {
            val only = editableItems[0]
            val ratio = only.estimatedGrams.toFloat() / max(1, baseServingGrams).toFloat()
            tvPortionDescription?.text = getString(
                R.string.food_scan_portion_multiplier_format,
                String.format(Locale.US, "%.1fx", ratio),
                totalGrams
            )
        }
    }

    private fun writeSummaryFields(
        name: String,
        calories: Int,
        protein: Double,
        carbs: Double,
        fat: Double,
        animateRing: Boolean
    ) {
        updatingFieldsProgrammatically = true
        etFoodName?.setText(name)
        etCalories?.setText(max(0, calories).toString())
        etProtein?.setText(formatMacro(protein))
        etCarbs?.setText(formatMacro(carbs))
        etFat?.setText(formatMacro(fat))
        updatingFieldsProgrammatically = false
        updateMacroRingVisual(protein, carbs, fat, calories.toDouble(), animateRing)
    }

    private fun renderInteractiveDetectedItems() {
        val container = layoutDetectedItems
        if (!isViewAlive() || container == null) {
            return
        }
        val context = requireContext()
        val english = LocaleHelper.isEnglish(context)
        container.removeAllViews()

        if (editableItems.isEmpty()) {
            cardDetectedItems?.visibility = View.GONE
            return
        }

        cardDetectedItems?.visibility = View.VISIBLE
        tvDetectedItemsHeader?.text = getString(R.string.food_scan_items_header, editableItems.size)

        val textPrimary = ContextCompat.getColor(context, R.color.text_primary)
        val textSecondary = ContextCompat.getColor(context, R.color.text_secondary)
        val accentNutrition = ContextCompat.getColor(context, R.color.accent_nutrition)
        val negativeColor = ContextCompat.getColor(context, R.color.negative_drop)
        val bgSecondary = ContextCompat.getColor(context, R.color.btn_secondary_bg)
        val strokeSecondary = ContextCompat.getColor(context, R.color.btn_secondary_stroke)
        val bgSelected = ColorUtils.setAlphaComponent(accentNutrition, 30)

        for (index in editableItems.indices) {
            val itemIdx = index
            val item = editableItems[itemIdx]

            val itemCard = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_input_rounded)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, if (index == editableItems.size - 1) 0 else dp(8))
                }
            }

            // Header row: Name + Remove button
            val headerRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val tvName = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                text = item.getDisplayName(english)
                setTextColor(textPrimary)
                textSize = 13.5f
                setTypeface(typeface, Typeface.BOLD)
            }
            headerRow.addView(tvName)

            val btnRemove = TextView(context).apply {
                text = "✕"
                contentDescription = getString(R.string.food_scan_item_remove_cd)
                setTextColor(textSecondary)
                textSize = 14f
                setPadding(dp(8), dp(2), dp(4), dp(2))
                setOnClickListener {
                    if (itemIdx < editableItems.size) {
                        HapticFeedbackHelper.timerAdjusted(context)
                        editableItems.removeAt(itemIdx)
                        if (replacingItemIndex == itemIdx) {
                            replacingItemIndex = -1
                            etFoodCatalogSearch?.setHint(R.string.food_scan_search_hint)
                        } else if (replacingItemIndex > itemIdx) {
                            replacingItemIndex--
                        }
                        if (editableItems.isEmpty()) {
                            showUncertainState(true)
                        }
                        syncUiFromEditableItems(true)
                    }
                }
            }
            headerRow.addView(btnRemove)
            itemCard.addView(headerRow)

            // Macros line (or unmatched banner + manual search button)
            val tvItemMacros = TextView(context).apply {
                textSize = 11.5f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, dp(3), 0, dp(6))
                }
            }

            if (!item.matched) {
                tvItemMacros.apply {
                    setText(R.string.food_scan_item_unmatched)
                    setTextColor(negativeColor)
                    setTypeface(typeface, Typeface.BOLD)
                }
                itemCard.addView(tvItemMacros)

                val btnFindCatalog = MaterialButton(context).apply {
                    isAllCaps = false
                    setText(R.string.food_scan_item_search_btn)
                    textSize = 12f
                    insetTop = 0
                    insetBottom = 0
                    minHeight = 0
                    cornerRadius = dp(8)
                    backgroundTintList = ColorStateList.valueOf(bgSelected)
                    setTextColor(accentNutrition)
                    strokeColor = ColorStateList.valueOf(accentNutrition)
                    strokeWidth = dp(1)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        dp(34)
                    ).apply {
                        setMargins(0, 0, 0, dp(4))
                    }
                    setOnClickListener { beginReplacingItem(itemIdx, item.detectedName) }
                }
                itemCard.addView(btnFindCatalog)
            } else {
                tvItemMacros.apply {
                    text = formatItemMacros(item)
                    setTextColor(textSecondary)
                }
                itemCard.addView(tvItemMacros)

                // Editable grams row: [-25g] [EditText grams] g [+25g]
                val gramsRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }

                val btnMinus = createCompactGramStepButton(context, "-25")
                val btnPlus = createCompactGramStepButton(context, "+25")

                val etGrams = EditText(context).apply {
                    setBackgroundResource(R.drawable.bg_input_rounded)
                    inputType = InputType.TYPE_CLASS_NUMBER
                    gravity = Gravity.CENTER
                    setText(item.estimatedGrams.toString())
                    setTextColor(textPrimary)
                    textSize = 13f
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    layoutParams = LinearLayout.LayoutParams(dp(72), dp(34)).apply {
                        setMargins(dp(6), 0, dp(4), 0)
                    }
                }

                val tvUnit = TextView(context).apply {
                    setText(R.string.food_scan_item_grams_unit)
                    setTextColor(textSecondary)
                    textSize = 12.5f
                    setPadding(0, 0, dp(6), 0)
                }

                var syncingField = false
                etGrams.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

                    override fun afterTextChanged(s: Editable?) {
                        if (syncingField || itemIdx >= editableItems.size) {
                            return
                        }
                        val parsedGrams = parsePositiveIntSafe(s?.toString(), 0)
                        if (parsedGrams <= 0) {
                            return
                        }
                        val clamped = min(FoodVisionJsonValidator.MAX_ESTIMATED_GRAMS, parsedGrams)
                        val updated = editableItems[itemIdx].withGrams(clamped)
                        editableItems[itemIdx] = updated
                        tvItemMacros.text = formatItemMacros(updated)
                        recomputeTotalsFromEditableItems(false)
                    }
                })

                btnMinus.setOnClickListener {
                    if (itemIdx >= editableItems.size) return@setOnClickListener
                    HapticFeedbackHelper.timerAdjusted(context)
                    val next = max(10, editableItems[itemIdx].estimatedGrams - 25)
                    val updated = editableItems[itemIdx].withGrams(next)
                    editableItems[itemIdx] = updated
                    syncingField = true
                    etGrams.setText(next.toString())
                    etGrams.setSelection(etGrams.text.length)
                    syncingField = false
                    tvItemMacros.text = formatItemMacros(updated)
                    recomputeTotalsFromEditableItems(true)
                }

                btnPlus.setOnClickListener {
                    if (itemIdx >= editableItems.size) return@setOnClickListener
                    HapticFeedbackHelper.timerAdjusted(context)
                    val next = min(
                        FoodVisionJsonValidator.MAX_ESTIMATED_GRAMS,
                        editableItems[itemIdx].estimatedGrams + 25
                    )
                    val updated = editableItems[itemIdx].withGrams(next)
                    editableItems[itemIdx] = updated
                    syncingField = true
                    etGrams.setText(next.toString())
                    etGrams.setSelection(etGrams.text.length)
                    syncingField = false
                    tvItemMacros.text = formatItemMacros(updated)
                    recomputeTotalsFromEditableItems(true)
                }

                gramsRow.addView(btnMinus)
                gramsRow.addView(etGrams)
                gramsRow.addView(tvUnit)
                gramsRow.addView(btnPlus)
                itemCard.addView(gramsRow)
            }

            // Per-item close catalog alternatives for instant disambiguation
            val showAlternatives = item.alternatives.isNotEmpty() &&
                (!item.matched || item.alternatives.size > 1) &&
                !(editableItems.size == 1 &&
                    lastEngineType == FoodVisionEngine.EngineType.LABELING_HSV &&
                    item.matched)
            if (showAlternatives) {
                val tvAltLabel = TextView(context).apply {
                    setText(R.string.food_scan_item_alternatives_label)
                    setTextColor(textSecondary)
                    textSize = 11f
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, dp(6), 0, dp(4))
                    }
                }
                itemCard.addView(tvAltLabel)

                val altScroll = HorizontalScrollView(context).apply {
                    isHorizontalScrollBarEnabled = false
                }
                val altRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                }

                for (alt in item.alternatives) {
                    val isCurrent = item.catalogItem != null && item.catalogItem.id == alt.id
                    val chip = Chip(context).apply {
                        text = alt.getLocalizedName(english)
                        isAllCaps = false
                        textSize = 11.5f
                        setEnsureMinTouchTargetSize(false)
                        chipCornerRadius = dp(10).toFloat()
                        chipStrokeWidth = dp(if (isCurrent) 2 else 1).toFloat()
                        chipStrokeColor = ColorStateList.valueOf(
                            if (isCurrent) accentNutrition else strokeSecondary
                        )
                        chipBackgroundColor = ColorStateList.valueOf(
                            if (isCurrent) bgSelected else bgSecondary
                        )
                        setTextColor(if (isCurrent) accentNutrition else textPrimary)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, 0, dp(6), 0)
                        }
                        setOnClickListener {
                            if (itemIdx < editableItems.size) {
                                HapticFeedbackHelper.timerAdjusted(context)
                                editableItems[itemIdx] =
                                    editableItems[itemIdx].withCatalogItem(alt, false)
                                syncUiFromEditableItems(true)
                            }
                        }
                    }
                    altRow.addView(chip)
                }
                altScroll.addView(altRow)
                itemCard.addView(altScroll)
            }

            container.addView(itemCard)
        }
    }

    private fun createCompactGramStepButton(context: Context, label: String): MaterialButton {
        val btn = MaterialButton(context).apply {
            isAllCaps = false
            text = label
            textSize = 11.5f
            insetTop = 0
            insetBottom = 0
            minWidth = 0
            minHeight = 0
            setPadding(dp(10), 0, dp(10), 0)
            cornerRadius = dp(8)
            backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
            setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text))
            setStrokeColorResource(R.color.btn_secondary_stroke)
            strokeWidth = dp(1)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34))
        }
        UiHelper.attachPressAnimation(btn)
        return btn
    }

    private fun formatItemMacros(item: FoodAnalysisResult.ResolvedFoodItem): String = getString(
        R.string.nutrition_meal_details,
        item.getCalories().toDouble(),
        item.getProteinGrams(),
        item.getCarbsGrams(),
        item.getFatGrams()
    )

    private fun beginReplacingItem(index: Int, detectedName: String) {
        if (!isViewAlive()) {
            return
        }
        replacingItemIndex = index
        etFoodCatalogSearch?.apply {
            hint = getString(R.string.food_scan_search_replace_hint, detectedName)
            requestFocus()
            val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun showUncertainState(uncertain: Boolean) {
        val banner = tvUncertainBanner ?: return
        banner.visibility = if (uncertain) View.VISIBLE else View.GONE
        val search = etFoodCatalogSearch
        if (uncertain && search != null) {
            search.post {
                val activeSearch = etFoodCatalogSearch
                if (!isViewAlive() || activeSearch == null) {
                    return@post
                }
                activeSearch.requestFocus()
                val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(activeSearch, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun selectCatalogItem(item: FoodCatalogItem, appendToPlate: Boolean) {
        if (!isViewAlive()) {
            return
        }
        showUncertainState(false)
        val english = LocaleHelper.isEnglish(requireContext())

        if (replacingItemIndex in editableItems.indices) {
            val current = editableItems[replacingItemIndex]
            editableItems[replacingItemIndex] = current.withCatalogItem(item, false)
            replacingItemIndex = -1
            etFoodCatalogSearch?.setHint(R.string.food_scan_search_hint)
            syncUiFromEditableItems(true)
            return
        }

        if (appendToPlate && editableItems.size < FoodVisionJsonValidator.MAX_ITEMS) {
            editableItems.add(
                FoodAnalysisResult.ResolvedFoodItem(
                    item.getLocalizedName(english),
                    item,
                    max(1, item.servingGrams),
                    1.0,
                    100.0,
                    listOf(item)
                )
            )
            syncUiFromEditableItems(true)
            return
        }

        // Single-dish replace
        editableItems.clear()
        editableItems.add(
            FoodAnalysisResult.ResolvedFoodItem(
                item.getLocalizedName(english),
                item,
                max(1, item.servingGrams),
                1.0,
                100.0,
                if (currentTopMatches.isEmpty()) listOf(item) else currentTopMatches
            )
        )
        syncUiFromEditableItems(true)
    }

    private fun applyPortionMultiplier(multiplier: Float, syncSlider: Boolean) {
        if (!isViewAlive()) {
            return
        }
        val clamped = max(0.5f, min(3.0f, (multiplier * 2f).roundToInt() / 2f))
        currentMultiplier = clamped

        if (syncSlider) {
            sliderPortion?.value = clamped
        }
        updatePortionChipStyles()

        val scaledGrams = max(1, (baseServingGrams * clamped).roundToInt())
        if (editableItems.size == 1 && editableItems[0].matched) {
            editableItems[0] = editableItems[0].withGrams(scaledGrams)
            renderInteractiveDetectedItems()
            recomputeTotalsFromEditableItems(true)
            return
        }

        val scaledCalories = max(0, (baseCalories * clamped).roundToInt())
        val scaledProtein = roundOneDecimal(baseProtein * clamped)
        val scaledCarbs = roundOneDecimal(baseCarbs * clamped)
        val scaledFat = roundOneDecimal(baseFat * clamped)

        tvPortionDescription?.text = getString(
            R.string.food_scan_portion_multiplier_format,
            String.format(Locale.US, "%.1fx", clamped),
            scaledGrams
        )

        writeSummaryFields(baseFoodName, scaledCalories, scaledProtein, scaledCarbs, scaledFat, true)
    }

    private fun updateMacroRingVisual(
        protein: Double,
        carbs: Double,
        fat: Double,
        calories: Double,
        animate: Boolean
    ) {
        val ring = macroRingScan
        if (!isViewAlive() || ring == null) {
            return
        }
        ring.setMacros(protein, carbs, fat, calories, animate)
        val pct = MacroRingView.computePercentages(protein, carbs, fat)
        tvScanProteinLegend?.text = getString(
            R.string.macro_ring_legend_format,
            getString(R.string.nutrition_protein),
            pct.proteinPercent,
            formatMacro(protein)
        )
        tvScanCarbsLegend?.text = getString(
            R.string.macro_ring_legend_format,
            getString(R.string.nutrition_carbs),
            pct.carbsPercent,
            formatMacro(carbs)
        )
        tvScanFatLegend?.text = getString(
            R.string.macro_ring_legend_format,
            getString(R.string.nutrition_fat),
            pct.fatPercent,
            formatMacro(fat)
        )
    }

    private fun renderCategoryHeader() {
        if (!isViewAlive()) {
            return
        }
        val context = requireContext()
        val accent = ContextCompat.getColor(context, activeCategory.accentColorRes)
        val rawIcon = ContextCompat.getDrawable(context, activeCategory.iconRes)
        if (rawIcon != null) {
            val wrapped = DrawableCompat.wrap(rawIcon.mutate())
            DrawableCompat.setTint(wrapped, accent)
            ivScanCategoryIcon?.setImageDrawable(wrapped)
        }
        tvScanCategoryLabel?.setText(activeCategory.labelRes)
    }

    private fun renderTopMatchChips() {
        val chipGroup = chipGroupTopMatches
        if (!isViewAlive() || chipGroup == null) {
            return
        }
        val context = requireContext()
        val english = LocaleHelper.isEnglish(context)
        chipGroup.removeAllViews()

        if (currentTopMatches.isEmpty()) {
            tvTopMatchesHeader?.visibility = View.GONE
            chipGroup.visibility = View.GONE
            return
        }

        tvTopMatchesHeader?.visibility = View.VISIBLE
        chipGroup.visibility = View.VISIBLE

        val accentNutrition = ContextCompat.getColor(context, R.color.accent_nutrition)
        val bgSelected = ColorUtils.setAlphaComponent(accentNutrition, 32)
        val bgUnselected = ContextCompat.getColor(context, R.color.btn_secondary_bg)
        val strokeUnselected = ContextCompat.getColor(context, R.color.btn_secondary_stroke)
        val textPrimary = ContextCompat.getColor(context, R.color.text_primary)

        val maxChips = min(OfflineFoodMatcher.DEFAULT_TOP_CANDIDATES, currentTopMatches.size)
        for (i in 0 until maxChips) {
            val item = currentTopMatches[i]
            val selected = item.id == selectedTopMatchId

            val chip = Chip(context).apply {
                text = "${item.getLocalizedName(english)} · ${item.calories} kcal"
                isCheckable = true
                isChecked = selected
                isCheckedIconVisible = false
                isAllCaps = false
                textSize = 12f
                chipCornerRadius = dp(12).toFloat()
                chipStrokeWidth = dp(if (selected) 2 else 1).toFloat()
                chipStrokeColor = ColorStateList.valueOf(
                    if (selected) accentNutrition else strokeUnselected
                )
                chipBackgroundColor = ColorStateList.valueOf(
                    if (selected) bgSelected else bgUnselected
                )
                setTextColor(if (selected) accentNutrition else textPrimary)
                setTypeface(typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setEnsureMinTouchTargetSize(false)
                setOnClickListener {
                    HapticFeedbackHelper.timerAdjusted(context)
                    selectCatalogItem(item, false)
                }
            }
            chipGroup.addView(chip)
        }
    }

    private fun renderSearchResults(query: String) {
        val container = layoutSearchResults
        if (!isViewAlive() || container == null) {
            return
        }
        val clean = query.trim()
        container.removeAllViews()
        if (clean.isEmpty()) {
            container.visibility = View.GONE
            return
        }

        val context = requireContext()
        val english = LocaleHelper.isEnglish(context)
        val matches = OfflineFoodMatcher.searchByText(fullCatalog, clean, english, 6)
        if (matches.isEmpty()) {
            val empty = TextView(context).apply {
                setText(R.string.food_scan_search_empty)
                setTextColor(ContextCompat.getColor(context, R.color.text_muted))
                textSize = 12.5f
                setPadding(dp(10), dp(8), dp(10), dp(8))
            }
            container.addView(empty)
            container.visibility = View.VISIBLE
            return
        }

        val textPrimary = ContextCompat.getColor(context, R.color.text_primary)
        val textSecondary = ContextCompat.getColor(context, R.color.text_secondary)
        val accent = ContextCompat.getColor(context, R.color.accent_nutrition)
        val canAddToPlate = replacingItemIndex < 0 &&
            editableItems.isNotEmpty() &&
            editableItems.size < FoodVisionJsonValidator.MAX_ITEMS

        for (item in matches) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(8))
            }

            val icon = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                    setMargins(0, 0, dp(10), 0)
                }
                val rawIcon = ContextCompat.getDrawable(context, item.category.iconRes)
                if (rawIcon != null) {
                    val wrapped = DrawableCompat.wrap(rawIcon.mutate())
                    DrawableCompat.setTint(
                        wrapped,
                        ContextCompat.getColor(context, item.category.accentColorRes)
                    )
                    setImageDrawable(wrapped)
                }
            }

            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            val tvTitle = TextView(context).apply {
                text = item.getLocalizedName(english)
                setTextColor(textPrimary)
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
            }

            val tvDetail = TextView(context).apply {
                text = getString(
                    R.string.nutrition_meal_details,
                    item.calories.toDouble(),
                    item.proteinGrams,
                    item.carbsGrams,
                    item.fatGrams
                )
                setTextColor(textSecondary)
                textSize = 11f
            }

            col.addView(tvTitle)
            col.addView(tvDetail)

            val tvPick = TextView(context).apply {
                setText(R.string.food_scan_search_pick)
                setTextColor(accent)
                textSize = 11.5f
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(6), dp(4), dp(4), dp(4))
            }

            row.addView(icon)
            row.addView(col)
            row.addView(tvPick)

            if (canAddToPlate) {
                val tvAdd = TextView(context).apply {
                    text = "+ ${getString(R.string.food_scan_search_add_btn)}"
                    setTextColor(textPrimary)
                    textSize = 11.5f
                    setTypeface(typeface, Typeface.BOLD)
                    setPadding(dp(10), dp(4), dp(4), dp(4))
                    setOnClickListener {
                        HapticFeedbackHelper.timerAdjusted(context)
                        selectCatalogItem(item, true)
                        etFoodCatalogSearch?.setText("")
                        container.visibility = View.GONE
                    }
                }
                row.addView(tvAdd)
            }

            row.setOnClickListener {
                HapticFeedbackHelper.timerAdjusted(context)
                selectCatalogItem(item, false)
                etFoodCatalogSearch?.setText("")
                container.visibility = View.GONE
            }
            container.addView(row)
        }
        container.visibility = View.VISIBLE
    }

    private fun updatePortionChipStyles() {
        val small = btnPortionSmall
        val normal = btnPortionNormal
        val large = btnPortionLarge
        if (!isViewAlive() || small == null || normal == null || large == null) {
            return
        }
        stylePortionChip(small, abs(currentMultiplier - 0.5f) < 0.05f)
        stylePortionChip(normal, abs(currentMultiplier - 1.0f) < 0.05f)
        stylePortionChip(large, abs(currentMultiplier - 1.5f) < 0.05f)
    }

    private fun stylePortionChip(chip: MaterialButton, active: Boolean) {
        val context = requireContext()
        if (active) {
            chip.setTypeface(chip.typeface, Typeface.BOLD)
            chip.backgroundTintList = ContextCompat.getColorStateList(context, R.color.accent_nutrition)
            chip.setTextColor(ContextCompat.getColor(context, R.color.on_accent_nutrition))
            chip.strokeWidth = 0
        } else {
            chip.setTypeface(Typeface.DEFAULT, Typeface.NORMAL)
            chip.backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_secondary_bg)
            chip.setTextColor(ContextCompat.getColor(context, R.color.btn_secondary_text))
            chip.setStrokeColorResource(R.color.btn_secondary_stroke)
            chip.strokeWidth = dp(1)
        }
    }

    private fun bindError(error: FoodAnalysisResult.FoodAnalysisException) {
        layoutLoading?.visibility = View.GONE
        layoutResult?.visibility = View.GONE
        layoutError?.visibility = View.VISIBLE

        val messageRes = if (error.errorType == FoodAnalysisResult.ErrorType.IMAGE_ERROR) {
            R.string.food_scan_error_image
        } else {
            R.string.food_scan_error_generic
        }
        tvErrorMessage?.setText(messageRes)
    }

    private fun renderMealTypePills() {
        val container = layoutMealTypePills
        if (!isViewAlive() || container == null) {
            return
        }
        val context = requireContext()
        container.removeAllViews()

        if (mealGroups.isNotEmpty()) {
            for (group in mealGroups) {
                val active = group.uuid == selectedMealGroupKey
                addOptionPill(container, group.getLocalizedDisplayName(context), active) {
                    selectedMealGroupKey = group.uuid
                    renderMealTypePills()
                }
            }
        } else {
            for (type in MealType.values()) {
                val active = type.name == selectedMealGroupKey
                addOptionPill(container, getString(type.labelRes), active) {
                    selectedMealGroupKey = type.name
                    renderMealTypePills()
                }
            }
        }
    }

    private fun renderMealTagPills() {
        val container = layoutScanMealTags
        if (!isViewAlive() || container == null) {
            return
        }
        container.removeAllViews()
        for (tag in MealTag.selectableTags()) {
            val active = tag == selectedMealTag
            addOptionPill(container, getString(tag.labelRes), active) {
                selectedMealTag = if (selectedMealTag == tag) MealTag.NONE else tag
                renderMealTagPills()
            }
        }
    }

    private fun addOptionPill(
        container: LinearLayout,
        label: String,
        active: Boolean,
        listener: View.OnClickListener
    ) {
        val context = requireContext()
        val pill = MaterialButton(context).apply {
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
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(34)
            ).apply {
                setMargins(0, 0, dp(6), 0)
            }
            setOnClickListener(listener)
        }
        stylePortionChip(pill, active)
        UiHelper.attachPressAnimation(pill)
        container.addView(pill)
    }

    private fun saveMeal() {
        if (!isViewAlive()) {
            return
        }
        val context = requireContext()
        val english = LocaleHelper.isEnglish(context)
        try {
            if (!userManuallyEditedSummary && editableItems.size > 1) {
                val matchedToSave = editableItems.filter { it.matched }
                if (matchedToSave.isEmpty()) {
                    UiHelper.showToast(context, getString(R.string.food_scan_unmatched_save_warning))
                    return
                }
                for (item in matchedToSave) {
                    val loggedName = "${item.getDisplayName(english)} (~${item.estimatedGrams} g)"
                    nutritionViewModel.addMeal(
                        selectedMealGroupKey,
                        loggedName,
                        item.getCalories().toDouble(),
                        item.getProteinGrams(),
                        item.getCarbsGrams(),
                        item.getFatGrams(),
                        targetDateEpoch,
                        selectedMealTag.storageKey
                    )
                }
                nutritionViewModel.setSelectedDate(targetDateEpoch)
                HapticFeedbackHelper.setCompleted(context)
                UiHelper.vibrateSuccess(context)
                UiHelper.showToast(
                    context,
                    getString(R.string.food_scan_saved_multi_toast, matchedToSave.size)
                )
                dismiss()
                return
            }

            val foodName = etFoodName?.text?.toString()?.trim() ?: ""
            if (foodName.isEmpty()) {
                throw IllegalArgumentException(getString(R.string.nutrition_error_food_required))
            }
            val cal = readNonNegative(etCalories, getString(R.string.nutrition_calories))
            val pro = readNonNegative(etProtein, getString(R.string.nutrition_protein))
            val carb = readNonNegative(etCarbs, getString(R.string.nutrition_carbs))
            val fat = readNonNegative(etFat, getString(R.string.nutrition_fat))

            if (!userManuallyEditedSummary &&
                editableItems.size == 1 &&
                !editableItems[0].matched &&
                cal == 0.0 && pro == 0.0 && carb == 0.0 && fat == 0.0
            ) {
                UiHelper.showToast(context, getString(R.string.food_scan_unmatched_save_warning))
                return
            }

            nutritionViewModel.addMeal(
                selectedMealGroupKey,
                foodName,
                cal,
                pro,
                carb,
                fat,
                targetDateEpoch,
                selectedMealTag.storageKey
            )
            nutritionViewModel.setSelectedDate(targetDateEpoch)
            HapticFeedbackHelper.setCompleted(context)
            UiHelper.vibrateSuccess(context)
            UiHelper.showToast(context, getString(R.string.food_scan_saved_toast, foodName))
            dismiss()
        } catch (exception: IllegalArgumentException) {
            UiHelper.showToast(context, exception.message)
        }
    }

    private fun readNonNegative(field: EditText?, label: String): Double {
        val raw = field?.text?.toString()?.trim()?.replace(',', '.') ?: ""
        return try {
            val value = raw.toDouble()
            if (!value.isFinite()) {
                throw NumberFormatException()
            }
            if (value < 0) {
                throw IllegalArgumentException(getString(R.string.nutrition_error_non_negative, label))
            }
            value
        } catch (_: NumberFormatException) {
            throw IllegalArgumentException(getString(R.string.nutrition_error_invalid_number, label))
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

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

        private fun parseDoubleSafe(raw: String?, fallback: Double): Double {
            if (raw.isNullOrBlank()) {
                return fallback
            }
            return try {
                val parsed = raw.trim().replace(',', '.').toDouble()
                if (parsed.isFinite() && parsed >= 0.0) parsed else fallback
            } catch (_: NumberFormatException) {
                fallback
            }
        }

        private fun parsePositiveIntSafe(raw: String?, fallback: Int): Int {
            if (raw.isNullOrBlank()) {
                return fallback
            }
            return try {
                val parsed = raw.trim().toInt()
                if (parsed > 0) parsed else fallback
            } catch (_: NumberFormatException) {
                fallback
            }
        }

        private fun roundOneDecimal(value: Double): Double =
            (max(0.0, value) * 10.0).roundToLong() / 10.0

        private fun formatMacro(value: Double): String {
            if (abs(value - Math.rint(value)) < 0.05) {
                return value.roundToInt().toString()
            }
            return String.format(Locale.US, "%.1f", value)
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
