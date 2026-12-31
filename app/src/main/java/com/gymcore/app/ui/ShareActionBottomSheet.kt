package com.gymcore.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.gymcore.app.R
import com.gymcore.app.data.local.AppDatabase
import com.gymcore.app.data.repository.GymRepository
import com.gymcore.app.export.ReportExportManager
import com.gymcore.app.models.AnalyticsData
import com.gymcore.app.models.NutritionGoals
import com.gymcore.app.share.ShareLinkCodec
import com.gymcore.app.util.DateTimeFormatHelper
import com.gymcore.app.utils.DialogInsetsHelper
import com.gymcore.app.utils.HapticFeedbackHelper
import com.gymcore.app.utils.LocaleHelper
import com.gymcore.app.utils.ThemePreferences
import com.gymcore.app.utils.UiHelper
import com.gymcore.app.utils.UnitConverter
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

class ShareActionBottomSheet : BottomSheetDialogFragment() {

    enum class ModuleAccent {
        WORKOUT, NUTRITION, ANALYTICS, PRO
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var payload: ShareLinkCodec.SharePayload
    private var moduleAccent: ModuleAccent = ModuleAccent.WORKOUT
    private var routineId = -1L
    private var anchorDateEpoch = 0L
    private var selectedNutritionPeriod = ReportExportManager.NutritionExportPeriod.DAY
    private var selectedWeightUnit = UnitConverter.UNIT_KG
    private var nutritionGoals: NutritionGoals? = null
    private var sessionVolumes: List<AnalyticsData.SessionVolume>? = null

    private lateinit var layoutMeta: android.widget.LinearLayout
    private lateinit var tvBusyStatus: TextView
    private lateinit var btnShareLink: MaterialButton
    private lateinit var btnCopyLink: MaterialButton
    private lateinit var btnExportPdf: MaterialButton
    private lateinit var btnDownloadPdf: MaterialButton
    private lateinit var btnExportExcel: MaterialButton
    private lateinit var btnDownloadExcel: MaterialButton
    private lateinit var btnPrintPdf: MaterialButton
    private var btnReportUnitKg: MaterialButton? = null
    private var btnReportUnitLb: MaterialButton? = null
    private var periodButtons: List<Pair<ReportExportManager.NutritionExportPeriod, MaterialButton>> = emptyList()

    override fun getTheme(): Int = R.style.ThemeOverlay_GymCore_BottomSheetDialog

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.bottom_sheet_share_action, container, false)

    override fun onStart() {
        super.onStart()
        val inner = view?.findViewById<View>(R.id.layoutShareActionInner)
        DialogInsetsHelper.configureBottomSheet(dialog, inner)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val context = requireContext()
        HapticFeedbackHelper.enableGlobalTouchHaptics(view)

        val args = arguments
        val token = args?.getString(ARG_TOKEN)
        routineId = args?.getLong(ARG_ROUTINE_ID, -1L) ?: -1L
        anchorDateEpoch = args?.getLong(ARG_ANCHOR_DATE_EPOCH, System.currentTimeMillis()) ?: System.currentTimeMillis()
        if (token.isNullOrEmpty()) {
            dismiss()
            return
        }
        try {
            payload = ShareLinkCodec.decodeFromToken(token)
        } catch (_: IllegalArgumentException) {
            UiHelper.showToast(context, getString(R.string.share_error_export))
            dismiss()
            return
        }

        if (args.getBoolean(ARG_HAS_GOALS, false)) {
            nutritionGoals = NutritionGoals(
                args.getDouble(ARG_GOAL_CAL, 2000.0),
                args.getDouble(ARG_GOAL_PRO, 150.0),
                args.getDouble(ARG_GOAL_CARB, 250.0),
                args.getDouble(ARG_GOAL_FAT, 70.0)
            )
        }
        args.getString(ARG_VOLUMES_JSON)?.let {
            sessionVolumes = deserializeVolumes(it)
        }

        layoutMeta = view.findViewById(R.id.layoutShareActionMeta)
        tvBusyStatus = view.findViewById(R.id.tvShareBusyStatus)
        tvBusyStatus = view.findViewById(R.id.tvShareBusyStatus)
        btnShareLink = view.findViewById(R.id.btnShareInteractiveLink)
        btnCopyLink = view.findViewById(R.id.btnCopyInteractiveLink)
        btnExportPdf = view.findViewById(R.id.btnExportPdf)
        btnDownloadPdf = view.findViewById(R.id.btnDownloadPdf)
        btnExportExcel = view.findViewById(R.id.btnExportExcel)
        btnDownloadExcel = view.findViewById(R.id.btnDownloadExcel)
        btnPrintPdf = view.findViewById(R.id.btnPrintPdf)

        bindMetaLines(args.getString(ARG_SUBTITLE, ""))

        val explicitAccent = args.getString(ARG_MODULE_ACCENT)?.let { raw ->
            try { ModuleAccent.valueOf(raw) } catch (_: IllegalArgumentException) { null }
        }
        moduleAccent = explicitAccent ?: when (payload.type) {
            ShareLinkCodec.PayloadType.ANALYTICS, ShareLinkCodec.PayloadType.PR -> ModuleAccent.ANALYTICS
            ShareLinkCodec.PayloadType.NUTRITION -> ModuleAccent.NUTRITION
            else -> ModuleAccent.WORKOUT
        }
        applyModuleAccentToPrimaryButton()

        selectedWeightUnit = UnitConverter.getPreferredUnit(context)
        val weightUnitRow = view.findViewById<View>(R.id.layoutWeightUnitSelector)
        btnReportUnitKg = view.findViewById(R.id.btnReportUnitKg)
        btnReportUnitLb = view.findViewById(R.id.btnReportUnitLb)
        if (payload.type != ShareLinkCodec.PayloadType.NUTRITION) {
            weightUnitRow.visibility = View.VISIBLE
            btnReportUnitKg?.setOnClickListener {
                selectedWeightUnit = UnitConverter.UNIT_KG
                styleWeightUnitButtons()
            }
            btnReportUnitLb?.setOnClickListener {
                selectedWeightUnit = UnitConverter.UNIT_LB
                styleWeightUnitButtons()
            }
            styleWeightUnitButtons()
        }

        if (payload.type == ShareLinkCodec.PayloadType.NUTRITION) {
            val periodRow = view.findViewById<View>(R.id.layoutNutritionPeriodSelector)
            periodRow.visibility = View.VISIBLE
            btnPrintPdf.visibility = View.VISIBLE
            periodButtons = listOf(
                ReportExportManager.NutritionExportPeriod.DAY to view.findViewById(R.id.btnPeriodDay),
                ReportExportManager.NutritionExportPeriod.WEEK to view.findViewById(R.id.btnPeriodWeek),
                ReportExportManager.NutritionExportPeriod.MONTH to view.findViewById(R.id.btnPeriodMonth),
                ReportExportManager.NutritionExportPeriod.YEAR to view.findViewById(R.id.btnPeriodYear)
            )
            for ((period, btn) in periodButtons) {
                btn.setOnClickListener {
                    selectedNutritionPeriod = period
                    styleNutritionPeriodButtons()
                }
            }
            styleNutritionPeriodButtons()
            stylePrintButton()
        }

        UiHelper.attachPressAnimation(
            btnShareLink, btnCopyLink, btnExportPdf, btnDownloadPdf, btnExportExcel, btnDownloadExcel, btnPrintPdf
        )

        btnShareLink.setOnClickListener { sendInteractiveLink() }
        btnCopyLink.setOnClickListener { copyInteractiveLink() }
        btnExportPdf.setOnClickListener { showPdfThemeChooserAndExport(saveToDownloadsOnly = false) }
        btnDownloadPdf.setOnClickListener { showPdfThemeChooserAndExport(saveToDownloadsOnly = true) }
        btnExportExcel.setOnClickListener { runExport(isPdf = false, saveToDownloadsOnly = false) }
        btnDownloadExcel.setOnClickListener { runExport(isPdf = false, saveToDownloadsOnly = true) }
        btnPrintPdf.setOnClickListener { runNutritionPrint() }
    }

    private fun bindMetaLines(raw: String) {
        val ctx = requireContext()
        layoutMeta.removeAllViews()
        val rawLines = if (raw.contains('\n')) {
            raw.split('\n')
        } else if (raw.contains('·')) {
            raw.split('·')
        } else {
            listOf(raw)
        }
        val cleanLines = rawLines.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanLines.isEmpty()) {
            layoutMeta.visibility = View.GONE
            return
        }
        layoutMeta.visibility = View.VISIBLE
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()
        val labelColor = ContextCompat.getColor(ctx, R.color.text_muted)
        val valueColor = ContextCompat.getColor(ctx, R.color.text_primary)

        cleanLines.forEachIndexed { idx, line ->
            val row = android.widget.LinearLayout(ctx).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx < cleanLines.lastIndex) bottomMargin = dp(4)
                }
            }
            val colonIdx = line.indexOf(':')
            if (colonIdx in 1 until line.lastIndex) {
                val labelText = line.substring(0, colonIdx).trim() + ":"
                val valueText = line.substring(colonIdx + 1).trim()
                row.addView(TextView(ctx).apply {
                    text = labelText
                    setTextColor(labelColor)
                    textSize = 13f
                    layoutParams = android.widget.LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                    ).apply { marginEnd = dp(8) }
                })
                row.addView(TextView(ctx).apply {
                    text = valueText
                    setTextColor(valueColor)
                    textSize = 13f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    gravity = android.view.Gravity.END
                })
            } else {
                row.addView(TextView(ctx).apply {
                    text = line
                    setTextColor(valueColor)
                    textSize = 13f
                    setLineSpacing(0f, 1.15f)
                })
            }
            layoutMeta.addView(row)
        }
    }

    private fun resolveAccentColorRes(): Int = when (moduleAccent) {
        ModuleAccent.ANALYTICS -> R.color.accent_analytics
        ModuleAccent.NUTRITION -> R.color.accent_nutrition
        ModuleAccent.PRO -> R.color.accent_pro
        ModuleAccent.WORKOUT -> R.color.accent_workout
    }

    private fun applyModuleAccentToPrimaryButton() {
        val ctx = requireContext()
        val accentRes = resolveAccentColorRes()
        val accentState = ContextCompat.getColorStateList(ctx, accentRes)
        val onAccent = if (moduleAccent == ModuleAccent.PRO) {
            0xFF09090B.toInt()
        } else {
            ContextCompat.getColor(ctx, R.color.bg_dark)
        }
        btnShareLink.backgroundTintList = accentState
        btnShareLink.setTextColor(onAccent)
        btnShareLink.iconTint = android.content.res.ColorStateList.valueOf(onAccent)
    }

    private fun styleWeightUnitButtons() {
        val ctx = requireContext()
        val accentRes = resolveAccentColorRes()
        val activeBg = ContextCompat.getColorStateList(ctx, accentRes)
        val activeText = if (moduleAccent == ModuleAccent.PRO) {
            0xFF09090B.toInt()
        } else {
            ContextCompat.getColor(ctx, R.color.bg_dark)
        }
        val idleBg = ContextCompat.getColorStateList(ctx, R.color.btn_secondary_bg)
        val idleText = ContextCompat.getColor(ctx, R.color.btn_secondary_text)
        val idleStroke = ContextCompat.getColorStateList(ctx, R.color.btn_secondary_stroke)
        val strokePx = (resources.displayMetrics.density).toInt().coerceAtLeast(1)

        val isKg = UnitConverter.UNIT_KG == selectedWeightUnit
        btnReportUnitKg?.apply {
            backgroundTintList = if (isKg) activeBg else idleBg
            setTextColor(if (isKg) activeText else idleText)
            strokeWidth = if (isKg) 0 else strokePx
            strokeColor = idleStroke
        }
        btnReportUnitLb?.apply {
            backgroundTintList = if (!isKg) activeBg else idleBg
            setTextColor(if (!isKg) activeText else idleText)
            strokeWidth = if (!isKg) 0 else strokePx
            strokeColor = idleStroke
        }
    }

    private fun styleNutritionPeriodButtons() {
        val ctx = requireContext()
        val activeBg = ContextCompat.getColorStateList(ctx, R.color.accent_nutrition)
        val activeText = ContextCompat.getColor(ctx, R.color.on_accent_nutrition)
        val idleBg = ContextCompat.getColorStateList(ctx, R.color.btn_secondary_bg)
        val idleText = ContextCompat.getColor(ctx, R.color.btn_secondary_text)
        val idleStroke = ContextCompat.getColorStateList(ctx, R.color.btn_secondary_stroke)
        val strokePx = (resources.displayMetrics.density).toInt().coerceAtLeast(1)
        for ((period, btn) in periodButtons) {
            val selected = period == selectedNutritionPeriod
            btn.backgroundTintList = if (selected) activeBg else idleBg
            btn.setTextColor(if (selected) activeText else idleText)
            btn.strokeWidth = if (selected) 0 else strokePx
            btn.strokeColor = idleStroke
        }
    }

    private fun stylePrintButton() {
        val ctx = requireContext()
        val isDark = com.gymcore.app.utils.ThemePreferences.isDarkActive(ctx)
        val amberMain = if (isDark) 0xFFFBBF24.toInt() else 0xFFD97706.toInt()
        val amberText = if (isDark) 0xFFFBBF24.toInt() else 0xFFB45309.toInt()
        val normalBg = if (isDark) 0x26FBBF24 else 0x1FD97706
        val pressedBg = if (isDark) 0x42FBBF24 else 0x38D97706
        val borderCol = if (isDark) 0xA6FBBF24.toInt() else 0x99D97706.toInt()
        val rippleCol = if (isDark) 0x33FBBF24 else 0x29D97706

        val bgStates = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf()),
            intArrayOf(pressedBg, normalBg)
        )
        btnPrintPdf.backgroundTintList = bgStates
        btnPrintPdf.setTextColor(amberText)
        btnPrintPdf.iconTint = android.content.res.ColorStateList.valueOf(amberMain)
        btnPrintPdf.strokeColor = android.content.res.ColorStateList.valueOf(borderCol)
        btnPrintPdf.strokeWidth = (resources.displayMetrics.density).toInt().coerceAtLeast(1)
        btnPrintPdf.rippleColor = android.content.res.ColorStateList.valueOf(rippleCol)
    }

    private fun runNutritionPrint() {
        val appContext = requireContext().applicationContext
        val english = LocaleHelper.isEnglish(appContext)
        setBusy(true)
        EXPORT_EXECUTOR.execute {
            try {
                val (startMs, endMs) = ReportExportManager.computeNutritionPeriodBounds(
                    anchorDateEpoch, selectedNutritionPeriod
                )
                val meals = AppDatabase.getInstance(appContext).mealLogDao().getForRangeSync(startMs, endMs)
                val report = ReportExportManager.buildNutritionPeriodReport(
                    meals, anchorDateEpoch, selectedNutritionPeriod, english
                )
                val pdfFile = ReportExportManager.exportNutritionPeriodToPdf(
                    appContext, report, nutritionGoals, english, isDarkTheme = false
                )
                mainHandler.post {
                    if (!isAdded) return@post
                    setBusy(false)
                    ReportExportManager.printPdfFile(requireContext(), pdfFile, report.periodTitle)
                    dismiss()
                }
            } catch (_: Exception) {
                mainHandler.post {
                    if (!isAdded) return@post
                    setBusy(false)
                    UiHelper.showToast(requireContext(), getString(R.string.share_error_export))
                }
            }
        }
    }

    private fun showPdfThemeChooserAndExport(saveToDownloadsOnly: Boolean) {
        val context = requireContext()
        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.report_theme_dialog_title)
            .setItems(
                arrayOf(
                    getString(R.string.report_theme_option_light),
                    getString(R.string.report_theme_option_dark)
                )
            ) { _, which ->
                HapticFeedbackHelper.chipSelected(context)
                runExport(
                    isPdf = true,
                    saveToDownloadsOnly = saveToDownloadsOnly,
                    isDarkPdf = which == 1
                )
            }
            .setNegativeButton(R.string.common_cancel, null)
            .show()
        dialog.window?.decorView?.let { HapticFeedbackHelper.enableGlobalTouchHaptics(it) }
    }

    private fun resolveFreshPayload(appContext: Context): ShareLinkCodec.SharePayload {
        if (routineId > 0L) {
            try {
                val fresh = AppDatabase.getInstance(appContext).routineDao().getById(routineId)
                if (fresh != null && !fresh.isDeleted) {
                    return ShareLinkCodec.SharePayload.fromRoutineEntity(fresh)
                }
            } catch (_: Exception) {
            }
        }
        return payload
    }

    private fun sendInteractiveLink() {
        val appContext = requireContext().applicationContext
        val english = LocaleHelper.isEnglish(appContext)
        setBusy(true)
        EXPORT_EXECUTOR.execute {
            val freshPayload = resolveFreshPayload(appContext)
            val pureLink = ShareLinkCodec.buildPrimaryShareLink(freshPayload)
            val previewTitle = ShareLinkCodec.buildSharePreviewTitle(freshPayload, english)
            val thumbUri = createShareThumbnailUri(appContext)
            mainHandler.post {
                if (!isAdded) return@post
                setBusy(false)
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TITLE, previewTitle)
                    putExtra(Intent.EXTRA_TEXT, pureLink)
                    if (thumbUri != null) {
                        clipData = ClipData.newRawUri(previewTitle, thumbUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
                val chooser = Intent.createChooser(sendIntent, getString(R.string.share_chooser_link)).apply {
                    if (thumbUri != null) {
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
                startActivity(chooser)
                dismiss()
            }
        }
    }

    private fun copyInteractiveLink() {
        val appContext = requireContext().applicationContext
        setBusy(true)
        EXPORT_EXECUTOR.execute {
            val freshPayload = resolveFreshPayload(appContext)
            val pureLink = ShareLinkCodec.buildPrimaryShareLink(freshPayload)
            mainHandler.post {
                if (!isAdded) return@post
                setBusy(false)
                val context = requireContext()
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Gym Core", pureLink))
                UiHelper.vibrateSuccess(context)
                UiHelper.showToast(context, getString(R.string.share_link_copied_toast))
                dismiss()
            }
        }
    }

    private fun createShareThumbnailUri(appContext: Context): Uri? = try {
        val dir = ReportExportManager.getExportsDir(appContext)
        val thumbFile = File(dir, "gymcore_share_preview_thumb.png")
        if (!thumbFile.exists() || thumbFile.length() == 0L) {
            val size = 256
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF09090B.toInt() }
            canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), 48f, 48f, bgPaint)
            val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
            val pad = 52f
            val s = size - pad * 2f
            val cy = pad + s * 0.5f
            canvas.drawRoundRect(RectF(pad + s * 0.24f, cy - s * 0.08f, pad + s * 0.76f, cy + s * 0.08f), 6f, 6f, fgPaint)
            canvas.drawRoundRect(RectF(pad + s * 0.05f, cy - s * 0.34f, pad + s * 0.19f, cy + s * 0.34f), 8f, 8f, fgPaint)
            canvas.drawRoundRect(RectF(pad + s * 0.81f, cy - s * 0.34f, pad + s * 0.95f, cy + s * 0.34f), 8f, 8f, fgPaint)
            canvas.drawRoundRect(RectF(pad + s * 0.21f, cy - s * 0.24f, pad + s * 0.31f, cy + s * 0.24f), 6f, 6f, fgPaint)
            canvas.drawRoundRect(RectF(pad + s * 0.69f, cy - s * 0.24f, pad + s * 0.79f, cy + s * 0.24f), 6f, 6f, fgPaint)
            try {
                FileOutputStream(thumbFile).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
            } finally {
                bmp.recycle()
            }
        }
        FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", thumbFile)
    } catch (_: Exception) {
        null
    }

    private fun runExport(
        isPdf: Boolean,
        saveToDownloadsOnly: Boolean,
        isDarkPdf: Boolean = ThemePreferences.isDarkActive(requireContext())
    ) {
        val appContext = requireContext().applicationContext
        val english = LocaleHelper.isEnglish(appContext)
        setBusy(true)

        EXPORT_EXECUTOR.execute {
            try {
                val file = if (payload.type == ShareLinkCodec.PayloadType.NUTRITION &&
                    selectedNutritionPeriod != ReportExportManager.NutritionExportPeriod.DAY
                ) {
                    val (startMs, endMs) = ReportExportManager.computeNutritionPeriodBounds(
                        anchorDateEpoch, selectedNutritionPeriod
                    )
                    val meals = AppDatabase.getInstance(appContext).mealLogDao().getForRangeSync(startMs, endMs)
                    val report = ReportExportManager.buildNutritionPeriodReport(
                        meals, anchorDateEpoch, selectedNutritionPeriod, english
                    )
                    if (isPdf) {
                        ReportExportManager.exportNutritionPeriodToPdf(
                            appContext, report, nutritionGoals, english, isDarkPdf
                        )
                    } else {
                        ReportExportManager.exportNutritionPeriodToXlsx(
                            appContext, report, nutritionGoals, english
                        )
                    }
                } else {
                    val freshPayload = resolveFreshPayload(appContext)
                    if (isPdf) {
                        ReportExportManager.exportPayloadToPdf(
                            appContext, freshPayload, nutritionGoals, sessionVolumes, english, isDarkPdf, selectedWeightUnit
                        )
                    } else {
                        ReportExportManager.exportPayloadToXlsx(
                            appContext, freshPayload, nutritionGoals, sessionVolumes, english, selectedWeightUnit
                        )
                    }
                }
                val mime = if (isPdf) ReportExportManager.MIME_PDF else ReportExportManager.MIME_XLSX

                if (saveToDownloadsOnly) {
                    val savedName = ReportExportManager.saveFileToDownloads(appContext, file, mime)
                    mainHandler.post {
                        if (!isAdded) return@post
                        setBusy(false)
                        UiHelper.vibrateSuccess(requireContext())
                        UiHelper.showToast(
                            requireContext(),
                            getString(R.string.share_saved_downloads_toast, savedName)
                        )
                        dismiss()
                    }
                } else {
                    mainHandler.post {
                        if (!isAdded) return@post
                        setBusy(false)
                        ReportExportManager.shareExportedFile(
                            requireContext(), file, mime,
                            getString(if (isPdf) R.string.share_chooser_pdf else R.string.share_chooser_excel)
                        )
                        dismiss()
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    if (!isAdded) return@post
                    setBusy(false)
                    UiHelper.showToast(requireContext(), getString(R.string.share_error_export))
                }
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        tvBusyStatus.visibility = if (busy) View.VISIBLE else View.GONE
        btnShareLink.isEnabled = !busy
        btnCopyLink.isEnabled = !busy
        btnExportPdf.isEnabled = !busy
        btnDownloadPdf.isEnabled = !busy
        btnExportExcel.isEnabled = !busy
        btnDownloadExcel.isEnabled = !busy
        btnPrintPdf.isEnabled = !busy
    }

    companion object {
        private const val ARG_TOKEN = "arg_token"
        private const val ARG_ROUTINE_ID = "arg_routine_id"
        private const val ARG_ANCHOR_DATE_EPOCH = "arg_anchor_date_epoch"
        private const val ARG_SUBTITLE = "arg_subtitle"
        private const val ARG_HAS_GOALS = "arg_has_goals"
        private const val ARG_GOAL_CAL = "arg_goal_cal"
        private const val ARG_GOAL_PRO = "arg_goal_pro"
        private const val ARG_GOAL_CARB = "arg_goal_carb"
        private const val ARG_GOAL_FAT = "arg_goal_fat"
        private const val ARG_VOLUMES_JSON = "arg_volumes_json"
        private const val ARG_MODULE_ACCENT = "arg_module_accent"

        private val EXPORT_EXECUTOR = Executors.newSingleThreadExecutor()

        @JvmStatic
        fun newInstanceForNutrition(
            payload: ShareLinkCodec.SharePayload,
            subtitle: String,
            goals: NutritionGoals?,
            anchorDateEpoch: Long
        ): ShareActionBottomSheet = newInstanceForRoutine(-1L, payload, subtitle, goals, null).apply {
            arguments?.putLong(ARG_ANCHOR_DATE_EPOCH, anchorDateEpoch)
        }

        @JvmStatic
        fun newInstance(
            payload: ShareLinkCodec.SharePayload,
            subtitle: String,
            goals: NutritionGoals?,
            volumes: List<AnalyticsData.SessionVolume>?
        ): ShareActionBottomSheet = newInstanceForRoutine(-1L, payload, subtitle, goals, volumes)

        @JvmStatic
        fun newInstanceForRoutine(
            routineId: Long,
            payload: ShareLinkCodec.SharePayload,
            subtitle: String
        ): ShareActionBottomSheet = newInstanceForRoutine(routineId, payload, subtitle, null, null)

        @JvmStatic
        @JvmOverloads
        fun openForExecutedSession(
            fragment: Fragment,
            sessionId: Long,
            targetFragmentManager: FragmentManager,
            accentOverride: ModuleAccent? = null
        ) {
            if (!fragment.isAdded || sessionId <= 0L) return
            val activity = fragment.activity ?: return
            val appContext = activity.applicationContext
            val resolvedAccent = accentOverride ?: when {
                fragment is AnalyticsFragment || fragment.parentFragment is AnalyticsFragment -> ModuleAccent.ANALYTICS
                else -> ModuleAccent.WORKOUT
            }
            val repo = GymRepository(activity.application)
            repo.loadWorkoutSessionWithSets(sessionId) { snapshot ->
                if (snapshot?.session == null) return@loadWorkoutSessionWithSets
                val session = snapshot.session
                val unit = UnitConverter.getPreferredUnit(appContext)
                val ts = session.startTimestamp?.takeIf { it > 0L } ?: session.updatedAt
                val dateOnly = DateTimeFormatHelper.formatDateOnly(ts)
                val timeOnly = DateTimeFormatHelper.formatTimeOnly(ts)
                val dateLabel = DateTimeFormatHelper.formatDateTime(ts)
                val defaultTitle = appContext.getString(R.string.workout_default_session)
                val payload = ShareLinkCodec.SharePayload.fromExecutedSession(
                    session = session,
                    sets = snapshot.sets,
                    unit = unit,
                    dateLabel = dateLabel,
                    defaultTitle = defaultTitle
                )
                val exCount = payload.sessionExercises.size
                val totalSets = payload.sessionExercises.sumOf { it.sets.size }
                val subtitle = appContext.getString(
                    R.string.share_session_subtitle_format,
                    dateOnly,
                    timeOnly,
                    exCount,
                    totalSets
                )
                Handler(Looper.getMainLooper()).post {
                    if (targetFragmentManager.isDestroyed || targetFragmentManager.isStateSaved) return@post
                    newInstance(payload, subtitle, null, null).apply {
                        arguments?.putString(ARG_MODULE_ACCENT, resolvedAccent.name)
                    }.show(targetFragmentManager, "share_action_session")
                }
            }
        }

        private fun newInstanceForRoutine(
            routineId: Long,
            payload: ShareLinkCodec.SharePayload,
            subtitle: String,
            goals: NutritionGoals?,
            volumes: List<AnalyticsData.SessionVolume>?
        ): ShareActionBottomSheet = ShareActionBottomSheet().apply {
            arguments = Bundle().apply {
                putString(ARG_TOKEN, ShareLinkCodec.encodeToToken(payload))
                putLong(ARG_ROUTINE_ID, routineId)
                putString(ARG_SUBTITLE, subtitle)
                if (goals != null) {
                    putBoolean(ARG_HAS_GOALS, true)
                    putDouble(ARG_GOAL_CAL, goals.calories)
                    putDouble(ARG_GOAL_PRO, goals.proteinGrams)
                    putDouble(ARG_GOAL_CARB, goals.carbsGrams)
                    putDouble(ARG_GOAL_FAT, goals.fatGrams)
                }
                if (!volumes.isNullOrEmpty()) {
                    putString(ARG_VOLUMES_JSON, serializeVolumes(volumes))
                }
            }
        }

        private fun serializeVolumes(volumes: List<AnalyticsData.SessionVolume>): String {
            val array = JSONArray()
            try {
                for (v in volumes) {
                    array.put(JSONObject().apply {
                        put("d", v.date ?: "")
                        put("v", v.volumeKg)
                    })
                }
            } catch (_: Exception) {
            }
            return array.toString()
        }

        private fun deserializeVolumes(raw: String): List<AnalyticsData.SessionVolume> {
            val list = ArrayList<AnalyticsData.SessionVolume>()
            try {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    list.add(AnalyticsData.SessionVolume().apply {
                        date = obj.optString("d", "")
                        volumeKg = obj.optDouble("v", 0.0)
                    })
                }
            } catch (_: Exception) {
            }
            return list
        }
    }
}
